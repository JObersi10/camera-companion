package io.github.jobersi10.cameracompanion.sony.protocol

import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class PtpIpPacket(val type: Int, val body: ByteArray = ByteArray(0)) {
    fun reader(): ByteBuffer = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN)
}

internal object PacketType {
    const val INIT_COMMAND_REQUEST = 1
    const val INIT_COMMAND_ACK = 2
    const val INIT_EVENT_REQUEST = 3
    const val INIT_EVENT_ACK = 4
    const val INIT_FAIL = 5
    const val OPERATION_REQUEST = 6
    const val OPERATION_RESPONSE = 7
    const val EVENT = 8
    const val START_DATA = 9
    const val DATA = 10
    const val END_DATA = 12
    const val PROBE_REQUEST = 13
    const val PROBE_RESPONSE = 14
}

internal fun littleEndian(size: Int, write: ByteBuffer.() -> Unit): ByteArray =
    ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(write).array()

internal fun ByteBuffer.uint16(): Int = short.toInt() and 0xffff
internal fun ByteBuffer.uint8(): Int = get().toInt() and 0xff

internal fun OutputStream.writePacket(packet: PtpIpPacket) {
    val bytes = littleEndian(HEADER_BYTES + packet.body.size) {
        putInt(HEADER_BYTES + packet.body.size)
        putInt(packet.type)
        put(packet.body)
    }
    write(bytes)
    flush()
}

internal fun DataInputStream.readPacket(): PtpIpPacket {
    val length = Integer.reverseBytes(readInt())
    val type = Integer.reverseBytes(readInt())
    if (length !in HEADER_BYTES..MAX_PACKET_BYTES) throw IOException("Invalid PTP/IP packet length $length")
    return PtpIpPacket(type, ByteArray(length - HEADER_BYTES).also(::readFully))
}

private const val HEADER_BYTES = 8
internal const val MAX_PACKET_BYTES = 8 * 1024 * 1024
