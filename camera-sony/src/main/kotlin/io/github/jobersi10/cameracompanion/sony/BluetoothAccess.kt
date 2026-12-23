package io.github.jobersi10.cameracompanion.sony

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import io.github.jobersi10.cameracompanion.core.CameraException
import io.github.jobersi10.cameracompanion.core.CameraFailure
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

internal fun Context.requireBluetoothPermissions() {
    val missing = listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        .any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
    if (missing) throw CameraException(CameraFailure.MissingPermission, "Bluetooth permission is missing")
}

/** Pairs using Android's own dialog. The user also has to accept on the camera. */
@SuppressLint("MissingPermission")
internal suspend fun BluetoothDevice.ensureBonded(context: Context) {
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
