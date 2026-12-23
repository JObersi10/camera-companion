package io.github.jobersi10.cameracompanion.gimbal

/** DJI's message format. [target] and the command numbers select what a message is for. */
internal class DumlMessage(
    val source: Int,
    val target: Int,
    val sequence: Int,
    val type: Int,
    val commandSet: Int,
    val command: Int,
    val payload: ByteArray,
) {
    fun encode(): ByteArray {
        val size = OVERHEAD + payload.size
        val start = byteArrayOf(MAGIC, size.toByte(), (VERSION or (size shr 8)).toByte())
        val body = start + checksum(start, 0x77, 0x8c).toByte() + byteArrayOf(
            source.toByte(), target.toByte(), sequence.toByte(), (sequence shr 8).toByte(),
            type.toByte(), commandSet.toByte(), command.toByte(),
        ) + payload
        val sum = checksum(body, 0x3692, 0x8408)
        return body + byteArrayOf(sum.toByte(), (sum shr 8).toByte())
    }

    companion object {
        const val MAGIC: Byte = 0x55
        private const val VERSION = 0x04
        private const val OVERHEAD = 13

        /** Both of DJI's checksums are ordinary reflected CRCs with their own starting values. */
        private fun checksum(data: ByteArray, start: Int, polynomial: Int): Int = data.fold(start) { sum, byte ->
            var value = sum xor (byte.toInt() and 0xff)
            repeat(8) { value = if (value and 1 != 0) value shr 1 xor polynomial else value shr 1 }
            value
        }
    }
}

/** What this app sends. All of it was confirmed on an RS 4 Mini by the projects named in the docs. */
internal object GimbalCommands {
    private const val STICK_CENTER = 1024
    private const val STICK_RANGE = 660
    private const val GIMBAL = 0x04

    /** The same as holding the virtual joystick in DJI's app. Speeds run from -1 to 1. */
    fun sticks(sequence: Int, pan: Float, tilt: Float): ByteArray {
        val values = listOf(stick(tilt), STICK_CENTER, stick(pan), 0)
        val payload = values.flatMap { listOf(it.toByte(), (it shr 8).toByte()) }.toByteArray() + byteArrayOf(2)
        return DumlMessage(0x00, GIMBAL, sequence, 0x00, 0x04, 0x01, payload).encode()
    }

    fun center(sequence: Int): ByteArray =
        DumlMessage(0x02, GIMBAL, sequence, 0x40, 0x04, 0x4c, byteArrayOf(0xfe.toByte(), 0x01)).encode()

    private fun stick(speed: Float) = STICK_CENTER + (speed.coerceIn(-1f, 1f) * STICK_RANGE).toInt()
}
