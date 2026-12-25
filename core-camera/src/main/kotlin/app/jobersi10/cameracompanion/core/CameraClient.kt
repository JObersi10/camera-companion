package app.jobersi10.cameracompanion.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class CameraDevice(
    val id: String,
    val name: String,
    val isPaired: Boolean = false,
    val isReadyToPair: Boolean = false,
    /** It would send photos that are chosen on it. This does not say that there are any. */
    val wantsToSend: Boolean = false,
)

enum class ConnectionStep { FindingCamera, Pairing, StartingWifi, JoiningWifi, OpeningSession }

data class CameraCapabilities(
    val canCapture: Boolean,
    val canLiveView: Boolean,
    val canRecord: Boolean = false,
    val canImport: Boolean = false,
    /** Whether the camera lists a command for deleting. The app does not use it yet. */
    val canDelete: Boolean = false,
    /** What the maker calls it, such as ILCE-6700. The name of a camera can be changed by its owner, but not this. */
    val model: String? = null,
    /** Connected over the slower Wi-Fi band. */
    val isSlowWifi: Boolean = false,
)

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data class Connecting(val device: CameraDevice, val step: ConnectionStep) : ConnectionState
    data class Connected(val device: CameraDevice, val capabilities: CameraCapabilities) : ConnectionState
    data class Reconnecting(val device: CameraDevice, val attempt: Int, val maxAttempts: Int) : ConnectionState
    data class Failed(val device: CameraDevice, val failure: CameraFailure) : ConnectionState
}

enum class CameraFailure(val isRetryable: Boolean) {
    MissingPermission(false),
    BluetoothOff(false),
    WifiOff(false),
    CameraNotFound(true),
    PairingRejected(false),
    NoMemoryCard(false),
    WifiStartFailed(true),
    WifiJoinRejected(false),
    CameraRefused(true),
    ConnectionLost(true),
    Unsupported(false),
}

class CameraException(val failure: CameraFailure, message: String, cause: Throwable? = null) :
    Exception(message, cause)

enum class CaptureResult {
    /** The finger slid off the shutter before anything was taken. */
    Cancelled,

    /** The camera reported that a photo was taken. */
    Captured,

    /** The shutter fired, but the camera has no usable memory card to save to. */
    NotSaved,

    /** The camera is set to film and took no photo. */
    MovieMode,

    /** The camera refused the command, so no photo was taken. */
    Rejected,

    /** The command may have reached the camera. Never retry this automatically. */
    Uncertain,
}

/** One compressed preview frame, with what the camera reported about it. */
class LiveViewFrame(
    val jpeg: ByteArray,
    val boxes: List<FocusBox> = emptyList(),
    val tilt: CameraTilt? = null,
)

interface CameraDiscovery {
    /** Scans while collected. Emits the cameras seen so far. */
    fun discover(): Flow<List<CameraDevice>>
}

interface CameraClient : CameraLibrary {
    val state: StateFlow<ConnectionState>
    val status: StateFlow<CameraStatus>

    /** Emits when the memory card may hold something new. */
    val cardChanges: Flow<Unit>

    fun connect(device: CameraDevice)
    fun disconnect()
    suspend fun capture(): CaptureResult

    /** Focuses or shoots a burst until [awaitRelease] returns. It returns false to give up without a photo. */
    suspend fun captureHeld(isBurst: Boolean, awaitRelease: suspend () -> Boolean): CaptureResult = CaptureResult.Rejected

    /** Preview runs while collected and ends when the connection does. */
    fun liveView(): Flow<LiveViewFrame>

    /** Returns false when the camera did not accept the change. */
    suspend fun change(kind: SettingKind, option: SettingOption): Boolean

    /** Focuses on a point of the live view, where both values run from 0 to 1. */
    suspend fun focusAt(x: Float, y: Float): Boolean
    suspend fun cancelFocus()
    suspend fun setRecording(isRecording: Boolean): Boolean

    /** Moves the focus by one step: 1 a small one and 2 a large one further away, below zero nearer. */
    suspend fun turnFocus(step: Int): Boolean = false

    /** Zooms in with 1 and out with -1 until it is called with 0. */
    suspend fun zoom(direction: Int): Boolean = false

    /**
     * Takes the photos that were chosen on the camera. [receive] gets them and returns true once they are on the phone, or
     * false when the user stopped it here, which the camera is told. It is cancelled when the user stops the transfer on
     * the camera. Returns false if there was nothing to take, or not everything was taken.
     */
    suspend fun takeChosenPhotos(receive: suspend (List<CameraFile>) -> Boolean): Boolean = false

    /** Sets the camera to this phone's time over the open connection. False when that is impossible. */
    suspend fun setClock(): Boolean = false

    /** Stores a .cube file in user slot [index], replacing what was there. */
    suspend fun importLut(index: Int, fileName: String, content: ByteArray): LutResult = LutResult.Refused
    suspend fun selectLut(slot: LutSlot): Boolean = false
}
