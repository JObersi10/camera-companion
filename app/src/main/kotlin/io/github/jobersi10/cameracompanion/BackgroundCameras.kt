package io.github.jobersi10.cameracompanion

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import io.github.jobersi10.cameracompanion.blackmagic.isBlackmagic
import io.github.jobersi10.cameracompanion.core.CameraDevice
import io.github.jobersi10.cameracompanion.core.CameraShot
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.gopro.isGoPro
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What the app does while it is not on the screen. */
enum class BackgroundMode {
    /** Waits for the camera all day long. */
    Always,

    /** Sleeps until a camera is switched on nearby, and goes back to sleep some time after it is gone. */
    Dynamic,

    /** Ends with the app. */
    Never,
}

/** Only the ones that announce whether they are on. */
val CameraDevice.canBeWatched get() = !isGoPro && !isBlackmagic

/** Decides what happens when cameras come and go while the app is closed. */
class BackgroundCameras(private val context: Context, private val scope: CoroutineScope, private val repository: CameraRepository) {
    val watch = CameraWatch(context)
    private val preferences = repository.preferences
    private val notifier = CameraNotifier(context)
    private val isVisible = (context.applicationContext as? CompanionApplication)?.isVisible
    private val mutableSending = MutableStateFlow<CameraDevice?>(null)

    /** The camera that waits for an answer whether this phone takes the photos that were chosen on it. */
    val sending = mutableSending.asStateFlow()
    private var lastImport = Long.MIN_VALUE / 2

    private val bluetooth = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.isBluetoothOn) scope.launch { refresh() }
        }
    }

    fun begin() {
        ContextCompat.registerReceiver(context, bluetooth, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        scope.launch {
            combine(preferences.backgroundMode, repository.knownCameras.map { list -> list.any { it.canBeWatched } }) { mode, hasCameras -> mode == BackgroundMode.Dynamic && hasCameras }
                .distinctUntilChanged().collect { if (it) watch.start() else watch.stop() }
        }
        scope.launch { repository.client.state.collect { if (!it.isOver) hideQuestion() } }
        // They came, so the next ones are worth a question again.
        scope.launch { repository.client.status.map { it.hasChosenPhotos }.distinctUntilChanged().collect { if (it) forgetQuestion() } }
        // After an ended transfer, a camera can go on saying that it wants to send, also when there is nothing left.
        scope.launch {
            repository.client.state.map { (it as? ConnectionState.Connected)?.device?.id }.distinctUntilChanged().collectLatest { id ->
                if (id == null || asked != id) return@collectLatest
                delay(CHOSEN_KNOWN_MILLIS)
                if (repository.client.status.value.run { !hasChosenPhotos && chosenRound == 0 }) {
                    Log.i(TAG, "The camera wanted to send, but there was nothing")
                    preferences.setFalseSender(id)
                }
            }
        }
        scope.launch {
            sending.collectLatest {
                delay(CameraNotifier.SENDING_MILLIS)
                mutableSending.value = null
            }
        }
        val visible = isVisible ?: return
        scope.launch {
            combine(preferences.backgroundMode, visible) { mode, isShown -> mode to isShown }.distinctUntilChanged().collectLatest { (mode, isShown) ->
                if (isShown) return@collectLatest notifier.clear()
                when (mode) {
                    BackgroundMode.Always -> Unit
                    BackgroundMode.Never -> {
                        GpsTaggingService.stop(context)
                        // A short look at another app should not cost the connection.
                        disconnectAfter(minutes = 1, mode)
                    }
                    BackgroundMode.Dynamic -> disconnectAfter(minutes = IDLE_MINUTES, mode)
                }
            }
        }
    }

    suspend fun refresh() {
        if (preferences.backgroundMode.first() == BackgroundMode.Dynamic && repository.knownCameras.first().any { it.canBeWatched }) watch.start()
    }

    /** Ends a connection that nobody uses. */
    private suspend fun disconnectAfter(minutes: Int, mode: BackgroundMode) {
        var idle = 0
        while (true) {
            delay(60_000)
            val isUsed = repository.isBusy || mode == BackgroundMode.Dynamic && preferences.isAutoImportOn.first()
            idle = if (isUsed || repository.client.state.value !is ConnectionState.Connected) 0 else idle + 1
            if (idle >= minutes) {
                Log.i(TAG, "Disconnecting after $idle quiet minutes")
                repository.disconnect()
                idle = 0
            }
        }
    }

    fun handle(seen: List<String>, gone: List<String>, isRestart: Boolean = false, finished: () -> Unit) {
        scope.launch {
            try {
                seen.forEach { onSeen(it) }
                gone.forEach { onGone(it) }
                if (isRestart && preferences.backgroundMode.first() == BackgroundMode.Always && preferences.locationCameras.first().isNotEmpty() && canLocateInBackground(context)) {
                    start(Intent(context, GpsTaggingService::class.java))
                }
            } finally {
                finished()
            }
        }
    }

    /** Photos were chosen on the camera to be sent, or not any more. It waits for the phone before it starts its Wi-Fi. */
    fun onWantsToSend(id: String, wantsToSend: Boolean, finished: () -> Unit = {}) {
        scope.launch {
            try {
                val camera = repository.knownCameras.first().find { it.id == id }
                // Once connected, the photos come by themselves.
                val now = SystemClock.elapsedRealtime()
                if (!wantsToSend) {
                    if (stoppedWanting == null) stoppedWanting = now
                    return@launch hideQuestion()
                }
                // What it says flickers, and it goes on saying so after every connection. Asking once is enough.
                if (stoppedWanting.let { it != null && now - it > REALLY_STOPPED_MILLIS }) forgetQuestion()
                stoppedWanting = null
                if (camera == null || !repository.client.state.value.isOver || asked == id && now - askedMillis < ASK_AGAIN_MILLIS || preferences.falseSender.first()?.let { it.first == id && System.currentTimeMillis() - it.second < BELIEVE_AGAIN_MILLIS } == true) return@launch
                askedMillis = now
                asked = id
                Log.i(TAG, "The camera wants to send photos")
                notifier.wantsToSend(camera, isQuiet = isVisible?.value == true)
                mutableSending.value = camera
            } finally {
                finished()
            }
        }
    }

    /** The camera that was asked about, and when it stopped wanting to send. */
    private var asked: String? = null
    private var stoppedWanting: Long? = null
    private var askedMillis = 0L

    private suspend fun forgetQuestion() {
        asked = null
        preferences.setFalseSender(null)
    }

    private fun hideQuestion() {
        mutableSending.value = null
        notifier.clearSending()
    }

    /** The user answered. The camera is not asked about again until it stops waiting and starts anew. */
    fun answerSending(isWanted: Boolean) {
        val camera = mutableSending.value ?: return
        mutableSending.value = null
        notifier.hideSending()
        if (isWanted && repository.client.state.value.isOver) repository.connect(camera)
    }

    private suspend fun onSeen(id: String) {
        val isNew = watch.note(id)
        val camera = repository.knownCameras.first().find { it.id == id } ?: return
        if (preferences.backgroundMode.first() != BackgroundMode.Dynamic || !repository.client.state.value.isOver) return
        val wantsLocation = id in preferences.locationCameras.first()
        var isFeeding = GpsTaggingService.states.value.isNotEmpty()
        if (wantsLocation && !isFeeding && canLocateInBackground(context)) isFeeding = start(Intent(context, GpsTaggingService::class.java))
        val now = SystemClock.elapsedRealtime()
        if (isNew && isVisible?.value != true && preferences.isBackgroundImportOn.first() && now - lastImport > IMPORT_PAUSE_MILLIS) {
            lastImport = now
            if (start(ConnectionService.importIntent(context, id))) return
        }
        // While locations are sent, that notification has the same buttons.
        if (isNew && !isFeeding && isVisible?.value != true) notifier.nearby(camera, offersLocation = wantsLocation)
    }

    private suspend fun onGone(id: String) {
        watch.forget(id)
        val camera = repository.knownCameras.first().find { it.id == id } ?: return
        if (repository.client.state.value.isOver) notifier.gone(camera, isOnlyUpdate = true)
    }

    /** After a connection, one can come back for a while. */
    suspend fun onDisconnected(camera: CameraDevice) {
        if (preferences.backgroundMode.first() != BackgroundMode.Dynamic || isVisible?.value != false || GpsTaggingService.states.value.isNotEmpty()) return
        notifier.gone(camera, isOnlyUpdate = false)
    }

    /** Location could not start by itself, which a tap allows. */
    suspend fun offerLocation() {
        val id = watch.present.value.firstOrNull() ?: return
        repository.knownCameras.first().find { it.id == id }?.let { notifier.nearby(it, offersLocation = true) }
    }

    /** False if Android does not allow it from the background right now. */
    private fun start(intent: Intent): Boolean = try {
        ContextCompat.startForegroundService(context, intent)
        true
    } catch (error: IllegalStateException) {
        Log.i(TAG, "Not allowed to start: ${error.javaClass.simpleName}")
        false
    } catch (error: SecurityException) {
        Log.i(TAG, "Not allowed to start: ${error.javaClass.simpleName}")
        false
    }

    companion object {
        private const val TAG = "BackgroundCameras"
        /** Shorter than that, only its message was missed. */
        private const val ASK_AGAIN_MILLIS = 10 * 60_000L

        /** Long enough not to be a nuisance, but a real transfer must not be kept back for good. */
        private const val BELIEVE_AGAIN_MILLIS = 60 * 60_000L
        private const val CHOSEN_KNOWN_MILLIS = 5_000L
        private const val REALLY_STOPPED_MILLIS = 3_000L
        const val IDLE_MINUTES = 30

        /** The camera is busy while it is read, so it is left alone for a while after that. */
        private const val IMPORT_PAUSE_MILLIS = 30 * 60_000L

        fun canLocateInBackground(context: Context) = GpsTaggingService.hasPermissions(context) &&
            context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
    }
}

val ConnectionState.isOver get() = this is ConnectionState.Disconnected || this is ConnectionState.Failed

/** What was taken since the last import. The first time, that is the newest day only and not the whole card. */
fun List<CameraShot>.since(last: Long?): List<CameraShot> {
    val newest = maxOfOrNull { it.takenAtMillis } ?: return emptyList()
    val from = last ?: (newest / DAY_MILLIS * DAY_MILLIS - 1)
    return filter { it.takenAtMillis > from }
}

private const val DAY_MILLIS = 24 * 60 * 60_000L
