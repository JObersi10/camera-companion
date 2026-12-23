package io.github.jobersi10.cameracompanion.gimbal

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** The Bluetooth connection to the gimbal. */
@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
internal class GimbalLink(
    private val context: Context,
    private val device: BluetoothDevice,
    private val onPacket: (ByteArray) -> Unit,
) : AutoCloseable {
    enum class Result { Open, Unreachable, Unsupported, NotPaired }

    @Volatile
    var isClosed = false
        private set

    @Volatile
    private var pending: CompletableDeferred<Boolean>? = null
    private var gatt: BluetoothGatt? = null
    private var output: BluetoothGattCharacteristic? = null

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                Log.i(TAG, "Disconnected with status $status")
                isClosed = true
            }
            reply(newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) = reply(status == BluetoothGatt.GATT_SUCCESS)

        @Deprecated("Newer Android versions still call this one")
        @Suppress("OVERRIDE_DEPRECATION")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            characteristic.value?.let(onPacket)
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) =
            reply(status == BluetoothGatt.GATT_SUCCESS)
    }

    private fun reply(isSuccess: Boolean) {
        pending?.complete(isSuccess)
    }

    private suspend fun perform(start: () -> Boolean): Boolean {
        val reply = CompletableDeferred<Boolean>()
        pending = reply
        return start() && withTimeoutOrNull(TIMEOUT_MILLIS) { reply.await() } == true
    }

    suspend fun open(): Result {
        val isConnected = perform {
            gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
            gatt != null
        }
        if (!isConnected || !perform { gatt?.discoverServices() == true }) return Result.Unreachable
        val service = gatt?.getService(SERVICE) ?: return Result.Unsupported
        output = service.getCharacteristic(OUTPUT) ?: return Result.Unsupported
        val input = service.getCharacteristic(INPUT) ?: return Result.Unsupported
        // An RS 4 Mini accepted this and moved without pairing. Pairing stays as the way out if one refuses.
        if (subscribe(input)) return Result.Open
        return if (pair() && subscribe(input)) Result.Open else Result.NotPaired
    }

    private suspend fun subscribe(input: BluetoothGattCharacteristic): Boolean {
        gatt?.setCharacteristicNotification(input, true)
        val descriptor = input.getDescriptor(CLIENT_CONFIGURATION) ?: return false
        return perform {
            descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            gatt?.writeDescriptor(descriptor) == true
        }
    }

    /** The user has to confirm on the gimbal and on the phone. */
    private suspend fun pair(): Boolean {
        if (device.bondState == BluetoothDevice.BOND_NONE && !device.createBond()) return false
        return withTimeoutOrNull(PAIRING_MILLIS) {
            while (device.bondState != BluetoothDevice.BOND_BONDED) delay(250)
            true
        } == true
    }

    fun write(message: ByteArray) {
        val target = output ?: return
        target.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        target.value = message
        gatt?.writeCharacteristic(target)
    }

    override fun close() {
        isClosed = true
        gatt?.disconnect()
        gatt?.close()
        gatt = null
    }

    private companion object {
        const val TAG = "DjiGimbal"
        val SERVICE: UUID = UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb")
        val INPUT: UUID = UUID.fromString("0000fff4-0000-1000-8000-00805f9b34fb")
        val OUTPUT: UUID = UUID.fromString("0000fff5-0000-1000-8000-00805f9b34fb")
        val CLIENT_CONFIGURATION: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val TIMEOUT_MILLIS = 12_000L
        const val PAIRING_MILLIS = 45_000L
    }
}
