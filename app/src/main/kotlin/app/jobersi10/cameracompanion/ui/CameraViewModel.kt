package app.jobersi10.cameracompanion.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.jobersi10.cameracompanion.AutomationEvent
import app.jobersi10.cameracompanion.BackgroundCameras
import app.jobersi10.cameracompanion.CameraRepository
import app.jobersi10.cameracompanion.Contrast
import app.jobersi10.cameracompanion.FaceFinder
import app.jobersi10.cameracompanion.LeaveMode
import app.jobersi10.cameracompanion.MonitorOptions
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.RemoteAction
import app.jobersi10.cameracompanion.RemoteKeys
import app.jobersi10.cameracompanion.ShortcutSteps
import app.jobersi10.cameracompanion.ShutterMode
import app.jobersi10.cameracompanion.Signal
import app.jobersi10.cameracompanion.StepHost
import app.jobersi10.cameracompanion.VECTOR_SIZE
import app.jobersi10.cameracompanion.VolumeKeys
import app.jobersi10.cameracompanion.WAVE_HEIGHT
import app.jobersi10.cameracompanion.WAVE_WIDTH
import app.jobersi10.cameracompanion.WatchScreen
import app.jobersi10.cameracompanion.analyzeFrame
import app.jobersi10.cameracompanion.core.AngleChaser
import app.jobersi10.cameracompanion.core.BackgroundShift
import app.jobersi10.cameracompanion.edit.boxAround
import app.jobersi10.cameracompanion.core.Body
import app.jobersi10.cameracompanion.core.BoxKind
import app.jobersi10.cameracompanion.core.CameraDevice
import app.jobersi10.cameracompanion.core.CameraException
import app.jobersi10.cameracompanion.core.CameraFailure
import app.jobersi10.cameracompanion.core.CameraTilt
import app.jobersi10.cameracompanion.core.CaptureResult
import app.jobersi10.cameracompanion.core.ConnectionState
import app.jobersi10.cameracompanion.core.Cue
import app.jobersi10.cameracompanion.core.FieldOfView
import app.jobersi10.cameracompanion.core.FocusBox
import app.jobersi10.cameracompanion.core.FocusMark
import app.jobersi10.cameracompanion.core.FocusPuller
import app.jobersi10.cameracompanion.core.FocusState
import app.jobersi10.cameracompanion.core.Framing
import app.jobersi10.cameracompanion.core.GimbalAxis
import app.jobersi10.cameracompanion.core.GimbalDevice
import app.jobersi10.cameracompanion.core.GimbalState
import app.jobersi10.cameracompanion.core.Hand
import app.jobersi10.cameracompanion.core.HandSign
import app.jobersi10.cameracompanion.core.HandSigns
import app.jobersi10.cameracompanion.core.LiveViewFrame
import app.jobersi10.cameracompanion.core.LivePace
import app.jobersi10.cameracompanion.core.Movement
import app.jobersi10.cameracompanion.core.NEW_PLACE_SECONDS
import app.jobersi10.cameracompanion.core.MovementPoint
import app.jobersi10.cameracompanion.core.MovementRecorder
import app.jobersi10.cameracompanion.core.OptionSymbol
import app.jobersi10.cameracompanion.core.People
import app.jobersi10.cameracompanion.core.PhoneAim
import app.jobersi10.cameracompanion.core.RecentreWatch
import app.jobersi10.cameracompanion.core.SeriesEnd
import app.jobersi10.cameracompanion.core.SeriesPlan
import app.jobersi10.cameracompanion.core.SeriesProgress
import app.jobersi10.cameracompanion.core.SeriesRunner
import app.jobersi10.cameracompanion.core.SettingKind
import app.jobersi10.cameracompanion.core.SettingOption
import app.jobersi10.cameracompanion.core.Shortcut
import app.jobersi10.cameracompanion.core.ShortcutRunner
import app.jobersi10.cameracompanion.core.StepFailure
import app.jobersi10.cameracompanion.core.StepProblem
import app.jobersi10.cameracompanion.core.StickFeel
import app.jobersi10.cameracompanion.core.StickGlide
import app.jobersi10.cameracompanion.core.SubjectTracker
import app.jobersi10.cameracompanion.core.TrackingPicture
import app.jobersi10.cameracompanion.core.VisualTracker
import app.jobersi10.cameracompanion.core.Warning
import app.jobersi10.cameracompanion.core.Waypoint
import app.jobersi10.cameracompanion.core.ZoomWatch
import app.jobersi10.cameracompanion.core.colorGroup
import app.jobersi10.cameracompanion.core.movementThrough
import app.jobersi10.cameracompanion.core.panorama
import app.jobersi10.cameracompanion.core.placesOf
import app.jobersi10.cameracompanion.core.hurry
import app.jobersi10.cameracompanion.core.play
import app.jobersi10.cameracompanion.core.reversed
import app.jobersi10.cameracompanion.core.secondsFor
import app.jobersi10.cameracompanion.core.takes.MarkerKind
import app.jobersi10.cameracompanion.core.timeLapse
import app.jobersi10.cameracompanion.core.turnBetween
import app.jobersi10.cameracompanion.core.warningsOf
import app.jobersi10.cameracompanion.handsNear
import app.jobersi10.cameracompanion.outlinesOf
import app.jobersi10.cameracompanion.stepped
import java.io.IOException
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class SearchState(val cameras: List<CameraDevice> = emptyList(), val failure: CameraFailure? = null)

class MonitorFrame(
    val picture: ImageBitmap,
    val marks: ImageBitmap?,
    val histogram: FloatArray?,
    val colorHistogram: List<FloatArray>?,
    val waveform: ImageBitmap?,
    val vectorscope: ImageBitmap?,
    val boxes: List<FocusBox>,
)

enum class SeriesKind { TimeLapse, Panorama }

/** A running time lapse or panorama. [progress] is null while the gimbal turns to the first place. */
/** With a [failure], it has ended there, or did not even begin, and is shown until somebody has read why. */
data class ShortcutRun(val shortcut: Shortcut, val round: Int = 0, val steps: List<Int> = emptyList(), val failure: StepFailure? = null, val hasBegun: Boolean = true)

data class SeriesState(val kind: SeriesKind, val progress: SeriesProgress?, val secondsPerPhoto: Float)

/** Who finds the subject: the camera with its autofocus, or this phone by its looks. */
enum class TrackingSource { Camera, Phone }

/** Slow is for smooth pictures, fast for a subject that moves a lot. */
enum class TrackingSpeed(val limit: Float, val vigour: Float) { Slow(0.35f, 0.3f), Normal(0.5f, 0.44f), Fast(1f, 1f) }

/** [subject] is given the way the picture is shown. */
data class TrackingState(
    val isOn: Boolean = false,
    val framing: Framing = Framing(),
    val speed: TrackingSpeed = TrackingSpeed.Normal,
    /** The eyes of somebody who is followed, which are centred and focused on. */
    val eyes: Framing? = null,
    val source: TrackingSource = TrackingSource.Phone,
    val turn: Turn = Turn(0),
    val subject: FocusBox? = null,
    /** The subject may be anywhere in the picture, so [framing] does not matter. */
    val isFree: Boolean = false,
    /** The subject is still watched and focused on, but the gimbal stands still. */
    val isPaused: Boolean = false,
    /** The gimbal goes where a hand goes, instead of following somebody. */
    val followsHand: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class CameraViewModel(private val repository: CameraRepository) : ViewModel() {
    private val client = repository.client
    private val gimbal = repository.gimbal
    private val searchRequests = MutableStateFlow(0)

    val connection = client.state
    val takes = repository.takes
    suspend fun matchTakes() = repository.matchTakes()
    private val mutableAreTakesOpen = MutableStateFlow(false)
    val areTakesOpen = mutableAreTakesOpen.asStateFlow()
    fun setTakesOpen(isOpen: Boolean) {
        mutableAreTakesOpen.value = isOpen
    }

    val status = client.status
    val lastCamera = repository.lastCamera.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val models = repository.models.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    /** Takes effect before it is stored, so that quick taps build on each other. */
    private val changedMonitor = MutableStateFlow<MonitorOptions?>(null)
    val monitor = combine(repository.preferences.monitor, changedMonitor) { stored, changed -> changed ?: stored }
        .stateIn(viewModelScope, SharingStarted.Eagerly, MonitorOptions())

    /** Scans only while a screen shows the result. */
    val search = searchRequests.flatMapLatest {
        var sending = emptySet<String>()
        repository.discovery.discover()
            // Photos may also be chosen while this page is open, which a camera does not announce.
            .transformLatest { cameras -> while (true) { emit(cameras); delay(BackgroundCameras.LOOK_PAUSE_MILLIS + 1_000) } }
            .onEach { cameras ->
                val now = cameras.filter { it.isPaired && it.wantsToSend }.map { it.id }.toSet()
                now.forEach { repository.background.onMayWantToSend(it) }
                (sending - now).forEach { repository.background.onWantsToSend(it, wantsToSend = false) }
                sending = now
            }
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
        // One stream for the screen, the small window and what goes on unseen, so that changing between them does not interrupt it.
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(LEAVE_MILLIS))

    private val mutableIsLiveViewShown = MutableStateFlow(false)

    /** Set by the screen that draws the live view. */
    var isLiveViewShown by mutableIsLiveViewShown::value

    val leaveMode = repository.preferences.leaveMode.stateIn(viewModelScope, SharingStarted.Eagerly, LeaveMode.Stop)
    fun setLeaveMode(mode: LeaveMode) {
        viewModelScope.launch { repository.preferences.setLeaveMode(mode) }
    }

    /** Whether leaving the app now should leave a small window behind. */
    val wantsWindow = combine(leaveMode, mutableIsLiveViewShown, client.state) { mode, isShown, state -> mode == LeaveMode.Window && isShown && state is ConnectionState.Connected }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    private val mutablePictureSize = MutableStateFlow(3 to 2)

    /** Width and height as it is shown, after turning. */
    val pictureSize = mutablePictureSize.asStateFlow()

    private val mutableIsCapturing = MutableStateFlow(false)
    val isCapturing = mutableIsCapturing.asStateFlow()

    /** Short messages for the user, as string resources. */
    private val messageQueue = Channel<Int>(Channel.BUFFERED)
    val messages = messageQueue.receiveAsFlow()
    private val mutableProblem = MutableStateFlow<Int?>(null)

    /** What just went wrong, for pages that lie over the messages. */
    val problem = mutableProblem.asStateFlow()
    private var problemEnds: Job? = null
    fun isProblem(message: Int) = message in PROBLEMS

    /** Nothing may just not happen: whatever cannot be done says why. */
    private fun tell(message: Int) {
        messageQueue.trySend(message)
        if (message !in PROBLEMS) return
        mutableProblem.value = message
        problemEnds?.cancel()
        problemEnds = viewModelScope.launch {
            delay(PROBLEM_MILLIS)
            mutableProblem.value = null
        }
    }

    /** Why the gimbal cannot be moved by a plan right now, or null if it can. */
    private fun gimbalHindrance(): Int? = when {
        gimbal.state.value != GimbalState.Ready -> R.string.gimbal_hindrance_off
        gimbal.report.value.isAsleep -> R.string.gimbal_hindrance_asleep
        gimbal.report.value.calibrationPercent != null -> R.string.gimbal_hindrance_calibrating
        gimbal.report.value.angles == null -> R.string.gimbal_hindrance_lost
        repository.isShortcutRunning -> R.string.gimbal_hindrance_shortcut
        repository.isSeriesRunning -> R.string.shortcut_series
        else -> null
    }

    fun searchAgain() = searchRequests.update { it + 1 }
    fun connect(device: CameraDevice) = repository.connect(device)

    /** Wants to send photos, and waits for an answer. */
    val sendingCamera = repository.background.sending
    fun answerSending(isWanted: Boolean) = repository.background.answerSending(isWanted)
    fun disconnect() = repository.disconnect()
    fun forget(camera: CameraDevice) = repository.forget(camera)

    private val shutterMode = repository.preferences.shutterMode.stateIn(viewModelScope, SharingStarted.Eagerly, ShutterMode.Click)
    private var shutterRelease: CompletableDeferred<Boolean>? = null

    /** A finger or a volume key goes down. What happens next depends on the setting. */
    fun pressShutter() {
        val mode = shutterMode.value
        if (mode == ShutterMode.Click) return take { client.capture() }
        val release = CompletableDeferred<Boolean>()
        take {
            shutterRelease = release
            client.captureHeld(isBurst = mode == ShutterMode.Burst) { release.await() }
        }
    }

    /** With [goesOn] false, a photo that was not taken yet is given up. */
    fun releaseShutter(goesOn: Boolean = true) {
        shutterRelease?.complete(goesOn)
        shutterRelease = null
    }

    fun capture() = take { client.capture() }

    private var seriesJob: Job? = null
    private val mutableSeries = MutableStateFlow<SeriesState?>(null)
    val series = mutableSeries.asStateFlow()

    /** With [turns], the gimbal goes from the first saved position to the last one meanwhile. */
    fun startTimeLapse(count: Int, seconds: Float, turns: Boolean) {
        val places = waypoints.value.map { it.angles }
        val plan = if (turns && places.size > 1) timeLapse(count, (seconds * 1000).toLong(), places.first(), places.last())
        else timeLapse(count, (seconds * 1000).toLong())
        runSeries(SeriesKind.TimeLapse, plan, seconds)
    }

    fun startPanorama(view: FieldOfView, width: Float, rows: Int, overlap: Float) {
        val center = gimbal.report.value.angles ?: return
        runSeries(SeriesKind.Panorama, panorama(center, view, width, rows, overlap), secondsPerPhoto = 3f)
    }

    private fun runSeries(kind: SeriesKind, plan: SeriesPlan, secondsPerPhoto: Float) {
        // The shutter button and a series must never fire at the same time.
        if (!mutableIsCapturing.compareAndSet(expect = false, update = true)) return
        if (plan.places.any { it != null }) {
            setTracking(false)
            stopMotion()
        }
        mutableSeries.value = SeriesState(kind, null, secondsPerPhoto)
        repository.isSeriesRunning = true
        seriesJob = viewModelScope.launch {
            try {
                val end = SeriesRunner(gimbal, SystemClock::elapsedRealtime) { client.capture() }
                    .run(plan) { progress -> mutableSeries.update { it?.copy(progress = progress) } }
                tell(
                    when (end) {
                        SeriesEnd.Done -> R.string.series_done
                        SeriesEnd.NoCard -> R.string.capture_not_saved
                        SeriesEnd.MovieMode -> R.string.capture_movie_mode
                        SeriesEnd.CameraRefuses -> R.string.series_refused
                        SeriesEnd.GimbalStuck -> R.string.series_gimbal
                    },
                )
            } finally {
                mutableSeries.value = null
                repository.isSeriesRunning = false
                mutableIsCapturing.value = false
            }
        }
    }

    fun stopSeries() {
        seriesJob?.cancel()
    }

    private val recorder = repository.recorder
    val recordingSince = recorder.since
    val recordsAlong = repository.preferences.recordsAlong.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun setRecordsAlong(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setRecordsAlong(isOn) }
    }
    val recordsSound = repository.preferences.recordsSound.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun setRecordsSound(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setRecordsSound(isOn) }
    }

    /** Set while the phone records only because the camera does. */
    private var isAlong = false
    private fun recordAlong(isRecording: Boolean) {
        if (isRecording && recordsAlong.value && recorder.since.value == null) {
            isAlong = true
            setLiveRecording(true)
        } else if (!isRecording && isAlong) {
            isAlong = false
            if (recorder.since.value != null) setLiveRecording(false)
        }
    }

    /** What will soon end the shoot, the most urgent first. */
    val warnings = combine(client.status, gimbal.report, gimbal.state) { status, report, state -> Triple(status, report.batteryPercent.takeIf { state == GimbalState.Ready }, null) }
        .map { (status, gimbalPercent) ->
            val mode = status.settings.firstOrNull { it.kind == SettingKind.ExposureMode }?.current?.symbol
            warningsOf(status, isMovie = mode == OptionSymbol.Movie || mode == OptionSymbol.SlowMotion, gimbalPercent, repository.phonePercent, repository.isHot)
        }.distinctUntilChanged()
        // Around the beginning and the end of a recording, the camera counts anew for a moment.
        .transformLatest { found ->
            if (Warning.CardFull in found || Warning.CardAlmostFull in found) {
                emit(found - setOf(Warning.CardFull, Warning.CardAlmostFull))
                delay(CARD_WARNING_MILLIS)
                client.status.value.run { Log.i("Warnings", "Card: $photosLeft photos and $videoSecondsLeft s left, records $isRecording") }
            }
            emit(found)
        }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val isCleanOutputOn = repository.preferences.isCleanOutputOn.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun setCleanOutput(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setCleanOutput(isOn) }
    }
    fun setLiveRecording(isOn: Boolean) {
        if (isOn) return recorder.start(recordsSound.value)
        viewModelScope.launch {
            val isSaved = withContext(Dispatchers.IO) { recorder.stop() }
            tell(if (isSaved) R.string.live_recording_saved else R.string.live_recording_failed)
        }
    }

    /** When the camera's own recording was first seen, for cameras that do not say how long it runs. */
    val cameraRecordingSince = client.status.map { it.isRecording }.distinctUntilChanged()
        .map { if (it) SystemClock.elapsedRealtime() else null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val puller = FocusPuller({ client.turnFocus(it) }, SystemClock::elapsedRealtime)
    val focusPlace = puller.place
    private val mutableFocusMarks = MutableStateFlow(emptyList<FocusMark>())
    val focusMarks = mutableFocusMarks.asStateFlow()
    private val mutablePulling = MutableStateFlow<Int?>(null)

    /** The mark that the focus is on its way to, or null. */
    val pullingTo = mutablePulling.asStateFlow()
    private var pulling: Job? = null
    private var turningFocus: Job? = null

    /** Steps the dial was turned by, and that the camera does not know yet. */
    private var focusToDo = 0
    private var isFocusFine = false

    /** From the dial. Whoever turns it wants to be in charge at once, so a running pull ends. */
    fun turnFocus(steps: Int, isFine: Boolean) {
        stopPulling()
        // A lens that goes on after the finger stopped would be no dial. So what cannot be done in time is dropped.
        focusToDo = (if (isFine == isFocusFine) focusToDo + steps else steps).coerceIn(-MOST_FOCUS_TO_DO, MOST_FOCUS_TO_DO)
        isFocusFine = isFine
        if (turningFocus?.isActive == true) return
        turningFocus = viewModelScope.launch {
            while (focusToDo != 0) {
                val direction = if (focusToDo > 0) 1 else -1
                focusToDo -= direction
                if (!puller.turn(direction, isFocusFine)) focusToDo = 0
            }
        }
    }

    private val mutableFocusSpot = MutableStateFlow<Framing?>(null)

    /** Where in the picture the camera focused last in manual focus. Its steps are counted from there. */
    val focusSpot = mutableFocusSpot.asStateFlow()

    fun addFocusMark() = mutableFocusMarks.update { it + FocusMark(puller.place.value, spot = mutableFocusSpot.value) }

    private fun isHere(mark: FocusMark) = mark.place == puller.place.value && mark.spot == mutableFocusSpot.value

    /** Returns what to tell if it does not work. */
    private suspend fun reach(mark: FocusMark, seconds: Float): Int? {
        if (mark.spot != mutableFocusSpot.value) {
            val spot = mark.spot ?: return R.string.focus_mark_lost
            if (!client.focusAt(spot.x, spot.y)) return R.string.command_refused
            mutableFocusSpot.value = spot
            puller.forget()
            delay(FOCUS_ON_SPOT_MILLIS)
        }
        return if (puller.pull(mark.place, seconds)) null else R.string.command_refused
    }
    fun changeFocusMark(index: Int, change: (FocusMark) -> FocusMark) = mutableFocusMarks.update { all -> all.mapIndexed { at, mark -> if (at == index) change(mark) else mark } }
    fun removeFocusMark(index: Int) = mutableFocusMarks.update { all -> all.filterIndexed { at, _ -> at != index } }

    /** Goes to one mark in its own time. */
    fun pullTo(index: Int) = startPulling(listOf(index), stays = false)

    /** Waits at the first mark, and then visits all others in order. */
    fun playFocus() = startPulling(mutableFocusMarks.value.indices.toList(), stays = true)

    /** All marks one right after the other, to see whether they are sharp. */
    fun previewFocus() = startPulling(mutableFocusMarks.value.indices.toList(), stays = true, isPreview = true)

    private fun startPulling(marks: List<Int>, stays: Boolean, isPreview: Boolean = false) {
        stopPulling()
        focusToDo = 0
        pulling = viewModelScope.launch {
            try {
                marks.forEachIndexed { order, index ->
                    val mark = mutableFocusMarks.value.getOrNull(index) ?: return@launch
                    mutablePulling.value = index
                    // The way to the first one is not part of the plan.
                    reach(mark, if (isPreview || stays && order == 0) 0.3f else mark.moveSeconds)?.let { return@launch tell(it) }
                    if (isPreview) delay(PREVIEW_LOOK_MILLIS) else if (stays) delay((mark.staySeconds * 1000).toLong())
                }
            } finally {
                mutablePulling.value = null
            }
        }
    }

    fun stopPulling() {
        pulling?.cancel()
    }

    val preferences = repository.preferences
    val shortcuts = repository.preferences.shortcuts.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val mutableShortcutRun = MutableStateFlow<ShortcutRun?>(null)
    val shortcutRun = mutableShortcutRun.asStateFlow()
    private var runningShortcut: Job? = null
    private val shortcutSteps by lazy {
        ShortcutSteps(client, gimbal, object : StepHost {
            override suspend fun shoot() = shootForShortcut()
            override suspend fun pull(point: Int, seconds: Float) = pullForShortcut(point, seconds)
            override fun mark(kind: MarkerKind) = repository.takes.mark(kind) != null
            override fun beep() = signal(Signal.Step)
            override fun follow(isOn: Boolean) { if (isOn != mutableTracking.value.isOn) toggleFollowing() }
            override fun push(isOn: Boolean) = setPushMode(isOn)
            override fun respond(level: Int): StepProblem? {
                // Only for now. What was chosen on the page of the gimbal stays as it is.
                mutableTracking.update { it.copy(speed = TrackingSpeed.entries[level]) }
                return null
            }
            override suspend fun place(framing: Framing, isFree: Boolean): StepProblem? {
                composingSince = 0L
                mutableTracking.update { it.copy(framing = framing, isFree = isFree) }
                withTimeoutOrNull(PLACE_MILLIS) {
                    delay(300)
                    tracking.first { state -> !state.isOn || isFree || (state.eyes ?: state.subject?.let { Framing(it.centerX, it.centerY) })?.let { hypot(it.x - framing.x, it.y - framing.y) < PLACE_REACHED } == true }
                }
                return null
            }
            override suspend fun await(cue: Cue) = awaitCue(cue)
        })
    }

    /** Whether a shortcut waits for a tap to go on. */
    private val mutableWaitsForTap = MutableStateFlow(false)
    val waitsForTap = mutableWaitsForTap.asStateFlow()
    fun continueShortcut() {
        mutableWaitsForTap.value = false
    }

    private suspend fun awaitCue(cue: Cue): StepProblem? {
        if (cue == Cue.Tap) {
            mutableWaitsForTap.value = true
            try {
                mutableWaitsForTap.first { !it }
            } finally {
                mutableWaitsForTap.value = false
            }
            return null
        }
        var since = SystemClock.elapsedRealtime()
        // Somebody passing by, or hidden for a moment, does not count.
        while (true) {
            val now = SystemClock.elapsedRealtime()
            val isThere = withContext(Dispatchers.Default) { seesSomebody() }
            if (isThere != (cue == Cue.Somebody)) since = now
            if (now - since >= if (cue == Cue.Somebody) SOMEBODY_MILLIS else NOBODY_MILLIS) return null
            delay(250)
        }
    }

    /** Many cameras show only what they track, and not that it is a face. So the phone looks as well. */
    private fun seesSomebody(): Boolean = lastBoxes.any { it.kind == BoxKind.Face } || mutableTracking.value.run { isOn && subject != null } && visualTracker.isPerson || largestFace() != null

    /** The largest face in the newest picture, the way the picture is shown. */
    private fun largestFace(): FocusBox? {
        val (picture, turn) = lastPicture ?: return null
        val upright = picture.upright(turn)
        return findCloseFaces(upright).ifEmpty { findBodies(upright)?.filter { it.hasFace }?.map { it.head }.orEmpty() }.ifEmpty { faceFinder.find(upright) }.maxByOrNull { it.height }
    }

    /** Follows whoever is closest. Without a face in the picture, it waits for a tap on what should be followed. */
    fun startFollowing() {
        setTracking(true)
        viewModelScope.launch {
            val face = lastBoxes.filter { it.kind == BoxKind.Face }.maxByOrNull { it.width * it.height }
                ?: withContext(Dispatchers.Default) { largestFace() }?.inPicture(mutableTracking.value.turn) ?: return@launch
            // Somebody may have tapped something meanwhile.
            if (!mutableTracking.value.isOn || mutableTracking.value.subject != null || newChoice != null) return@launch
            focusAt(face.centerX, face.centerY)
            chosenFace = face
        }
    }

    fun saveShortcut(shortcut: Shortcut) {
        viewModelScope.launch {
            repository.preferences.changeShortcuts { all -> if (all.any { it.id == shortcut.id }) all.map { if (it.id == shortcut.id) shortcut else it } else all + shortcut }
        }
    }

    fun deleteShortcut(id: String) {
        viewModelScope.launch {
            repository.preferences.changeShortcuts { all -> all.filter { it.id != id } }
            repository.preferences.setRemoteKeys(remoteKeys.value.withoutShortcut(id))
        }
    }

    /** From a button: pressed again, it goes on if it waits for that, or else it stops. */
    fun toggleShortcut(id: String) {
        if (mutableWaitsForTap.value) return continueShortcut()
        if (runningShortcut?.isActive == true) return stopShortcut()
        val shortcut = shortcuts.value.find { it.id == id }
        if (shortcut == null) signal(Signal.Refused) else runShortcut(shortcut)
    }

    /** Returns false if it does not even begin. */
    fun runShortcut(shortcut: Shortcut): Boolean {
        if (repository.isShortcutRunning || shortcut.steps.isEmpty()) return false
        // A time lapse and a shortcut would fight over camera and gimbal.
        if (mutableSeries.value != null) {
            tell(R.string.shortcut_series)
            return false
        }
        shortcutSteps.obstacle(shortcut, mutableFocusMarks.value.size)?.let { (index, problem) ->
            signal(Signal.Refused)
            mutableShortcutRun.value = ShortcutRun(shortcut, failure = StepFailure(index, problem), hasBegun = false)
            return false
        }
        stopPulling()
        stopMotion()
        repository.isShortcutRunning = true
        mutableShortcutRun.value = ShortcutRun(shortcut)
        runningShortcut = viewModelScope.launch {
            var failure: StepFailure? = null
            try {
                failure = ShortcutRunner(SystemClock::elapsedRealtime, shortcutSteps::perform).run(shortcut) { round, steps -> mutableShortcutRun.value = ShortcutRun(shortcut, round, steps) }
                if (failure == null) tell(R.string.shortcut_done) else signal(Signal.Refused)
                repository.automation.tell(if (failure == null) AutomationEvent.SHORTCUT_DONE else AutomationEvent.SHORTCUT_FAILED, shortcut.name)
            } finally {
                repository.isShortcutRunning = false
                mutableShortcutRun.value = failure?.let { ShortcutRun(shortcut, failure = it) }
            }
        }
        return true
    }

    /** A recording that it began goes on, so that nothing is lost by stopping. */
    fun stopShortcut() {
        runningShortcut?.cancel()
        mutableShortcutRun.value = null
    }

    private fun photoTaken() {
        signal(Signal.Photo)
        repository.automation.tell(AutomationEvent.PHOTO_TAKEN)
    }

    private suspend fun shootForShortcut(): CaptureResult {
        withTimeoutOrNull(CAPTURE_WAIT_MILLIS) { mutableIsCapturing.first { !it } }
        if (!mutableIsCapturing.compareAndSet(expect = false, update = true)) return CaptureResult.Rejected
        return try {
            client.capture().also { if (it == CaptureResult.Captured) photoTaken() }
        } finally {
            mutableIsCapturing.value = false
        }
    }

    private suspend fun pullForShortcut(point: Int, seconds: Float): StepProblem? {
        val mark = mutableFocusMarks.value.getOrNull(point) ?: return StepProblem.NoFocusPoint
        focusToDo = 0
        return if (reach(mark, seconds) == null) null else StepProblem.Refused
    }

    private var heldFocus: Job? = null

    /** While locked, the screen ignores touches. Buttons on the phone keep working. */
    private val mutableIsLocked = MutableStateFlow(false)
    val isLocked = mutableIsLocked.asStateFlow()
    /** Only the last wish counts, and each is sent before the next, so that a stop is never overtaken. */
    private val zoomWish = MutableStateFlow(0)
    fun zoom(direction: Int) {
        zoomWish.value = direction
    }

    init {
        viewModelScope.launch { zoomWish.drop(1).collect { client.zoom(it) } }
    }

    private val mutableIsFullScreen = MutableStateFlow(false)
    private val mutableIsPictureWide = MutableStateFlow(true)

    /** As it is shown, after turning. */
    val isPictureWide = mutableIsPictureWide.asStateFlow()

    /** Only the live view, over the whole screen. */
    val isFullScreen = mutableIsFullScreen.asStateFlow()
    fun setFullScreen(isOn: Boolean) {
        mutableIsFullScreen.value = isOn
    }

    fun setLocked(isLocked: Boolean) {
        mutableIsLocked.value = isLocked
    }

    val overlay = combine(repository.overlay.picture, monitor.map { it.overlayEdges && !it.greenScreen }.distinctUntilChanged()) { picture, isOutlined -> picture to isOutlined }
        .mapLatest { (picture, isOutlined) -> if (picture != null && isOutlined) outlinesOf(picture) else picture }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The last picture of the live view, and how it has to be turned. */
    @Volatile
    private var lastPicture: Pair<Bitmap, Turn>? = null

    /** Lays what the camera sees right now over the live view, to match it with the next shot. */
    fun keepOnionSkin() {
        val (picture, turn) = lastPicture ?: return tell(R.string.onion_nothing)
        viewModelScope.launch {
            repository.overlay.set(withContext(Dispatchers.Default) { picture.upright(turn) })
            if (monitor.value.overlay == 0f) setMonitor(monitor.value.copy(overlay = 0.4f))
        }
    }
    fun setOverlay(uri: Uri) {
        viewModelScope.launch {
            if (!repository.overlay.set(uri)) tell(R.string.overlay_failed)
            else if (monitor.value.overlay == 0f) setMonitor(monitor.value.copy(overlay = 0.5f))
        }
    }
    fun clearOverlay() {
        viewModelScope.launch { repository.overlay.clear() }
        setMonitor(monitor.value.copy(overlay = 0f, greenScreen = false))
    }

    private val isSoundOn = repository.preferences.isSoundOn.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    private val isVibrationOn = repository.preferences.isVibrationOn.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val feedbackOptions = combine(isSoundOn, isVibrationOn) { sound, vibration -> sound to vibration }.stateIn(viewModelScope, SharingStarted.Eagerly, false to false)
    fun setSound(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setSound(isOn) }
    }
    fun setVibration(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setVibration(isOn) }
    }
    private val feedback by lazy { repository.createFeedback(viewModelScope, { isSoundOn.value }, { isVibrationOn.value }) }

    /** The camera's microphone would hear the beeps, and so would the phone's while it records. */
    private fun signal(signal: Signal) = feedback.give(signal, isQuiet = status.value.isRecording || repository.recorder.since.value != null)

    val remoteKeys = repository.preferences.remoteKeys.stateIn(viewModelScope, SharingStarted.Eagerly, RemoteKeys.usual)
    fun setRemoteKeys(keys: RemoteKeys) {
        viewModelScope.launch { repository.preferences.setRemoteKeys(keys) }
    }

    /** The name of the set of buttons that was just switched to. */
    private val mutableKeySet = MutableStateFlow<Int?>(null)
    val shownKeySet = mutableKeySet.asStateFlow()

    /** A button of a controller or a pedal. [isDown] is false when it is let go. */
    fun press(action: RemoteAction, isDown: Boolean) {
        val turn = when (action) {
            RemoteAction.Left -> -KEY_SPEED to 0f
            RemoteAction.Right -> KEY_SPEED to 0f
            RemoteAction.Up -> 0f to KEY_SPEED
            RemoteAction.Down -> 0f to -KEY_SPEED
            else -> null
        }
        when {
            turn != null -> if (isDown) steerGimbal(turn.first, turn.second) else steerGimbal(0f, 0f)
            action == RemoteAction.Shutter -> if (isDown) pressShutter() else releaseShutter()
            action == RemoteAction.FocusNear || action == RemoteAction.FocusFar -> {
                heldFocus?.cancel()
                if (isDown) heldFocus = viewModelScope.launch {
                    while (true) {
                        turnFocus(if (action == RemoteAction.FocusFar) 1 else -1, isFine = false)
                        delay(60)
                    }
                }
            }
            action == RemoteAction.ZoomIn -> zoom(if (isDown) 1 else 0)
            action == RemoteAction.ZoomOut -> zoom(if (isDown) -1 else 0)
            !isDown -> Unit
            action.step != null -> {
                val (kind, isUp) = action.step
                val option = status.value.settings.firstOrNull { it.kind == kind }?.stepped(isUp)
                signal(if (option == null) Signal.Refused else Signal.Step)
                if (option != null) change(kind, option)
            }
            else -> when (action) {
                RemoteAction.Record -> setRecording(!status.value.isRecording)
                RemoteAction.Follow -> toggleFollowing()
                RemoteAction.Pause -> if (mutableTracking.value.isOn) setFollowingPaused(!mutableTracking.value.isPaused)
                RemoteAction.Center -> centerGimbal()
                RemoteAction.Good -> mark(MarkerKind.Good)
                RemoteAction.Bad -> mark(MarkerKind.Bad)
                RemoteAction.Favourite -> mark(MarkerKind.Favourite)
                RemoteAction.OnionSkin -> keepOnionSkin().also { signal(Signal.Step) }
                RemoteAction.Peaking -> setMonitor(monitor.value.run { copy(peaking = !peaking) })
                RemoteAction.Grid -> setMonitor(monitor.value.run { copy(grid = !grid) })
                RemoteAction.NextFocus -> focusMarks.value.takeIf { it.isNotEmpty() }?.let { marks ->
                    val here = marks.indexOfFirst(::isHere)
                    pullTo((here + 1) % marks.size)
                }
                RemoteAction.NextSet -> {
                    val next = remoteKeys.value.next()
                    setRemoteKeys(next)
                    signal(Signal.Step)
                    mutableKeySet.value = RemoteKeys.titles[next.current]
                    viewModelScope.launch {
                        delay(1_500)
                        mutableKeySet.compareAndSet(RemoteKeys.titles[next.current], null)
                    }
                }
                else -> Unit
            }
        }
    }

    private fun mark(kind: MarkerKind) {
        signal(if (repository.takes.mark(kind) == null) Signal.Refused else Signal.Step)
    }

    val volumeKeys = repository.preferences.volumeKeys.stateIn(viewModelScope, SharingStarted.Eagerly, VolumeKeys.Shutter)
    fun setVolumeKeys(keys: VolumeKeys) {
        viewModelScope.launch { repository.preferences.setVolumeKeys(keys) }
    }

    /** From a button, without looking at the screen: follows the largest face, or else whatever is in the middle. */
    fun toggleFollowing() {
        if (mutableTracking.value.isOn) return setTracking(false)
        if (gimbalState.value != GimbalState.Ready) {
            tell(R.string.follow_no_gimbal)
            return
        }
        startFollowing()
    }

    private var steering: Job? = null

    /** Keeps turning at this speed until told otherwise, for sticks that only report changes. */
    fun steerGimbal(pan: Float, tilt: Float, forMillis: Long = Long.MAX_VALUE) {
        steering?.cancel()
        if (mutableTracking.value.run { isOn && !isPaused }) return
        if (pan == 0f && tilt == 0f) return gimbal.move(0f, 0f)
        stopMotion()
        steering = viewModelScope.launch {
            val began = SystemClock.elapsedRealtime()
            while (SystemClock.elapsedRealtime() - began < forMillis) {
                gimbal.move(pan, tilt)
                delay(40)
            }
        }
    }

    @Volatile
    private var lastBoxes = emptyList<FocusBox>()
    private var lastShownMillis = 0L
    private val pace = LivePace()

    private fun take(shoot: suspend () -> CaptureResult) {
        if (!mutableIsCapturing.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val result = shoot()
                if (result == CaptureResult.Captured) {
                    photoTaken()
                    if (monitor.value.overlayFollows) keepOnionSkin()
                } else if (result != CaptureResult.Cancelled) signal(Signal.Refused)
                val message = when (result) {
                    CaptureResult.Cancelled -> return@launch
                    CaptureResult.Captured -> R.string.captured
                    CaptureResult.NotSaved -> R.string.capture_not_saved
                    CaptureResult.MovieMode -> R.string.capture_movie_mode
                    CaptureResult.Rejected -> R.string.capture_rejected
                    CaptureResult.Uncertain -> R.string.capture_uncertain
                }
                tell(message)
            } finally {
                mutableIsCapturing.value = false
            }
        }
    }

    fun change(kind: SettingKind, option: SettingOption) = command { client.change(kind, option) }
    fun focusAt(x: Float, y: Float) {
        val state = mutableTracking.value
        if (status.value.canTurnFocus) {
            // Also in manual focus, the camera focuses on what was tapped, and nobody tells how far the lens went.
            stopPulling()
            focusToDo = 0
            puller.forget()
            mutableFocusSpot.value = Framing(x, y)
        }
        if (state.isOn) {
            mutableTracking.update { it.copy(followsHand = false) }
            state.turn.toShown(x, y).let { synchronized(tracker) { tracker.choose(it.x, it.y) } }
            composingSince = 0L
            chosenFace = null
            newChoice = Offset(x, y)
        }
        // Whatever the app would focus on by itself must not take this away again at once. But a tap into a picture that
        // moves lands beside them, because the picture is late, so then it focuses again as soon as they are still.
        mustFocus = state.isOn && !isSettled
        focusTries = 0
        lastFocusMillis = SystemClock.elapsedRealtime()
        focusing?.cancel()
        focusing = viewModelScope.launch {
            if (!client.focusAt(x, y)) return@launch tell(R.string.command_refused)
            val result = focusResult()
            Log.i("Follow", "Tapped to focus at ${(x * 100).toInt()} ${(y * 100).toInt()} %, the camera says $result, mode ${focusModeName()}")
            if (result != FocusState.Failed) return@launch
            // Once more, where they are by now. Whoever is followed may have moved, and the gimbal too.
            val turn = mutableTracking.value.turn
            val place = if (!state.isOn) Offset(x, y) else synchronized(tracker) { tracker.placeNow }?.let { turn.toPicture(Offset(it.x, it.y)) } ?: return@launch
            lastFocusMillis = SystemClock.elapsedRealtime()
            client.focusAt(place.x.coerceIn(0f, 1f), place.y.coerceIn(0f, 1f))
            Log.i("Follow", "Focused once more, the camera says ${focusResult()}")
        }
    }

    private var focusing: Job? = null

    /** What the camera says after it was told to focus. It takes a moment to begin, and until then it tells the result from before. */
    private suspend fun focusResult(): FocusState? {
        delay(FOCUS_BEGIN_MILLIS)
        return withTimeoutOrNull(FOCUS_RESULT_MILLIS) { status.first { it.focus == FocusState.Focused || it.focus == FocusState.Failed }.focus }
    }

    private fun focusModeName() = status.value.settings.firstOrNull { it.kind == SettingKind.FocusMode }?.current?.label
    fun setRecording(isRecording: Boolean) = command { client.setRecording(isRecording) }
    fun clearFocus() {
        viewModelScope.launch { client.cancelFocus() }
    }

    fun setMonitor(options: MonitorOptions) {
        changedMonitor.value = options
        viewModelScope.launch { repository.preferences.setMonitor(options) }
    }

    private fun command(block: suspend () -> Boolean) {
        viewModelScope.launch { if (!block()) tell(R.string.command_refused) }
    }

    val update = repository.updates.state
    fun dismissUpdate() = repository.updates.dismiss()
    val gimbalState = gimbal.state
    val gimbalReport = gimbal.report
    private val tracker = SubjectTracker()
    private val followingGimbal = Any()
    private val mutableTracking = MutableStateFlow(TrackingState())
    val tracking = mutableTracking.asStateFlow()
    private var touchFunctionBefore: SettingOption? = null
    private var liveQualityBefore: SettingOption? = null

    val foundGimbals = gimbal.found
    fun searchGimbals() = gimbal.search()
    fun connectGimbal(device: GimbalDevice) {
        viewModelScope.launch { repository.preferences.setLastGimbal(device) }
        gimbal.connect(device)
    }

    val isGimbalAutomatic = repository.preferences.isGimbalAutomatic.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    fun setGimbalAutomatic(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setGimbalAutomatic(isOn) }
    }

    private val isOpen = MutableStateFlow(false)
    private val wasGimbalSentAway = MutableStateFlow(false)

    /** Whether the app is on the screen. Only then it waits for the gimbal, because looking for it takes power. */
    fun setOpen(isOpen: Boolean) {
        this.isOpen.value = isOpen
        if (!isOpen) wasGimbalSentAway.value = false
    }

    private fun waitForGimbal() = viewModelScope.launch {
        val isWanted = combine(isOpen, wasGimbalSentAway, repository.preferences.isGimbalAutomatic) { open, sentAway, automatic -> open && !sentAway && automatic }
        combine(isWanted, repository.preferences.lastGimbal, gimbal.state) { wanted, last, state -> last.takeIf { wanted && state.isIdle } }
            .distinctUntilChanged().collectLatest { last ->
                if (last == null) return@collectLatest
                gimbal.waitFor(last)
                Log.i("Follow", "The gimbal is nearby")
                gimbal.connect(last)
            }
    }

    /** Not after a refusal or without permission, because that would only happen again. */
    private val GimbalState.isIdle get() = this == GimbalState.Off || this == GimbalState.NotFound || this == GimbalState.Lost || this == GimbalState.Unreachable
    fun centerGimbal() {
        if (mutableTracking.value.run { isOn && !isPaused }) tell(R.string.follow_centred)
        endFollowingUnlessPaused()
        stopMotion()
        gimbal.center()
    }

    /** While it is paused, somebody else may turn the gimbal without losing whoever is followed. */
    private fun endFollowingUnlessPaused() {
        if (!mutableTracking.value.isPaused) setTracking(false)
    }

    private val recentreWatch = RecentreWatch()

    fun calibrateGimbal() {
        setTracking(false)
        stopMotion()
        gimbal.calibrate()
    }

    fun setGimbalAsleep(isAsleep: Boolean) {
        if (isAsleep) {
            setTracking(false)
            stopMotion()
        }
        gimbal.setAsleep(isAsleep)
    }

    private val mutablePushMode = MutableStateFlow(false)
    val isPushModeOn = mutablePushMode.asStateFlow()
    fun setPushMode(isOn: Boolean) {
        gimbal.setPushMode(isOn)
        mutablePushMode.value = isOn
    }

    /** Places to return to and to visit in order, kept until the app closes. */
    private val mutableRoute = MutableStateFlow(emptyList<Waypoint>())
    val waypoints = mutableRoute.asStateFlow()

    /** Returns its number, or null while the gimbal does not say where it points. */
    fun addWaypoint(): Int? {
        val here = gimbal.report.value.angles ?: return null.also { tell(gimbalHindrance() ?: R.string.gimbal_hindrance_lost) }
        mutableRoute.update { all -> all + Waypoint(here, if (all.size > 1) all.last().moveSeconds else NEW_PLACE_SECONDS) }
        return mutableRoute.value.lastIndex
    }

    fun changeWaypoint(index: Int, change: (Waypoint) -> Waypoint) = mutableRoute.update { all -> all.mapIndexed { at, point -> if (at == index) change(point) else point } }

    /** Moves the place to where the gimbal points now. */
    fun setWaypointHere(index: Int) {
        val here = gimbal.report.value.angles ?: return
        changeWaypoint(index) { it.copy(angles = here) }
    }

    fun removeWaypoint(index: Int) = mutableRoute.update { all -> all.filterIndexed { at, _ -> at != index } }
    fun goTo(point: Waypoint) = gimbal.goTo(point.angles, secondsFor(gimbal.report.value.angles, point.copy(moveSeconds = 1)))

    private var route: Job? = null

    /** Whatever turns the gimbal by a plan ends, because something else takes over. */
    private fun stopMotion(keepsStick: Boolean = false) {
        if (!keepsStick) {
            stickJob?.cancel()
            stickTurn = Offset.Zero
            stickRoll = 0f
        }
        route?.cancel()
        steeringByPhone?.cancel()
    }

    val movements = repository.preferences.movements.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val mutableRecordsMovementSince = MutableStateFlow<Long?>(null)

    /** Since when the way of the gimbal is recorded, or null. */
    val recordsMovementSince = mutableRecordsMovementSince.asStateFlow()
    private var movementRecording: Job? = null

    /** Keeps a movement under this [name], however the gimbal is moved until [stopRecordingMovement]: by hand, by the stick, by a controller or by the phone. */
    fun recordMovement(name: String, onSaved: (Movement) -> Unit = {}) = recordWay { points ->
        val movement = Movement(UUID.randomUUID().toString(), name, points)
        repository.preferences.changeMovements { it + movement }
        onSaved(movement)
        tell(R.string.movement_saved)
    }

    /** Puts the places of what is recorded on the line, with their pauses, where all of it can be changed. */
    fun recordPlaces() = recordWay { mutableRoute.value = placesOf(it) }

    private fun recordWay(onRecorded: suspend (List<MovementPoint>) -> Unit) {
        if (movementRecording?.isActive == true) return
        gimbalHindrance()?.let { return tell(it) }
        val recorder = MovementRecorder()
        mutableRecordsMovementSince.value = SystemClock.elapsedRealtime()
        movementRecording = viewModelScope.launch {
            try {
                while (mutableRecordsMovementSince.value != null && gimbal.state.value == GimbalState.Ready) {
                    val angles = gimbal.report.value.angles
                    if (angles != null && !recorder.add(angles, SystemClock.elapsedRealtime())) break
                    delay(100)
                }
                recorder.finish()?.let { onRecorded(it) } ?: tell(R.string.movement_nothing)
            } finally {
                mutableRecordsMovementSince.value = null
            }
        }
    }

    fun saveRoute(name: String) {
        val points = movementThrough(mutableRoute.value).points
        if (points.size < 2) return tell(R.string.moves_too_few)
        viewModelScope.launch { repository.preferences.changeMovements { it + Movement(UUID.randomUUID().toString(), name, points) } }
    }

    fun loadMovement(movement: Movement) {
        mutableRoute.value = placesOf(movement.points)
    }

    fun turnRouteAround() = mutableRoute.update(::reversed)
    fun clearRoute() {
        mutableRoute.value = emptyList()
    }

    fun stopRecordingMovement() {
        viewModelScope.launch {
            // The gimbal says only once a second where it is, so the end of the way is still to come.
            delay(MOVEMENT_END_MILLIS)
            mutableRecordsMovementSince.value = null
        }
    }

    fun renameMovement(id: String, name: String) {
        viewModelScope.launch { repository.preferences.changeMovements { all -> all.map { if (it.id == id) it.copy(name = name) else it } } }
    }

    fun deleteMovement(id: String) {
        viewModelScope.launch { repository.preferences.changeMovements { all -> all.filter { it.id != id } } }
    }

    /** A plan and following cannot both turn the gimbal. Whoever was followed stays in the frame, and following can go on afterwards. */
    private fun pauseFollowingForMovement() = if (mutableTracking.value.followsHand) setTracking(false) else setFollowingPaused(true)

    val filmsMovements = repository.preferences.filmsMovements.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    fun setFilmsMovements(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setFilmsMovements(isOn) }
    }

    data class MotionProgress(val isOnWayToBegin: Boolean, val sinceMillis: Long, val seconds: Int)

    private val mutableMotionProgress = MutableStateFlow<MotionProgress?>(null)

    /** How far a movement is that the gimbal makes by itself. */
    val motionProgress = mutableMotionProgress.asStateFlow()

    /** Goes softly to where [movement] begins and then makes it. If [isFilmed], the camera records from there to the end. */
    private suspend fun perform(movement: Movement, seconds: Float, isFilmed: Boolean) {
        var isOurRecording = false
        try {
            val first = movement.points.first().angles.run { copy(pan = turnBetween(0f, pan)) }
            val way = gimbal.report.value.angles?.let { movementThrough(listOf(Waypoint(it), Waypoint(first, moveSeconds = 1))) }
            if (way != null && way.points.first().angles.run { max(abs(pan - way.points.last().angles.pan), max(abs(tilt - first.tilt), abs(roll - first.roll))) } > 1.5f) {
                mutableMotionProgress.value = MotionProgress(true, SystemClock.elapsedRealtime(), 0)
                gimbal.play(way, way.seconds, SystemClock::elapsedRealtime)?.let { return tell(it.message) }
            }
            if (isFilmed && !status.value.isRecording && (connection.value as? ConnectionState.Connected)?.capabilities?.canRecord == true) {
                isOurRecording = client.setRecording(true) && withTimeoutOrNull(RECORDING_BEGINS_MILLIS) { status.first { it.isRecording } } != null
                if (!isOurRecording) tell(R.string.moves_not_filmed)
            }
            mutableMotionProgress.value = MotionProgress(false, SystemClock.elapsedRealtime(), max(seconds, movement.leastSeconds).roundToInt())
            gimbal.play(movement, seconds, SystemClock::elapsedRealtime)?.let { tell(it.message) }
        } finally {
            mutableMotionProgress.value = null
            if (isOurRecording && status.value.isRecording) withContext(NonCancellable) { client.setRecording(false) }
        }
    }

    private val StepProblem.message get() = if (this == StepProblem.GimbalStuck) R.string.gimbal_stuck_short else R.string.step_no_gimbal

    data class PhoneSteering(val isPaused: Boolean = false, val strength: Float = 1f, val leans: Boolean = true,
        /** While the gimbal goes back to its middle, the phone can be held anew. */
        val isCentering: Boolean = false,
    )

    private val mutablePhoneSteering = MutableStateFlow<PhoneSteering?>(null)

    /** Not null while the gimbal copies how this phone is turned. */
    val phoneSteering = mutablePhoneSteering.asStateFlow()
    private var steeringByPhone: Job? = null

    fun steerByPhone() {
        gimbalHindrance()?.let { return tell(it) }
        endFollowingUnlessPaused()
        stopMotion()
        steeringByPhone = viewModelScope.launch {
            mutablePhoneSteering.value = PhoneSteering(strength = phoneStrength.value, leans = phoneLeans.value)
            try {
                // In a pocket or in another app, the phone would swing the camera about.
                val isNotWanted = combine(repository.isVisible, gimbal.state, gimbal.report) { visible, state, report -> !visible || state != GimbalState.Ready || report.isAsleep }
                val ending = launch { isNotWanted.first { it } }
                val steering = launch { mutablePhoneSteering.collectLatest { now ->
                    if (now?.isCentering == true) {
                        center()
                        mutablePhoneSteering.update { it?.copy(isCentering = false) }
                    } else if (now?.isPaused == false) followPhone(now.strength, now.leans)
                } }
                ending.join()
                steering.cancelAndJoin()
            } finally {
                mutablePhoneSteering.value = null
            }
        }
    }

    private val mutablePhoneStrength = MutableStateFlow(1f)
    private val mutablePhoneLeans = MutableStateFlow(true)

    /** How the gimbal copies the phone, also for the next time. */
    val phoneStrength = mutablePhoneStrength.asStateFlow()
    val phoneLeans = mutablePhoneLeans.asStateFlow()

    /** Whether the picture leans with the phone. */
    fun setPhoneLeans(leans: Boolean) {
        mutablePhoneLeans.value = leans
        mutablePhoneSteering.update { it?.copy(leans = leans) }
    }

    /** Returns once the gimbal has arrived. No speed may be sent meanwhile, because that would end it. */
    private suspend fun center() {
        // The stop goes out softly, and only then is it asked.
        gimbal.move(0f, 0f)
        delay(CENTER_PAUSE_MILLIS)
        gimbal.center()
        delay(CENTER_LEAST_MILLIS)
        withTimeoutOrNull(CENTER_MOST_MILLIS) { gimbal.report.first { report -> report.refusedCenter || report.angles?.let { abs(it.pan) < CENTERED && abs(it.tilt) < CENTERED && abs(it.roll) < CENTERED } == true } }
    }

    /** Brings the gimbal back to its middle. How the phone is held then belongs to that place. */
    fun centerPhoneSteering() = mutablePhoneSteering.update { it?.copy(isCentering = true) }

    private suspend fun followPhone(strength: Float, leans: Boolean) {
        val aim = PhoneAim(strength, leans)
        val chaser = AngleChaser()
        var last = 0L
        try {
            repository.phoneAim.onCompletion { if (it == null) { tell(R.string.phone_steer_impossible); stopPhoneSteering() } }.collect { look ->
                val now = SystemClock.elapsedRealtime()
                if (now - last < STEER_MILLIS) return@collect
                last = now
                val here = gimbal.report.value.angles
                if (here == null) {
                    aim.letGo()
                    gimbal.lean(0f)
                    return@collect gimbal.move(0f, 0f)
                }
                val target = aim.follow(look, here, now)
                val (pan, tilt) = chaser.speed(here, target, aim.pace, now)
                gimbal.move(pan, tilt)
                gimbal.lean(chaser.lean)
            }
        } finally {
            gimbal.move(0f, 0f)
            gimbal.lean(0f)
        }
    }

    /** Paused, the phone can be held more comfortably before it goes on. */
    fun pausePhoneSteering(isPaused: Boolean) = mutablePhoneSteering.update { it?.copy(isPaused = isPaused) }
    fun setPhoneStrength(strength: Float) {
        mutablePhoneStrength.value = strength
        mutablePhoneSteering.update { it?.copy(strength = strength) }
    }
    fun stopPhoneSteering() {
        steeringByPhone?.cancel()
    }
    private val mutableIsOnRoute = MutableStateFlow(false)
    val isOnRoute = mutableIsOnRoute.asStateFlow()

    /** Goes through all places as one flowing movement. The way to the first one is not part of it. */
    fun startRoute(isPreview: Boolean = false) {
        gimbalHindrance()?.let { return tell(it) }
        if (mutableRoute.value.size < 2) return tell(R.string.moves_too_few)
        pauseFollowingForMovement()
        stopMotion()
        val movement = movementThrough(mutableRoute.value, isPreview)
        route = viewModelScope.launch {
            mutableIsOnRoute.value = true
            try {
                perform(movement, movement.seconds, isFilmed = !isPreview && filmsMovements.value)
            } finally {
                mutableIsOnRoute.value = false
            }
        }
    }

    fun stopRoute() = stopMotion()

    /** Brings one direction back to its middle and leaves the other two as they are. */
    fun centerAxis(axis: GimbalAxis) {
        gimbalHindrance()?.let { return tell(it) }
        if (gimbal.report.value.angles == null) return
        pauseFollowingForMovement()
        stopMotion()
        route = viewModelScope.launch {
            gimbal.hurry { here ->
                when (axis) {
                    GimbalAxis.Pan -> here.copy(pan = 0f)
                    GimbalAxis.Tilt -> here.copy(tilt = 0f)
                    GimbalAxis.Roll -> here.copy(roll = 0f)
                }
            }
        }
    }

    fun leanGimbal(speed: Float) = gimbal.lean(speed)

    /** The four buttons beside the stick. */
    val gimbalTiles = repository.preferences.gimbalTiles.map(GimbalTile::of).stateIn(viewModelScope, SharingStarted.Eagerly, GimbalTile.STANDARD)
    fun replaceTile(old: GimbalTile, new: GimbalTile) {
        // What is there already changes places with it.
        val tiles = gimbalTiles.value.map { if (it == old) new else if (it == new) old else it }
        viewModelScope.launch { repository.preferences.setGimbalTiles(tiles.joinToString(" ") { it.name }) }
    }

    val stickFeel = repository.preferences.stickFeel.stateIn(viewModelScope, SharingStarted.Eagerly, StickFeel())
    fun changeStickFeel(change: (StickFeel) -> StickFeel) {
        viewModelScope.launch { repository.preferences.changeStickFeel(change) }
    }

    private var stickJob: Job? = null
    private var stickTurn = Offset.Zero
    private var stickRoll = 0f

    /** Where a stick is held, from -1 to 1, until it is told otherwise. Right, up and a turn to the right are positive. */
    fun holdStick(pan: Float = stickTurn.x, tilt: Float = stickTurn.y, roll: Float = stickRoll) {
        stickTurn = Offset(pan, tilt)
        stickRoll = roll
        if (stickJob?.isActive == true || stickTurn == Offset.Zero && roll == 0f) return
        stickJob = viewModelScope.launch {
            val glide = StickGlide()
            do {
                val feel = stickFeel.value
                val wasTurning = glide.pan != 0f || glide.tilt != 0f
                val wasRolling = glide.roll != 0f
                glide.step(stickTurn.x * feel.pan / 100, stickTurn.y * feel.tilt / 100, stickRoll * feel.roll / 100, feel.smoothing, STICK_MILLIS)
                if (wasTurning || glide.pan != 0f || glide.tilt != 0f) moveGimbal(glide.pan, glide.tilt)
                if (wasRolling || glide.roll != 0f) leanGimbal(glide.roll)
                // The gimbal stops unless the speed is repeated.
                val goesOn = glide.isMoving || stickTurn != Offset.Zero || stickRoll != 0f
                if (goesOn) delay(STICK_MILLIS)
            } while (goesOn)
        }
    }

    /** The left stick of a controller turns the gimbal, and the right one rotates it. Whoever is followed stays in charge. */
    fun onController(pan: Float, tilt: Float, roll: Float) {
        val isMeant = pan != 0f || tilt != 0f || roll != 0f
        val hindrance = if (mutableTracking.value.run { isOn && !isPaused }) R.string.gimbal_hindrance_following else gimbalHindrance()
        // Without a gimbal, somebody uses the controller for the camera only.
        if (isMeant && hindrance != null && gimbal.state.value == GimbalState.Ready && SystemClock.elapsedRealtime() - stickToldMillis > PROBLEM_MILLIS) {
            stickToldMillis = SystemClock.elapsedRealtime()
            tell(hindrance)
        }
        if (hindrance != null) holdStick(0f, 0f, 0f) else holdStick(pan, tilt, roll)
    }
    private var stickToldMillis = -PROBLEM_MILLIS

    /** While somebody is followed, this chooses a new place for them: where they are once the gimbal is let go. */
    fun moveGimbal(pan: Float, tilt: Float) {
        if (pan != 0f || tilt != 0f) stopMotion(keepsStick = true)
        val state = mutableTracking.value
        if (state.isOn && !state.isPaused && !state.followsHand) {
            if (pan == 0f && tilt == 0f && composingSince == 0L && SystemClock.elapsedRealtime() - turnedByHandMillis > TURNED_BY_HAND_MILLIS) return
            turnedByHandMillis = SystemClock.elapsedRealtime()
            composingSince = turnedByHandMillis
        }
        gimbal.move(pan, tilt)
    }
    fun disconnectGimbal() {
        stopMotion()
        wasGimbalSentAway.value = true
        setTracking(false)
        gimbal.disconnect()
    }

    fun setFraming(framing: Framing) {
        composingSince = 0L
        mutableTracking.update { it.copy(framing = framing) }
        viewModelScope.launch { repository.preferences.setFraming(framing) }
    }

    /** The subject stays at the place in the picture where it is right now. */
    fun keepHere() {
        synchronized(tracker) { tracker.aimedAt.takeIf { tracker.subject != null } }?.let { setFraming(it.inside()) }
    }

    /** Nobody means to stay at the lower edge. They would be gone as soon as they sit down, and the gimbal would believe that all is well. */
    private fun Framing.inside() = Framing(x.coerceIn(0.28f, 0.72f), y.coerceIn(0.28f, 0.6f))

    fun setFollowingFree(isOn: Boolean) {
        mutableTracking.update { it.copy(isFree = isOn) }
        viewModelScope.launch { repository.preferences.setFollowingFree(isOn) }
    }

    /** Since when the gimbal stands still to see where in the picture the subject is, which then becomes its place. 0 if it does not. */
    @Volatile
    private var composingSince = 0L

    /** When the user last turned the gimbal while it follows somebody. */
    @Volatile
    private var turnedByHandMillis = -TURNED_BY_HAND_MILLIS

    /** Call it with every picture. The picture is late, so a place only counts once everything stood still for a while. */
    private fun compose(now: Long) {
        if (mutableTracking.value.isFree) composingSince = 0L
        val since = composingSince
        if (since == 0L || now - since < COMPOSE_LEAST_MILLIS) return
        val (place, isSure) = synchronized(tracker) { tracker.aimedAt.takeIf { tracker.subject != null } to (tracker.headHeight > 0f && tracker.isSettled(now)) }
        if (place == null) {
            if (now - since > COMPOSE_GIVE_UP_MILLIS) composingSince = 0L
            return
        }
        if (!isSure && now - since < COMPOSE_MOST_MILLIS) return
        composingSince = 0L
        mutableTracking.update { it.copy(framing = place.inside()) }
        Log.i("Follow", "Their place is now ${(place.x * 100).toInt()} ${(place.y * 100).toInt()} %")
    }
    fun setTrackingSpeed(speed: TrackingSpeed) {
        mutableTracking.update { it.copy(speed = speed) }
        viewModelScope.launch { repository.preferences.setTrackingSpeed(speed) }
    }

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
        lastSubjectMillis = 0L
        mustFocus = false
        composingSince = 0L
        synchronized(tracker) { tracker.reset() }
        mutableTracking.update { it.copy(subject = null, followsHand = false) }
    }

    /** Paused, whoever is followed keeps the frame, and the gimbal can be moved. Going on, they stay where they are in the picture by then. */
    fun setFollowingPaused(isPaused: Boolean) {
        val state = mutableTracking.value
        if (!state.isOn || state.isPaused == isPaused) return
        if (!isPaused) stopMotion()
        mutableTracking.update { it.copy(isPaused = isPaused) }
        synchronized(followingGimbal) { gimbal.move(0f, 0f) }
        // A hand that steered has taken the place of whoever was followed before.
        if (state.followsHand || state.subject == null) chooseSomebody(state.turn)
        composingSince = if (isPaused) 0L else SystemClock.elapsedRealtime()
    }

    /** Takes the largest face that was seen last. If there is none, whoever comes next can still be tapped. */
    private fun chooseSomebody(turn: Turn) {
        forgetSubject()
        steeringHand = null
        val now = SystemClock.elapsedRealtime()
        val face = lastBoxes.filter { it.kind == BoxKind.Face }.maxByOrNull { it.width * it.height }
            ?: lastFaces?.takeIf { now - it.first < FACE_MEMORY_MILLIS }?.second?.maxByOrNull { it.width * it.height }?.inPicture(turn) ?: return
        focusAt(face.centerX, face.centerY)
        chosenFace = face
    }

    /** While tracking, a tap should make the camera itself hold on to the subject. */
    fun setTracking(isOn: Boolean) {
        if (isOn == mutableTracking.value.isOn) return
        forgetSubject()
        if (isOn) stopMotion()
        mutableTracking.update { it.copy(isOn = isOn, isPaused = false) }
        wantedSince = 0L
        // A picture that is still being looked at must not push the gimbal once more after this.
        synchronized(followingGimbal) { gimbal.move(0f, 0f) }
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

    val isSubjectLocked = repository.preferences.isSubjectLocked.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    fun setSubjectLocked(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setSubjectLocked(isOn) }
    }

    /** Nothing moves and nobody is looked for any more. A hand sign can still start it again, if those are turned on. */
    fun stopFollowing() {
        setTracking(false)
        wantedSince = 0L
        steeringHand = null
        tell(R.string.follow_stopped)
    }

    val isRaisedHandOn = repository.preferences.isRaisedHandOn.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val signKeepsPlace = repository.preferences.signKeepsPlace.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    fun setSignKeepsPlace(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setSignKeepsPlace(isOn) }
    }
    fun setRaisedHand(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setRaisedHand(isOn) }
    }

    private val handFinder by lazy { repository.createHandFinder() }
    private val handSigns = HandSigns()
    private var lookingForHands: Job? = null
    private var lastHandLookMillis = 0L

    /** Where the hand that steers was seen last, in the picture as the camera sends it, and how far the background had moved by then. */
    private class SteeringHand(val millis: Long, val box: FocusBox, val roomX: Float, val roomY: Float)

    @Volatile
    private var steeringHand: SteeringHand? = null

    /** When the hand that steers was clearly open. */
    @Volatile
    private var openSince = 0L

    /** In how many looks in a row. */
    @Volatile
    private var openLooks = 0

    /** When a palm was seen that is about to steer. Until then the gimbal waits. */
    @Volatile
    private var palmMillis = -PALM_WAIT_MILLIS

    /** Where that hand is by now, because the gimbal turned since. Null if it is gone, and then the gimbal stays where it is. */
    private fun handNow(now: Long): FocusBox? {
        val hand = steeringHand ?: return null
        val place = hand.box.copy(centerX = hand.box.centerX + backgroundShift.x - hand.roomX, centerY = hand.box.centerY + backgroundShift.y - hand.roomY)
        val shown = mutableTracking.value.turn.toShown(place)
        // Half a hand at the edge is not recognised, but the gimbal is on its way there. Taking it down quickly was noticed before.
        val isAtEdge = shown.centerX !in 0.22f..0.78f || shown.centerY !in 0.24f..0.76f
        return place.takeIf { now - hand.millis < if (isAtEdge) HAND_AT_EDGE_MILLIS else HAND_GONE_MILLIS }
    }

    /** The head of whoever is followed, the way the picture is shown. */
    private fun followedHead(): FocusBox? = synchronized(tracker) {
        val eyes = tracker.aimedAt?.takeIf { tracker.headHeight > 0f } ?: return null
        FocusBox(BoxKind.Face, false, eyes.x, eyes.y + tracker.headHeight * 0.125f, tracker.headWidth, tracker.headHeight)
    }

    /** Looks for hands now and then beside the live view, so that neither the picture nor the gimbal waits for it. */
    private fun watchForHand(boxes: List<FocusBox>, picture: Bitmap) {
        val now = SystemClock.elapsedRealtime()
        if (!isRaisedHandOn.value || lookingForHands?.isActive == true) return
        val state = mutableTracking.value
        val isFollowing = state.run { isOn && !followsHand && !isPaused && subject != null }
        // Somebody else who raises a hand must not take the gimbal away.
        val followed = if (isFollowing && isSubjectLocked.value) followedHead() else null
        if (now - lastHandLookMillis < if (state.followsHand) HAND_STEERING_MILLIS else if (isFollowing) HAND_FOLLOWING_MILLIS else HAND_INTERVAL_MILLIS) return
        lastHandLookMillis = now
        val roomX = backgroundShift.x
        val roomY = backgroundShift.y
        val last = if (state.followsHand) handNow(now)?.let(state.turn::toShown) else null
        lookingForHands = viewModelScope.launch(Dispatchers.Default) {
            val turn = state.turn
            // Hands and faces are only recognised the right way up.
            val upright = handContrast.of(picture.upright(turn))
            // Close to the camera, the hand is large enough to be found by itself, which is quicker than looking for faces first.
            val alone = if (state.followsHand && last == null) handFinder(upright) else null
            var faces = if (last != null || !alone.isNullOrEmpty()) emptyList() else listOfNotNull(followed).ifEmpty { facesForHands(boxes, upright, turn, now) }
            // Whoever holds a hand up that is much larger than the one who is followed stands closer to the camera and means it,
            // for example when somebody on a poster is followed by mistake.
            var isOther = false
            val nearest = if (followed == null) null else handFinder(upright)?.filter { it.sign == HandSign.Palm || it.sign == HandSign.Peace }?.filter { it.box.height > followed.height * 1.8f }
            if (!nearest.isNullOrEmpty()) {
                isOther = true
                faces = facesForHands(boxes, upright, turn, now)
            }
            // Around the hand that steers, or else around the faces.
            val near = if (last != null) listOf(last.copy(width = last.width * 0.7f, height = last.height * 0.7f)) else faces
            val hands = if (!nearest.isNullOrEmpty()) nearest else if (!alone.isNullOrEmpty()) alone else if (near.isEmpty()) handFinder(upright) else handsNear(near, upright, handFinder)
            if (hands == null) {
                setRaisedHand(false)
                tell(R.string.hand_unavailable)
                return@launch
            }
            if (faces.isEmpty() && state.followsHand && hands.any { it.sign == HandSign.Peace }) faces = facesForHands(boxes, upright, turn, now)
            val seen = "${faces.size} faces, ${hands.joinToString { it.sign.name }.ifEmpty { "no" }} hands"
            if (seen != lastHandsSeen) Log.i("Hands", seen)
            lastHandsSeen = seen
            // The gimbal stops at once, so that the picture stays as it is.
            fun Hand.isNear() = last != null && hypot(box.centerX - last.centerX, box.centerY - last.centerY) < last.height * 1.2f
            val isLetGo = hands.any { it.sign == HandSign.Closed && it.isNear() }
            if (hands.any { it.sign == HandSign.Peace } || isLetGo) {
                steeringHand = null
                openLooks = 0
            }
            else if (state.followsHand) {
                // To go on, the hand has to be open again for more than a single picture.
                openLooks = if (hands.any { it.sign == HandSign.Palm && it.isClear }) openLooks + 1 else 0
                if (last == null) openSince = 0L
                // While it moves, the sign is often not clear for a moment. But the other hand, or one that was closed, does not steer.
                hands.filter { hand ->
                    hand.sign == HandSign.Palm && (if (last == null) hand.isClear && openLooks >= 2 else hand.isNear()) || hand.isNear() && hand.sign == HandSign.Other && now - openSince < UNCLEAR_HAND_MILLIS
                }.minByOrNull { hand -> hand.box.let { if (last == null) -it.height else hypot(it.centerX - last.centerX, it.centerY - last.centerY) } }
                    ?.let { hand ->
                        if (hand.sign == HandSign.Palm) openSince = now
                        val seconds = (now - (steeringHand?.millis ?: 0L)) / 1000f
                        // Whoever takes the hand down does not want to look at the floor.
                        val isLowered = last != null && last.centerY > 0.5f && (hand.box.centerY - last.centerY) / seconds > LOWERED_SPEED
                        steeringHand = if (isLowered) null else SteeringHand(now, hand.box.inPicture(turn), roomX, roomY)
                    }
            }
            // A peace sign without a face leaves nobody to follow. Saying so beats doing nothing.
            if (hands.any { it.sign == HandSign.Peace }) handsAlone = if (faces.isEmpty()) handsAlone + 1 else 0
            if (handsAlone >= HANDS_ALONE && now - lastHandHintMillis > HAND_HINT_MILLIS) {
                lastHandHintMillis = now
                tell(R.string.hand_no_face)
            }
            // Somebody asked before, but nobody was to be seen.
            if (wantedSince != 0L && now - wantedSince > WANTED_MILLIS) wantedSince = 0L
            val late = if (wantedSince != 0L) faces.maxByOrNull { it.height }?.let(HandSigns.Wish::Follow) else null
            val asked = handSigns.update(hands, faces, now)
            if (handSigns.isPalmUp && canTurn) palmMillis = SystemClock.elapsedRealtime()
            val wish = asked ?: late ?: return@launch
            withContext(Dispatchers.Main) {
                when (wish) {
                    is HandSigns.Wish.Steer -> if (!mutableTracking.value.followsHand || wantedSince != 0L) followHand(SteeringHand(now, wish.hand.box.inPicture(turn), roomX, roomY))
                    // Whoever is followed already need not ask.
                    is HandSigns.Wish.Follow -> {
                        val face = wish.face
                        wantedSince = if (face == null && (followed == null || isOther)) now else 0L
                        val place = face?.inPicture(turn)
                        val subject = mutableTracking.value.subject
                        val isSame = !isOther && isFollowing && (followed != null || place != null && subject != null && abs(place.centerX - subject.centerX) < place.width && abs(place.centerY - subject.centerY) < place.height)
                        // Shown a second time, it means the opposite. Once more, and it goes on.
                        if (isSame && asked != null && askedToFollowMillis != 0L && SystemClock.elapsedRealtime() - askedToFollowMillis > PEACE_AGAIN_MILLIS) {
                            setFollowingPaused(true)
                            tell(R.string.hand_pauses)
                        } else if (place != null && (followed == null || isOther)) followFace(place)
                    }
                }
            }
        }
    }

    /** When somebody asked to be followed while no face was to be seen. 0 if nobody waits. */
    @Volatile
    private var wantedSince = 0L

    private fun facesForHands(boxes: List<FocusBox>, upright: Bitmap, turn: Turn, now: Long): List<FocusBox> {
        val cameraFaces = boxes.filter { it.kind == BoxKind.Face && it.height > 0 }.map(turn::toShown)
        // Whoever is seen from head to shoulders is found much more reliably than a face alone.
        val people = cameraFaces.ifEmpty { freshBodies()?.map { turn.toShown(it.head) }.orEmpty() }.ifEmpty { findBodies(upright)?.map { it.head }.orEmpty() }
        // Of somebody close to the camera the network often sees nothing, but instead a small face on the wall behind them.
        val close = findCloseFaces(upright).filter { face -> people.none { abs(it.centerX - face.centerX) < face.width / 2 && abs(it.centerY - face.centerY) < face.height / 2 && it.height > face.height * 0.5f } }
        return (close + people)
            .ifEmpty { faceFinder.find(upright) }.ifEmpty { bodiesFromFurther(upright)?.map { it.head }.orEmpty() }.also { if (it.isNotEmpty()) lastFaces = now to it }
            // The phone misses a face now and then, although nobody moved.
            .ifEmpty { lastFaces?.takeIf { now - it.first < FACE_MEMORY_MILLIS }?.second.orEmpty() }
    }

    private val faceFinder = FaceFinder()
    private val handContrast = Contrast()
    private var lastHandsSeen = ""

    /** How often in a row a hand was seen, but nobody it could belong to. */
    private var handsAlone = 0
    private var lastFaces: Pair<Long, List<FocusBox>>? = null
    private var lastHandHintMillis = -HAND_HINT_MILLIS

    /** The face of whoever asked to be followed, so that nothing else at that place is. */
    @Volatile
    private var chosenFace: FocusBox? = null

    // A gimbal that sleeps was put to sleep on purpose.
    private val canTurn get() = gimbalState.value == GimbalState.Ready && !gimbalReport.value.isAsleep

    @Volatile
    private var askedToFollowMillis = 0L

    /** The gimbal goes where the hand goes, until a peace sign, a tap or a button ends it. */
    private fun followHand(hand: SteeringHand) {
        if (!canTurn) return
        setTracking(true)
        forgetSubject()
        wantedSince = 0L
        steeringHand = hand
        openSince = hand.millis
        mutableTracking.update { it.copy(followsHand = true, isPaused = false) }
        tell(R.string.hand_steers)
    }

    /** [face] is given the way the camera sends the picture. */
    private fun followFace(face: FocusBox) {
        val wasPaused = mutableTracking.value.run { isOn && isPaused }
        if (canTurn) setTracking(true)
        mutableTracking.update { it.copy(isPaused = false) }
        focusAt(face.centerX, face.centerY)
        if (wasPaused || signKeepsPlace.value) composingSince = SystemClock.elapsedRealtime()
        chosenFace = face
        askedToFollowMillis = SystemClock.elapsedRealtime()
        tell(R.string.hand_seen)
    }

    /** Runs for every live view frame, so it stops by itself when the picture does. */
    private fun follow(boxes: List<FocusBox>, picture: Bitmap) {
        val state = mutableTracking.value
        if (!state.isOn) return
        val now = SystemClock.elapsedRealtime()
        val faces = foundFaces.takeIf { now - it.first < FACE_FRESH_MILLIS }?.second.orEmpty()
        val withFaces = if (faces.isEmpty() || boxes.any { it.kind == BoxKind.Face }) boxes else boxes + faces.map { it.inPicture(state.turn) }
        val small = picture.forTracking()
        val roomX = backgroundShift.x
        val roomY = backgroundShift.y
        val isMeasured = backgroundShift.update(small, lastInPicture)
        val focalLength = status.value.focalLength
        val headHeight = synchronized(tracker) { if (focalLength != null && focalLength > 0f) tracker.onLens(focalLength, state.turn.isSideways); tracker.headHeight }
        val moved = max(abs(backgroundShift.x - roomX), abs(backgroundShift.y - roomY))
        val measuredZoom = if (!isMeasured) null else if (zoomWatch.believes(headHeight, moved, focalLength)) backgroundShift.zoom else 1f
        if (measuredZoom != null && measuredZoom != 1f) visualTracker.zoomed(measuredZoom, small)
        val zoomed = zoomWatch.next(measuredZoom, headHeight, status.value.run { this.focalLength?.times(zoomScale ?: 1f) }, now)
        if (zoomed != 1f) synchronized(tracker) { tracker.onZoom(zoomed) }
        zoomedSinceLog *= zoomed
        val inPicture = if (state.followsHand) handNow(now) else if (state.source == TrackingSource.Camera) null else look(withFaces, small, picture)
        lastInPicture = inPicture ?: lastInPicture
        if (!state.followsHand) watchPeople(picture, state.turn, inPicture, now)
        val seen = inPicture?.let(state.turn::toShown)
        val (speed, subject) = synchronized(tracker) {
            // A hand steers from the middle, wherever the subject belongs.
            tracker.framing = if (state.followsHand) Framing() else if (state.isFree) FREE_MIDDLE else state.framing
            tracker.isFree = state.isFree
            // A hand that is gone is not searched. The gimbal stays where it was left.
            tracker.isPaused = state.isPaused || state.followsHand && seen == null || composingSince != 0L || !state.followsHand && now - palmMillis < PALM_WAIT_MILLIS
            tracker.isSteered = state.followsHand
            tracker.maxSpeed = state.speed.limit
            tracker.vigour = state.speed.vigour
            val place = state.turn.toShown(0.5f + backgroundShift.x, 0.5f + backgroundShift.y)
            tracker.onBackground(Framing(place.x, place.y).takeIf { isMeasured && !state.isPaused }, now)
            if (foundFaces.first != usedFacesMillis && !state.followsHand) {
                usedFacesMillis = foundFaces.first
                // Measured from where the subject was in that same picture, so that moving meanwhile does not matter.
                // A thing has no eyes, even if somebody holds it in front of their face.
                if (state.source == TrackingSource.Camera || visualTracker.isPerson) tracker.onFaces(foundFaces.second, now, foundPeople?.takeIf { it.millis == foundFaces.first }?.subject?.let(state.turn::toShown))
            }
            val speed = if (state.followsHand || state.source != TrackingSource.Camera) tracker.follow(seen, now)
            else tracker.update(boxes.map(state.turn::toShown), now)
            speed to tracker.subject
        }
        if (!state.followsHand) compose(now)
        if (!state.followsHand) keepFocus(boxes, inPicture, now) else if (inPicture != null) lastSubjectMillis = now
        synchronized(followingGimbal) {
            val latest = mutableTracking.value
            if (!latest.isOn) return
            // While it is paused, the gimbal may be turned by hand.
            if (!latest.isPaused && now - turnedByHandMillis > TURNED_BY_HAND_MILLIS) gimbal.move(speed.pan, speed.tilt)
        }
        synchronized(recentreWatch) { recentreWatch.steer(speed) }
        // The frame would otherwise stay where somebody was, although they are not there any more.
        val shown = subject.takeIf { state.source == TrackingSource.Camera && !state.followsHand || now - lastSubjectMillis < SHOWN_MILLIS }
        val eyes = if (shown != null && !state.followsHand && visualTracker.isPerson && state.source == TrackingSource.Phone) synchronized(tracker) { tracker.aimedAt } else null
        mutableTracking.update { it.copy(subject = shown, eyes = eyes) }
        followedFrames++
        if (now - lastFollowLogMillis >= 1_000) {
            fun Float.short() = "%.2f".format(Locale.ROOT, this)
            val learned = synchronized(tracker) { tracker.learned }
            Log.i("Follow", "$followedFrames pictures, subject ${subject?.let { "${it.centerX.short()} ${it.centerY.short()}" }}, turning ${speed.pan.short()} ${speed.tilt.short()}, reach and delay $learned, doubles ${visualTracker.doubleCount} strangers ${visualTracker.strangerCount}${visualTracker.refusal?.let { " refused: $it" }.orEmpty()}, ${if (state.followsHand) "hand" else if (visualTracker.isPerson) "person" else "thing"}, ${foundPeople?.bodies?.size} people, ${foundPeople?.bodies?.count { it.hasFace }} with a face, in $peopleMillis ms, $closeUpsSeen close up,${synchronized(tracker) { tracker.lostWay }}${if (state.isPaused) " paused," else ""} eyes ${eyes?.let { "${it.x.short()} ${it.y.short()}" }}, camera ${status.value.focus} ${boxes.take(3).joinToString { "${it.kind} ${it.state} ${it.centerX.short()} ${it.centerY.short()}" }} of ${boxes.size}, turn ${state.turn.quarters}, head ${synchronized(tracker) { tracker.headHeight }.short()}, zoomed ${zoomedSinceLog.short()}, lens ${status.value.focalLength} mm")
            zoomedSinceLog = 1f
            lastFollowLogMillis = now
            followedFrames = 0
            closeUpsSeen = 0
        }
    }

    /** Shows how late the picture is, and how far the gimbal really turns. */
    private val backgroundShift = BackgroundShift()
    private val zoomWatch = ZoomWatch()
    private var zoomedSinceLog = 1f
    private var lastInPicture: FocusBox? = null

    private var followedFrames = 0
    private var lastFollowLogMillis = 0L

    /** When faces were found last, and where, given the way the picture is shown. */
    @Volatile
    private var foundFaces: Pair<Long, List<FocusBox>> = 0L to emptyList()
    private var usedFacesMillis = 0L
    private var lookingForFaces: Job? = null
    private var lastFaceLookMillis = 0L
    private val followedFaces = FaceFinder()
    private val faceContrast = Contrast()

    /** Everybody in the picture as the camera sends it, when that was, and how far the background had moved by then. */
    private class FoundPeople(val millis: Long, val bodies: List<Body>, val subject: FocusBox?, val roomX: Float, val roomY: Float)

    @Volatile
    private var foundPeople: FoundPeople? = null
    private var usedPeople: FoundPeople? = null
    private var chosenMillis = 0L
    private var isSurelyThing = false
    private val lazyThingFinder = lazy { repository.createThingFinder() }
    private val thingFinder by lazyThingFinder
    private val lazyBodyFinder = lazy { repository.createBodyFinder() }
    private val bodyFinder by lazyBodyFinder
    private val isHot get() = repository.isHot

    @Volatile
    private var peopleMillis = 0L

    /** Looks for people beside the live view while somebody is followed: to aim at the eyes, and to find them again. */
    private fun watchPeople(picture: Bitmap, turn: Turn, subject: FocusBox?, now: Long) {
        // Often while it matters. Somebody who stands still in the middle, or a hot phone, needs it less.
        val isCalm = now - lastSubjectMillis < SHOWN_MILLIS && synchronized(tracker) { tracker.isCalm }
        val pause = if (isHot) PEOPLE_HOT_MILLIS else if (isCalm) PEOPLE_CALM_MILLIS else PEOPLE_INTERVAL_MILLIS
        if (lookingForFaces?.isActive == true || now - lastFaceLookMillis < pause) return
        lastFaceLookMillis = now
        val roomX = backgroundShift.x
        val roomY = backgroundShift.y
        lookingForFaces = viewModelScope.launch(Dispatchers.Default) {
            val upright = faceContrast.of(picture.upright(turn))
            val shown = subject?.let(turn::toShown)
            val isClose = visualTracker.isPerson && synchronized(tracker) { tracker.headHeight } > CLOSE_UP
            // Whoever fills the picture is found sooner in a smaller one.
            val bodies = if (isClose) bodiesCloseUp(upright, shown)?.ifEmpty { findBodies(upright) } else findBodies(upright)?.ifEmpty { bodiesCloseUp(upright, shown) }
                ?.let { found -> withExactEyes(found, upright) }
            peopleMillis = SystemClock.elapsedRealtime() - now
            if (bodies != null) foundPeople = FoundPeople(now, bodies.map { Body(it.head.inPicture(turn), it.chest.inPicture(turn), it.hasFace) }, subject, roomX, roomY)
            // Phones that cannot find people may still find faces.
            val faces = bodies?.map { it.head } ?: followedFaces.find(upright)
            if (faces.isNotEmpty()) foundFaces = now to faces
        }
    }

    /** The network for bodies only guesses where the eyes are. Where a face can be seen, the one for faces knows. */
    private fun withExactEyes(bodies: List<Body>, upright: Bitmap): List<Body> {
        if (bodies.isEmpty()) return bodies
        val faces = findCloseFaces(upright).map(Body::ofFace)
        return bodies.map { body ->
            val exact = faces.minByOrNull { hypot(it.head.centerX - body.head.centerX, it.head.centerY - body.head.centerY) }
                ?.takeIf { abs(it.head.centerX - body.head.centerX) < body.head.width * 0.8f && abs(it.head.centerY - body.head.centerY) < body.head.height * 0.8f && it.head.height / body.head.height in 0.5f..2f }
            if (exact == null) Body(body.head, body.chest, hasFace = false) else Body(body.head.copy(centerX = exact.head.centerX, centerY = exact.head.eyes + body.head.height * 0.125f), body.chest)
        }
    }

    private val FocusBox.eyes get() = centerY - height * 0.125f

    /** Following and watching for a hand both look for people, but the network does one picture at a time. */
    private fun findBodies(upright: Bitmap) = synchronized(lazyBodyFinder) { bodyFinder.find(upright) }

    private val lazyCloseFaceFinder = lazy { repository.createCloseFaceFinder() }

    /** Made for faces close to the camera, and very quick. */
    private fun findCloseFaces(upright: Bitmap) = synchronized(lazyCloseFaceFinder) { lazyCloseFaceFinder.value.find(upright) }

    /**
     * The network expects to see whole people. A face that fills the picture is only recognised as if from further away,
     * with room around it. If that does not help either, the face alone has to do. Small ones could be on a poster.
     */
    private fun bodiesCloseUp(upright: Bitmap, subject: FocusBox?): List<Body>? {
        if (!visualTracker.isPerson) return emptyList()
        fun FocusBox.isTheirs() = height > CLOSE_UP && (subject == null || abs(centerX - subject.centerX) < subject.width / 2 && abs(centerY - subject.centerY) < subject.height * 0.7f)
        val faces = findCloseFaces(upright).filter { it.isTheirs() }
        if (faces.isNotEmpty()) return faces.map(Body::ofFace).also { closeUpsSeen++ }
        val found = bodiesFromFurther(upright) ?: return null
        return found.filter { it.head.isTheirs() }.also { if (it.isNotEmpty()) closeUpsSeen++ }
            .ifEmpty { followedFaces.find(upright).filter { it.isTheirs() }.map(Body::ofFace) }
    }

    /** Everybody in the picture, looked for as if it was taken from twice as far away. */
    private fun bodiesFromFurther(upright: Bitmap): List<Body>? {
        fun FocusBox.enlarged() = copy(centerX = (centerX - 0.25f) * 2, centerY = (centerY - 0.25f) * 2, width = width * 2, height = height * 2)
        val further = Bitmap.createBitmap(upright.width, upright.height, Bitmap.Config.ARGB_8888)
        Canvas(further).apply {
            drawColor(Color.GRAY)
            drawBitmap(upright, null, RectF(width * 0.25f, height * 0.25f, width * 0.75f, height * 0.75f), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return findBodies(further)?.map { Body(it.head.enlarged(), it.chest.enlarged()) }
    }

    /** For the log. */
    @Volatile
    private var closeUpsSeen = 0

    /** Where everybody is by now, because the gimbal turned while they were looked for. Null if nobody looked. */
    private fun freshBodies(): List<Body>? {
        val found = foundPeople?.takeIf { SystemClock.elapsedRealtime() - it.millis < PEOPLE_FRESH_MILLIS } ?: return null
        fun FocusBox.moved() = copy(centerX = centerX + backgroundShift.x - found.roomX, centerY = centerY + backgroundShift.y - found.roomY)
        return found.bodies.map { Body(it.head.moved(), it.chest.moved(), it.hasFace) }
    }

    private fun Bitmap.upright(turn: Turn) = if (turn.quarters == 0) this
    else Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply { postRotate(turn.quarters * 90f) }, true)

    /** The other way round than toShown. */
    private fun FocusBox.inPicture(turn: Turn): FocusBox {
        val center = turn.toPicture(Offset(centerX, centerY))
        return copy(centerX = center.x, centerY = center.y, width = if (turn.isSideways) height else width, height = if (turn.isSideways) width else height)
    }

    private var lastSubjectMillis = 0L
    private var mustFocus = false

    /** Whether the picture shows the subject where it really is, see [SubjectTracker.isSettled]. */
    @Volatile
    private var isSettled = false
    private var lastFocusMillis = 0L
    private var focusedElsewhereSince = 0L

    /** Some cameras never focus where they are told. Asking again and again would only make the picture hunt. */
    private var focusTries = 0
    private var seenSince = 0L

    /**
     * Choosing the subject focused on it. The camera is told again when the subject was gone, and when it says itself
     * that it focuses on something else. The picture is late, so it is told where the subject is by now, and not while
     * they move quickly. [boxes] are what the camera reports.
     */
    private fun keepFocus(boxes: List<FocusBox>, subject: FocusBox?, now: Long) {
        isSettled = synchronized(tracker) { tracker.isSettled(now) }
        if (subject == null) {
            focusedElsewhereSince = 0L
            return
        }
        if (now - lastSubjectMillis > REFOCUS_MILLIS) {
            if (lastSubjectMillis != 0L) mustFocus = true
            seenSince = now
        }
        lastSubjectMillis = now
        val focused = boxes.filter { it.isFocused }
        val turn = mutableTracking.value.turn
        val eyes = if (visualTracker.isPerson) synchronized(tracker) { tracker.aimedAt }?.let { turn.toPicture(Offset(it.x, it.y)) } else null
        val (headWidth, headHeight) = synchronized(tracker) {
            val width = tracker.headWidth.takeIf { it > 0f } ?: (subject.width * 0.4f)
            val height = tracker.headHeight.takeIf { it > 0f } ?: (subject.height * 0.4f)
            if (turn.isSideways && tracker.headHeight > 0f) height to width else width to height
        }
        // On somebody, the edge of a sleeve is not good enough. It has to be about the face.
        val isElsewhere = status.value.focus == FocusState.Failed || focused.isNotEmpty() && focused.none {
            // Close up, head and shoulders are larger than the picture, so only the head can tell what is beside them.
            if (eyes != null) abs(it.centerX - eyes.x) < it.width / 2 + headWidth * 0.4f && abs(it.centerY - eyes.y) < it.height / 2 + headHeight * 0.35f
            else abs(it.centerX - subject.centerX) < (it.width + subject.width) * 0.6f && abs(it.centerY - subject.centerY) < (it.height + subject.height) * 0.6f
        }
        if (!isElsewhere) focusTries = 0
        if (!isElsewhere) focusedElsewhereSince = 0L else if (focusedElsewhereSince == 0L) focusedElsewhereSince = now
        val isWrong = isElsewhere && now - focusedElsewhereSince > ELSEWHERE_MILLIS
        if (!mustFocus && !isWrong || !isSettled || now - seenSince < SEEN_MILLIS || now - lastFocusMillis < (if (focusTries < 3) FOCUS_PAUSE_MILLIS else FOCUS_GIVEN_UP_MILLIS) || !status.value.canTouchFocus) return
        val place = synchronized(tracker) { tracker.placeNow } ?: return
        mustFocus = false
        if (isWrong) focusTries++
        focusedElsewhereSince = 0L
        lastFocusMillis = now
        val inPicture = mutableTracking.value.turn.toPicture(Offset(place.x, place.y))
        Log.i("Follow", "Focus again at ${(inPicture.x * 100).toInt()} ${(inPicture.y * 100).toInt()} %, ${if (isWrong) "the camera says ${status.value.focus} and focused at ${focused.joinToString { "${it.kind} ${(it.centerX * 100).toInt()} ${(it.centerY * 100).toInt()}" }.take(90)}" else "they were gone"}")
        viewModelScope.launch { client.focusAt(inPicture.x.coerceIn(0f, 1f), inPicture.y.coerceIn(0f, 1f)) }
    }

    /** Finds the chosen subject by its looks, in the picture as the camera sends it. */
    private fun look(boxes: List<FocusBox>, small: TrackingPicture, picture: Bitmap): FocusBox? {
        if (mustStopLooking) {
            mustStopLooking = false
            visualTracker.stop()
        }
        val choice = newChoice
        if (choice == null && !visualTracker.isActive) return null
        visualTracker.isLocked = isSubjectLocked.value
        val faces = boxes.filter { it.kind == BoxKind.Face }
        val room = Framing(backgroundShift.x, backgroundShift.y)
        val bodies = freshBodies()
        val people = bodies?.let { found -> People(found.map { it.head }, foundPeople !== usedPeople, found.filter { it.hasFace }.mapTo(HashSet()) { it.head }) }
        usedPeople = foundPeople
        if (choice == null) return visualTracker.update(small, faces, room, people).also {
            visualTracker.note?.let { Log.i("Follow", it) }
            visualTracker.note = null
            // Whoever raised a hand was chosen before anybody was looked for.
            val target = it
            if (target != null && !visualTracker.isPerson && !isSurelyThing && SystemClock.elapsedRealtime() - chosenMillis < LATE_PERSON_MILLIS) {
                bodies?.firstOrNull { body -> body.isMeantBy(target.centerX, target.centerY) }?.let { body ->
                    visualTracker.becomePerson(small, body.head)
                    Log.i("Follow", "It is somebody")
                }
            }
        }
        newChoice = null
        chosenMillis = SystemClock.elapsedRealtime()
        val followed = mutableTracking.value.subject?.takeIf { visualTracker.isPerson }?.let { bodies?.minByOrNull { body -> abs(body.chest.centerX - it.centerX) + abs(body.chest.centerY - it.centerY) } }
        val body = bodies?.filter { it.isMeantBy(choice.x, choice.y, isFollowed = it === followed) }?.minByOrNull { abs(it.chest.centerX - choice.x) } ?: chosenFace?.let(Body::ofFace)
        // Where everybody is was known, and nobody was meant.
        isSurelyThing = body == null && !bodies.isNullOrEmpty()
        // Somebody, a face or a subject that the camera outlines there gives the right size. Otherwise a square has to do.
        val heads = bodies.orEmpty().map { it.head }
        val thing = if (body != null) null else synchronized(lazyThingFinder) { thingFinder.at(picture, choice.x, choice.y) }?.let { boxAround(it, choice.x, choice.y, heads) }
        val outline = body?.chest ?: thing ?: boxes.filter { it.kind != BoxKind.FocusPoint && it.height in 0.08f..0.7f }
            .filter { abs(it.centerX - choice.x) <= it.width / 2 && abs(it.centerY - choice.y) <= it.height / 2 }
            // The camera goes on outlining whoever it tracked before.
            .filter { box -> bodies.orEmpty().none { abs(it.head.centerX - box.centerX) < box.width / 2 && abs(it.head.centerY - box.centerY) < box.height / 2 } }
            .minByOrNull { it.width * it.height }
        Log.i("Follow", "Chosen for ${mutableTracking.value.source}: ${outline?.let { "${if (thing != null) "its outline" else it.kind.name}, ${(it.width * 100).toInt()} x ${(it.height * 100).toInt()} % of the picture" } ?: "a square"}${if (body != null) ", somebody" else ""}")
        if (outline != null) {
            visualTracker.start(small, outline.centerX, outline.centerY, outline.width, outline.height, body, isSurelyThing)
        } else {
            // Somebody's face right beside it would soon be all that is recognised.
            val hasHeadNear = heads.any { abs(it.centerX - choice.x) < (it.width + DEFAULT_SUBJECT) / 2 && abs(it.centerY - choice.y) < (it.height + DEFAULT_SUBJECT) / 2 }
            val size = if (hasHeadNear) SMALL_SUBJECT else DEFAULT_SUBJECT
            visualTracker.start(small, choice.x, choice.y, size * small.height / small.width, size, isThing = isSurelyThing)
        }
        return visualTracker.update(small, faces, room)
    }

    /** Small enough to track within a few milliseconds. */
    private fun Bitmap.forTracking(): TrackingPicture {
        val small = Bitmap.createScaledBitmap(this, 320, (320f * height / width).roundToInt(), true)
        // The same memory for every picture. Nothing keeps a picture beyond its turn.
        if (smallPixels.size != small.width * small.height) {
            smallPixels = IntArray(small.width * small.height)
            smallLight = FloatArray(smallPixels.size)
            smallColors = ByteArray(smallPixels.size)
        }
        small.getPixels(smallPixels, 0, small.width, 0, 0, small.width, small.height)
        val picture = TrackingPicture(small.width, small.height, smallLight, smallColors)
        if (small !== this) small.recycle()
        for (i in smallPixels.indices) {
            val red = smallPixels[i] shr 16 and 0xff
            val green = smallPixels[i] shr 8 and 0xff
            val blue = smallPixels[i] and 0xff
            smallLight[i] = red * 0.21f + green * 0.72f + blue * 0.07f
            smallColors[i] = colorGroup(red, green, blue)
        }
        return picture
    }

    private var smallPixels = IntArray(0)
    private var smallLight = FloatArray(0)
    private var smallColors = ByteArray(0)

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
        lastBoxes = frame.boxes
        val now = SystemClock.elapsedRealtime()
        if (options.isSaving && !mutableTracking.value.isOn && recorder.since.value == null && now - lastShownMillis < SAVING_MILLIS) return null
        lastShownMillis = now
        if (pace.isSlow(now) && (connection.value as? ConnectionState.Connected)?.capabilities?.isSlowWifi == true) tell(R.string.live_view_slow)
        val bitmap = BitmapFactory.decodeByteArray(frame.jpeg, 0, frame.jpeg.size) ?: return null
        updateTurn(frame.tilt)
        mutableIsPictureWide.value = (bitmap.width > bitmap.height) != mutableTracking.value.turn.isSideways
        mutablePictureSize.value = if (mutableTracking.value.turn.isSideways) bitmap.height to bitmap.width else bitmap.width to bitmap.height
        lastPicture = bitmap to mutableTracking.value.turn
        follow(frame.boxes, bitmap)
        watchForHand(frame.boxes, bitmap)
        val table = lutTable.value
        val needsPixels = options.run { zebra || peaking || histogram || falseColor || waveform || vectorscope || greenScreen } || table != null
        if (!needsPixels) {
            recorder.add(bitmap, mutableTracking.value.turn.quarters)
            return MonitorFrame(bitmap.asImageBitmap(), null, null, null, null, null, frame.boxes)
        }
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val analysis = analyzeFrame(pixels, bitmap.width, bitmap.height, options, table)
        fun picture(colors: IntArray, width: Int, height: Int) =
            Bitmap.createBitmap(colors, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
        val shown = analysis.recolored?.let { picture(it, bitmap.width, bitmap.height) } ?: bitmap.asImageBitmap()
        // With its LUT, but without marks and scopes, which are only for whoever is filming.
        recorder.add(shown.asAndroidBitmap(), mutableTracking.value.turn.quarters)
        return MonitorFrame(
            shown,
            analysis.marks?.let { picture(it, bitmap.width, bitmap.height) },
            analysis.histogram, analysis.colorHistogram,
            analysis.waveform?.let { picture(it, WAVE_WIDTH, WAVE_HEIGHT) },
            analysis.vectorscope?.let { picture(it, VECTOR_SIZE, VECTOR_SIZE) },
            frame.boxes,
        )
    }

    private val watchScreen by lazy {
        object : WatchScreen {
            override val following = combine(tracking, mutableShortcutRun, mutableWaitsForTap, mutableFocusMarks) { tracking, run, waits, marks ->
                WatchScreen.Following(tracking.isOn, tracking.isPaused, run?.takeIf { it.failure == null }?.shortcut?.name, waits, marks.size)
            }.distinctUntilChanged()
            override val pictures = liveView.map { it.picture.asAndroidBitmap() to mutableTracking.value.turn.quarters }
            override fun press(action: RemoteAction, isDown: Boolean) = this@CameraViewModel.press(action, isDown)
            override fun turn(pan: Float, tilt: Float) = steerGimbal(pan, tilt, WATCH_TURN_MILLIS)
            override fun autofocus() = focusAt(0.5f, 0.5f)
            override fun continueShortcut() = this@CameraViewModel.continueShortcut()
            override fun run(shortcut: Shortcut) = runShortcut(shortcut)
            override fun stopShortcut() = this@CameraViewModel.stopShortcut()
        }
    }

    init {
        // Here at the end, because it starts at once and needs everything above.
        repository.watch.screen.value = watchScreen
        waitForGimbal()
        viewModelScope.launch {
            val speed = repository.preferences.trackingSpeed.first()
            val framing = repository.preferences.framing.first()
            val isFree = repository.preferences.isFollowingFree.first()
            mutableTracking.update { it.copy(speed = speed, framing = framing, isFree = isFree) }
        }
        viewModelScope.launch { repository.overlay.load() }
        // The autofocus moved the lens without counting.
        viewModelScope.launch {
            client.status.map { it.canTurnFocus }.distinctUntilChanged().collect { canTurn ->
                if (canTurn) return@collect
                stopPulling()
                puller.forget()
                mutableFocusSpot.value = null
                mutableFocusMarks.value = emptyList()
            }
        }
        // The beeps come right after the recording and not into it.
        viewModelScope.launch {
            client.status.map { it.isRecording }.distinctUntilChanged().drop(1).collect { isOn -> feedback.give(if (isOn) Signal.RecordStart else Signal.RecordStop, isQuiet = isOn); recordAlong(isOn) }
        }
        viewModelScope.launch { client.status.map { it.endedByCamera }.distinctUntilChanged().drop(1).filter { it > 0 }.collect { tell(R.string.record_ended) } }
        viewModelScope.launch {
            // Somebody who is only hidden for a moment is not worth a beep.
            tracking.map { (it.isOn && !it.followsHand) to (it.subject != null) }.distinctUntilChanged().mapLatest { (follows, isSeen) ->
                if (follows && !isSeen) delay(LOST_SIGNAL_MILLIS)
                follows to isSeen
            }.distinctUntilChanged().collect { (follows, isSeen) ->
                if (follows && isSeen) signal(Signal.Found) else if (follows && wasFollowing) signal(Signal.Lost)
                wasFollowing = follows && isSeen
            }
        }
        viewModelScope.launch {
            tracking.map { it.isOn }.distinctUntilChanged().collectLatest { isOn ->
                synchronized(recentreWatch) { recentreWatch.reset() }
                if (isOn) gimbal.report.map { it.angles }.filterNotNull().distinctUntilChanged().collect { angles ->
                    if (tracking.value.isPaused) return@collect synchronized(recentreWatch) { recentreWatch.reset() }
                    if (!synchronized(recentreWatch) { recentreWatch.update(angles, SystemClock.elapsedRealtime()) }) return@collect
                    Log.i("Follow", "The gimbal was centred")
                    setTracking(false)
                    tell(R.string.follow_centred)
                }
            }
        }
        val unseen = repository.unseenLive
        viewModelScope.launch {
            // Decoding pictures that nobody uses would only cost battery.
            val isWorking = combine(tracking.map { it.isOn }, recorder.since) { follows, since -> follows || since != null }
            val isUsed = combine(tracking.map { it.isOn }, recorder.since, isRaisedHandOn, gimbalState) { follows, since, hand, gimbal -> follows || since != null || hand && gimbal == GimbalState.Ready }
            val use = combine(isUsed, isWorking) { used, working -> used to working }
            combine(repository.isVisible, leaveMode, unseen.isAllowed, mutableIsLiveViewShown, use) { isVisible, mode, isAllowed, isShown, (used, working) ->
                // Also in the other menus of the app, where nothing draws the live view.
                mode == LeaveMode.KeepGoing && isAllowed && if (isVisible) !isShown && working else isShown && used || working
            }.distinctUntilChanged().collectLatest { goesOn -> if (goesOn) unseen.run { onPicture -> liveView.collect { onPicture() } } }
        }
        viewModelScope.launch { repository.isVisible.filter { it }.collect { unseen.allow() } }
        viewModelScope.launch {
            unseen.isAllowed.filter { !it }.collect {
                setTracking(false)
                if (recorder.since.value != null) setLiveRecording(false)
            }
        }
        // A recording without pictures would stay open forever.
        viewModelScope.launch {
            client.state.filter { it !is ConnectionState.Connected && it !is ConnectionState.Reconnecting }
                .collect { if (recorder.since.value != null) setLiveRecording(false) }
        }
    }

    override fun onCleared() {
        repository.watch.screen.compareAndSet(watchScreen, null)
        recorder.stop()
        // Its memory is outside of what Android cleans up by itself. Not while it is looking at a picture.
        val looking = lookingForFaces
        if (lazyThingFinder.isInitialized()) CoroutineScope(Dispatchers.Default).launch { synchronized(lazyThingFinder) { thingFinder.close() } }
        if (lazyBodyFinder.isInitialized()) CoroutineScope(Dispatchers.Default).launch {
            looking?.join()
            bodyFinder.close()
        }
        val lookingForHand = lookingForHands
        if (lazyCloseFaceFinder.isInitialized()) CoroutineScope(Dispatchers.Default).launch {
            looking?.join()
            lookingForHand?.join()
            synchronized(lazyCloseFaceFinder) { lazyCloseFaceFinder.value.close() }
        }
    }

    val luts = repository.luts.files
    private val lutTable = monitor.map { it.lut }.distinctUntilChanged()
        .mapLatest { name -> name?.let { repository.luts.table(it) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private var wasFollowing = false
    private companion object {
        const val STICK_MILLIS = 40L
        const val PROBLEM_MILLIS = 5_000L
        const val RECORDING_BEGINS_MILLIS = 4_000L

        /** Messages that say that something did not work. They are shown longer, and so that nobody misses them. */
        val PROBLEMS = setOf(
            R.string.command_refused, R.string.follow_no_gimbal, R.string.gimbal_stuck_short, R.string.step_no_gimbal, R.string.hand_unavailable, R.string.hand_no_face,
            R.string.live_recording_failed, R.string.movement_nothing, R.string.onion_nothing, R.string.overlay_failed, R.string.phone_steer_impossible, R.string.record_ended, R.string.shortcut_series,
            R.string.gimbal_hindrance_off, R.string.gimbal_hindrance_asleep, R.string.gimbal_hindrance_calibrating, R.string.gimbal_hindrance_lost, R.string.gimbal_hindrance_shortcut,
            R.string.gimbal_hindrance_following, R.string.moves_not_filmed, R.string.moves_too_few,
        )

        /** Long enough to see whether it is sharp. */
        const val PREVIEW_LOOK_MILLIS = 700L

        /** The eyes belong a little above the middle. */
        const val PLACE_MILLIS = 6_000L
        const val PLACE_REACHED = 0.08f
        const val CARD_WARNING_MILLIS = 4_000L
        val FREE_MIDDLE = Framing(0.5f, 0.45f)

        /** For buttons that are either pressed or not. */
        const val KEY_SPEED = 0.35f
        const val MOST_FOCUS_TO_DO = 12
        const val SOMEBODY_MILLIS = 300L
        const val NOBODY_MILLIS = 2_000L
        const val MOVEMENT_END_MILLIS = 1_000L
        const val WATCH_TURN_MILLIS = 500L
        const val STEER_MILLIS = 30L

        /** The camera does not say when it is done in manual focus. */
        const val FOCUS_ON_SPOT_MILLIS = 1_200L
        const val PEACE_AGAIN_MILLIS = 3_000L
        const val CENTER_PAUSE_MILLIS = 400L
        const val CENTER_LEAST_MILLIS = 1_200L
        const val CENTER_MOST_MILLIS = 4_000L

        /** Degrees beside the middle that still count as the middle. */
        const val CENTERED = 3f
        const val CAPTURE_WAIT_MILLIS = 10_000L
        const val LOST_SIGNAL_MILLIS = 1_200L

        /** Height of a tapped subject compared to the picture, when the camera does not outline it. */
        const val DEFAULT_SUBJECT = 0.25f
        const val SMALL_SUBJECT = 0.14f

        /** Gone for longer than this, the camera has probably focused on something else. */
        const val REFOCUS_MILLIS = 700L
        const val FOCUS_BEGIN_MILLIS = 300L
        const val FOCUS_RESULT_MILLIS = 2_500L
        const val ELSEWHERE_MILLIS = 1_000L
        const val SEEN_MILLIS = 300L
        const val FOCUS_PAUSE_MILLIS = 2_000L
        const val FOCUS_GIVEN_UP_MILLIS = 10_000L
        const val PEOPLE_INTERVAL_MILLIS = 80L
        const val PEOPLE_CALM_MILLIS = 200L

        /** Part of the height of the picture that a face fills when somebody is too close for the rest of them. */
        const val CLOSE_UP = 0.18f
        const val PEOPLE_HOT_MILLIS = 300L
        const val PEOPLE_FRESH_MILLIS = 500L
        const val LATE_PERSON_MILLIS = 1_500L
        const val SHOWN_MILLIS = 300L
        const val FACE_FRESH_MILLIS = 350L

        /** The stream waits this long for whoever wants it next. */
        const val LEAVE_MILLIS = 1_000L
        /** About ten pictures a second. */
        const val SAVING_MILLIS = 95L
        const val HAND_INTERVAL_MILLIS = 250L

        /** Finding people needs the phone more while somebody is followed. */
        const val HAND_FOLLOWING_MILLIS = 300L
        const val HAND_STEERING_MILLIS = 60L
        const val HAND_GONE_MILLIS = 300L
        const val HAND_AT_EDGE_MILLIS = 900L

        /** Until then, the picture still shows what was before. */
        const val COMPOSE_LEAST_MILLIS = 1_100L
        const val COMPOSE_MOST_MILLIS = 2_500L
        const val COMPOSE_GIVE_UP_MILLIS = 6_000L
        const val TURNED_BY_HAND_MILLIS = 400L
        const val UNCLEAR_HAND_MILLIS = 300L
        const val PALM_WAIT_MILLIS = 700L

        /** Pictures a second. */
        const val LOWERED_SPEED = 1.4f

        /** For how long somebody is looked for after a peace sign. */
        const val WANTED_MILLIS = 5_000L
        const val HANDS_ALONE = 4
        const val HAND_HINT_MILLIS = 10_000L
        const val FACE_MEMORY_MILLIS = 1_000L
    }
}
