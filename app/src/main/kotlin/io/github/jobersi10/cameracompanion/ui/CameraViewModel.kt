package io.github.jobersi10.cameracompanion.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jobersi10.cameracompanion.CameraRepository
import io.github.jobersi10.cameracompanion.MonitorOptions
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.analyzeFrame
import io.github.jobersi10.cameracompanion.core.BoxKind
import io.github.jobersi10.cameracompanion.core.CameraDevice
import io.github.jobersi10.cameracompanion.core.CameraException
import io.github.jobersi10.cameracompanion.core.CameraFailure
import io.github.jobersi10.cameracompanion.core.CameraTilt
import io.github.jobersi10.cameracompanion.core.CaptureResult
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.core.FocusBox
import io.github.jobersi10.cameracompanion.core.Framing
import io.github.jobersi10.cameracompanion.core.TrackingPicture
import io.github.jobersi10.cameracompanion.core.LiveViewFrame
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import io.github.jobersi10.cameracompanion.core.SubjectTracker
import io.github.jobersi10.cameracompanion.core.VisualTracker
import io.github.jobersi10.cameracompanion.core.colorGroup
import java.io.IOException
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchState(val cameras: List<CameraDevice> = emptyList(), val failure: CameraFailure? = null)

class MonitorFrame(
    val picture: ImageBitmap,
    val marks: ImageBitmap?,
    val histogram: FloatArray?,
    val boxes: List<FocusBox>,
)

/** Who finds the subject: this phone by its looks, or the camera with its autofocus. */
enum class TrackingSource { Phone, Camera }

enum class TrackingSpeed(val limit: Float) { Slow(0.3f), Normal(0.6f), Fast(1f) }

/** [subject] is given the way the picture is shown. */
data class TrackingState(
    val isOn: Boolean = false,
    val framing: Framing = Framing(),
    val speed: TrackingSpeed = TrackingSpeed.Normal,
    val source: TrackingSource = TrackingSource.Phone,
    val turn: Turn = Turn(0),
    val subject: FocusBox? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class CameraViewModel(private val repository: CameraRepository) : ViewModel() {
    private val client = repository.client
    private val searchRequests = MutableStateFlow(0)

    val connection = client.state
    val status = client.status
    val lastCamera = repository.lastCamera.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val monitor = repository.preferences.monitor.stateIn(viewModelScope, SharingStarted.Eagerly, MonitorOptions())

    /** Scans only while a screen shows the result. */
    val search = searchRequests.flatMapLatest {
        repository.discovery.discover()
            .map { SearchState(cameras = it) }
            .catch { error ->
                if (error !is CameraException) throw error
                emit(SearchState(failure = error.failure))
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000), SearchState())

    val isImporting = repository.isCardBusy
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Runs only while the remote screen is visible, and never during an import. */
    val liveView: Flow<MonitorFrame> = combine(client.state, isImporting) { state, importing ->
        !importing && (state as? ConnectionState.Connected)?.capabilities?.canLiveView == true
    }
        .distinctUntilChanged()
        .flatMapLatest { available -> if (available) client.liveView() else emptyFlow() }
        // Frames that waited in a queue would delay the picture and the gimbal, so only the newest counts.
        .conflate()
        .mapNotNull { process(it, monitor.value) }
        .retryWhen { error, _ ->
            delay(2_000)
            error is IOException
        }
        .flowOn(Dispatchers.Default)
        .conflate()

    /** Set by the screen that draws the live view. Only used on the main thread. */
    var isLiveViewShown = false

    private val mutableIsCapturing = MutableStateFlow(false)
    val isCapturing = mutableIsCapturing.asStateFlow()

    /** Short messages for the user, as string resources. */
    private val messageQueue = Channel<Int>(Channel.BUFFERED)
    val messages = messageQueue.receiveAsFlow()

    fun searchAgain() = searchRequests.update { it + 1 }
    fun connect(device: CameraDevice) = repository.connect(device)
    fun disconnect() = repository.disconnect()

    fun capture() {
        if (!mutableIsCapturing.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                messageQueue.send(
                    when (client.capture()) {
                        CaptureResult.Captured -> R.string.captured
                        CaptureResult.NotSaved -> R.string.capture_not_saved
                        CaptureResult.Rejected -> R.string.capture_rejected
                        CaptureResult.Uncertain -> R.string.capture_uncertain
                    },
                )
            } finally {
                mutableIsCapturing.value = false
            }
        }
    }

    fun change(kind: SettingKind, option: SettingOption) = command { client.change(kind, option) }
    fun focusAt(x: Float, y: Float) {
        val state = mutableTracking.value
        if (state.isOn) {
            state.turn.toShown(x, y).let { synchronized(tracker) { tracker.choose(it.x, it.y) } }
            newChoice = Offset(x, y)
        }
        command { client.focusAt(x, y) }
    }
    fun setRecording(isRecording: Boolean) = command { client.setRecording(isRecording) }
    fun clearFocus() {
        viewModelScope.launch { client.cancelFocus() }
    }

    fun setMonitor(options: MonitorOptions) {
        viewModelScope.launch { repository.preferences.setMonitor(options) }
    }

    private fun command(block: suspend () -> Boolean) {
        viewModelScope.launch { if (!block()) messageQueue.send(R.string.command_refused) }
    }

    private val gimbal = repository.gimbal
    val gimbalState = gimbal.state
    val gimbalReport = gimbal.report
    private val tracker = SubjectTracker()
    private val mutableTracking = MutableStateFlow(TrackingState())
    val tracking = mutableTracking.asStateFlow()
    private var touchFunctionBefore: SettingOption? = null
    private var liveQualityBefore: SettingOption? = null

    fun connectGimbal() = gimbal.connect()
    fun centerGimbal() = gimbal.center()
    fun moveGimbal(pan: Float, tilt: Float) = gimbal.move(pan, tilt)
    fun disconnectGimbal() {
        setTracking(false)
        gimbal.disconnect()
    }

    fun setFraming(framing: Framing) = mutableTracking.update { it.copy(framing = framing) }
    fun setTrackingSpeed(speed: TrackingSpeed) = mutableTracking.update { it.copy(speed = speed) }

    fun setTrackingSource(source: TrackingSource) {
        forgetSubject()
        mutableTracking.update { it.copy(source = source) }
    }

    /** Where the user tapped in the camera's picture, until the next frame picks it up. */
    @Volatile
    private var newChoice: Offset? = null

    @Volatile
    private var mustStopLooking = false
    private val visualTracker = VisualTracker()

    private fun forgetSubject() {
        newChoice = null
        mustStopLooking = true
        synchronized(tracker) { tracker.reset() }
        mutableTracking.update { it.copy(subject = null) }
    }

    /** While tracking, a tap should make the camera itself hold on to the subject. */
    fun setTracking(isOn: Boolean) {
        if (isOn == mutableTracking.value.isOn) return
        forgetSubject()
        gimbal.move(0f, 0f)
        mutableTracking.update { it.copy(isOn = isOn) }
        // A lighter picture arrives sooner, and tracking does not need the detail.
        status.value.settings.firstOrNull { it.kind == SettingKind.LiveViewQuality }?.let { quality ->
            val wanted = if (isOn) quality.options.firstOrNull { it.label == "Low" } else liveQualityBefore
            liveQualityBefore = quality.current.takeIf { isOn }
            if (wanted != null && wanted.value != quality.current.value) change(SettingKind.LiveViewQuality, wanted)
        }
        val touch = status.value.settings.firstOrNull { it.kind == SettingKind.TouchFunction } ?: return
        val wanted = if (isOn) touch.options.firstOrNull { it.label.startsWith("Tracking") } else touchFunctionBefore
        touchFunctionBefore = touch.current.takeIf { isOn }
        if (wanted != null && wanted.value != touch.current.value) change(SettingKind.TouchFunction, wanted)
    }

    /** Runs for every live view frame, so it stops by itself when the picture does. */
    private fun follow(boxes: List<FocusBox>, picture: Bitmap) {
        val state = mutableTracking.value
        if (!state.isOn) return
        val now = SystemClock.elapsedRealtime()
        val seen = if (state.source == TrackingSource.Phone) look(boxes, picture)?.let(state.turn::toShown) else null
        val (speed, subject) = synchronized(tracker) {
            tracker.framing = state.framing
            tracker.maxSpeed = state.speed.limit
            val speed = if (state.source == TrackingSource.Phone) tracker.follow(seen, now)
            else tracker.update(boxes.map(state.turn::toShown), now)
            speed to tracker.subject
        }
        gimbal.move(speed.pan, speed.tilt)
        mutableTracking.update { it.copy(subject = subject) }
    }

    /** Finds the chosen subject by its looks, in the picture as the camera sends it. */
    private fun look(boxes: List<FocusBox>, picture: Bitmap): FocusBox? {
        if (mustStopLooking) {
            mustStopLooking = false
            visualTracker.stop()
        }
        val choice = newChoice
        if (choice == null && !visualTracker.isActive) return null
        val small = picture.forTracking()
        if (choice == null) return visualTracker.update(small)
        newChoice = null
        // A face or subject that the camera outlines there gives the right size. Otherwise a square has to do.
        val outline = boxes.filter { it.kind != BoxKind.FocusPoint && it.height in 0.08f..0.7f }
            .filter { abs(it.centerX - choice.x) <= it.width / 2 && abs(it.centerY - choice.y) <= it.height / 2 }
            .minByOrNull { it.width * it.height }
        if (outline != null) {
            visualTracker.start(small, outline.centerX, outline.centerY, outline.width, outline.height)
        } else {
            visualTracker.start(small, choice.x, choice.y, DEFAULT_SUBJECT * small.height / small.width, DEFAULT_SUBJECT)
        }
        return visualTracker.update(small)
    }

    /** Small enough to track within a few milliseconds. */
    private fun Bitmap.forTracking(): TrackingPicture {
        val small = Bitmap.createScaledBitmap(this, 320, (320f * height / width).roundToInt(), true)
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        val light = FloatArray(pixels.size)
        val colors = ByteArray(pixels.size)
        for (i in pixels.indices) {
            val red = pixels[i] shr 16 and 0xff
            val green = pixels[i] shr 8 and 0xff
            val blue = pixels[i] and 0xff
            light[i] = red * 0.21f + green * 0.72f + blue * 0.07f
            colors[i] = colorGroup(red, green, blue)
        }
        return TrackingPicture(small.width, small.height, light, colors)
    }

    private var automaticTurn = Turn(0)

    private fun updateTurn(tilt: CameraTilt?) {
        val options = monitor.value
        automaticTurn = automaticTurn.following(tilt?.x)
        val fixed = options.rotation.quarters
        val turn = when {
            fixed != null -> Turn(fixed)
            automaticTurn.isSideways && options.isRotationFlipped -> automaticTurn.next().next()
            else -> automaticTurn
        }
        if (turn == mutableTracking.value.turn) return
        // The followed place was remembered the way the picture was turned before.
        forgetSubject()
        mutableTracking.update { it.copy(turn = turn) }
    }

    private fun process(frame: LiveViewFrame, options: MonitorOptions): MonitorFrame? {
        val bitmap = BitmapFactory.decodeByteArray(frame.jpeg, 0, frame.jpeg.size) ?: return null
        updateTurn(frame.tilt)
        follow(frame.boxes, bitmap)
        val picture = bitmap.asImageBitmap()
        if (!options.zebra && !options.peaking && !options.histogram) return MonitorFrame(picture, null, null, frame.boxes)
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val analysis = analyzeFrame(pixels, bitmap.width, bitmap.height, options)
        val marks = analysis.marks?.let {
            Bitmap.createBitmap(it, bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
        return MonitorFrame(picture, marks, analysis.histogram, frame.boxes)
    }

    private companion object {
        /** Height of a tapped subject compared to the picture, when the camera does not outline it. */
        const val DEFAULT_SUBJECT = 0.25f
    }
}
