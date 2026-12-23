package io.github.jobersi10.cameracompanion.gopro

/*
 * GoPro's Bluetooth messages, as published in Open GoPro. A message is cut into packets of at most 20
 * bytes. The first starts with the length, the others with a counter.
 */

private const val PACKET = 20

fun goProPackets(message: ByteArray): List<ByteArray> {
    require(message.size < 1 shl 13)
    val header = if (message.size < 32) byteArrayOf(message.size.toByte())
    else byteArrayOf((0x20 or (message.size shr 8)).toByte(), message.size.toByte())
    val first = minOf(PACKET - header.size, message.size)
    val rest = message.drop(first).chunked(PACKET - 1)
        .mapIndexed { index, part -> byteArrayOf((0x80 or (index and 0x0f)).toByte()) + part.toByteArray() }
    return listOf(header + message.copyOf(first)) + rest
}

/** Puts the packets of one characteristic back together. */
class GoProAssembler {
    private var expected = 0
    private var message = ByteArray(0)

    /** Returns a message once its last packet has arrived. */
    fun add(packet: ByteArray): ByteArray? {
        if (packet.isEmpty()) return null
        fun at(index: Int) = packet.getOrElse(index) { 0 }.toInt() and 0xff
        val skipped = when {
            at(0) and 0x80 != 0 -> 1.takeIf { expected > 0 } ?: return null
            at(0) shr 5 == 0 -> start(at(0), 1)
            at(0) shr 5 == 1 -> start((at(0) and 0x1f shl 8) or at(1), 2)
            at(0) shr 5 == 2 -> start((at(1) shl 8) or at(2), 3)
            else -> return null
        }
        message += packet.copyOfRange(minOf(skipped, packet.size), packet.size)
        if (message.size < expected) return null
        return message.copyOf(expected).also { expected = 0 }
    }

    private fun start(length: Int, headerSize: Int): Int {
        expected = length
        message = ByteArray(0)
        return headerSize
    }
}

object GoProCommand {
    val ACCESS_POINT_ON = byteArrayOf(0x17, 1, 1)
    val KEEP_ALIVE = byteArrayOf(91, 1, 66)

    /** Ends the pairing screen of the camera. The name must not be empty, but nothing shows it. */
    val PAIRING_DONE = byteArrayOf(0x03, 0x01, 0x08, 0x00, 0x12, 5) + "phone".toByteArray()

    /** Asks which values the given settings accept right now. */
    fun capabilities(settings: List<Int>) = byteArrayOf(CAPABILITIES) + settings.map(Int::toByte).toByteArray()
    const val CAPABILITIES: Byte = 0x32
}

/** The values that every setting accepts, or null if [message] is not the answer to that question. */
fun parseCapabilities(message: ByteArray): Map<Int, List<Long>>? {
    if (message.size < 2 || message[0] != GoProCommand.CAPABILITIES || message[1].toInt() != 0) return null
    val found = LinkedHashMap<Int, MutableList<Long>>()
    var index = 2
    while (index + 2 <= message.size) {
        val setting = message[index].toInt() and 0xff
        val length = message[index + 1].toInt() and 0xff
        val end = index + 2 + length
        if (end > message.size) return null
        val values = found.getOrPut(setting) { mutableListOf() }
        if (length in 1..8) values += message.slice(index + 2 until end).fold(0L) { all, byte -> (all shl 8) or (byte.toLong() and 0xff) }
        index = end
    }
    return found
}
