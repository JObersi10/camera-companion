package io.github.jobersi10.cameracompanion.blackmagic

import android.bluetooth.BluetoothManager
import android.content.Context
import android.util.Log
import io.github.jobersi10.cameracompanion.core.CameraCapabilities
import io.github.jobersi10.cameracompanion.core.CameraClient
import io.github.jobersi10.cameracompanion.core.CameraDevice
import io.github.jobersi10.cameracompanion.core.CameraException
import io.github.jobersi10.cameracompanion.core.CameraFailure
import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.CameraShot
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.CaptureResult
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.core.ConnectionStep
import io.github.jobersi10.cameracompanion.core.ConnectionSupervisor
import io.github.jobersi10.cameracompanion.core.LiveViewFrame
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import io.github.jobersi10.cameracompanion.link.GattClient
import io.github.jobersi10.cameracompanion.link.ensureBonded
import io.github.jobersi10.cameracompanion.link.requireBluetoothPermissions
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Controls Blackmagic cameras over Bluetooth, as Blackmagic publishes it in its Camera Control manual. Bluetooth
 * carries no picture and no files, so there is neither live view nor import. Written from the manual and not yet
 * tried on a camera. Call from the main thread.
 */
class BlackmagicClient(private val context: Context, private val scope: CoroutineScope) : CameraClient {
    private val mutableState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    override val state = mutableState.asStateFlow()
    private val mutableStatus = MutableStateFlow(CameraStatus())
    override val status = mutableStatus.asStateFlow()
    override val cardChanges = emptyFlow<Unit>()
    private var job: Job? = null
    private var gatt: GattClient? = null
    private var camera = BlackmagicState()

    override fun connect(device: CameraDevice) {
        val previous = job
        mutableState.value = ConnectionState.Connecting(device, ConnectionStep.FindingCamera)
        job = scope.launch {
            previous?.cancelAndJoin()
            val publish = { state: ConnectionState -> if (isActive) mutableState.value = state }
            ConnectionSupervisor().run(device, publish) { onConnected -> runSession(device, publish, onConnected) }
        }
    }

    override fun disconnect() {
        job?.cancel()
        mutableState.value = ConnectionState.Disconnected
    }

    private suspend fun runSession(device: CameraDevice, publish: (ConnectionState) -> Unit, onConnected: (CameraCapabilities) -> Unit) {
        val step = { step: ConnectionStep ->
            Log.i(TAG, "Step: $step")
            if (mutableState.value !is ConnectionState.Reconnecting) publish(ConnectionState.Connecting(device, step))
        }
        try {
            context.requireBluetoothPermissions()
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }
                ?: throw CameraException(CameraFailure.BluetoothOff, "Bluetooth is off")
            val bluetooth = adapter.getRemoteDevice(device.id.removePrefix(BLACKMAGIC_PREFIX))
            step(ConnectionStep.Pairing)
            // The camera shows six digits, which Android asks for.
            bluetooth.ensureBonded(context)
            step(ConnectionStep.FindingCamera)
            GattClient(context, bluetooth, setOf(CAMERA_SERVICE, DEVICE_SERVICE)).use { link ->
                link.connect()
                step(ConnectionStep.OpeningSession)
                control(link, onConnected)
            }
        } catch (error: SecurityException) {
            throw CameraException(CameraFailure.MissingPermission, "Permission was revoked", error)
        }
    }

    private suspend fun control(link: GattClient, onConnected: (CameraCapabilities) -> Unit) = coroutineScope {
        camera = BlackmagicState()
        val model = link.read(MODEL)?.decodeToString()?.trim('\u0000', ' ')?.ifEmpty { null }
        // Listening comes before asking, because the camera sends all of its settings right after pairing.
        val listener = launch(start = CoroutineStart.UNDISPATCHED) {
            link.messages(INCOMING).collect { packet ->
                BlackmagicMessage.decode(packet).forEach(camera::update)
                mutableStatus.value = camera.status
            }
        }
        try {
            if (!link.listen(INCOMING, isOn = true)) throw CameraException(CameraFailure.CameraRefused, "Camera does not answer")
            // Shown in the camera's own menu, so that its owner knows who is connected.
            link.write(DEVICE_NAME, "Camera Companion".toByteArray())
            gatt = link
            // Without any setting, the app would not know yet what to show.
            withTimeoutOrNull(SETTINGS_TIMEOUT_MILLIS) { status.first { it.settings.isNotEmpty() } }
            onConnected(CameraCapabilities(canCapture = false, canLiveView = false, canRecord = true, canImport = false, model = model))
            link.lost.await()
        } finally {
            gatt = null
            mutableStatus.value = CameraStatus()
            listener.cancel()
        }
    }

    private suspend fun send(message: BlackmagicMessage): Boolean = gatt?.write(OUTGOING, message.encode()) ?: false

    override suspend fun change(kind: SettingKind, option: SettingOption): Boolean {
        val message = camera.change(kind, option) ?: return false
        return send(message)
    }

    /** The camera reports back whether it really records, which can take a moment. */
    override suspend fun setRecording(isRecording: Boolean): Boolean {
        if (!send(BlackmagicState.record(isRecording))) return false
        return withTimeoutOrNull(RECORD_TIMEOUT_MILLIS) {
            while (camera.isRecording != isRecording) delay(50)
            true
        } ?: false
    }

    /** These cameras focus on the middle or on what they were set to, wherever one taps. */
    override suspend fun focusAt(x: Float, y: Float) = send(BlackmagicState.AUTOFOCUS)
    override suspend fun cancelFocus() = Unit
    override suspend fun capture() = CaptureResult.Rejected
    override fun liveView(): Flow<LiveViewFrame> = emptyFlow()
    override fun shots(): Flow<List<CameraShot>> = flow { throw IOException("Bluetooth carries no files") }
    override suspend fun thumbnail(file: CameraFile, isLarge: Boolean): ByteArray? = null
    override suspend fun download(file: CameraFile, offset: Long, write: suspend (ByteArray) -> Unit) = throw IOException("Bluetooth carries no files")

    private companion object {
        const val TAG = "Blackmagic"
        const val SETTINGS_TIMEOUT_MILLIS = 6_000L
        const val RECORD_TIMEOUT_MILLIS = 4_000L
        val DEVICE_SERVICE: UUID = UUID.fromString("0000180a-0000-1000-8000-00805f9b34fb")

        /** The first 32 bits of the published IDs. */
        const val MODEL = 0x00002a24
        const val OUTGOING = 0x5dd3465f
        const val INCOMING = 0xb864e140.toInt()
        const val DEVICE_NAME = 0xffac0c52.toInt()
    }
}
