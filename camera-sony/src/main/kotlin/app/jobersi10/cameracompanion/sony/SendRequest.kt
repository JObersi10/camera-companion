package app.jobersi10.cameracompanion.sony

import android.bluetooth.BluetoothManager
import android.content.Context
import android.util.Log
import app.jobersi10.cameracompanion.core.CameraException
import app.jobersi10.cameracompanion.link.requireBluetoothPermissions
import app.jobersi10.cameracompanion.sony.protocol.parseWantsToSend
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Asks a paired camera over Bluetooth whether photos were chosen on it to be sent, which takes a second or two. What it
 * announces to everybody only tells that it could, so nobody may be bothered because of that. Null if it did not answer.
 */
suspend fun isWaitingToSend(context: Context, deviceId: String): Boolean? = try {
    context.requireBluetoothPermissions()
    val device = context.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }?.getRemoteDevice(deviceId)
    if (device == null) null else withTimeoutOrNull(ANSWER_MILLIS) {
        sonyGatt(context, device).use { gatt ->
            gatt.connect()
            val answer = if (gatt.has(SonyLocationLink.WANTS_TO_SEND)) gatt.read(SonyLocationLink.WANTS_TO_SEND) else null
            Log.i("SendRequest", "The camera says ${answer?.joinToString(" ") { "%02x".format(it) }}")
            answer?.let(::parseWantsToSend)
        }
    }
} catch (error: CameraException) {
    null.also { Log.i("SendRequest", "No answer: ${error.failure}") }
}

private const val ANSWER_MILLIS = 12_000L
