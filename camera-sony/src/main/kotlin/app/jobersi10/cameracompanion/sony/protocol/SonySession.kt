package app.jobersi10.cameracompanion.sony.protocol

import app.jobersi10.cameracompanion.core.CameraCapabilities
import app.jobersi10.cameracompanion.core.CameraException
import app.jobersi10.cameracompanion.core.CameraFailure
import app.jobersi10.cameracompanion.core.CameraFile
import app.jobersi10.cameracompanion.core.CameraShot
import app.jobersi10.cameracompanion.core.CameraStatus
import app.jobersi10.cameracompanion.core.CaptureResult
import app.jobersi10.cameracompanion.core.FocusState
import app.jobersi10.cameracompanion.core.LiveViewFrame
import app.jobersi10.cameracompanion.core.LutResult
import app.jobersi10.cameracompanion.core.LutSlot
import app.jobersi10.cameracompanion.core.OptionSymbol
import app.jobersi10.cameracompanion.core.SettingKind
import app.jobersi10.cameracompanion.core.SettingOption
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal object Operation {
    const val GET_DEVICE_INFO = 0x1001
    const val OPEN_SESSION = 0x1002
    const val CLOSE_SESSION = 0x1003
    const val GET_OBJECT = 0x1009
    const val SDIO_CONNECT = 0x9201
    const val GET_EXTENDED_DEVICE_INFO = 0x9202
    const val CONTROL_DEVICE = 0x9207
    const val GET_ALL_PROPERTIES = 0x9209
    const val SDIO_OPEN_SESSION = 0x9210
    const val GET_VENDOR_VERSION = 0x9216
    const val SET_PROPERTY = 0x9205
    const val GET_DISPLAY_NAMES = 0x9215
    const val UPLOAD = 0x921a
    const val USE_UPLOAD = 0x921b
    const val GET_DESCRIPTION_FILE = 0x923a
    const val DELETE_OBJECT = 0x100b
    const val GET_CAPTURE_DATES = 0x923b
    const val GET_CONTENTS_LIST = 0x923c
    const val GET_CONTENT_DATA = 0x923d
    const val GET_COMPRESSED_CONTENT = 0x923e
    const val GET_CHOSEN_CONTENTS = 0x923f
}

private object Control {
    const val HALF_PRESS = 0xd2c1
    const val FULL_PRESS = 0xd2c2
    const val RECORD = 0xd2c8
    const val ZOOM = 0xd2dd
    const val FOCUS_STEP = 0xd2d1
    const val TOUCH_FOCUS = 0xd2e4
    const val CANCEL_TOUCH_FOCUS = 0xd2e5
    const val WIFI_POWER_OFF = 0xd2e8

    /** The first reserves the card for a transfer that was started on the camera, the second begins and ends it. */
    const val CHOSEN_TRANSFER_ENABLE = 0xd30f
    const val CHOSEN_TRANSFER = 0xd310
    const val CANCEL_CHOSEN_TRANSFER = 0xd311
    const val WIFI_DIRECT_OFF = 0xd308
    const val POSTVIEW_ENABLE = 0xd312
    const val LIVE_VIEW_ENABLE = 0xd313
}

private object EventCode {
    const val CAPTURE_COMPLETE = 0x400d
    const val SONY_CAPTURE_COMPLETE = 0xc206
    const val PROPERTIES_CHANGED = 0xc203
    const val UPLOAD_RESULT = 0xc214
    const val CHOSEN_TRANSFER_CHANGED = 0xc235
    const val NAMES_CHANGED = 0xc20f
}

/** Manual focus, and the one that can be corrected by hand. */
private val MANUAL_MODES = setOf(MANUAL_FOCUS, 0x8006L)

private val NAMED = SettingKind.entries.mapNotNullTo(HashSet()) { it.property } + Property.ABOUT_LENS + listOf(
    Property.FOCUS_INDICATION, Property.RECORDING_SECONDS, Property.PHOTOS_LEFT, Property.VIDEO_SECONDS_LEFT, Property.CARD_UPDATE_TIME, Property.HEAT, Property.BATTERY_PERCENT, Property.RECORDING_STATE,
)

/** An initialised Sony remote-shooting session on top of [connection]. */
internal class SonySession private constructor(
    private val connection: PtpConnection,
    /** Null at a cable, where nothing is fetched over HTTP. */
    private val cameraHost: String?,
    private val operations: Set<Int>,
    private val extended: ExtendedDeviceInfo,
    private val vendorVersion: Int,
    private val isCombinedSession: Boolean,
    private val descriptionLiveViewUrl: String?,
    private val openStream: (url: String) -> InputStream,
    private val halfPressMillis: Long,
    private val model: String?,
) {
    private val captureLock = Mutex()

    /** Held while live view runs. Card access waits for it, since Sony's own app never mixes the two. */
    private val liveViewLock = Mutex()

    @Volatile
    private var properties = emptyMap<Int, SonyProperty>()
    private val mutableStatus = MutableStateFlow(CameraStatus())
    val status = mutableStatus.asStateFlow()

    private val mutableCardChanges =
        MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** The card's own update time is the main signal. Finished photos cover cameras that lack it. */
    val cardChanges: Flow<Unit> = merge(
        mutableCardChanges,
        connection.events
            .filter { it.code == EventCode.CAPTURE_COMPLETE || it.code == EventCode.SONY_CAPTURE_COMPLETE }
            .map { },
    )

    @Volatile
    private var hasTakenModeDial = false
    private val isCable get() = cameraHost == null

    private val library = SonyLibrary { operation, parameters -> connection.transact(operation, *parameters) }

    val closed get() = connection.closed

    val capabilities = CameraCapabilities(
        canCapture = supportsControl(Control.HALF_PRESS) && supportsControl(Control.FULL_PRESS),
        canLiveView = isCable && Operation.GET_OBJECT in operations || (descriptionLiveViewUrl != null || supportsProperty(Property.LIVE_VIEW_URL)) &&
            (!isCombinedSession || supportsControl(Control.LIVE_VIEW_ENABLE)),
        canRecord = supportsControl(Control.RECORD),
        canImport = isCombinedSession && operations.containsAll(
            listOf(Operation.GET_CAPTURE_DATES, Operation.GET_CONTENTS_LIST, Operation.GET_CONTENT_DATA),
        ),
        canDelete = Operation.DELETE_OBJECT in operations,
        model = model,
    )

    val offered get() = (extended.properties + extended.controls).sorted().joinToString(" ") { it.toString(16) }

    /** What the camera says about its lens and the zoom, for finding out which models tell the focal length. */
    val lens get() = Property.ABOUT_LENS.mapNotNull { code -> properties[code]?.number?.let { "${code.toString(16)}=$it" } }.joinToString(" ")

    /**
     * Numbers whose meaning nobody knows yet, for the log on the phone. What changes at the very moment the camera shows a
     * warning tells which one it is. Only small ones, because nothing that says something about a person is that short.
     */
    val unnamed: Map<Int, Long> get() = properties.filterKeys { it !in NAMED }.mapNotNull { (code, property) -> property.number?.takeIf { it in 0..0xffff }?.let { code to it } }.toMap()

    private fun supportsControl(code: Int) = Operation.CONTROL_DEVICE in operations && code in extended.controls
    private fun supportsProperty(code: Int) = Operation.GET_ALL_PROPERTIES in operations && code in extended.properties

    /** Newer cameras expect an extra flag parameter on control and property operations. */
    private val usesExtendedFlag = vendorVersion >= EXTENDED_FLAG_VERSION

    private suspend fun control(code: Int, down: Boolean, timeoutMillis: Int = 5_000): PtpResponse =
        send(Operation.CONTROL_DEVICE, code, byteArrayOf(if (down) 2 else 1, 0), timeoutMillis)

    private suspend fun send(operation: Int, code: Int, value: ByteArray, timeoutMillis: Int = 5_000): PtpResponse =
        if (usesExtendedFlag) {
            connection.transact(operation, code, 1, dataOut = value, timeoutMillis = timeoutMillis)
        } else {
            connection.transact(operation, code, dataOut = value, timeoutMillis = timeoutMillis)
        }

    private suspend fun refreshProperties(onlyChanged: Boolean) {
        if (Operation.GET_ALL_PROPERTIES !in operations) return
        val scope = if (onlyChanged) 1 else 0
        val reply = if (usesExtendedFlag) {
            connection.transact(Operation.GET_ALL_PROPERTIES, scope, 1)
        } else {
            connection.transact(Operation.GET_ALL_PROPERTIES, scope)
        }
        val fresh = parseProperties(reply.data?.takeIf { reply.isOk } ?: return, extended.controls)
        val previousCardUpdate = properties[Property.CARD_UPDATE_TIME]?.number
        properties = if (onlyChanged) properties + fresh else fresh
        val cardUpdate = properties[Property.CARD_UPDATE_TIME]?.number
        if (previousCardUpdate != null && cardUpdate != previousCardUpdate) mutableCardChanges.tryEmit(Unit)
        mutableStatus.value = currentStatus()
    }

    private var lutNames = emptyMap<Long, String>()
    private var lookNames = emptyMap<Long, String>()

    private fun currentStatus() =
        properties.toStatus(lookNames).copy(luts = lutStatus(properties[Property.LOOK], lutNames, canImportLuts()), chosenRound = chosenRound,
            canTurnFocus = supportsControl(Control.FOCUS_STEP) && properties[Property.FOCUS_MODE]?.number in MANUAL_MODES)

    private fun canImportLuts() = Operation.UPLOAD in operations && Operation.USE_UPLOAD in operations &&
        listOf(Property.LOOK_IMPORT_VERSION, Property.MAX_UPLOAD_BYTES).all { properties[it]?.isEnabled == true }

    /** Only decoration, so a camera that sends something unexpected must not end the connection. */
    private suspend fun refreshNames() {
        if (Operation.GET_DISPLAY_NAMES !in operations || (Property.LOOK !in properties && Property.CREATIVE_LOOK !in properties)) return
        val reply = connection.transact(Operation.GET_DISPLAY_NAMES, ALL_NAMES)
        val data = reply.data?.takeIf { reply.isOk } ?: return
        try {
            lutNames = parseDisplayNames(data, LUT_NAMES)
            lookNames = parseDisplayNames(data, CREATIVE_LOOK_NAMES)
        } catch (_: IOException) {
            return
        }
        mutableStatus.value = currentStatus()
    }

    suspend fun importLut(index: Int, fileName: String, content: ByteArray): LutResult {
        if (!canImportLuts() || index !in 1..USER_SLOTS) return LutResult.Refused
        val version = properties[Property.LOOK_IMPORT_VERSION]?.number?.toInt() ?: return LutResult.Refused
        val upload = lutUpload(version, fileName, content)
        val limit = minOf(properties[Property.MAX_UPLOAD_BYTES]?.number ?: 0, MAX_UPLOAD)
        if (upload.size > limit) return LutResult.TooLarge
        return coroutineScope {
            val outcome = async(start = CoroutineStart.UNDISPATCHED) {
                connection.events.first { it.code == EventCode.UPLOAD_RESULT && it.parameters.getOrNull(1) == LUT_IMPORT }
            }
            try {
                val isSent = connection.transact(Operation.UPLOAD, CUBE_FILE, dataOut = upload, timeoutMillis = 60_000).isOk &&
                    connection.transact(Operation.USE_UPLOAD, LUT_IMPORT, dataOut = lutDestination(version, index)).isOk
                if (!isSent) return@coroutineScope LutResult.Refused
                when (withTimeoutOrNull(UPLOAD_RESULT_MILLIS) { outcome.await() }?.parameters?.first()) {
                    null -> LutResult.NoAnswer
                    1 -> LutResult.Done
                    3 -> LutResult.BadName
                    4 -> LutResult.Busy
                    else -> LutResult.Refused
                }
            } finally {
                outcome.cancel()
            }
        }.also { if (it == LutResult.Done) refreshNames() }
    }

    suspend fun selectLut(slot: LutSlot): Boolean {
        val look = properties[Property.LOOK]?.takeIf { it.isWritable } ?: return false
        val value = slot.value?.takeIf { it in look.options } ?: return false
        return send(Operation.SET_PROPERTY, Property.LOOK, look.encode(value)).isOk
    }

    /** Keeps [status] current until cancelled or disconnected. */
    suspend fun watchStatus(): Unit = coroutineScope {
        val changes = Channel<Unit>(Channel.CONFLATED)
        launch(start = CoroutineStart.UNDISPATCHED) {
            connection.events.collect { if (it.code == EventCode.PROPERTIES_CHANGED) changes.trySend(Unit) }
        }
        launch { connection.events.filter { it.code == EventCode.NAMES_CHANGED }.collect { refreshNames() } }
        launch {
            connection.events.filter { it.code == EventCode.CHOSEN_TRANSFER_CHANGED && it.parameters.firstOrNull() == STARTED_ON_CAMERA && !isTakingChosen }.collect {
                chosenRound++
                changes.trySend(Unit)
            }
        }
        refreshProperties(onlyChanged = false)
        refreshNames()
        for (change in changes) refreshProperties(onlyChanged = true)
    }

    suspend fun change(kind: SettingKind, option: SettingOption): Boolean {
        val code = kind.property ?: return false
        val property = properties[code]?.takeIf { it.isWritable } ?: return false
        if (option.value !in property.options) return false
        val isAccepted = send(Operation.SET_PROPERTY, code, property.encode(option.value)).isOk
        if (isAccepted && kind == SettingKind.ModeControl) hasTakenModeDial = option.value != DIAL_DECIDES
        return isAccepted
    }

    /** Without this, the camera would keep ignoring its own mode dial after the phone has left. */
    private suspend fun returnModeDial() {
        val property = properties[Property.MODE_CONTROL]
        if (hasTakenModeDial && property != null) {
            send(Operation.SET_PROPERTY, Property.MODE_CONTROL, property.encode(DIAL_DECIDES), timeoutMillis = 2_000)
        }
    }

    /** The camera maps touches onto a 640 by 480 grid, whatever the shape of its picture. */
    suspend fun focusAt(x: Float, y: Float): Boolean {
        if (!supportsControl(Control.TOUCH_FOCUS)) return false
        val column = (x * 640).toInt().coerceIn(0, 639)
        val row = (y * 480).toInt().coerceIn(0, 479)
        val point = littleEndian(4) { putInt((column shl 16) or row) }
        return send(Operation.CONTROL_DEVICE, Control.TOUCH_FOCUS, point).isOk
    }

    suspend fun cancelFocus() {
        if (supportsControl(Control.CANCEL_TOUCH_FOCUS)) pressAndRelease(Control.CANCEL_TOUCH_FOCUS)
    }

    /** The camera has a single record button, so this only presses it when that changes something. */
    suspend fun setRecording(isRecording: Boolean): Boolean {
        if (!supportsControl(Control.RECORD)) return false
        if (status.value.isRecording == isRecording) return true
        return pressAndRelease(Control.RECORD)
    }

    /** The camera knows seven sizes of steps each way. Two are enough, and make the way back countable. */
    suspend fun turnFocus(step: Int): Boolean {
        if (!status.value.canTurnFocus || step == 0) return false
        val size = (if (abs(step) > 1) LARGE_FOCUS_STEP else 1) * step.sign
        return withContext(NonCancellable) { send(Operation.CONTROL_DEVICE, Control.FOCUS_STEP, byteArrayOf(size.toByte(), (size shr 8).toByte())).isOk }
    }

    /** Stopping is always sent, so that a lens never runs on by itself. */
    suspend fun zoom(direction: Int): Boolean {
        if (!supportsControl(Control.ZOOM)) return false
        if (direction != 0 && status.value.zoom == null) return false
        return withContext(NonCancellable) { send(Operation.CONTROL_DEVICE, Control.ZOOM, byteArrayOf(direction.coerceIn(-1, 1).toByte())).isOk }
    }

    private suspend fun pressAndRelease(code: Int): Boolean = withContext(NonCancellable) {
        try {
            control(code, down = true).isOk
        } finally {
            control(code, down = false)
        }
    }

    val videoFiles: Set<String> get() = library.videoFiles

    fun shots(): Flow<List<CameraShot>> = flow {
        awaitLiveViewEnd()
        emitAll(library.shots())
    }

    suspend fun thumbnail(file: CameraFile, isLarge: Boolean): ByteArray? {
        awaitLiveViewEnd()
        return library.thumbnail(file, isLarge)
    }

    suspend fun download(file: CameraFile, offset: Long, write: suspend (ByteArray) -> Unit) {
        awaitLiveViewEnd()
        library.download(file, offset, write)
    }

    /** Goes up whenever photos are sent on the camera again. */
    @Volatile
    private var chosenRound = 0

    @Volatile
    private var isTakingChosen = false
    private var taken = HashSet<Long>()
    private var takenAt = 0L

    private suspend fun chosenContents(log: (String) -> Unit): ChosenContents? {
        val reply = connection.transact(Operation.GET_CHOSEN_CONTENTS)
        if (!reply.isOk) log("No list of chosen photos: ${reply.code.toString(16)}")
        return reply.data?.takeIf { reply.isOk }?.let(::parseChosenContents)
    }

    /** See [app.jobersi10.cameracompanion.core.CameraClient.takeChosenPhotos]. */
    suspend fun takeChosenPhotos(log: (String) -> Unit, receive: suspend (List<CameraFile>) -> Boolean): Boolean {
        if (Operation.GET_CHOSEN_CONTENTS !in operations || !supportsControl(Control.CHOSEN_TRANSFER_ENABLE) || !supportsControl(Control.CHOSEN_TRANSFER)) return false
        awaitLiveViewEnd()
        var hasBegun = false
        isTakingChosen = true
        try {
            if (!control(Control.CHOSEN_TRANSFER_ENABLE, down = true).isOk) return false.also { log("The camera does not want to send now") }
            // The list is there once the card is reserved. Cameras that never say so may still have it.
            withTimeoutOrNull(RESERVE_MILLIS) {
                while (properties[Property.CHOSEN_TRANSFER_STATE]?.number != RESERVED) {
                    delay(100)
                    refreshProperties(onlyChanged = true)
                }
            } ?: log("The camera did not say that it is ready to send")
            val list = chosenContents(log) ?: return false
            // The camera may tell of the same choice twice. Sending a photo once more makes a new list.
            val files = list.files.filterNot { list.madeAt == takenAt && it.id in taken }
            log("${files.size} files were chosen on the camera")
            if (files.isEmpty()) return false
            taken = files.mapTo(HashSet()) { it.id }
            takenAt = list.madeAt
            return coroutineScope {
                val parts = mutableListOf<Deferred<Boolean>>()
                // More can be chosen while the first ones are on their way.
                suspend fun added() = chosenContents(log)?.also { takenAt = it.madeAt }?.files.orEmpty().filter { taken.add(it.id) }
                fun take(part: List<CameraFile>) {
                    parts += async { receive(part) }
                }
                val stopped = CompletableDeferred<Unit>()
                val watching = launch(start = CoroutineStart.UNDISPATCHED) {
                    connection.events.filter { it.code == EventCode.CHOSEN_TRANSFER_CHANGED }.collect { event ->
                        when (event.parameters.firstOrNull()) {
                            STARTED_ON_CAMERA -> added().takeIf { it.isNotEmpty() }?.let {
                                log("${it.size} more files were chosen")
                                take(it)
                            }
                            STOPPED_ON_CAMERA -> {
                                log("The camera has stopped")
                                stopped.complete(Unit)
                                parts.forEach { it.cancel() }
                            }
                            else -> log("The camera says ${event.parameters}")
                        }
                    }
                }
                hasBegun = true
                control(Control.CHOSEN_TRANSFER, down = true)
                take(files)
                var isComplete = false
                while (!stopped.isCompleted) {
                    parts.firstOrNull { it.isActive }?.let {
                        it.join()
                        continue
                    }
                    isComplete = parts.none { it.isCancelled } && parts.awaitAll().all { it }
                    // The last ones may have been added just before the end.
                    val more = if (isComplete) added() else emptyList()
                    if (more.isEmpty()) break
                    take(more)
                }
                if (!stopped.isCompleted && !isComplete && supportsControl(Control.CANCEL_CHOSEN_TRANSFER)) {
                    log("Stopped on the phone: ${send(Operation.CONTROL_DEVICE, Control.CANCEL_CHOSEN_TRANSFER, byteArrayOf(0, 0)).code.toString(16)}")
                    // The camera says that it has stopped before the rest may be closed.
                    withTimeoutOrNull(CANCEL_MILLIS) { stopped.await() }
                }
                watching.cancel()
                isComplete && !stopped.isCompleted
            }
        } finally {
            isTakingChosen = false
            // Whatever happened, the camera must not wait for this phone any longer.
            withContext(NonCancellable) {
                try {
                    val ended = if (hasBegun) control(Control.CHOSEN_TRANSFER, down = false).code else null
                    val released = control(Control.CHOSEN_TRANSFER_ENABLE, down = false).code
                    log("The transfer has ended: ${ended?.toString(16)} ${released.toString(16)}")
                } catch (_: IOException) {
                }
            }
        }
    }

    private suspend fun awaitLiveViewEnd() = liveViewLock.withLock { }

    /**
     * What it means when the camera confirms no photo. Without a card it fires but never confirms one, and while it is
     * set to film it takes none, so there is no point in waiting long for it.
     */
    private fun resultWithoutPhoto() = when {
        status.value.isCardReady == false -> CaptureResult.NotSaved
        status.value.settings.firstOrNull { it.kind == SettingKind.ExposureMode }?.current?.symbol in FILMING -> CaptureResult.MovieMode
        else -> CaptureResult.Uncertain
    }

    suspend fun capture(): CaptureResult {
        if (!capabilities.canCapture || !captureLock.tryLock()) return CaptureResult.Rejected
        try {
            return coroutineScope {
                val confirmation = async(start = CoroutineStart.UNDISPATCHED) {
                    connection.events.first {
                        it.code == EventCode.CAPTURE_COMPLETE || it.code == EventCode.SONY_CAPTURE_COMPLETE
                    }
                }
                val without = resultWithoutPhoto()
                val timeout = if (without == CaptureResult.Uncertain) CAPTURE_TIMEOUT_MILLIS else NO_PHOTO_TIMEOUT_MILLIS
                val result = when (pressShutter()) {
                    true -> when {
                        withTimeoutOrNull(timeout) { confirmation.await() } != null -> CaptureResult.Captured
                        else -> without
                    }

                    false -> CaptureResult.Rejected
                    null -> CaptureResult.Uncertain
                }
                confirmation.cancel()
                result
            }
        } finally {
            captureLock.unlock()
        }
    }

    /**
     * Follows a finger on the shutter. [awaitRelease] returns once it lifts, and says whether to go on.
     * A burst runs until then. Otherwise the camera only focuses, and takes the photo afterwards.
     */
    suspend fun captureHeld(isBurst: Boolean, awaitRelease: suspend () -> Boolean): CaptureResult {
        if (!capabilities.canCapture || !captureLock.tryLock()) return CaptureResult.Rejected
        var isFullyPressed = false
        try {
            return coroutineScope {
                val confirmation = async(start = CoroutineStart.UNDISPATCHED) {
                    connection.events.first {
                        it.code == EventCode.CAPTURE_COMPLETE || it.code == EventCode.SONY_CAPTURE_COMPLETE
                    }
                }
                try {
                    if (!control(Control.HALF_PRESS, down = true, timeoutMillis = 15_000).isOk) return@coroutineScope CaptureResult.Rejected
                    if (isBurst) {
                        delay(halfPressMillis)
                        if (properties.usesAutofocus()) awaitFocus()
                    }
                    // A finger that never lifts, such as after a crash of the screen, must not hold the shutter forever.
                    var goesOn = if (isBurst) true else withTimeoutOrNull(HOLD_LIMIT_MILLIS) { awaitRelease() } ?: false
                    if (goesOn) {
                        isFullyPressed = true
                        goesOn = control(Control.FULL_PRESS, down = true, timeoutMillis = 15_000).isOk
                        if (isBurst && goesOn) withTimeoutOrNull(HOLD_LIMIT_MILLIS) { awaitRelease() }
                    }
                    if (!goesOn) {
                        confirmation.cancel()
                        return@coroutineScope if (isFullyPressed) CaptureResult.Rejected else CaptureResult.Cancelled
                    }
                } finally {
                    withContext(NonCancellable) {
                        if (isFullyPressed) control(Control.FULL_PRESS, down = false)
                        control(Control.HALF_PRESS, down = false)
                    }
                    if (!isFullyPressed) confirmation.cancel()
                }
                val without = resultWithoutPhoto()
                val timeout = if (without == CaptureResult.Uncertain) CAPTURE_TIMEOUT_MILLIS else NO_PHOTO_TIMEOUT_MILLIS
                val isConfirmed = withTimeoutOrNull(timeout) { confirmation.await() } != null
                confirmation.cancel()
                if (isConfirmed) CaptureResult.Captured else without
            }
        } catch (_: IOException) {
            return if (isFullyPressed) CaptureResult.Uncertain else CaptureResult.Rejected
        } finally {
            captureLock.unlock()
        }
    }

    /** Returns null when the outcome is unknown. Buttons are always released, even if cancelled. */
    private suspend fun pressShutter(): Boolean? {
        var fullPressSent = false
        return try {
            try {
                if (!control(Control.HALF_PRESS, down = true, timeoutMillis = 15_000).isOk) return false
                delay(halfPressMillis)
                if (properties.usesAutofocus()) awaitFocus()
                fullPressSent = true
                control(Control.FULL_PRESS, down = true, timeoutMillis = 15_000).isOk
            } finally {
                withContext(NonCancellable) {
                    if (fullPressSent) control(Control.FULL_PRESS, down = false)
                    control(Control.HALF_PRESS, down = false)
                }
            }
        } catch (_: IOException) {
            null
        }
    }

    /** Gives autofocus a moment to settle. The camera decides for itself whether to fire without it. */
    private suspend fun awaitFocus() {
        withTimeoutOrNull(FOCUS_TIMEOUT_MILLIS) {
            status.first { it.focus == FocusState.Focused || it.focus == FocusState.Failed }
        }
    }

    fun liveView(): Flow<LiveViewFrame> = flow {
        liveViewLock.withLock {
            try {
                emitAll(if (isCable) framesByCable() else frames())
            } finally {
                withContext(NonCancellable) { disableLiveView() }
            }
        }
    }.buffer(1, BufferOverflow.DROP_OLDEST)

    private fun frames(): Flow<LiveViewFrame> = callbackFlow {
        val stream = AtomicReference<InputStream?>()
        launch(Dispatchers.IO) {
            try {
                openWithRetry(enableLiveView()).use { opened ->
                    stream.set(opened)
                    val reader = LiveViewReader(opened)
                    while (true) send(reader.next())
                }
            } catch (error: IOException) {
                close(error)
            }
        }
        launch {
            connection.closed.await()
            close()
        }
        // Closing the stream is what unblocks a reader waiting on the socket.
        awaitClose { stream.get()?.close() }
    }

    /** At a cable, the picture is an object with a fixed number, which is fetched again and again. */
    private fun framesByCable(): Flow<LiveViewFrame> = flow {
        var misses = 0
        while (!connection.closed.isCompleted) {
            val data = connection.transact(Operation.GET_OBJECT, LIVE_VIEW_OBJECT).takeIf { it.isOk }?.data
            val frame = data?.let(::cableFrame)
            if (frame == null) {
                // The camera refuses while it takes a photo, and before its first picture is ready.
                if (++misses > MOST_MISSES) throw IOException("The camera sends no live view")
                delay(100)
            } else {
                misses = 0
                emit(frame)
                // Leaves room for everything else that goes over the same cable.
                delay(5)
            }
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun enableLiveView(): String {
        if (descriptionLiveViewUrl == null && Property.LIVE_VIEW_URL !in properties) refreshProperties(onlyChanged = false)
        val url = descriptionLiveViewUrl
            ?: properties[Property.LIVE_VIEW_URL]?.text?.takeIf { isCameraUrl(it, cameraHost.orEmpty()) }
            ?: throw IOException("Camera offers no live view address")
        if (isCombinedSession) {
            if (supportsControl(Control.POSTVIEW_ENABLE)) control(Control.POSTVIEW_ENABLE, down = true)
            if (!control(Control.LIVE_VIEW_ENABLE, down = true).isOk) throw IOException("Live view was refused")
        }
        return url
    }

    private suspend fun disableLiveView() {
        if (!isCombinedSession || connection.closed.isCompleted) return
        try {
            control(Control.LIVE_VIEW_ENABLE, down = false)
            if (supportsControl(Control.POSTVIEW_ENABLE)) control(Control.POSTVIEW_ENABLE, down = false)
        } catch (_: IOException) {
        }
    }

    private suspend fun openWithRetry(url: String): InputStream {
        repeat(LIVE_VIEW_OPEN_ATTEMPTS - 1) {
            try {
                return openStream(url)
            } catch (_: IOException) {
                delay(500)
            }
        }
        return openStream(url)
    }

    /** Ends the session politely. [turnOffWifi] saves the camera's battery when the user is done. */
    suspend fun close(turnOffWifi: Boolean) = withContext(NonCancellable) {
        try {
            if (!connection.closed.isCompleted) {
                returnModeDial()
                if (turnOffWifi) requestWifiOff()
                connection.transact(Operation.CLOSE_SESSION, timeoutMillis = 2_000)
            }
        } catch (_: IOException) {
        } finally {
            connection.close()
        }
    }

    private suspend fun requestWifiOff() {
        val options = listOf(
            Control.WIFI_DIRECT_OFF to Property.WIFI_DIRECT_OFF_AVAILABLE,
            Control.WIFI_POWER_OFF to Property.WIFI_POWER_OFF_AVAILABLE,
        ).filter { (control, property) -> supportsControl(control) && supportsProperty(property) }
        if (options.isEmpty()) return
        refreshProperties(onlyChanged = false)
        val control = options.firstOrNull { (_, property) -> properties.isAvailable(property) == true }?.first ?: return
        control(control, down = true, timeoutMillis = 2_000)
        control(control, down = false, timeoutMillis = 2_000)
    }

    companion object {
        private const val EXTENDED_FLAG_VERSION = 310
        private val FILMING = listOf(OptionSymbol.Movie, OptionSymbol.SlowMotion, OptionSymbol.Interval)
        private const val CAPTURE_TIMEOUT_MILLIS = 35_000L
        private const val NO_PHOTO_TIMEOUT_MILLIS = 3_000L
        private const val FOCUS_TIMEOUT_MILLIS = 1_500L
        private const val LIVE_VIEW_OPEN_ATTEMPTS = 4
        private const val DESCRIPTION_FILE = 1
        private const val LARGE_FOCUS_STEP = 4
        private const val LIVE_VIEW_OBJECT = 0xffffc002.toInt()
        private const val MOST_MISSES = 80
        private const val HOLD_LIMIT_MILLIS = 60_000L
        private const val MAX_UPLOAD = 4L * 1024 * 1024
        private const val UPLOAD_RESULT_MILLIS = 30_000L
        private const val RESERVE_MILLIS = 5_000L
        private const val CANCEL_MILLIS = 2_000L
        private const val RESERVED = 2L
        private const val STARTED_ON_CAMERA = 1
        private const val STOPPED_ON_CAMERA = 2
        private const val DIGITAL_IMAGING_FILE = 2

        /** The camera only accepts Sony operations after this exact sequence. */
        suspend fun open(
            connection: PtpConnection,
            cameraHost: String?,
            openStream: (url: String) -> InputStream = { throw IOException("Not over a cable") },
            halfPressMillis: Long = 500,
        ): SonySession {
            val deviceInfo = connection.require(Operation.GET_DEVICE_INFO)
            val operations = parseSupportedOperations(deviceInfo.requireData())
            val model = parseModel(deviceInfo.requireData())
            if (Operation.SDIO_CONNECT !in operations || Operation.GET_EXTENDED_DEVICE_INFO !in operations) {
                throw CameraException(CameraFailure.Unsupported, "Not a Sony remote-control camera")
            }

            var liveViewUrl: String? = null
            var isCombined = false
            if (cameraHost != null && Operation.GET_DESCRIPTION_FILE in operations) {
                val description = connection.require(Operation.GET_DESCRIPTION_FILE, DESCRIPTION_FILE).requireData()
                liveViewUrl = xmlValue(description, "X_ScalarWebAPI_LiveView_URL")
                    ?.takeIf { isCameraUrl(it, cameraHost.orEmpty()) }
                val imaging = connection.require(Operation.GET_DESCRIPTION_FILE, DIGITAL_IMAGING_FILE).requireData()
                val serverVersion = xmlValue(imaging, "X_ServerVersion")?.substringBefore('.')?.toIntOrNull() ?: 0
                isCombined = serverVersion >= 4
            }

            if (isCombined) {
                connection.require(Operation.SDIO_OPEN_SESSION, 1, 2)
            } else {
                connection.require(Operation.OPEN_SESSION, 1)
            }
            connection.require(Operation.SDIO_CONNECT, 1, 0, 0)
            connection.require(Operation.SDIO_CONNECT, 2, 0, 0)
            val vendorVersion = if (Operation.GET_VENDOR_VERSION in operations) {
                connection.require(Operation.GET_VENDOR_VERSION).parameters.firstOrNull() ?: 0
            } else {
                0
            }
            val extended = if (vendorVersion >= EXTENDED_FLAG_VERSION) {
                connection.require(Operation.GET_EXTENDED_DEVICE_INFO, 300, 1)
            } else {
                connection.require(Operation.GET_EXTENDED_DEVICE_INFO, 300)
            }
            connection.require(Operation.SDIO_CONNECT, 3, 0, 0)

            return SonySession(
                connection, cameraHost, operations, parseExtendedDeviceInfo(extended.requireData()),
                vendorVersion, isCombined, liveViewUrl, openStream, halfPressMillis, model,
            )
        }

        private suspend fun PtpConnection.require(operation: Int, vararg parameters: Int): PtpResponse {
            val reply = transact(operation, *parameters)
            if (!reply.isOk) {
                throw CameraException(
                    CameraFailure.CameraRefused,
                    "Operation 0x${operation.toString(16)} refused: 0x${reply.code.toString(16)}",
                )
            }
            return reply
        }

        private fun PtpResponse.requireData() = data ?: throw IOException("Camera sent no data")
    }
}

/** The same as a frame over Wi-Fi if the camera adds its focus boxes. Otherwise only the JPEG in it is used. */
internal fun cableFrame(data: ByteArray): LiveViewFrame? {
    try {
        return LiveViewReader(data.inputStream()).next().takeIf { it.jpeg.size > 4 && it.jpeg[0] == 0xff.toByte() && it.jpeg[1] == 0xd8.toByte() } ?: jpegIn(data)
    } catch (_: IOException) {
        return jpegIn(data)
    }
}

private fun jpegIn(data: ByteArray): LiveViewFrame? {
    val start = (0 until data.size - 3).firstOrNull { data[it] == 0xff.toByte() && data[it + 1] == 0xd8.toByte() && data[it + 2] == 0xff.toByte() } ?: return null
    val end = (data.size - 2 downTo start).firstOrNull { data[it] == 0xff.toByte() && data[it + 1] == 0xd9.toByte() } ?: return null
    return LiveViewFrame(data.copyOfRange(start, end + 2))
}
