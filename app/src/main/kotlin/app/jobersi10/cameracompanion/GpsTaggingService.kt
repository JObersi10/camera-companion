package app.jobersi10.cameracompanion

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.SystemClock
import android.text.format.DateFormat
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import app.jobersi10.cameracompanion.link.bluetoothPermissions
import java.util.Date
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class GpsState { Off, WaitingForCamera, WaitingForPosition, Sending }

/** Sends the phone's position to the chosen cameras for as long as the user leaves it on. */
class GpsTaggingService : LifecycleService() {
    private val position = MutableStateFlow<Location?>(null)
    private val linked = MutableStateFlow(emptySet<String>())
    private var job: Job? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.settings_gps), NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            val preferences = (application as CompanionApplication).cameras.preferences
            lifecycleScope.launch {
                // Only for now. The switch in the settings stays as it is.
                preferences.pauseLocations()
                stopSelf()
            }
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_IDLE) {
            if (linked.value.isEmpty()) stopSelf()
            return START_NOT_STICKY
        }
        if (job != null) return START_STICKY
        try {
            show(GpsState.WaitingForCamera)
        } catch (error: RuntimeException) {
            // Android restarted the service in the background, where it may not use the location.
            if (error !is SecurityException && error !is IllegalStateException) throw error
            Log.w("GpsTagging", "Location not allowed right now: ${error.javaClass.simpleName}")
            // Android insists on a notification before a service may end again.
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(GpsState.WaitingForCamera), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            lifecycleScope.launch {
                (application as CompanionApplication).cameras.background.offerLocation()
                stopSelf()
            }
            return START_NOT_STICKY
        }
        if (hasPermissions(this)) job = lifecycleScope.launch { run() } else stopSelf()
        return START_STICKY
    }

    private suspend fun run() {
        val repository = (application as CompanionApplication).cameras
        combine(repository.preferences.locationCameras, repository.preferences.backgroundMode) { ids, mode -> ids to mode }.collectLatest { (ids, mode) ->
            if (ids.isEmpty()) return@collectLatest stopSelf()
            this.mode = mode
            coroutineScope {
                launch { linked.map { it.isNotEmpty() }.distinctUntilChanged().collectLatest { if (it) locate() else rest(mode) } }
                launch {
                    combine(position, linked) { fix, connected -> locationStates(ids, fix != null, connected) }.distinctUntilChanged().collect { states ->
                        mutableStates.value = states
                        show(states.values.maxBy { it.ordinal })
                    }
                }
                ids.forEach { id ->
                    launch { repository.gpsLink.run(id, position, awaitCamera(id, mode), onWantsToSend = { repository.background.onWantsToSend(id, it) }, onBattery = { percent -> mutableBatteries.update { it + (id to percent) } }) { isLinked ->
                        linked.update { if (isLinked) it + id else it - id }
                        if (!isLinked) mutableBatteries.update { it - id }
                    } }
                }
            }
        }
    }

    private var mode = BackgroundMode.Always

    /** Finding the position takes the most battery, so it only runs while a camera listens. */
    private suspend fun locate() {
        getSystemService(AlarmManager::class.java).cancel(idleAlarm())
        idleUntil = null
        PositionFinder(this).run(position)
    }

    /** Ends by itself when no camera comes back. While the phone sleeps, only an alarm can do that, and Android lets it ring minutes late. */
    private suspend fun rest(mode: BackgroundMode) {
        val alarms = getSystemService(AlarmManager::class.java)
        if (mode != BackgroundMode.Dynamic) return alarms.cancel(idleAlarm())
        val millis = REST_MINUTES * 60_000L
        alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + millis, idleAlarm())
        idleUntil = System.currentTimeMillis() + millis
        show(GpsState.WaitingForCamera)
        // The notification names a time, so it must not still be there afterwards when somebody looks.
        awaitTime(SystemClock.elapsedRealtime() + millis, SystemClock::elapsedRealtime)
        stopSelf()
    }

    private var idleUntil: Long? = null
    private fun idleAlarm() = PendingIntent.getService(this, 1, Intent(this, GpsTaggingService::class.java).setAction(ACTION_IDLE), PendingIntent.FLAG_IMMUTABLE)

    /** In the dynamic mode, only a camera that is switched on is worth linking to. */
    private fun awaitCamera(id: String, mode: BackgroundMode): (suspend () -> Unit)? {
        if (mode != BackgroundMode.Dynamic) return null
        val watch = (application as CompanionApplication).cameras.background.watch
        var isFirst = true
        return {
            // After a link ended, what was seen before it no longer counts.
            if (!isFirst) {
                watch.forget(id)
                watch.start()
            }
            isFirst = false
            watch.present.first { id in it }
        }
    }

    override fun onDestroy() {
        getSystemService(AlarmManager::class.java).cancel(idleAlarm())
        mutableStates.value = emptyMap()
        super.onDestroy()
    }

    private fun show(state: GpsState) {
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification(state),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
        )
    }

    private fun notification(state: GpsState): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 0, Intent(this, GpsTaggingService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_camera)
            .setContentTitle(getString(R.string.settings_gps))
            .setContentText(
                idleUntil?.takeIf { state == GpsState.WaitingForCamera }?.let { getString(R.string.gps_resting, DateFormat.getTimeFormat(this).format(Date(it))) } ?: getString(state.text),
            )
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .apply {
                (linked.value.firstOrNull() ?: states.value.keys.firstOrNull())?.let { id ->
                    addAction(0, getString(R.string.connect), CameraNotifier.connect(this@GpsTaggingService, id))
                    addAction(0, getString(R.string.nearby_import), CameraNotifier.import(this@GpsTaggingService, id))
                }
            }
            .addAction(0, getString(R.string.gps_stop), stop)
            .build()
    }

    companion object {
        private const val CHANNEL = "gps"
        private const val NOTIFICATION_ID = 2
        private const val ACTION_STOP = "stop"
        private const val ACTION_IDLE = "idle"

        /** How long it stays after the last camera is gone. */
        const val REST_MINUTES = 15

        /** Holds only cameras for which it is on. Empty while the service is not running. */
        private val mutableStates = MutableStateFlow(emptyMap<String, GpsState>())
        val states = mutableStates.asStateFlow()

        private val mutableBatteries = MutableStateFlow(emptyMap<String, Int>())

        /** In percent, of the cameras that are linked over Bluetooth, by their IDs. */
        val batteries = mutableBatteries.asStateFlow()

        val permissions =
            (bluetoothPermissions + Manifest.permission.ACCESS_COARSE_LOCATION + Manifest.permission.ACCESS_FINE_LOCATION).distinct().toTypedArray()

        fun hasPermissions(context: Context) =
            permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

        fun start(context: Context) =
            ContextCompat.startForegroundService(context, Intent(context, GpsTaggingService::class.java))

        fun stop(context: Context) {
            context.stopService(Intent(context, GpsTaggingService::class.java))
        }
    }
}

/** Looks at the clock again and again, because a long wait stands still while the phone sleeps. This does not wake it. */
internal suspend fun awaitTime(end: Long, now: () -> Long) {
    while (now() < end) delay((end - now()).coerceIn(1, 20_000))
}

internal fun locationStates(cameras: Set<String>, hasPosition: Boolean, linked: Set<String>): Map<String, GpsState> =
    cameras.associateWith { id ->
        when {
            id !in linked -> GpsState.WaitingForCamera
            hasPosition -> GpsState.Sending
            else -> GpsState.WaitingForPosition
        }
    }

val GpsState.text
    get() = when (this) {
        GpsState.Off -> R.string.gps_title
        GpsState.WaitingForCamera -> R.string.gps_waiting
        GpsState.WaitingForPosition -> R.string.gps_searching
        GpsState.Sending -> R.string.gps_active
    }
