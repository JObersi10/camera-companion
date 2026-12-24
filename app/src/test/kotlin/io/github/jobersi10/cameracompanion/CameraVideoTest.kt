package io.github.jobersi10.cameracompanion

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.CameraLibrary
import io.github.jobersi10.cameracompanion.core.CameraShot
import io.github.jobersi10.cameracompanion.core.MediaKind
import io.github.jobersi10.cameracompanion.video.CameraVideo
import io.github.jobersi10.cameracompanion.video.CameraVideoSource
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CameraVideoTest {
    private val content = ByteArray(5_000_000) { (it * 7 + it / 251).toByte() }
    private val asked = mutableListOf<Long>()
    private var sent = 0
    private var isGone = false

    private val card = object : CameraLibrary {
        override fun shots(): Flow<List<CameraShot>> = emptyFlow()
        override suspend fun thumbnail(file: CameraFile, isLarge: Boolean): ByteArray? = null
        override suspend fun download(file: CameraFile, offset: Long, write: suspend (ByteArray) -> Unit) {
            asked += offset
            if (isGone) throw IOException("Gone")
            for (from in offset.toInt() until content.size step 100_000) {
                val part = content.copyOfRange(from, minOf(content.size, from + 100_000))
                sent += part.size
                write(part)
            }
        }
    }
    private val source = CameraVideoSource(CameraVideo(card, CameraFile(1, "A.MP4", MediaKind.Video, content.size.toLong())))

    private fun read(from: Long, length: Int): ByteArray {
        val opened = source.open(DataSpec.Builder().setUri(Uri.EMPTY).setPosition(from).build())
        assertEquals(content.size - from, opened)
        val result = ByteArray(length)
        var done = 0
        while (done < length) done += source.read(result, done, minOf(70_000, length - done)).also { check(it > 0) }
        source.close()
        return result
    }

    @Test
    fun `any part of a video on the camera can be read, and only what is needed is sent`() {
        assertArrayEquals(content.copyOfRange(0, 1_000), read(0, 1_000))
        assertEquals("not the whole file", 2_100_000, sent)
        // Players look at the end for the table of contents, and then return to the beginning.
        assertArrayEquals(content.copyOfRange(4_900_000, 5_000_000), read(4_900_000, 100_000))
        assertArrayEquals(content.copyOfRange(1_000, 3_000_000), read(1_000, 2_999_000))
        assertEquals("each piece once", listOf(0L, 4_194_304L, 2_097_152L), asked)
    }

    @Test
    fun `it ends at the end, and a lost camera is an error and not the end`() {
        source.open(DataSpec.Builder().setUri(Uri.EMPTY).setPosition(content.size.toLong()).build())
        assertEquals(C.RESULT_END_OF_INPUT, source.read(ByteArray(10), 0, 10))
        source.close()
        isGone = true
        source.open(DataSpec(Uri.EMPTY))
        assertThrows(IOException::class.java) { source.read(ByteArray(10), 0, 10) }
    }
}
