package io.github.jobersi10.cameracompanion.media

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class LensFaultsTest {
    /** The header, a directory that points to the one of the sensor, and that one with both corrections. */
    private fun file(distortionSwitch: Int) = ByteBuffer.allocate(300).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("II".toByteArray()).putShort(42).putInt(8)
        putShort(1).entry(0x014a, 4, 1, 100).putInt(0)
        position(100)
        putShort(4)
        entry(0x7034, 3, 1, 1).entry(0x7035, 8, 7, 200).entry(0x7036, 3, 1, distortionSwitch).entry(0x7037, 8, 5, 220)
        position(200)
        listOf(4, -10, -20, 30, 40, 0, 0).forEach { putShort(it.toShort()) }
        position(220)
        listOf(3, 0, 100, 618, 618).forEach { putShort(it.toShort()) }
    }.array()

    private fun ByteBuffer.entry(tag: Int, type: Int, count: Int, value: Int) =
        putShort(tag.toShort()).putShort(type.toShort()).putInt(count).putInt(value)

    private fun read(file: ByteArray) = findLensFaults(file.size.toLong()) { offset, length -> file.copyOfRange(offset.toInt(), offset.toInt() + length) }

    @Test
    fun `reads as many numbers as the first one says`() {
        val faults = read(file(distortionSwitch = 1))
        assertArrayEquals(intArrayOf(0, 100, 618), faults.distortion)
        assertArrayEquals(intArrayOf(-10, -20), faults.red)
        assertArrayEquals(intArrayOf(30, 40), faults.blue)
    }

    @Test
    fun `respects a correction that is switched off, and files without any`() {
        assertEquals(0, read(file(distortionSwitch = 0)).distortion.size)
        assertEquals(0, read(ByteArray(64)).distortion.size)
    }
}
