package io.github.jobersi10.cameracompanion.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ArwPreviewsTest {
    private fun find(file: ByteArray) =
        findArwPreviews(file.size.toLong()) { offset, length -> file.copyOfRange(offset.toInt(), offset.toInt() + length) }

    private fun tiff(nextOfLast: Int, vararg jpegs: Pair<Int, Int>): ByteArray {
        val buffer = ByteBuffer.allocate(1000).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("II".toByteArray()).putShort(42).putInt(8)
        jpegs.forEachIndexed { index, (offset, length) ->
            buffer.position(8 + index * 42)
            buffer.putShort(3)
            listOf(0x0112 to 8, 0x0201 to offset, 0x0202 to length).forEach { (tag, value) ->
                buffer.putShort(tag.toShort()).putShort(4).putInt(1).putInt(value)
            }
            buffer.putInt(if (index == jpegs.lastIndex) nextOfLast else 8 + (index + 1) * 42)
        }
        return buffer.array()
    }

    @Test
    fun `lists previews from every directory, smallest first`() {
        val previews = find(tiff(0, 500 to 200, 300 to 50, 700 to 300))!!
        assertEquals(listOf(50, 200, 300), previews.jpegs.map { it.length })
        assertEquals(8, previews.orientation)
    }

    @Test
    fun `ignores previews outside the file and directories that loop`() {
        assertEquals(listOf(50), find(tiff(0, 500 to 5000, 300 to 50))!!.jpegs.map { it.length })
        assertEquals(8, find(tiff(8, 300 to 50))!!.jpegs.size)
    }

    @Test
    fun `other files are not mistaken for raw`() {
        assertNull(find(ByteArray(100)))
        assertNull(find(ByteArray(3)))
    }
}
