package app.jobersi10.cameracompanion.sony

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.location.Location
import android.util.Log
import app.jobersi10.cameracompanion.core.CameraException
import app.jobersi10.cameracompanion.link.GattClient
import app.jobersi10.cameracompanion.link.requireBluetoothPermissions
import app.jobersi10.cameracompanion.sony.protocol.locationPacket
import app.jobersi10.cameracompanion.sony.protocol.parseBattery
import app.jobersi10.cameracompanion.sony.protocol.parseWantsToSend
import app.jobersi10.cameracompanion.sony.protocol.wantsTimeZone
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Sends the phone's position to a paired camera over Bluetooth, so that the camera writes it into
 * its photos. Independent of the Wi-Fi connection used for remote control.
 */
class SonyLocationLink(private val context: Context) {
    /**
     * Runs until cancelled, waiting for the camera whenever it is off or out of range. With [awaitCamera], it only
     * tries once that returns. Otherwise it also links to cameras that are off, because their Bluetooth stays on.
     */
    suspend fun run(deviceId: String, position: StateFlow<Location?>, awaitCamera: (suspend () -> Unit)? = null, onWantsToSend: (Boolean) -> Unit = {}, onBattery: (Int) -> Unit = {}, onLinked: (Boolean) -> Unit) {
        while (true) {
            awaitCamera?.invoke()
            try {
                context.requireBluetoothPermissions()
                val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
                if (adapter?.isEnabled == true) send(adapter.getRemoteDevice(deviceId), position, isPatient = awaitCamera == null, onWantsToSend, onBattery, onLinked)
            } catch (error: CameraException) {
                Log.w(TAG, "Location link ended: ${error.failure}")
            } finally {
                onLinked(false)
            }
            delay(RETRY_MILLIS)
        }
    }

    private suspend fun send(device: BluetoothDevice, position: StateFlow<Location?>, isPatient: Boolean, onWantsToSend: (Boolean) -> Unit, onBattery: (Int) -> Unit, onLinked: (Boolean) -> Unit) {
        sonyGatt(context, device).use { gatt ->
            gatt.connect(waitForDevice = isPatient)
            coroutineScope {
                // While it is connected, the camera does not announce this to everybody.
                val sending = launch(start = CoroutineStart.UNDISPATCHED) { gatt.messages(WANTS_TO_SEND).mapNotNull(::parseWantsToSend).distinctUntilChanged().collect { onWantsToSend(it) } }
                val battery = launch(start = CoroutineStart.UNDISPATCHED) { gatt.messages(BATTERY).mapNotNull(::parseBattery).distinctUntilChanged().collect { onBattery(it) } }
                try {
                    sendPositions(gatt, position, onWantsToSend, onBattery, onLinked)
                } finally {
                    sending.cancel()
                    battery.cancel()
                }
            }
        }
    }

    private suspend fun sendPositions(gatt: GattClient, position: StateFlow<Location?>, onWantsToSend: (Boolean) -> Unit, onBattery: (Int) -> Unit, onLinked: (Boolean) -> Unit) {
        // From here on the phone needs to know where it is.
        onLinked(true)
        // Older cameras lack these two switches and accept positions straight away.
        gatt.write(LOCK, ENABLE)
        gatt.write(TRANSFER, ENABLE)
        try {
            val includeZone = wantsTimeZone(gatt.read(FEATURES))
            if (gatt.has(WANTS_TO_SEND)) {
                gatt.listen(WANTS_TO_SEND, true)
                // It only tells what changes, and the photos may have been chosen before.
                gatt.read(WANTS_TO_SEND)?.let(::parseWantsToSend)?.let(onWantsToSend)
            }
            if (gatt.has(BATTERY)) {
                gatt.read(BATTERY)?.let(::parseBattery)?.let(onBattery)
                gatt.listen(BATTERY, true)
            }
            gatt.saveBattery()
            var failures = 0
            while (failures < MAX_FAILURES) {
                val fix = position.filterNotNull().first()
                val packet =
                    locationPacket(fix.latitude, fix.longitude, Instant.now(), ZoneId.systemDefault(), includeZone)
                if (gatt.write(LOCATION, packet)) {
                    failures = 0
                } else {
                    failures++
                }
                delay(INTERVAL_MILLIS)
            }
        } finally {
            withContext(NonCancellable) {
                withTimeoutOrNull(RELEASE_TIMEOUT_MILLIS) {
                    gatt.write(TRANSFER, DISABLE)
                    gatt.write(LOCK, DISABLE)
                }
            }
        }
    }

    internal companion object {
        private const val TAG = "SonyLocation"
        const val WANTS_TO_SEND = 0xcc03
        const val BATTERY = 0xcc10
        const val LOCATION = 0xdd11
        const val FEATURES = 0xdd21
        const val LOCK = 0xdd30
        const val TRANSFER = 0xdd31
        val ENABLE = byteArrayOf(1)
        val DISABLE = byteArrayOf(0)
        const val MAX_FAILURES = 3
        const val INTERVAL_MILLIS = 5_000L
        const val RETRY_MILLIS = 10_000L
        const val RELEASE_TIMEOUT_MILLIS = 3_000L
    }
}
