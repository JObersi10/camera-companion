package io.github.jobersi10.cameracompanion.sony.protocol

import io.github.jobersi10.cameracompanion.core.SetupResult
import io.github.jobersi10.cameracompanion.core.WifiBand
import io.github.jobersi10.cameracompanion.core.WifiBands
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupMessagesTest {
    private fun clock(zone: String, month: Int) =
        clockMessage(ZonedDateTime.of(2026, month, 22, 21, 45, 9, 0, ZoneId.of(zone))).map { it.toInt() }

    @Test
    fun `clock message carries local time, daylight saving and the standard offset`() {
        // 2026 is 7 times 256 plus 234, and 234 is -22 as a signed byte.
        assertEquals(listOf(12, 0, 0, 7, -22, 12, 22, 21, 45, 9, 0, -5, 0), clock("America/New_York", 12))
        assertEquals(listOf(12, 0, 0, 7, -22, 7, 22, 21, 45, 9, 1, -5, 0), clock("America/New_York", 7))
        assertEquals(listOf(5, 45), clock("Asia/Kathmandu", 1).takeLast(2))
        assertEquals(listOf(-3, 30), clock("America/St_Johns", 1).takeLast(2))
        assertEquals(listOf(0, 0), clock("UTC", 1).takeLast(2))
    }

    @Test
    fun `clock answers are told apart from other settings`() {
        assertTrue(isAnswerTo(CLOCK_SETTING, byteArrayOf(7, 0, 4, 1, 0, 0, 0, 0)))
        assertFalse(isAnswerTo(CLOCK_SETTING, byteArrayOf(7, 0, 3, 1, 0, 0, 0, 0)))
        assertEquals(SetupResult.Done, parseSettingAnswer(byteArrayOf(7, 0, 4, 1, 0, 0, 0, 0)))
        assertEquals(SetupResult.Refused, parseSettingAnswer(byteArrayOf(7, 0, 4, 0, 0, 0, 0, 1)))
    }

    @Test
    fun `network fields and answers`() {
        assertArrayEquals(byteArrayOf(0, 6, 0, 0, 72, 111, 109, 101), networkField("Home".encodeToByteArray()))
        assertArrayEquals(byteArrayOf(0, 3, 0, 0, 1), networkField(byteArrayOf(1)))
        fun answer(result: Int, detail: Int) = parseNetworkAnswer(byteArrayOf(7, 0, 0, result.toByte(), 0, 0, 0, detail.toByte()))
        assertEquals(SetupResult.Done, answer(0, 0))
        assertEquals(SetupResult.WrongPassword, answer(2, 2))
        assertEquals(SetupResult.NetworkNotFound, answer(3, 2))
        assertEquals(SetupResult.NetworkListFull, answer(3, 4))
        assertEquals(SetupResult.WrongPassword, answer(3, 6))
        assertEquals(SetupResult.Refused, answer(1, 0))
        assertEquals(SetupResult.Refused, parseNetworkAnswer(byteArrayOf(1)))
    }

    @Test
    fun `wifi bands`() {
        assertEquals(WifiBands(WifiBand.Ghz5, setOf(WifiBand.Ghz24, WifiBand.Ghz5)), parseBands(byteArrayOf(4, 0, 0, 2, 3)))
        assertEquals(WifiBands(WifiBand.Ghz24, setOf(WifiBand.Ghz24)), parseBands(byteArrayOf(4, 0, 0, 1, 1)))
        assertEquals(null, parseBands(byteArrayOf(4, 0, 0)))
        assertArrayEquals(byteArrayOf(3, 0, 0, 0), bandMessage(WifiBand.Ghz24))
        assertTrue(isAnswerTo(BAND_SETTING, byteArrayOf(7, 0, 16, 1, 0, 0, 0, 0)))
    }
}
