package io.github.jobersi10.cameracompanion

import io.github.jobersi10.cameracompanion.gopro.Plane
import io.github.jobersi10.cameracompanion.gopro.TransportStream
import io.github.jobersi10.cameracompanion.gopro.nv21
import io.github.jobersi10.cameracompanion.gopro.videoSettings
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** With a second of real video and sound, made with ffmpeg. */
class TransportStreamTest {
    private val stream = javaClass.getResourceAsStream("/stream.ts")!!.readBytes()

    private fun pictures(data: ByteArray, perMessage: Int = 7 * 188) = buildList {
        val reader = TransportStream(::add)
        data.asList().chunked(perMessage).forEach { reader.add(it.toByteArray()) }
    }

    @Test
    fun `every picture is found among sound and tables`() {
        val found = pictures(stream)
        // The last one is only complete once another begins.
        assertEquals(29, found.size)
        assertTrue(found.all { it[0].toInt() == 0 && it[1].toInt() == 0 })
    }

    @Test
    fun `the first picture carries the settings, most others do not`() {
        val found = pictures(stream)
        val settings = videoSettings(found.first())
        assertNotNull(settings)
        assertEquals(listOf(0, 0, 0, 1, 7), settings!!.take(5).mapIndexed { i, byte -> if (i == 4) byte.toInt() and 0x1f else byte.toInt() })
        assertNull(videoSettings(found[1]))
        assertEquals(2, found.count { videoSettings(it) != null })
    }

    @Test
    fun `a lost message costs its picture, but not the ones after it`() {
        val start = 188 * 21
        val damaged = stream.copyOf(start) + stream.copyOfRange(start + 188 * 3, stream.size)
        val found = pictures(damaged)
        assertTrue("${found.size}", found.size in 24..28)
        assertArrayEquals(pictures(stream).last(), found.last())
    }

    @Test
    fun `noise is skipped`() {
        assertEquals(29, pictures(ByteArray(50) { it.toByte() } + stream, perMessage = Int.MAX_VALUE).size)
    }

    @Test
    fun `colours are put in order from both common layouts`() {
        val light = Plane(byteArrayOf(1, 2, 9, 3, 4, 9), rowStride = 3, pixelStride = 1)
        val expected = byteArrayOf(1, 2, 3, 4, 6, 5)
        assertArrayEquals(expected, nv21(2, 2, 0, 0, listOf(light, Plane(byteArrayOf(5), 1, 1), Plane(byteArrayOf(6), 1, 1))))
        assertArrayEquals(expected, nv21(2, 2, 0, 0, listOf(light, Plane(byteArrayOf(5, 6), 2, 2), Plane(byteArrayOf(6, 5), 2, 2))))
    }
}
