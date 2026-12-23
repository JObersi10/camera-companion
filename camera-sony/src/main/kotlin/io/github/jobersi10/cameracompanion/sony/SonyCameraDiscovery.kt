package io.github.jobersi10.cameracompanion.sony

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import io.github.jobersi10.cameracompanion.core.CameraDevice
import io.github.jobersi10.cameracompanion.core.CameraDiscovery
import io.github.jobersi10.cameracompanion.core.CameraException
import io.github.jobersi10.cameracompanion.core.CameraFailure
import io.github.jobersi10.cameracompanion.link.requireBluetoothPermissions
import io.github.jobersi10.cameracompanion.sony.protocol.SONY_CAMERA_PREFIX
import io.github.jobersi10.cameracompanion.sony.protocol.SONY_COMPANY_ID
import io.github.jobersi10.cameracompanion.sony.protocol.parseAdvertisement
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

@SuppressLint("MissingPermission")
class SonyCameraDiscovery(private val context: Context) : CameraDiscovery {
    override fun discover(): Flow<List<CameraDevice>> = callbackFlow {
        context.requireBluetoothPermissions()
        val scanner = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?.takeIf { it.isEnabled }?.bluetoothLeScanner
            ?: throw CameraException(CameraFailure.BluetoothOff, "Bluetooth is off")
        val found = LinkedHashMap<String, CameraDevice>()
        trySend(emptyList())

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val record = result.scanRecord ?: return
                val advertisement =
                    record.getManufacturerSpecificData(SONY_COMPANY_ID)?.let(::parseAdvertisement) ?: return
                found[result.device.address] = CameraDevice(
                    id = result.device.address,
                    name = record.deviceName ?: result.device.name ?: found[result.device.address]?.name
                        ?: "Sony camera",
                    isPaired = result.device.bondState == BluetoothDevice.BOND_BONDED,
                    isReadyToPair = advertisement.isReadyToPair,
                    wantsToSend = advertisement.wantsToSend,
                )
                trySend(found.values.toList())
            }

            override fun onScanFailed(errorCode: Int) {
                close(CameraException(CameraFailure.CameraNotFound, "Bluetooth scan failed: $errorCode"))
            }
        }
        val filter = ScanFilter.Builder().setManufacturerData(SONY_COMPANY_ID, SONY_CAMERA_PREFIX).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(listOf(filter), settings, callback)
        awaitClose {
            try {
                scanner.stopScan(callback)
            } catch (_: RuntimeException) {
                // Bluetooth or its permission was switched off mid-scan, which already ended the scan.
            }
        }
    }.conflate().distinctUntilChanged()
}
