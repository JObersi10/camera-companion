package io.github.jobersi10.cameracompanion.link

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import io.github.jobersi10.cameracompanion.core.CameraException
import io.github.jobersi10.cameracompanion.core.CameraFailure
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Before Android 12, looking for Bluetooth devices counted as finding out where the phone is. */
val bluetoothPermissions: List<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    else listOf(Manifest.permission.ACCESS_FINE_LOCATION)

fun Context.hasBluetoothPermissions() = bluetoothPermissions.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

fun Context.requireBluetoothPermissions() {
    if (!hasBluetoothPermissions()) throw CameraException(CameraFailure.MissingPermission, "Bluetooth permission is missing")
}

/** Pairs using Android's own dialog. The user also has to accept on the camera. */
@SuppressLint("MissingPermission")
suspend fun BluetoothDevice.ensureBonded(context: Context) {
    if (bondState == BluetoothDevice.BOND_BONDED) return
    val bonded = CompletableDeferred<Boolean>()
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val device = IntentCompat.getParcelableExtra(
                intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java,
            )
            if (device?.address != address) return
            when (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)) {
                BluetoothDevice.BOND_BONDED -> bonded.complete(true)
                BluetoothDevice.BOND_NONE -> bonded.complete(false)
            }
        }
    }
    ContextCompat.registerReceiver(
        context, receiver, IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED,
    )
    try {
        val started = bondState == BluetoothDevice.BOND_BONDING || createBond()
        if (!started || withTimeoutOrNull(PAIRING_TIMEOUT_MILLIS) { bonded.await() } != true) {
            throw CameraException(CameraFailure.PairingRejected, "Pairing did not complete")
        }
    } finally {
        context.unregisterReceiver(receiver)
    }
}

private const val PAIRING_TIMEOUT_MILLIS = 60_000L
