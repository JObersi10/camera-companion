package io.github.jobersi10.cameracompanion

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import io.github.jobersi10.cameracompanion.link.bluetoothPermissions
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class GpsState { Off, WaitingForCamera, WaitingForPosition, Sending }

/** Sends the phone's position to the chosen cameras for as long as the user leaves it on. */
class GpsTaggingService : LifecycleService() {
    private val position = MutableStateFlow<Location?>(null)
    private val linked = MutableStateFlow(emptySet<String>())
    private var job: Job? = null
    private val listener = LocationListener { position.value = it }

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
                preferences.clearLocations()
                stopSelf()
            }
            return START_NOT_STICKY
        }
        if (job != null) return START_STICKY
        try {
            show(GpsState.WaitingForCamera)
        } catch (error: RuntimeException) {
            // Android restarted the service in the background, where it may not use the location.
            if (error !is SecurityException && error !is IllegalStateException) throw error
            Log.w("GpsTagging", "Waiting until the app is opened", error)
            stopSelf()
            return START_NOT_STICKY
        }
        if (hasPermissions(this)) job = lifecycleScope.launch { run() } else stopSelf()
        return START_STICKY
    }

    /** The permission was checked when the service started. */
    @SuppressLint("MissingPermission")
    private suspend fun run() {
        val repository = (application as CompanionApplication).cameras
        getSystemService(LocationManager::class.java).requestLocationUpdates(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) LocationManager.FUSED_PROVIDER else LocationManager.GPS_PROVIDER, INTERVAL_MILLIS, 0f, listener, Looper.getMainLooper(),
        )
        repository.preferences.locationCameras.collectLatest { ids ->
            if (ids.isEmpty()) return@collectLatest stopSelf()
            coroutineScope {
                launch {
                    combine(position, linked) { fix, connected -> locationStates(ids, fix != null, connected) }.collect { states ->
                        mutableStates.value = states
                        show(states.values.maxBy { it.ordinal })
                    }
                }
                ids.forEach { id ->
                    launch { repository.gpsLink.run(id, position) { isLinked -> linked.update { if (isLinked) it + id else it - id } } }
                }
            }
        }
    }

    override fun onDestroy() {
        getSystemService(LocationManager::class.java).removeUpdates(listener)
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
            .setContentText(getString(state.text))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, getString(R.string.gps_stop), stop)
            .build()
    }

    companion object {
        private const val CHANNEL = "gps"
        private const val NOTIFICATION_ID = 2
        private const val ACTION_STOP = "stop"
        private const val INTERVAL_MILLIS = 5_000L

        /** Holds only cameras for which it is on. Empty while the service is not running. */
        private val mutableStates = MutableStateFlow(emptyMap<String, GpsState>())
        val states = mutableStates.asStateFlow()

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

internal fun locationStates(cameras: Set<String>, hasPosition: Boolean, linked: Set<String>): Map<String, GpsState> =
    cameras.associateWith { id ->
        when {
            !hasPosition -> GpsState.WaitingForPosition
            id in linked -> GpsState.Sending
            else -> GpsState.WaitingForCamera
        }
    }

val GpsState.text
    get() = when (this) {
        GpsState.Off -> R.string.gps_title
        GpsState.WaitingForCamera -> R.string.gps_waiting
        GpsState.WaitingForPosition -> R.string.gps_searching
        GpsState.Sending -> R.string.gps_active
    }
