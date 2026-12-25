package app.jobersi10.cameracompanion.gimbal

import app.jobersi10.cameracompanion.core.GimbalAngles
import kotlin.math.abs
import kotlin.math.roundToInt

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

        /** The size a message starts with, or null if [bytes] does not start with one. */
        fun sizeOf(bytes: ByteArray): Int? {
            if (checksum(bytes.copyOf(3), 0x77, 0x8c) != bytes[3].toInt() and 0xff) return null
            return ((bytes[1].toInt() and 0xff) or ((bytes[2].toInt() and 0x03) shl 8)).takeIf { it >= OVERHEAD }
        }

        /** Null unless [bytes] is exactly one intact message. */
        fun decode(bytes: ByteArray): DumlMessage? {
            if (bytes.size < OVERHEAD || bytes[0] != MAGIC) return null
            fun at(index: Int) = bytes[index].toInt() and 0xff
            val isIntact = checksum(bytes.copyOf(3), 0x77, 0x8c) == at(3) &&
                checksum(bytes.copyOf(bytes.size - 2), 0x3692, 0x8408) == at(bytes.size - 2) + (at(bytes.size - 1) shl 8)
            if (!isIntact) return null
            return DumlMessage(
                at(4), at(5), at(6) + (at(7) shl 8), at(8), at(9), at(10), bytes.copyOfRange(11, bytes.size - 2),
            )
        }
    }
}

/** Finds messages in what the gimbal sends, where one packet may hold several messages or part of one. */
internal class DumlReader {
    private var waiting = ByteArray(0)

    fun add(packet: ByteArray): List<DumlMessage> {
        waiting += packet
        val messages = mutableListOf<DumlMessage>()
        while (true) {
            val start = waiting.indexOf(DumlMessage.MAGIC)
            if (start < 0) {
                waiting = ByteArray(0)
                return messages
            }
            waiting = waiting.copyOfRange(start, waiting.size)
            if (waiting.size < 4) return messages
            val size = DumlMessage.sizeOf(waiting)
            if (size != null && waiting.size < size) return messages
            val message = size?.let { DumlMessage.decode(waiting.copyOf(it)) }
            if (message != null) messages += message
            // A start byte inside other data is not a message, so look on right after it.
            waiting = waiting.copyOfRange(if (message != null) size else 1, waiting.size)
        }
    }
}

/** The gimbal reports its angles about once a second, in tenths of a degree. */
internal fun DumlMessage.angles(): GimbalAngles? {
    if (commandSet != 0x04 || command != 0x05 || payload.size < 6) return null
    fun word(index: Int) = (payload[index * 2].toInt() and 0xff) or (payload[index * 2 + 1].toInt() shl 8)
    return GimbalAngles(pan = word(2) / 10f, tilt = ((1800 - word(0) + 1800).mod(3600) - 1800) / 10f, roll = -word(1) / 10f)
}

/** Null for anything but the answer to centring, which is zero when accepted. */
internal fun DumlMessage.isCenterRefused(): Boolean? =
    if (commandSet == 0x04 && command == 0x4c && payload.isNotEmpty()) payload[0] != 0.toByte() else null

/** The gimbal reports several times a second whether something is out of order, and whether it sleeps. */
internal fun DumlMessage.isAsleep(): Boolean? =
    if (commandSet == 0x04 && command == 0x27 && payload.size >= 5) payload[4].toInt() and 1 != 0 else null

/** Sent about once a second while the gimbal is awake. The voltage comes first, and the percentage last. */
internal fun DumlMessage.batteryPercent(): Int? =
    if (commandSet == 0x0d && command == 0x02 && payload.size >= 21) payload[20].toInt().takeIf { it in 0..100 } else null

/** Sent every few seconds while the motors adapt to the camera, ending with 100. */
internal fun DumlMessage.calibrationPercent(): Int? =
    if (commandSet == 0x04 && command == 0x6e && payload.size >= 4) payload[3].toInt().takeIf { it in 0..100 } else null

/** Notices when the gimbal stays where it is although it keeps being told to turn. */
internal class MovementCheck {
    private var last: GimbalAngles? = null
    private var pushes = 0
    private var stillReports = 0

    fun onSent(pan: Float, tilt: Float) {
        if (maxOf(abs(pan), abs(tilt)) >= CLEAR_SPEED) pushes++
    }

    /** Returns whether the gimbal is stuck, or null when this report does not tell. */
    fun onAngles(now: GimbalAngles): Boolean? {
        val before = last
        val wasPushed = pushes >= ENOUGH_PUSHES
        last = now
        pushes = 0
        if (before == null) return null
        // Panning past 180 degrees jumps to -180, which counts as movement too.
        if (abs(now.pan - before.pan) > MOVED || abs(now.tilt - before.tilt) > MOVED) {
            stillReports = 0
            return false
        }
        if (!wasPushed) {
            stillReports = 0
            return null
        }
        stillReports++
        return if (stillReports >= 2) true else null
    }

    private companion object {
        const val CLEAR_SPEED = 0.15f
        const val ENOUGH_PUSHES = 13
        const val MOVED = 0.5f
    }
}

/** What this app sends. All of it was confirmed on an RS 4 Mini by the projects named in the docs. */
internal object GimbalCommands {
    private const val STICK_CENTER = 1024
    private const val STICK_RANGE = 660
    private const val GIMBAL = 0x04

    /** The same as holding the virtual joystick in DJI's app. Speeds run from -1 to 1. */
    fun sticks(sequence: Int, pan: Float, tilt: Float, roll: Float = 0f): ByteArray {
        val values = listOf(stick(tilt), stick(roll), stick(pan), 0)
        val payload = values.flatMap { listOf(it.toByte(), (it shr 8).toByte()) }.toByteArray() + byteArrayOf(2)
        return DumlMessage(0x00, GIMBAL, sequence, 0x00, 0x04, 0x01, payload).encode()
    }

    fun center(sequence: Int): ByteArray =
        DumlMessage(0x02, GIMBAL, sequence, 0x40, 0x04, 0x4c, byteArrayOf(0xfe.toByte(), 0x01)).encode()

    /** One message per axis, as DJI's app sends them. The last axis stays off in both cases. */
    fun pushMode(isOn: Boolean, nextSequence: () -> Int): List<ByteArray> = listOf(0x14, 0x15, 0x16).map { key ->
        val value: Byte = if (isOn && key != 0x16) 1 else 0
        DumlMessage(0x02, GIMBAL, nextSequence(), 0x40, 0x04, 0x0f, byteArrayOf(key.toByte(), 1, value)).encode()
    }

    /** Recorded from the buttons in DJI's app. */
    fun sleep(sequence: Int, isAsleep: Boolean): ByteArray =
        DumlMessage(0x02, GIMBAL, sequence, 0x40, 0x04, 0x0f, byteArrayOf(0x23, 1, if (isAsleep) 1 else 0)).encode()

    /** Recorded from the calibration button in DJI's app. */
    fun calibrate(sequence: Int): ByteArray = DumlMessage(0x02, GIMBAL, sequence, 0x00, 0x04, 0x6a, byteArrayOf(0, 1, 1)).encode()

    /** Angles go out in tenths of a degree and the time in tenths of a second, within limits that are safe for a camera. */
    fun goTo(sequence: Int, angles: GimbalAngles, seconds: Float): ByteArray {
        val pan = (angles.pan.coerceIn(-180f, 180f) * 10).roundToInt()
        val tilt = (angles.tilt.coerceIn(-60f, 60f) * 10).roundToInt()
        val roll = (angles.roll.coerceIn(-30f, 30f) * -10).roundToInt()
        val time = (seconds.coerceIn(1f, 25f) * 10).roundToInt()
        val payload = byteArrayOf(
            pan.toByte(), (pan shr 8).toByte(), roll.toByte(), (roll shr 8).toByte(), tilt.toByte(), (tilt shr 8).toByte(), ABSOLUTE, time.toByte(),
        )
        return DumlMessage(0x02, GIMBAL, sequence, 0x40, 0x04, 0x14, payload).encode()
    }

    private const val ABSOLUTE: Byte = 0x05

    private fun stick(speed: Float) = STICK_CENTER + (speed.coerceIn(-1f, 1f) * STICK_RANGE).toInt()
}
