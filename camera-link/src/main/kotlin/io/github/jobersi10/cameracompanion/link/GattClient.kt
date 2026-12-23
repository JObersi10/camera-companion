package io.github.jobersi10.cameracompanion.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import io.github.jobersi10.cameracompanion.core.CameraException
import io.github.jobersi10.cameracompanion.core.CameraFailure
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Android allows one GATT operation at a time, so each call waits for the previous reply. Characteristics
 * are named by the first 32 bits of their ID, and only looked for in [services].
 */
@SuppressLint("MissingPermission")
@Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
class GattClient(
    private val context: Context,
    private val device: BluetoothDevice,
    private val services: Set<UUID>,
) : AutoCloseable {
    private class Reply(val status: Int, val value: ByteArray? = null)

    private val operations = Mutex()

    /** Completes when the camera of the last [connect] is gone. */
    @Volatile
    var lost = CompletableDeferred<Unit>()
        private set

    @Volatile
    private var pending: CompletableDeferred<Reply>? = null
    private var gatt: BluetoothGatt? = null

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> reply(status)
                BluetoothProfile.STATE_DISCONNECTED -> {
                    reply(DISCONNECTED)
                    lost.complete(Unit)
                }
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) = reply(status)

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) = reply(status)

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) = reply(status, characteristic.value?.copyOf())

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) = reply(status)

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) = reply(status)

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            characteristic.value?.let { answers.tryEmit(characteristic.shortId to it.copyOf()) }
        }
    }

    private val answers = MutableSharedFlow<Pair<Int, ByteArray>>(extraBufferCapacity = 64)
    private val BluetoothGattCharacteristic.shortId get() = (uuid.mostSignificantBits ushr 32).toInt()

    fun has(shortId: Int) = find(shortId) != null

    /** What the camera sends on [shortId], once [listen] has turned it on. */
    fun messages(shortId: Int): Flow<ByteArray> = answers.filter { it.first == shortId }.map { it.second }

    suspend fun listen(shortId: Int, isOn: Boolean): Boolean {
        val characteristic = find(shortId) ?: return false
        val descriptor = characteristic.getDescriptor(CLIENT_CONFIGURATION) ?: return false
        return perform(OPERATION_TIMEOUT_MILLIS) {
            descriptor.value = if (isOn) BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            else BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
            gatt?.setCharacteristicNotification(characteristic, isOn) == true && gatt?.writeDescriptor(descriptor) == true
        }.succeeded
    }

    sealed interface Answer {
        class Received(val value: ByteArray) : Answer
        data object NotSent : Answer
        data object None : Answer
    }

    /** Runs [send] and waits for the first message on [shortId] that [isExpected] accepts. */
    suspend fun ask(
        shortId: Int, timeoutMillis: Long, isExpected: (ByteArray) -> Boolean = { true }, send: suspend () -> Boolean,
    ): Answer = coroutineScope {
        val answer = async(start = CoroutineStart.UNDISPATCHED) { answers.first { it.first == shortId && isExpected(it.second) } }
        try {
            when {
                !listen(shortId, isOn = true) || !send() -> Answer.NotSent
                else -> withTimeoutOrNull(timeoutMillis) { answer.await() }?.let { Answer.Received(it.second) } ?: Answer.None
            }
        } finally {
            answer.cancel()
            withContext(NonCancellable) { listen(shortId, isOn = false) }
        }
    }

    /** Lets the phone and the camera talk less often. For connections that stay open for long and send little. */
    fun saveBattery() {
        gatt?.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_LOW_POWER)
    }

    private fun reply(status: Int, value: ByteArray? = null) {
        pending?.complete(Reply(status, value))
    }

    private suspend fun perform(timeoutMillis: Long, start: () -> Boolean): Reply? = operations.withLock {
        val reply = CompletableDeferred<Reply>()
        pending = reply
        try {
            if (start()) withTimeoutOrNull(timeoutMillis) { reply.await() } else null
        } finally {
            pending = null
        }
    }

    private val Reply?.succeeded get() = this?.status == BluetoothGatt.GATT_SUCCESS

    /** With [waitForDevice], Android waits quietly for the camera for as long as it takes. */
    suspend fun connect(waitForDevice: Boolean = false) {
        // The first attempt often fails with a transient radio error, so try again before giving up.
        repeat(CONNECT_ATTEMPTS) {
            close()
            lost = CompletableDeferred()
            val connected = perform(if (waitForDevice) Long.MAX_VALUE else CONNECT_TIMEOUT_MILLIS) {
                gatt = device.connectGatt(context, waitForDevice, callback, BluetoothDevice.TRANSPORT_LE)
                gatt != null
            }
            if (connected.succeeded) {
                perform(OPERATION_TIMEOUT_MILLIS) { gatt?.requestMtu(MTU) == true }
                if (perform(CONNECT_TIMEOUT_MILLIS) { gatt?.discoverServices() == true }.succeeded) return
            }
        }
        throw CameraException(CameraFailure.CameraNotFound, "Could not reach the camera over Bluetooth")
    }

    private fun find(shortId: Int): BluetoothGattCharacteristic? =
        gatt?.services.orEmpty().filter { it.uuid in services }.flatMap { it.characteristics }.firstOrNull {
            it.shortId == shortId
        }

    suspend fun read(shortId: Int): ByteArray? {
        val characteristic = find(shortId) ?: return null
        return perform(OPERATION_TIMEOUT_MILLIS) { gatt?.readCharacteristic(characteristic) == true }
            ?.takeIf { it.succeeded }?.value
    }

    suspend fun write(shortId: Int, value: ByteArray): Boolean {
        val characteristic = find(shortId) ?: return false
        return perform(OPERATION_TIMEOUT_MILLIS) {
            val gatt = gatt
            when {
                gatt == null -> false
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> gatt.writeCharacteristic(
                    characteristic, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT,
                ) == BluetoothStatusCodes.SUCCESS

                else -> {
                    characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    characteristic.value = value
                    gatt.writeCharacteristic(characteristic)
                }
            }
        }.succeeded
    }

    override fun close() {
        gatt?.disconnect()
        gatt?.close()
        gatt = null
    }

    private companion object {
        val CLIENT_CONFIGURATION: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val DISCONNECTED = -1
        const val MTU = 158
        const val CONNECT_ATTEMPTS = 3
        const val CONNECT_TIMEOUT_MILLIS = 12_000L
        const val OPERATION_TIMEOUT_MILLIS = 8_000L
    }
}
