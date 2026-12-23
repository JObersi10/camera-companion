package io.github.jobersi10.cameracompanion.blackmagic

import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlackmagicTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    /** The examples are from the published manual, there for camera 4 instead of all. */
    @Test
    fun `messages look like the examples in the manual`() {
        assertArrayEquals(bytes(255, 4, 0, 0, 0, 1, 0, 0), BlackmagicState.AUTOFOCUS.encode())
        assertArrayEquals(bytes(255, 8, 0, 0, 1, 5, 3, 0, 0x10, 0x27, 0, 0), BlackmagicMessage(1, 5, NumberKind.Int32, listOf(10_000)).encode())
        assertArrayEquals(bytes(255, 9, 0, 0, 1, 0, 1, 0, 24, 1, 3, 0, 0, 0, 0, 0), BlackmagicMessage(1, 0, NumberKind.Int8, listOf(24, 1, 3, 0, 0)).encode())
        assertArrayEquals(bytes(255, 6, 0, 0, 4, 2, 128, 1, 0x33, 1, 0, 0), BlackmagicMessage(4, 2, NumberKind.Fixed16, listOf(BlackmagicMessage.fixed(0.15f)), isOffset = true).encode())
    }

    @Test
    fun `several messages in one packet are read, and the rest of a damaged one is left`() {
        val packet = bytes(4, 5, 0, 0, 10, 1, 1, 0, 2, 0, 0, 0) + bytes(255, 8, 0, 0, 1, 14, 3, 0, 0x20, 3, 0, 0) + bytes(255, 40, 0, 0, 1, 2, 2, 0)
        val messages = BlackmagicMessage.decode(packet)
        assertEquals(listOf(BlackmagicMessage(10, 1, NumberKind.Int8, listOf(2)), BlackmagicMessage(1, 14, NumberKind.Int32, listOf(800))), messages)
        assertTrue(BlackmagicMessage.decode(bytes(1, 2, 3)).isEmpty())
        messages.forEach { assertEquals(listOf(it), BlackmagicMessage.decode(it.encode())) }
    }

    private fun state(vararg messages: BlackmagicMessage) = BlackmagicState().apply { messages.forEach(::update) }
    private fun BlackmagicState.label(kind: SettingKind) = status.settings.find { it.kind == kind }?.current?.label

    @Test
    fun `what the camera tells becomes settings`() {
        val state = state(
            BlackmagicMessage(0, 2, NumberKind.Fixed16, listOf(BlackmagicMessage.fixed(2.97f))), BlackmagicMessage(1, 2, NumberKind.Int16, listOf(5600, 10)),
            BlackmagicMessage(1, 9, NumberKind.Int16, listOf(24, 24, 6144, 3456, 1)), BlackmagicMessage(1, 11, NumberKind.Int32, listOf(17280)),
            BlackmagicMessage(1, 14, NumberKind.Int32, listOf(800)), BlackmagicMessage(10, 0, NumberKind.Int8, listOf(3, 3)), BlackmagicMessage(10, 1, NumberKind.Int8, listOf(2, 0, 0)),
        )
        assertEquals("f/2.8", state.label(SettingKind.Aperture))
        assertEquals("172.8°", state.label(SettingKind.ShutterSpeed))
        assertEquals("5600 K", state.label(SettingKind.ColorTemperature))
        assertEquals("6144 × 3456", state.label(SettingKind.Resolution))
        assertEquals("23.98 fps", state.label(SettingKind.VideoFrameRate))
        assertEquals("Blackmagic RAW 5:1", state.label(SettingKind.VideoFormat))
        assertTrue(state.isRecording && state.status.isRecording)
        assertNull(state.label(SettingKind.DynamicRange))
    }

    @Test
    fun `changes keep what belongs together`() {
        val state = state(BlackmagicMessage(1, 2, NumberKind.Int16, listOf(5600, 10)), BlackmagicMessage(1, 12, NumberKind.Int32, listOf(50)))
        assertEquals(BlackmagicMessage(1, 2, NumberKind.Int16, listOf(3200, 10)), state.change(SettingKind.ColorTemperature, SettingOption(3200, "")))
        // This camera counts in fractions of a second, so it is told so.
        assertEquals(BlackmagicMessage(1, 12, NumberKind.Int32, listOf(100)), state.change(SettingKind.ShutterSpeed, SettingOption(100, "")))
        assertNull(state.change(SettingKind.VideoFormat, SettingOption(1, "")))
        assertArrayEquals(bytes(255, 5, 0, 0, 10, 1, 1, 0, 2, 0, 0, 0), BlackmagicState.record(true).encode())
        state.update(BlackmagicMessage(1, 12, NumberKind.Int32, listOf(5), isOffset = true))
        assertEquals("1/50", state.label(SettingKind.ShutterSpeed))
        assertFalse(state.isRecording)
    }
}
