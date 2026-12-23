package io.github.jobersi10.cameracompanion.blackmagic

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** What kind of numbers a message holds, with the names and codes of the published protocol. */
internal enum class NumberKind(val code: Int, val bytes: Int) {
    Nothing(0, 1), Int8(1, 1), Int16(2, 2), Int32(3, 4), Int64(4, 8), Text(5, 1),
    /** A real number between -16 and 16, in steps of 1/2048. */
    Fixed16(128, 2),
}

/** One setting of the camera, named by its [group] and [parameter]. The numbers of [NumberKind.Fixed16] are kept as they are sent. */
internal data class BlackmagicMessage(val group: Int, val parameter: Int, val kind: NumberKind, val numbers: List<Long> = emptyList(), val isOffset: Boolean = false) {
    fun real(index: Int = 0): Float? = numbers.getOrNull(index)?.let { it / FIXED }

    fun encode(): ByteArray {
        val length = 4 + numbers.size * kind.bytes
        // Messages fill whole groups of four bytes, but the length does not count what is added for that.
        val buffer = ByteBuffer.allocate(4 + (length + 3) / 4 * 4).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put(EVERY_CAMERA).put(length.toByte()).put(0).put(0)
        buffer.put(group.toByte()).put(parameter.toByte()).put(kind.code.toByte()).put(if (isOffset) 1 else 0)
        numbers.forEach { number ->
            when (kind.bytes) {
                1 -> buffer.put(number.toByte())
                2 -> buffer.putShort(number.toShort())
                4 -> buffer.putInt(number.toInt())
                else -> buffer.putLong(number)
            }
        }
        return buffer.array()
    }

    companion object {
        private const val EVERY_CAMERA: Byte = -1
        private const val FIXED = 2048f

        fun fixed(value: Float): Long = (value * FIXED).roundToInt().coerceIn(-32768, 32767).toLong()

        /** A packet can hold several messages. What is damaged or unknown is left out. */
        fun decode(packet: ByteArray): List<BlackmagicMessage> {
            val buffer = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN)
            return buildList {
                while (buffer.remaining() >= 8) {
                    val start = buffer.position()
                    val length = buffer.get(start + 1).toInt() and 0xff
                    val command = buffer.get(start + 2).toInt()
                    if (length < 4 || start + 4 + length > buffer.limit()) return@buildList
                    val kind = NumberKind.entries.find { it.code == (buffer.get(start + 6).toInt() and 0xff) }
                    if (command == 0 && kind != null) {
                        val numbers = List((length - 4) / kind.bytes) { index ->
                            val at = start + 8 + index * kind.bytes
                            when (kind.bytes) { 1 -> buffer.get(at).toLong(); 2 -> buffer.getShort(at).toLong(); 4 -> buffer.getInt(at).toLong(); else -> buffer.getLong(at) }
                        }
                        add(BlackmagicMessage(buffer.get(start + 4).toInt() and 0xff, buffer.get(start + 5).toInt() and 0xff, kind, numbers, buffer.get(start + 7).toInt() == 1))
                    }
                    buffer.position((start + 4 + (length + 3) / 4 * 4).coerceAtMost(buffer.limit()))
                }
            }
        }
    }
}
