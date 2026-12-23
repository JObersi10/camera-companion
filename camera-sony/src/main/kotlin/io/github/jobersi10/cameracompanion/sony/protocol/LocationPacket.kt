package io.github.jobersi10.cameracompanion.sony.protocol

import java.nio.ByteBuffer
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

private const val BASE_BYTES = 91
private const val ZONE_BYTES = 4
private const val PADDING_BYTES = 65

/** Whether the camera's feature record asks for the time zone along with each position. */
internal fun wantsTimeZone(features: ByteArray?): Boolean = features != null && features.size >= 5 && features[4].toInt() and 2 != 0

/** Sony's location message. Unlike the rest of the protocol, its numbers are big-endian. */
internal fun locationPacket(
    latitude: Double,
    longitude: Double,
    time: Instant,
    zone: ZoneId,
    includeZone: Boolean,
): ByteArray {
    val size = if (includeZone) BASE_BYTES + ZONE_BYTES else BASE_BYTES
    val utc = time.atOffset(ZoneOffset.UTC)
    return ByteBuffer.allocate(size).apply {
        putShort((size - 2).toShort())
        put(byteArrayOf(0x08, 0x02, 0xfc.toByte(), if (includeZone) 3 else 0, 0, 0, 0x10, 0x10, 0x10))
        putInt((latitude * 1e7).toInt())
        putInt((longitude * 1e7).toInt())
        putShort(utc.year.toShort())
        put(utc.monthValue.toByte())
        put(utc.dayOfMonth.toByte())
        put(utc.hour.toByte())
        put(utc.minute.toByte())
        put(utc.second.toByte())
        put(ByteArray(PADDING_BYTES))
        if (includeZone) {
            val standard = zone.rules.getStandardOffset(time).totalSeconds / 60
            val daylight = (zone.rules.getDaylightSavings(time).seconds / 60).toInt()
            putShort(standard.toShort())
            putShort(daylight.toShort())
        }
    }.array()
}
