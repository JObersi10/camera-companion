package io.github.jobersi10.cameracompanion.gopro

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.net.Network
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
import io.github.jobersi10.cameracompanion.link.CameraNetwork
import io.github.jobersi10.cameracompanion.link.GattClient
import io.github.jobersi10.cameracompanion.link.WifiCredentials
import io.github.jobersi10.cameracompanion.link.ensureBonded
import io.github.jobersi10.cameracompanion.link.requireBluetoothPermissions
import java.io.IOException
import java.time.LocalDateTime
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Bluetooth starts the camera's Wi-Fi and keeps it awake. Everything else runs over that Wi-Fi. Call from the main thread. */
class GoProClient(
    private val context: Context,
    private val scope: CoroutineScope,
    private val shouldSetClock: suspend () -> Boolean = { false },
    private val isNeeded: () -> Boolean = { false },
) : CameraClient {
    private val mutableState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    override val state = mutableState.asStateFlow()
    private val mutableStatus = MutableStateFlow(CameraStatus())
    override val status = mutableStatus.asStateFlow()
    private val mutableCardChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val cardChanges = mutableCardChanges.asSharedFlow()
    private var job: Job? = null

    @Volatile
    private var session: GoProSession? = null

    /** Switches the preview on or off, and the network it arrives on. */
    @Volatile
    private var preview: Preview? = null

    private class Preview(val network: Network, val switch: suspend (Boolean) -> Unit)

    override fun connect(device: CameraDevice) {
        val previous = job
        mutableState.value = ConnectionState.Connecting(device, ConnectionStep.FindingCamera)
        job = scope.launch {
            previous?.cancelAndJoin()
            val publish = { state: ConnectionState -> if (isActive) mutableState.value = state }
            ConnectionSupervisor(isNeeded = isNeeded).run(device, publish) { onConnected -> runSession(device, publish, onConnected) }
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
            val bluetooth = adapter.getRemoteDevice(device.id.removePrefix(GOPRO_PREFIX))
            step(ConnectionStep.Pairing)
            val isNew = bluetooth.bondStateOrNone() != BluetoothDevice.BOND_BONDED
            bluetooth.ensureBonded(context)
            step(ConnectionStep.FindingCamera)
            GattClient(context, bluetooth, SERVICES).use { gatt ->
                gatt.connect()
                if (isNew) gatt.finishPairing()
                step(ConnectionStep.StartingWifi)
                val credentials = gatt.startWifi()
                step(ConnectionStep.JoiningWifi)
                CameraNetwork.join(context, credentials).use { network ->
                    step(ConnectionStep.OpeningSession)
                    remoteControl(gatt, network, onConnected)
                }
            }
        } catch (error: SecurityException) {
            throw CameraException(CameraFailure.MissingPermission, "Permission was revoked", error)
        }
    }

    private suspend fun remoteControl(gatt: GattClient, network: CameraNetwork, onConnected: (CameraCapabilities) -> Unit) = coroutineScope {
        gatt.listen(Characteristic.QUERY_ANSWER, isOn = true)
        val http = GoProWifi(network.network)
        val language: GoProLanguage
        val opened: GoProSession
        try {
            language = patiently(onSilence = {
                // Bluetooth and the camera's Wi-Fi share one radio band and one antenna. The phone needs Bluetooth
                // no longer to talk to older cameras, so it lets go if the camera stays silent.
                Log.w(TAG, "Closing Bluetooth to give Wi-Fi room")
                gatt.close()
            }) { detectGoPro(http) { gatt.askCapabilities() } }
            Log.i(TAG, "Language: ${language.javaClass.simpleName}")
            opened = GoProSession(http, language)
            patiently { opened.refresh() }
            if (shouldSetClock()) opened.setClock(LocalDateTime.now())
        } catch (error: IOException) {
            throw CameraException(CameraFailure.CameraRefused, "Camera does not answer", error)
        }
        session = opened
        preview = Preview(network.network) { isOn -> http.get(language.previewPath(isOn)) }
        val jobs = listOf(
            launch { opened.status.collect { mutableStatus.value = it } },
            launch { opened.cardChanges.collect { mutableCardChanges.emit(Unit) } },
            // Without this, the camera switches itself off after a few minutes.
            launch {
                // For older ones, this number means the status light. Being asked for their state is enough for them.
                while (language is ModernGoPro) {
                    gatt.send(Characteristic.SETTING, GoProCommand.KEEP_ALIVE)
                    delay(KEEP_ALIVE_MILLIS)
                }
            },
        )
        val watcher = async {
            var failures = 0
            while (failures < MAX_FAILURES) {
                try {
                    opened.refresh()
                    failures = 0
                } catch (error: IOException) {
                    Log.w(TAG, "State not read: ${error.javaClass.simpleName}")
                    failures++
                }
                delay(POLL_MILLIS)
            }
        }
        try {
            onConnected(CameraCapabilities(canCapture = true, canLiveView = true, canRecord = true, canImport = true, model = language.model))
            select<Unit> {
                network.lost.onAwait { }
                watcher.onAwait { }
            }
        } finally {
            session = null
            preview = null
            mutableStatus.value = CameraStatus()
            watcher.cancel()
            jobs.forEach { it.cancel() }
        }
    }

    /** The camera's server can start a moment after its Wi-Fi does. [onSilence] runs once if the camera does not answer at all, which is different from refusing. */
    private suspend fun <T> patiently(onSilence: () -> Unit = { }, block: suspend () -> T): T {
        repeat(OPEN_ATTEMPTS - 1) { attempt ->
            if (attempt == 2) onSilence()
            try {
                return block()
            } catch (error: IOException) {
                Log.w(TAG, "Not ready yet: $error")
                delay(1_000)
            }
        }
        return block()
    }

    private suspend fun GattClient.send(shortId: Int, message: ByteArray) = goProPackets(message).all { write(shortId, it) }

    /** Null when the camera stays silent. */
    private suspend fun <T : Any> GattClient.request(
        target: Int, answer: Int, message: ByteArray, timeoutMillis: Long = 5_000, read: (ByteArray) -> T?,
    ): T? = coroutineScope {
        val assembler = GoProAssembler()
        val reply = async(start = CoroutineStart.UNDISPATCHED) { messages(answer).mapNotNull { assembler.add(it)?.let(read) }.first() }
        try {
            if (send(target, message)) withTimeoutOrNull(timeoutMillis) { reply.await() } else null
        } finally {
            reply.cancel()
        }
    }

    private suspend fun GattClient.finishPairing() {
        listen(Characteristic.NETWORK_ANSWER, isOn = true)
        send(Characteristic.NETWORK, GoProCommand.PAIRING_DONE)
    }

    private suspend fun GattClient.startWifi(): WifiCredentials {
        listen(Characteristic.COMMAND_ANSWER, isOn = true)
        val isOn = request(Characteristic.COMMAND, Characteristic.COMMAND_ANSWER, GoProCommand.ACCESS_POINT_ON) { reply ->
            if (reply.size >= 2 && reply[0] == GoProCommand.ACCESS_POINT_ON[0]) reply[1].toInt() == 0 else null
        }
        val name = read(Characteristic.WIFI_NAME)?.decodeToString()?.trim('\u0000')
        val password = read(Characteristic.WIFI_PASSWORD)?.decodeToString()?.trim('\u0000')
        if (isOn != true || name.isNullOrEmpty() || password == null || password.length !in 8..63) {
            throw CameraException(CameraFailure.WifiStartFailed, "Camera Wi-Fi did not start")
        }
        return WifiCredentials(name, password, bssid = null)
    }

    private suspend fun GattClient.askCapabilities(): Map<Int, List<Long>> =
        request(Characteristic.QUERY, Characteristic.QUERY_ANSWER, GoProCommand.capabilities(goProSettingIds), read = ::parseCapabilities).orEmpty()

    override suspend fun capture() = session?.capture() ?: CaptureResult.Rejected

    /** GoPros have no half-pressed shutter. The photo is taken when the finger lifts, as the user expects from this mode. */
    override suspend fun captureHeld(isBurst: Boolean, awaitRelease: suspend () -> Boolean): CaptureResult =
        if (awaitRelease()) capture() else CaptureResult.Cancelled

    override fun liveView(): Flow<LiveViewFrame> = channelFlow {
        val source = preview ?: return@channelFlow
        PreviewStream(source.network).use { stream ->
            try {
                source.switch(true)
                stream.run { jpeg ->
                    // Silence comes as an empty picture, so that the end of the flow is noticed meanwhile.
                    if (jpeg.isNotEmpty()) trySend(LiveViewFrame(jpeg))
                    isActive
                }
            } catch (error: IllegalStateException) {
                throw IOException("The preview could not be decoded", error)
            } finally {
                withContext(NonCancellable) {
                    try {
                        withTimeoutOrNull(2_000) { source.switch(false) }
                    } catch (error: IOException) {
                        Log.i(TAG, "Preview not switched off: ${error.javaClass.simpleName}")
                    }
                }
            }
        }
    }.buffer(Channel.CONFLATED).flowOn(Dispatchers.IO)
    override suspend fun setClock() = command { it.setClock(LocalDateTime.now()) }
    override suspend fun change(kind: SettingKind, option: SettingOption) = command { it.change(kind, option) }
    override suspend fun setRecording(isRecording: Boolean) = command { it.setRecording(isRecording) }
    override suspend fun focusAt(x: Float, y: Float) = false
    override suspend fun cancelFocus() = Unit

    private suspend fun command(block: suspend (GoProSession) -> Boolean): Boolean = try {
        session?.let { block(it) } ?: false
    } catch (error: IOException) {
        Log.w(TAG, "Command failed: ${error.javaClass.simpleName}")
        false
    }

    override fun shots(): Flow<List<CameraShot>> = flow { emitAll(requireSession().shots()) }
    override suspend fun thumbnail(file: CameraFile, isLarge: Boolean) = requireSession().thumbnail(file, isLarge)
    override suspend fun download(file: CameraFile, offset: Long, write: suspend (ByteArray) -> Unit) =
        requireSession().download(file, offset, write)

    private fun requireSession() = session ?: throw IOException("Not connected")

    /** The first 32 bits of the IDs in Open GoPro. */
    private object Characteristic {
        const val WIFI_NAME = 0xb5f90002.toInt()
        const val WIFI_PASSWORD = 0xb5f90003.toInt()
        const val COMMAND = 0xb5f90072.toInt()
        const val COMMAND_ANSWER = 0xb5f90073.toInt()
        const val SETTING = 0xb5f90074.toInt()
        const val QUERY = 0xb5f90076.toInt()
        const val QUERY_ANSWER = 0xb5f90077.toInt()
        const val NETWORK = 0xb5f90091.toInt()
        const val NETWORK_ANSWER = 0xb5f90092.toInt()
    }

    private companion object {
        const val TAG = "GoPro"
        const val OPEN_ATTEMPTS = 6
        const val POLL_MILLIS = 2_000L
        const val KEEP_ALIVE_MILLIS = 3_000L
        const val MAX_FAILURES = 4
        val SERVICES = setOf(
            UUID.fromString("b5f90001-aa8d-11e3-9046-0002a5d5c51b"),
            UUID.fromString("0000fea6-0000-1000-8000-00805f9b34fb"),
            UUID.fromString("b5f90090-aa8d-11e3-9046-0002a5d5c51b"),
        )
    }
}

@android.annotation.SuppressLint("MissingPermission")
private fun BluetoothDevice.bondStateOrNone() = bondState
