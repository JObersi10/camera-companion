package io.github.jobersi10.cameracompanion.blackmagic

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import io.github.jobersi10.cameracompanion.core.CameraDevice
import io.github.jobersi10.cameracompanion.core.CameraDiscovery
import io.github.jobersi10.cameracompanion.core.CameraException
import io.github.jobersi10.cameracompanion.core.CameraFailure
import io.github.jobersi10.cameracompanion.link.requireBluetoothPermissions
import java.util.UUID
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

/** Marks the ID of a device as a Blackmagic camera, so that the app knows whom to ask also after a restart. */
const val BLACKMAGIC_PREFIX = "blackmagic/"

val CameraDevice.isBlackmagic get() = id.startsWith(BLACKMAGIC_PREFIX)

internal val CAMERA_SERVICE: UUID = UUID.fromString("291d567a-6d75-11e6-8b77-86f30ca893d3")

@SuppressLint("MissingPermission")
class BlackmagicDiscovery(private val context: Context) : CameraDiscovery {
    override fun discover(): Flow<List<CameraDevice>> = callbackFlow {
        context.requireBluetoothPermissions()
        val scanner = context.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner
            ?: throw CameraException(CameraFailure.BluetoothOff, "Bluetooth is off")
        val found = LinkedHashMap<String, CameraDevice>()
        trySend(emptyList())
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val id = BLACKMAGIC_PREFIX + result.device.address
                found[id] = CameraDevice(
                    id, result.scanRecord?.deviceName ?: result.device.name ?: found[id]?.name ?: "Blackmagic",
                    isPaired = result.device.bondState == BluetoothDevice.BOND_BONDED, isReadyToPair = true,
                )
                trySend(found.values.toList())
            }

            override fun onScanFailed(errorCode: Int) {
                close(CameraException(CameraFailure.CameraNotFound, "Bluetooth scan failed: $errorCode"))
            }
        }
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(CAMERA_SERVICE)).build()
        scanner.startScan(listOf(filter), ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
        awaitClose {
            try {
                scanner.stopScan(callback)
            } catch (_: RuntimeException) {
                // Bluetooth or its permission was switched off mid-scan, which already ended the scan.
            }
        }
    }.conflate().distinctUntilChanged()
}
