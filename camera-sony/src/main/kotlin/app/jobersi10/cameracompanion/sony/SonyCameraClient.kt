package app.jobersi10.cameracompanion.sony

import app.jobersi10.cameracompanion.link.GattClient
import android.os.SystemClock
import android.bluetooth.BluetoothManager
import android.content.Context
import android.net.Network
import android.net.wifi.WifiManager
import android.util.Log
import app.jobersi10.cameracompanion.core.CameraCapabilities
import app.jobersi10.cameracompanion.core.CameraClient
import app.jobersi10.cameracompanion.core.CameraDevice
import app.jobersi10.cameracompanion.core.CameraException
import app.jobersi10.cameracompanion.core.CameraFailure
import app.jobersi10.cameracompanion.core.CameraFile
import app.jobersi10.cameracompanion.core.CameraShot
import app.jobersi10.cameracompanion.core.CameraStatus
import app.jobersi10.cameracompanion.core.CaptureResult
import app.jobersi10.cameracompanion.core.ConnectionState
import app.jobersi10.cameracompanion.core.ConnectionStep
import app.jobersi10.cameracompanion.core.ConnectionSupervisor
import app.jobersi10.cameracompanion.core.RecordingEnds
import app.jobersi10.cameracompanion.core.LiveViewFrame
import app.jobersi10.cameracompanion.core.LutResult
import app.jobersi10.cameracompanion.core.LutSlot
import app.jobersi10.cameracompanion.core.SettingKind
import app.jobersi10.cameracompanion.core.SettingOption
import app.jobersi10.cameracompanion.link.CameraNetwork
import app.jobersi10.cameracompanion.link.ensureBonded
import app.jobersi10.cameracompanion.link.requireBluetoothPermissions
import app.jobersi10.cameracompanion.sony.protocol.PtpConnection
import app.jobersi10.cameracompanion.sony.protocol.PtpUsbConnection
import app.jobersi10.cameracompanion.sony.protocol.PtpIpConnection
import app.jobersi10.cameracompanion.sony.protocol.SonySession
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/** Call from the main thread. [clientId] is 16 bytes that identify this installation to cameras. */
class SonyCameraClient(
    private val context: Context,
    private val scope: CoroutineScope,
    private val clientName: String,
    private val clientId: suspend () -> ByteArray,
    private val shouldSetClock: suspend () -> Boolean = { false },
    private val prefersFastWifi: suspend () -> Boolean = { false },
    private val isNeeded: () -> Boolean = { false },
) : CameraClient {
    private val mutableState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    override val state = mutableState.asStateFlow()
    private val mutableStatus = MutableStateFlow(CameraStatus())
    override val status = mutableStatus.asStateFlow()
    private val mutableCardChanges =
        MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val cardChanges = mutableCardChanges.asSharedFlow()

    private var job: Job? = null

    @Volatile
    private var session: SonySession? = null

    override fun connect(device: CameraDevice) {
        val previous = job
        mutableState.value = ConnectionState.Connecting(device, ConnectionStep.FindingCamera)
        job = scope.launch {
            // The camera accepts one session, so let the old one finish closing first.
            previous?.cancelAndJoin()
            val publish = { state: ConnectionState ->
                if (isActive) {
                    logState(state)
                    mutableState.value = state
                }
            }
            ConnectionSupervisor(isNeeded = isNeeded).run(device, publish) { onConnected -> runSession(device, publish, onConnected) }
        }
    }

    override fun disconnect() {
        job?.cancel()
        mutableState.value = ConnectionState.Disconnected
    }

    override suspend fun capture(): CaptureResult = session?.capture() ?: CaptureResult.Rejected
    override suspend fun captureHeld(isBurst: Boolean, awaitRelease: suspend () -> Boolean): CaptureResult =
        session?.captureHeld(isBurst, awaitRelease) ?: CaptureResult.Rejected

    override suspend fun change(kind: SettingKind, option: SettingOption) = command { it.change(kind, option) }
    override suspend fun focusAt(x: Float, y: Float) = command { it.focusAt(x, y) }
    private val recordingEnds = RecordingEnds()
    override suspend fun setRecording(isRecording: Boolean): Boolean {
        Log.i(TAG, "Told to ${if (isRecording) "start" else "stop"} recording")
        if (!isRecording) recordingEnds.onAskedToStop(SystemClock.elapsedRealtime())
        return command { it.setRecording(isRecording) }
    }
    override suspend fun turnFocus(step: Int) = command { it.turnFocus(step) }.also { Log.i(TAG, "Focus step $step ${if (it) "accepted" else "refused, manual ${status.value.canTurnFocus}"}") }
    override suspend fun zoom(direction: Int) = command { it.zoom(direction) }
    override suspend fun cancelFocus() {
        command { it.cancelFocus(); true }
    }

    override suspend fun selectLut(slot: LutSlot) = command { it.selectLut(slot) }
    override suspend fun importLut(index: Int, fileName: String, content: ByteArray): LutResult = try {
        (session?.importLut(index, fileName, content) ?: LutResult.Refused).also { Log.i(TAG, "LUT import: $it") }
    } catch (error: IOException) {
        Log.w(TAG, "LUT import failed", error)
        LutResult.NoAnswer
    }

    /** A dropped connection is reported through [state], so here it only means the command failed. */
    private suspend fun command(block: suspend (SonySession) -> Boolean): Boolean = try {
        session?.let { block(it) } ?: false
    } catch (error: IOException) {
        Log.w(TAG, "Command failed", error)
        false
    }

    override suspend fun takeChosenPhotos(receive: suspend (List<CameraFile>) -> Boolean) = try {
        session?.takeChosenPhotos({ Log.i(TAG, it) }, receive) == true
    } catch (error: IOException) {
        Log.w(TAG, "Chosen photos not taken", error)
        false
    }

    override fun shots(): Flow<List<CameraShot>> = flow {
        storage?.let { return@flow emitAll(it.shots()) }
        val session = requireSession()
        emitAll(session.shots())
        // Tells whether a camera lists a small version of its videos, and how.
        Log.i(TAG, "Kinds of files besides photos: ${session.videoFiles.joinToString()}")
    }
    override suspend fun thumbnail(file: CameraFile, isLarge: Boolean): ByteArray? {
        storage?.let { return it.thumbnail(file, isLarge) }
        return requireSession().thumbnail(file, isLarge)
    }
    override suspend fun download(file: CameraFile, offset: Long, write: suspend (ByteArray) -> Unit) =
        storage?.download(file, offset, write) ?: requireSession().download(file, offset, write)

    /** Set while a camera at the cable only shows its files. */
    @Volatile
    private var storage: UsbLibrary? = null

    private fun requireSession() = session ?: throw IOException("Not connected")

    override fun liveView(): Flow<LiveViewFrame> = flow {
        var since = System.nanoTime()
        var pictures = 0
        var bytes = 0L
        session?.liveView()?.collect { frame ->
            emit(frame)
            pictures++
            bytes += frame.jpeg.size
            val seconds = (System.nanoTime() - since) / 1e9
            // Shows whether the connection or the phone is what holds it up.
            if (seconds >= 20) {
                Log.i(TAG, "Live view: %.1f pictures a second, %d KB each".format(Locale.ROOT, pictures / seconds, bytes / pictures / 1024))
                since = System.nanoTime()
                pictures = 0
                bytes = 0
            }
        }
    }

    private suspend fun runSession(
        device: CameraDevice,
        publish: (ConnectionState) -> Unit,
        onConnected: (CameraCapabilities) -> Unit,
    ) {
        var hasConnected = false
        val step = { step: ConnectionStep ->
            // While reconnecting, the UI shows the attempt count instead of individual steps.
            if (mutableState.value !is ConnectionState.Reconnecting) publish(ConnectionState.Connecting(device, step))
        }
        try {
            if (device.isUsb) return runOverCable(device.id, step) { hasConnected = true; onConnected(it) }
            context.requireBluetoothPermissions()
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }
                ?: throw CameraException(CameraFailure.BluetoothOff, "Bluetooth is off")
            val bluetoothDevice = adapter.getRemoteDevice(device.id)
            step(ConnectionStep.Pairing)
            bluetoothDevice.ensureBonded(context)
            step(ConnectionStep.FindingCamera)
            sonyGatt(context, bluetoothDevice).use { gatt ->
                gatt.connect()
                step(ConnectionStep.StartingWifi)
                if (prefersFastWifi() && context.getSystemService(WifiManager::class.java).is5GHzBandSupported) gatt.preferFastWifi()?.let { Log.i(TAG, "Changed to 5 GHz: $it") }
                joinPatiently(gatt, step).use { first ->
                    // Waits until remote control works, so that it can never delay or break connecting.
                    suspend fun runOnce(network: CameraNetwork) = coroutineScope {
                        val clock = launch(start = CoroutineStart.LAZY) {
                            if (shouldSetClock()) Log.i(TAG, "Clock: ${gatt.setClock()}")
                        }
                        try {
                            runOnNetwork(network) { capabilities ->
                                hasConnected = true
                                onConnected(capabilities)
                                clock.start()
                            }
                        } finally {
                            clock.cancel()
                        }
                    }
                    var network = first
                    while (true) {
                        step(ConnectionStep.OpeningSession)
                        val problem = try {
                            runOnce(network)
                            null
                        } catch (error: IOException) {
                            error
                        }
                        // Android may only have changed to another connection with the same Wi-Fi, which ends this one.
                        val wasReplaced = withTimeoutOrNull(LOST_LATE_MILLIS) { network.lost.await() } != null
                        if (wasReplaced) step(ConnectionStep.JoiningWifi)
                        network = (if (wasReplaced) network.replacement() else null) ?: if (problem != null) throw problem else break
                        Log.i(TAG, "The phone changed its connection to the camera")
                    }
                }
            }
        } catch (error: SecurityException) {
            throw CameraException(CameraFailure.MissingPermission, "Permission was revoked", error)
        } catch (error: IOException) {
            val failure = if (hasConnected) CameraFailure.ConnectionLost else CameraFailure.CameraRefused
            throw CameraException(failure, "Camera connection failed", error)
        }
    }

    /** Tries again if the camera has just changed its band. Otherwise a refusal may be the wish of whoever holds the phone. */
    private suspend fun joinPatiently(gatt: GattClient, step: (ConnectionStep) -> Unit): CameraNetwork {
        var attempt = 1
        while (true) {
            try {
                val credentials = gatt.startCameraWifi()
                step(ConnectionStep.JoiningWifi)
                return CameraNetwork.join(context, credentials)
            } catch (error: CameraException) {
                // For a moment the camera does not even start its Wi-Fi, and then the phone does not find it.
                val isUsual = error.failure == CameraFailure.WifiStartFailed || error.failure == CameraFailure.WifiJoinRejected
                if (!isUsual || attempt++ >= MOST_JOINS || !BandChange.isFresh(SystemClock.elapsedRealtime())) throw error
                Log.i(TAG, "${error.failure} after the change of the band, trying again")
                delay(JOIN_PAUSE_MILLIS)
            }
        }
    }

    /** A camera at a cable either lets itself be controlled, or shows its files. That is chosen in its menu. */
    private suspend fun runOverCable(id: String, step: (ConnectionStep) -> Unit, onConnected: (CameraCapabilities) -> Unit) {
        val camera = UsbCamera.open(context, id)
        try {
            step(ConnectionStep.OpeningSession)
            val control = PtpUsbConnection(camera.pipes(), scope)
            try {
                serve(control, camera.unplugged, turnsOffWifi = false, { SonySession.open(control, cameraHost = null) }, onConnected)
                return
            } catch (error: CameraException) {
                if (error.failure != CameraFailure.Unsupported) throw error
                Log.i(TAG, "This camera only shows its files over the cable")
            } finally {
                control.close()
            }
        } finally {
            camera.close()
        }
        val files = UsbCamera.open(context, id)
        val library = files.library()
        try {
            if (library == null) throw IOException("The files of the camera cannot be read")
            storage = library
            mutableStatus.value = CameraStatus(isCardReady = true)
            onConnected(CameraCapabilities(canCapture = false, canLiveView = false, canImport = true, model = library.model))
            files.unplugged.await()
        } finally {
            storage = null
            mutableStatus.value = CameraStatus()
            library?.close()
            files.close()
        }
    }

    private suspend fun runOnNetwork(network: CameraNetwork, onConnected: (CameraCapabilities) -> Unit) {
        val connection = openConnection(network)
        serve(connection, network.lost, turnsOffWifi = true, { SonySession.open(connection, network.cameraHost, { network.network.openStream(it) }) }) {
            val frequency = network.frequency
            Log.i(TAG, "Wi-Fi: $frequency MHz")
            onConnected(it.copy(isSlowWifi = frequency != null && frequency < 3_000))
        }
    }

    private suspend fun serve(
        connection: PtpConnection, lost: Deferred<Unit>, turnsOffWifi: Boolean, open: suspend () -> SonySession, onConnected: (CameraCapabilities) -> Unit,
    ) {
        var opened: SonySession? = null
        var endedByUser = false
        try {
            opened = open()
            session = opened
            onConnected(opened.capabilities)
            Log.i(TAG, "Connected: ${opened.capabilities}")
            // Only numbers of settings, not their values. They tell what other models could support.
            Log.i(TAG, "Offers: ${opened.offered}")
            coroutineScope {
                val updates = launch {
                    var lens = ""
                    var unnamed = emptyMap<Int, Long>()
                    val changes = HashMap<Int, Int>()
                    recordingEnds.begin()
                    opened.status.collect {
                        val ended = recordingEnds.update(it.isRecording, SystemClock.elapsedRealtime())
                        if (ended != mutableStatus.value.endedByCamera && ended > 0) Log.i(TAG, "The camera ended the recording, ${it.videoSecondsLeft} s and ${it.photosLeft} photos left")
                        mutableStatus.value = it.copy(endedByCamera = ended)
                        if (opened.lens != lens) Log.i(TAG, "Lens: ${opened.lens}")
                        lens = opened.lens
                        // Some count all the time, and would fill the log.
                        val now = opened.unnamed
                        if (unnamed.isEmpty() && now.isNotEmpty()) {
                            Log.i(TAG, "Numbers: ${now.entries.joinToString(" ") { (code, value) -> "${code.toString(16)}=$value" }}")
                            unnamed = now
                        }
                        val changed = now.filter { (code, value) -> unnamed[code] != value && (changes[code] ?: 0) < MOST_CHANGES }
                        if (changed.isNotEmpty()) Log.i(TAG, "Changed: " + changed.entries.joinToString(" ") { (code, value) -> "${code.toString(16)}: ${unnamed[code]} to $value" })
                        changed.keys.forEach { changes[it] = (changes[it] ?: 0) + 1 }
                        unnamed = now
                    }
                }
                val cardUpdates = launch { opened.cardChanges.collect { mutableCardChanges.emit(Unit) } }
                val watcher = launch {
                    try {
                        opened.watchStatus()
                    } catch (error: IOException) {
                        // Closing the connection ends the session below, so there is nothing to handle here.
                        Log.w(TAG, "Status updates stopped", error)
                    }
                }
                select<Unit> {
                    lost.onAwait { }
                    connection.closed.onAwait { }
                }
                updates.cancel()
                cardUpdates.cancel()
                watcher.cancel()
            }
        } catch (cancelled: CancellationException) {
            endedByUser = true
            throw cancelled
        } finally {
            session = null
            mutableStatus.value = CameraStatus()
            opened?.close(turnOffWifi = endedByUser && turnsOffWifi) ?: connection.close()
        }
    }

    private suspend fun openConnection(network: CameraNetwork): PtpIpConnection {
        val id = clientId()
        // The camera's server can start a moment after its Wi-Fi does.
        repeat(OPEN_ATTEMPTS - 1) {
            try {
                return PtpIpConnection.open(id, clientName, scope) { network.openSocket() }
            } catch (_: IOException) {
                delay(1_000)
            }
        }
        return PtpIpConnection.open(id, clientName, scope) { network.openSocket() }
    }

    private fun CameraNetwork.openSocket(): Socket = network.socketFactory.createSocket().apply {
        try {
            connect(InetSocketAddress(cameraHost, PTP_IP_PORT), 8_000)
        } catch (error: IOException) {
            close()
            throw error
        }
    }

    private fun Network.openStream(url: String): InputStream {
        val http = openConnection(URL(url)) as HttpURLConnection
        http.connectTimeout = 8_000
        http.readTimeout = 10_000
        http.instanceFollowRedirects = false
        try {
            if (http.responseCode != HttpURLConnection.HTTP_OK) throw IOException("Live view HTTP ${http.responseCode}")
            return object : FilterInputStream(http.inputStream) {
                override fun close() = http.disconnect()
            }
        } catch (error: IOException) {
            http.disconnect()
            throw error
        }
    }

    /** Logs never include the camera's name, address or Wi-Fi details. */
    private fun logState(state: ConnectionState) {
        when (state) {
            is ConnectionState.Connecting -> Log.i(TAG, "Step: ${state.step}")
            is ConnectionState.Reconnecting -> Log.i(TAG, "Reconnecting, attempt ${state.attempt}")
            is ConnectionState.Failed -> Log.w(TAG, "Failed: ${state.failure}")
            else -> Unit
        }
    }

    private companion object {
        const val TAG = "SonyCamera"
        const val MOST_CHANGES = 12
        const val PTP_IP_PORT = 15740
        const val OPEN_ATTEMPTS = 4

        /** The session can notice that the Wi-Fi is gone before Android says so. */
        const val MOST_JOINS = 4
        const val JOIN_PAUSE_MILLIS = 2_500L
        const val LOST_LATE_MILLIS = 1_500L
    }
}
