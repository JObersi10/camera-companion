package io.github.jobersi10.cameracompanion.sony.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class LocationPacketTest {
    private fun packet(zone: String, includeZone: Boolean) =
        locationPacket(12.5, -69.5, Instant.parse("2026-07-04T05:06:07Z"), ZoneId.of(zone), includeZone)

    private fun ByteArray.hex(from: Int, to: Int) = copyOfRange(from, to).joinToString("") { "%02x".format(it) }

    @Test
    fun `short message holds position and universal time`() {
        val bytes = packet("Europe/Berlin", includeZone = false)
        assertEquals(91, bytes.size)
        assertEquals("00590802fc0000001010" + "10", bytes.hex(0, 11))
        assertEquals("07735940" + "d6932440", bytes.hex(11, 19))
        assertEquals("07ea0704050607", bytes.hex(19, 26))
    }

    @Test
    fun `long message separates the time zone from daylight saving`() {
        val berlin = packet("Europe/Berlin", includeZone = true)
        assertEquals(95, berlin.size)
        assertEquals("005d0802fc03", berlin.hex(0, 6))
        assertEquals("003c003c", berlin.hex(91, 95))
        assertEquals("ff100000", packet("America/Curacao", includeZone = true).hex(91, 95))
    }

    @Test
    fun `time zone flag is read from the feature record`() {
        assertTrue(wantsTimeZone(byteArrayOf(6, 16, 0, 0x9c.toByte(), 2, 0, 0)))
        assertFalse(wantsTimeZone(byteArrayOf(6, 16, 0, 0x9c.toByte(), 0, 0, 0)))
        assertFalse(wantsTimeZone(null))
    }
}
