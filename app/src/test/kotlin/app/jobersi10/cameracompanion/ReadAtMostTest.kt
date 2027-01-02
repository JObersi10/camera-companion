package app.jobersi10.cameracompanion

import app.jobersi10.cameracompanion.edit.readAtMost
import java.io.ByteArrayInputStream
import java.io.InputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class ReadAtMostTest {
    private val bytes = ByteArray(20_000) { it.toByte() }

    /** Hands out little at a time, like a file from the internet. */
    private fun slow() = object : InputStream() {
        private val all = ByteArrayInputStream(bytes)
        override fun read() = all.read()
        override fun read(to: ByteArray, at: Int, count: Int) = all.read(to, at, minOf(count, 7))
    }

    @Test
    fun `everything is read, but never more than allowed`() {
        assertArrayEquals(bytes, slow().readAtMost(50_000))
        assertArrayEquals(bytes, slow().readAtMost(20_000))
        assertArrayEquals(bytes.copyOf(9_001), slow().readAtMost(9_001))
        assertArrayEquals(ByteArray(0), slow().readAtMost(0))
    }
}
