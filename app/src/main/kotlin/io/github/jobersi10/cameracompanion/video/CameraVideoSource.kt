package io.github.jobersi10.cameracompanion.video

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.CameraLibrary
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import kotlinx.coroutines.runBlocking

/** The last few pieces of a [file] that is still on the camera. Players jump between its beginning and its end. */
class CameraVideo(private val library: CameraLibrary, val file: CameraFile) {
    private val pieces = object : LinkedHashMap<Long, ByteArray>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Long, ByteArray>) = size > KEPT_PIECES
    }

    /** Ends a download that has brought enough. Nothing went wrong, so it needs no trace. */
    private class Enough : Exception() {
        override fun fillInStackTrace() = this
    }

    /** The piece with the byte at [position], and where it begins. Waits for the camera. */
    @Synchronized
    fun pieceAt(position: Long): Pair<Long, ByteArray> {
        val start = position - position % PIECE_BYTES
        val known = pieces[start]
        if (known != null) return start to known
        val wanted = minOf(PIECE_BYTES, file.size - start).toInt()
        val bytes = ByteArrayOutputStream(wanted)
        try {
            runBlocking {
                library.download(file, start) {
                    bytes.write(it, 0, minOf(it.size, wanted - bytes.size()))
                    // The last piece ends by itself, which tells the camera that nobody waits any more.
                    if (bytes.size() >= wanted && start + wanted < file.size) throw Enough()
                }
            }
        } catch (_: Enough) {
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("No longer wanted")
        }
        if (bytes.size() < wanted) throw IOException("The camera sent ${bytes.size()} of $wanted bytes")
        return start to bytes.toByteArray().also { pieces[start] = it }
    }

    private companion object {
        /** As much as a Sony camera is asked for at once. */
        const val PIECE_BYTES = 2L * 1024 * 1024
        const val KEPT_PIECES = 6
    }
}

/** Lets the video player read from a camera as if the file was here. */
@OptIn(UnstableApi::class)
class CameraVideoSource(private val video: CameraVideo) : BaseDataSource(true) {
    private var uri: Uri? = null
    private var position = 0L
    private var left = 0L

    override fun open(spec: DataSpec): Long {
        transferInitializing(spec)
        uri = spec.uri
        position = spec.position
        if (position > video.file.size) throw IOException("Beyond the end")
        left = if (spec.length == C.LENGTH_UNSET.toLong()) video.file.size - position else minOf(spec.length, video.file.size - position)
        transferStarted(spec)
        return left
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (left == 0L) return C.RESULT_END_OF_INPUT
        val (start, piece) = video.pieceAt(position)
        val from = (position - start).toInt()
        val count = minOf(length.toLong(), left, (piece.size - from).toLong()).toInt()
        piece.copyInto(buffer, offset, from, from + count)
        position += count
        left -= count
        bytesTransferred(count)
        return count
    }

    override fun getUri() = uri

    override fun close() {
        if (uri == null) return
        uri = null
        transferEnded()
    }
}
