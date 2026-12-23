package io.github.jobersi10.cameracompanion.gimbal

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.SystemClock
import android.util.Log
import io.github.jobersi10.cameracompanion.core.Gimbal
import io.github.jobersi10.cameracompanion.core.GimbalReport
import io.github.jobersi10.cameracompanion.core.GimbalState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Turns a DJI RS 4 Mini over Bluetooth. The gimbal accepts one app at a time, so DJI's must be closed. */
@SuppressLint("MissingPermission")
class DjiGimbal(private val context: Context, private val scope: CoroutineScope) : Gimbal {
    private val mutableState = MutableStateFlow(GimbalState.Off)
    override val state = mutableState.asStateFlow()
    private val mutableReport = MutableStateFlow(GimbalReport())
    override val report = mutableReport.asStateFlow()
    private val movementCheck = MovementCheck()
    private var job: Job? = null
    private var sequence = 0x100

    private class Movement(val pan: Float, val tilt: Float, val atMillis: Long)

    @Volatile
    private var movement = Movement(0f, 0f, 0)

    @Volatile
    private var wantsCenter = false

    override fun connect() {
        if (job?.isActive == true) return
        job = scope.launch {
            mutableState.value = GimbalState.Searching
            mutableState.value = try {
                run()
            } catch (error: SecurityException) {
                Log.w(TAG, "Bluetooth permission is missing", error)
                GimbalState.MissingPermission
            }
        }
    }

    override fun disconnect() {
        job?.cancel()
        mutableState.value = GimbalState.Off
    }

    override fun move(pan: Float, tilt: Float) {
        movement = Movement(pan, tilt, SystemClock.elapsedRealtime())
    }

    override fun center() {
        wantsCenter = true
    }

    private suspend fun run(): GimbalState {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }
            ?: return GimbalState.BluetoothOff
        val device = find(adapter) ?: return GimbalState.NotFound
        mutableState.value = GimbalState.Connecting
        mutableReport.value = GimbalReport()
        val reader = DumlReader()
        val link = GimbalLink(context, device) { packet -> reader.add(packet).forEach(::onMessage) }
        try {
            when (link.open()) {
                GimbalLink.Result.Unreachable -> return GimbalState.Unreachable
                GimbalLink.Result.Unsupported -> return GimbalState.Unsupported
                GimbalLink.Result.NotPaired -> return GimbalState.PairingFailed
                GimbalLink.Result.Open -> Unit
            }
            Log.i(TAG, "Connected")
            movement = Movement(0f, 0f, 0)
            wantsCenter = false
            mutableState.value = GimbalState.Ready
            steer(link)
            return GimbalState.Lost
        } finally {
            // The stop has to leave the phone before the connection closes, even when the user disconnects.
            link.write(GimbalCommands.sticks(next(), 0f, 0f))
            withContext(NonCancellable) { delay(FAREWELL_MILLIS) }
            link.close()
        }
    }

    /** Repeats the current speed like DJI's app does, and sends one neutral message to stop. */
    private suspend fun steer(link: GimbalLink) {
        var isMoving = false
        while (!link.isClosed) {
            if (wantsCenter) {
                wantsCenter = false
                link.write(GimbalCommands.center(next()))
            }
            val now = movement
            val isFresh = SystemClock.elapsedRealtime() - now.atMillis < STALE_MILLIS
            val shouldMove = isFresh && (now.pan != 0f || now.tilt != 0f)
            if (shouldMove) {
                link.write(GimbalCommands.sticks(next(), now.pan, now.tilt))
                synchronized(movementCheck) { movementCheck.onSent(now.pan, now.tilt) }
            } else if (isMoving) link.write(GimbalCommands.sticks(next(), 0f, 0f))
            isMoving = shouldMove
            delay(INTERVAL_MILLIS)
        }
    }

    /** Called on a Bluetooth thread. */
    private fun onMessage(message: DumlMessage) {
        message.isCenterRefused()?.let { isRefused ->
            Log.i(TAG, "Centring ${if (isRefused) "refused with ${message.payload[0]}" else "accepted"}")
            mutableReport.update { it.copy(refusedCenter = isRefused) }
        }
        val angles = message.angles() ?: return
        val isStuck = synchronized(movementCheck) { movementCheck.onAngles(angles) }
        if (isStuck == true && !mutableReport.value.isStuck) Log.w(TAG, "Told to turn, but it stays at $angles")
        mutableReport.update { it.copy(angles = angles, isStuck = isStuck ?: it.isStuck) }
    }

    private fun next(): Int {
        sequence = (sequence + 1) and 0xffff
        return sequence
    }

    private suspend fun find(adapter: BluetoothAdapter): BluetoothDevice? {
        val scanner = adapter.bluetoothLeScanner ?: return null
        val found = CompletableDeferred<BluetoothDevice>()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                if (isGimbal(result.scanRecord?.deviceName ?: result.device.name)) found.complete(result.device)
            }
        }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, callback)
        return try {
            // A gimbal that is already paired may no longer announce itself, so fall back to that one.
            withTimeoutOrNull(SEARCH_MILLIS) { found.await() } ?: adapter.bondedDevices.firstOrNull { isGimbal(it.name) }
        } finally {
            scanner.stopScan(callback)
        }
    }

    private fun isGimbal(name: String?) = name != null && NAME.containsMatchIn(name)

    private companion object {
        const val TAG = "DjiGimbal"
        val NAME = Regex("""^DJI RS ?4 ?MINI""", RegexOption.IGNORE_CASE)
        const val SEARCH_MILLIS = 12_000L
        const val INTERVAL_MILLIS = 66L
        const val STALE_MILLIS = 400L
        const val FAREWELL_MILLIS = 150L
    }
}
