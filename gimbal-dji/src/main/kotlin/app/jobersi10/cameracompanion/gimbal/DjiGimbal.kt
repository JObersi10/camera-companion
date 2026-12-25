package app.jobersi10.cameracompanion.gimbal

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.SystemClock
import android.util.Log
import app.jobersi10.cameracompanion.core.Gimbal
import app.jobersi10.cameracompanion.core.GimbalAngles
import app.jobersi10.cameracompanion.core.GimbalDevice
import app.jobersi10.cameracompanion.core.GimbalReport
import app.jobersi10.cameracompanion.core.GimbalState
import app.jobersi10.cameracompanion.core.with
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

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

    /** Single commands that go out between the speeds. */
    private val commands = ConcurrentLinkedQueue<ByteArray>()

    private val mutableFound = MutableStateFlow(emptyList<GimbalDevice>())
    override val found = mutableFound.asStateFlow()

    override fun search() = start(GimbalState.Searching) { adapter ->
        mutableFound.value = emptyList()
        scan(adapter)
        if (mutableFound.value.isEmpty()) GimbalState.NotFound else GimbalState.Off
    }

    override suspend fun waitFor(device: GimbalDevice) {
        val scanner = context.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner ?: awaitCancellation()
        val seen = CompletableDeferred<Unit>()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                seen.complete(Unit)
            }
        }
        val filter = ScanFilter.Builder().setDeviceAddress(device.id).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).build()
        // Android stops apps that begin to look too often, so a gimbal that refuses is not tried without a pause.
        delay(PAUSE_MILLIS)
        try {
            scanner.startScan(listOf(filter), settings, callback)
            seen.await()
        } catch (error: SecurityException) {
            Log.i(TAG, "Not allowed to look for the gimbal", error)
            awaitCancellation()
        } finally {
            try {
                scanner.stopScan(callback)
            } catch (error: SecurityException) {
                Log.i(TAG, "The search ended by itself", error)
            } catch (error: IllegalStateException) {
                Log.i(TAG, "Bluetooth was switched off", error)
            }
        }
    }

    override fun connect(device: GimbalDevice) = start(GimbalState.Connecting) { run(it.getRemoteDevice(device.id)) }

    private fun start(first: GimbalState, block: suspend (BluetoothAdapter) -> GimbalState) {
        val previous = job
        job = scope.launch {
            previous?.cancelAndJoin()
            mutableState.value = first
            mutableState.value = try {
                val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }
                if (adapter == null) GimbalState.BluetoothOff else block(adapter)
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

    @Volatile
    private var leaning = Movement(0f, 0f, 0)

    override fun lean(speed: Float) {
        // It would turn at 177 degrees a second, and a crooked picture is seen at once.
        leaning = Movement(speed * MOST_LEAN, 0f, SystemClock.elapsedRealtime())
    }

    override fun center() {
        commands += GimbalCommands.center(next())
    }

    override fun setPushMode(isOn: Boolean) {
        commands += GimbalCommands.pushMode(isOn, ::next)
    }

    @Volatile
    private var calibrationHeardMillis = 0L

    override fun calibrate() {
        movement = Movement(0f, 0f, 0)
        commands += GimbalCommands.calibrate(next())
    }

    override fun setAsleep(isAsleep: Boolean) {
        movement = Movement(0f, 0f, 0)
        commands += GimbalCommands.sleep(next(), isAsleep)
    }

    override fun goTo(angles: GimbalAngles, seconds: Float) {
        commands += GimbalCommands.goTo(next(), angles, seconds)
    }

    private suspend fun run(device: BluetoothDevice): GimbalState {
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
            commands.clear()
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

    /** Repeats the current speed as often as DJI's app does, with soft changes, and sends one neutral message to stop. */
    private suspend fun steer(link: GimbalLink) {
        val smoother = SpeedSmoother()
        var last = SystemClock.elapsedRealtime()
        while (!link.isClosed) {
            // One per round, because Bluetooth drops messages that follow each other too closely.
            commands.poll()?.let {
                link.write(it)
                delay(INTERVAL_MILLIS)
            }
            val time = SystemClock.elapsedRealtime()
            // If the end was missed, the controls must not stay locked.
            if (mutableReport.value.calibrationPercent != null && time - calibrationHeardMillis > CALIBRATION_SILENCE_MILLIS) {
                mutableReport.update { it.copy(calibrationPercent = null) }
            }
            val now = movement
            val wasMoving = smoother.isMoving
            if (mutableReport.value.run { isAsleep || calibrationPercent != null }) smoother.stop()
            else {
                val isFresh = time - now.atMillis < STALE_MILLIS
                val lean = leaning.takeIf { time - it.atMillis < STALE_MILLIS }?.pan ?: 0f
                smoother.step(if (isFresh) now.pan else 0f, if (isFresh) now.tilt else 0f, time - last, lean)
            }
            last = time
            if (smoother.isMoving) {
                link.write(GimbalCommands.sticks(next(), smoother.pan, smoother.tilt, smoother.roll))
                synchronized(movementCheck) { movementCheck.onSent(smoother.pan, smoother.tilt) }
            } else if (wasMoving) link.write(GimbalCommands.sticks(next(), 0f, 0f))
            // What the round itself took is not added, so that the pace is even.
            delay((INTERVAL_MILLIS - (SystemClock.elapsedRealtime() - time)).coerceAtLeast(LEAST_MILLIS))
        }
    }

    /** Called on a Bluetooth thread. */
    private fun onMessage(message: DumlMessage) {
        message.isCenterRefused()?.let { isRefused ->
            Log.i(TAG, "Centring ${if (isRefused) "refused with ${message.payload[0]}" else "accepted"}")
            mutableReport.update { it.copy(refusedCenter = isRefused) }
        }
        message.isAsleep()?.let { isAsleep ->
            if (isAsleep != mutableReport.value.isAsleep) {
                Log.i(TAG, if (isAsleep) "Asleep" else "Awake")
                mutableReport.update { it.copy(isAsleep = isAsleep, isStuck = false) }
            }
        }
        message.calibrationPercent()?.let { percent ->
            calibrationHeardMillis = SystemClock.elapsedRealtime()
            mutableReport.update { it.copy(calibrationPercent = percent.takeIf { it < 100 }) }
        }
        message.batteryPercent()?.let { percent -> mutableReport.update { it.copy(batteryPercent = percent) } }
        val angles = message.angles() ?: return
        // Once a second, and only while it moves. This is how its movements can be judged afterwards.
        if (mutableReport.value.angles?.let { abs(it.pan - angles.pan) > 0.4f || abs(it.tilt - angles.tilt) > 0.4f || abs(it.roll - angles.roll) > 0.4f } != false) {
            Log.i(TAG, "Points to ${angles.pan} ${angles.tilt} ${angles.roll}, told ${movement.pan} ${movement.tilt} ${leaning.pan}")
        }
        val isStuck = synchronized(movementCheck) { movementCheck.onAngles(angles) }
        if (isStuck == true && !mutableReport.value.isStuck) Log.w(TAG, "Told to turn, but it stays at $angles")
        mutableReport.update { it.copy(angles = angles, isStuck = isStuck ?: it.isStuck) }
    }

    @Synchronized
    private fun next(): Int {
        sequence = (sequence + 1) and 0xffff
        return sequence
    }

    private suspend fun scan(adapter: BluetoothAdapter) {
        val scanner = adapter.bluetoothLeScanner ?: return
        // A gimbal that is paired may no longer announce itself.
        adapter.bondedDevices.forEach { add(it, it.name, isNearby = false) }
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) =
                add(result.device, result.scanRecord?.deviceName ?: result.device.name, isNearby = true)
        }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, callback)
        try {
            delay(SEARCH_MILLIS)
        } finally {
            scanner.stopScan(callback)
        }
    }

    private fun add(device: BluetoothDevice, name: String?, isNearby: Boolean) {
        if (name == null || !GIMBAL_NAME.containsMatchIn(name)) return
        val entry = GimbalDevice(device.address, name, KNOWN_NAME.containsMatchIn(name), isNearby)
        mutableFound.update { it.with(entry) }
    }

    private companion object {
        const val TAG = "DjiGimbal"

        /** All handheld gimbals with DJI's Ronin app. They share a message format, but only one was tried. */
        val GIMBAL_NAME = Regex("""^(DJI[ -]?)?(RS|RSC|RONIN)[ -]?[A-Z0-9]""", RegexOption.IGNORE_CASE)
        val KNOWN_NAME = Regex("""^DJI RS ?4 ?MINI""", RegexOption.IGNORE_CASE)
        const val SEARCH_MILLIS = 12_000L
        const val PAUSE_MILLIS = 2_000L
        const val INTERVAL_MILLIS = 40L
        const val MOST_LEAN = 0.15f
        const val LEAST_MILLIS = 15L
        const val CALIBRATION_SILENCE_MILLIS = 20_000L
        const val STALE_MILLIS = 400L
        const val FAREWELL_MILLIS = 150L
    }
}
