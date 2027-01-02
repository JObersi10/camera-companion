package app.jobersi10.cameracompanion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import app.jobersi10.cameracompanion.core.ConnectionState
import app.jobersi10.cameracompanion.core.GimbalState
import app.jobersi10.cameracompanion.core.SettingKind
import app.jobersi10.cameracompanion.core.Shortcut
import app.jobersi10.cameracompanion.core.WatchAction
import app.jobersi10.cameracompanion.core.WatchPaths
import app.jobersi10.cameracompanion.core.WatchSetting
import app.jobersi10.cameracompanion.core.OptionSymbol
import app.jobersi10.cameracompanion.ui.title
import app.jobersi10.cameracompanion.core.WatchState
import app.jobersi10.cameracompanion.core.takes.MarkerKind
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What only an open app can do for the watch and for other apps, because following and the picture live there. */
interface WatchScreen {
    val following: Flow<Following>

    /** Pictures of the live view and by how many quarters they have to be turned. */
    val pictures: Flow<Pair<Bitmap, Int>>
    fun press(action: RemoteAction, isDown: Boolean)

    /** Turns only for a moment, so that a watch that goes out of reach cannot keep it turning. */
    fun turn(pan: Float, tilt: Float)
    fun autofocus()
    fun continueShortcut()

    /** Returns false if it does not even begin. */
    fun run(shortcut: Shortcut): Boolean
    fun stopShortcut()

    data class Following(val isOn: Boolean, val isPaused: Boolean, val shortcut: String? = null, val waitsForTap: Boolean = false, val focusPoints: Int = 0)
}

/** Serves the app on a watch. It only works while the watch asks, so without a watch it costs nothing. */
@OptIn(ExperimentalCoroutinesApi::class)
class WatchServer(private val context: Context, private val scope: CoroutineScope, private val repository: CameraRepository) {
    /** Set while the app has a screen. */
    val screen = MutableStateFlow<WatchScreen?>(null)
    private val watch = MutableStateFlow<String?>(null)
    private var lastHello = 0L
    private val messages: MessageClient? by lazy {
        // Phones without Google's services have no watch to talk to.
        try {
            Wearable.getMessageClient(context)
        } catch (error: RuntimeException) {
            null.also { Log.i(TAG, "No watches here: ${error.javaClass.simpleName}") }
        }
    }

    fun begin() {
        if (Build.FINGERPRINT == "robolectric") return
        watch.onEach { if (it != null) Log.i(TAG, "A watch is listening") }.launchIn(scope)
        scope.launch {
            watch.collectLatest { id ->
                if (id == null) return@collectLatest
                launch { states().conflate().collect { send(id, WatchPaths.STATE, it.toBytes()); delay(STATE_PAUSE_MILLIS) } }
                launch {
                    screen.flatMapLatest { it?.pictures ?: flowOf() }.conflate().collect { (picture, quarters) ->
                        send(id, WatchPaths.PICTURE, withContext(Dispatchers.Default) { small(picture, quarters) })
                        delay(PICTURE_PAUSE_MILLIS)
                    }
                }
                // The watch says hello again and again while somebody looks at it.
                while (SystemClock.elapsedRealtime() - lastHello < WatchPaths.HELLO_MILLIS * 3) delay(WatchPaths.HELLO_MILLIS)
                watch.value = null
            }
        }
    }

    fun onMessage(from: String, path: String, data: ByteArray) {
        lastHello = SystemClock.elapsedRealtime()
        watch.value = from
        when (path) {
            WatchPaths.DO -> WatchAction.entries.find { it.name == data.decodeToString() }?.let { scope.launch { act(it) } }
            WatchPaths.STEP -> WatchPaths.readStep(data)?.let { (kind, isUp) ->
                // More of a shutter speed is a faster one, which is less time.
                SettingKind.entries.find { it.name == kind }?.let { scope.launch { step(it, isUp != (it == SettingKind.ShutterSpeed)) } }
            }
            WatchPaths.TURN -> WatchPaths.readTurn(data)?.let { (pan, tilt) -> screen.value?.turn(pan, tilt) }
            WatchPaths.RUN -> scope.launch { repository.preferences.shortcuts.first().find { it.id == data.decodeToString() }?.let { screen.value?.run(it) } }
        }
    }

    private suspend fun step(kind: SettingKind, isUp: Boolean) = repository.client.run { status.value.settings.firstOrNull { it.kind == kind }?.nextTo(isUp)?.let { change(kind, it) } }

    private fun states(): Flow<WatchState> = combine(
        repository.client.state, repository.client.status, combine(repository.gimbal.state, repository.gimbal.report) { state, report -> state to report },
        screen.flatMapLatest { it?.following ?: flowOf(null) }, combine(repository.takes.next, repository.preferences.shortcuts) { next, shortcuts -> next to shortcuts },
    ) { connection, status, (gimbal, report), following, (next, shortcuts) ->
        val (scene, take) = next
        fun setting(kind: SettingKind) = status.settings.firstOrNull { it.kind == kind }?.current?.label
        val running = repository.takes.running
        WatchState(
            camera = (connection as? ConnectionState.Connected)?.device?.name ?: repository.lastCamera.first()?.name,
            isConnected = connection is ConnectionState.Connected, isBusy = connection is ConnectionState.Connecting || connection is ConnectionState.Reconnecting,
            isRecording = status.isRecording, recordingSeconds = status.recordingSeconds ?: ((repository.takes.elapsed() ?: 0) / 1000).toInt(), battery = status.batteryPercent,
            iso = setting(SettingKind.Iso), shutter = setting(SettingKind.ShutterSpeed), aperture = setting(SettingKind.Aperture),
            gimbalBattery = report.batteryPercent.takeIf { gimbal == GimbalState.Ready }, hasGimbal = gimbal == GimbalState.Ready,
            isFollowing = following?.isOn == true, isPaused = following?.isPaused == true, scene = running?.scene ?: scene, take = running?.take ?: take, canFollow = following != null,
            isMovie = status.settings.firstOrNull { it.kind == SettingKind.ExposureMode }?.current?.symbol in listOf(OptionSymbol.Movie, OptionSymbol.SlowMotion), photosLeft = status.photosLeft,
            canZoom = status.zoom != null && following != null, focusPoints = following?.focusPoints ?: 0,
            settings = SHOWN.mapNotNull { kind -> status.settings.find { it.kind == kind } }.filter { it.nextTo(true) != null || it.nextTo(false) != null }.map { WatchSetting(it.kind.name, context.getString(it.kind.title), it.current.short) },
            // They need the app on the phone, and a watch can hardly show more.
            shortcuts = if (following == null) emptyList() else shortcuts.filter { it.steps.isNotEmpty() }.take(MOST_SHORTCUTS).map { it.id to it.name.ifBlank { context.getString(R.string.shortcut_unnamed) } },
            shortcut = following?.shortcut, waitsForTap = following?.waitsForTap == true,
        )
    }.distinctUntilChanged()

    private suspend fun act(action: WatchAction) {
        val shown = screen.value
        val asked = remoteActions[action]
        when {
            action == WatchAction.Connect -> connect()
            action == WatchAction.StopTurning -> shown?.press(RemoteAction.Left, isDown = false)
            action == WatchAction.ZoomIn || action == WatchAction.ZoomOut -> shown?.press(if (action == WatchAction.ZoomIn) RemoteAction.ZoomIn else RemoteAction.ZoomOut, isDown = true)
            action == WatchAction.StopZoom -> shown?.press(RemoteAction.ZoomIn, isDown = false)
            action == WatchAction.Autofocus -> if (shown != null) shown.autofocus() else repository.client.focusAt(0.5f, 0.5f)
            action == WatchAction.StopShortcut -> shown?.stopShortcut()
            action == WatchAction.GoOn -> shown?.continueShortcut()
            shown != null && asked != null -> {
                shown.press(asked, isDown = true)
                // These go on for as long as they are held, and are let go by StopTurning.
                if (action != WatchAction.Left && action != WatchAction.Right && action != WatchAction.Up && action != WatchAction.Down) shown.press(asked, isDown = false)
            }
            // Without a screen, what the camera itself can do still works.
            action == WatchAction.Shutter -> repository.client.capture()
            action == WatchAction.Record -> repository.client.run { setRecording(!status.value.isRecording) }
            action == WatchAction.Good -> repository.takes.mark(MarkerKind.Good)
            action == WatchAction.Bad -> repository.takes.mark(MarkerKind.Bad)
            action == WatchAction.Favourite -> repository.takes.mark(MarkerKind.Favourite)
            asked?.step != null -> {
                val (kind, isUp) = asked.step
                step(kind, isUp)
            }
        }
    }

    private suspend fun connect() {
        val camera = repository.lastCamera.first() ?: return
        if (!repository.client.state.value.isOver) return
        try {
            repository.connect(camera)
        } catch (error: IllegalStateException) {
            // Android lets nobody begin that while the app is closed.
            Log.i(TAG, "Not allowed to connect from here: ${error.javaClass.simpleName}")
        }
    }

    private fun send(to: String, path: String, data: ByteArray) {
        messages?.sendMessage(to, path, data)?.addOnFailureListener { Log.i(TAG, "Not sent: ${it.message}") }
    }

    private fun small(picture: Bitmap, quarters: Int): ByteArray {
        val scale = PICTURE_SIZE / maxOf(picture.width, picture.height).toFloat()
        val turned = Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, Matrix().apply { postScale(scale, scale); postRotate(quarters * 90f) }, true)
        return ByteArrayOutputStream().also { turned.compress(Bitmap.CompressFormat.JPEG, 55, it) }.toByteArray()
    }

    private companion object {
        const val TAG = "WatchServer"
        const val PICTURE_SIZE = 320f
        const val PICTURE_PAUSE_MILLIS = 280L
        const val STATE_PAUSE_MILLIS = 200L
        const val MOST_SHORTCUTS = 20
        val SHOWN = listOf(
            SettingKind.Iso, SettingKind.ShutterSpeed, SettingKind.Aperture, SettingKind.ExposureCompensation, SettingKind.WhiteBalance, SettingKind.FocusMode, SettingKind.DriveMode, SettingKind.CreativeLook,
            SettingKind.Resolution, SettingKind.VideoFrameRate, SettingKind.FieldOfView,
        )
        val remoteActions = mapOf(
            WatchAction.Shutter to RemoteAction.Shutter, WatchAction.Record to RemoteAction.Record, WatchAction.Follow to RemoteAction.Follow, WatchAction.Pause to RemoteAction.Pause,
            WatchAction.Center to RemoteAction.Center, WatchAction.Left to RemoteAction.Left, WatchAction.Right to RemoteAction.Right, WatchAction.Up to RemoteAction.Up, WatchAction.Down to RemoteAction.Down,
            WatchAction.IsoUp to RemoteAction.IsoUp, WatchAction.IsoDown to RemoteAction.IsoDown, WatchAction.ShutterFaster to RemoteAction.ShutterFaster, WatchAction.ShutterSlower to RemoteAction.ShutterSlower,
            WatchAction.ApertureOpen to RemoteAction.ApertureOpen, WatchAction.ApertureClose to RemoteAction.ApertureClose,
            WatchAction.Good to RemoteAction.Good, WatchAction.Bad to RemoteAction.Bad, WatchAction.Favourite to RemoteAction.Favourite, WatchAction.NextFocus to RemoteAction.NextFocus,
        )
    }
}

/** Android starts this when the watch says something, also while the app is closed. */
class WatchService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        val cameras = (application as CompanionApplication).cameras
        mainExecutor.execute { cameras.watch.onMessage(event.sourceNodeId, event.path, event.data) }
    }
}
