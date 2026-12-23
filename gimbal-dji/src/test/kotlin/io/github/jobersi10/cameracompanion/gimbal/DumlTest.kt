package io.github.jobersi10.cameracompanion.gimbal

import org.junit.Assert.assertEquals
import org.junit.Test

class DumlTest {
    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    /** Messages recorded from DJI's own app, published by the rs4-remote project. */
    @Test
    fun `messages match recordings of the original app byte for byte`() {
        val sticks = DumlMessage(
            0x00, 0x04, 247, 0x00, 0x04, 0x01, byteArrayOf(0, 4, 0, 4, 0x54, 4, 0, 0, 2),
        )
        assertEquals("551604fc0004f700000401000400045404000002c78a", sticks.encode().hex())
        assertEquals("550d043302e52c0040000e649d", DumlMessage(0x02, 0xe5, 0x2c, 0x40, 0, 0x0e, ByteArray(0)).encode().hex())
    }

    @Test
    fun `speeds become stick positions within the allowed range`() {
        fun values(pan: Float, tilt: Float) = GimbalCommands.sticks(1, pan, tilt).let { bytes ->
            List(3) { (bytes[11 + it * 2].toInt() and 0xff) or (bytes[12 + it * 2].toInt() shl 8) }
        }
        assertEquals(listOf(1024, 1024, 1024), values(0f, 0f))
        assertEquals(listOf(364, 1024, 1684), values(pan = 5f, tilt = -5f))
        assertEquals(listOf(1024, 1024, 1354), values(pan = 0.5f, tilt = 0f))
    }
}
