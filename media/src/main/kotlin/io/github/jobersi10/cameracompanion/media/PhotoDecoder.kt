package io.github.jobersi10.cameracompanion.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.EOFException
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.sqrt

/** Opens JPEG, PNG, WebP, HEIF, Sony HIF and Sony ARW. ARW shows the JPEG the camera stored in it. */
object PhotoDecoder {
    const val FULL_SIZE = 16384

    /**
     * [maxSize] is the wanted length of the longer side. Returns null if the photo cannot be read. Android cannot draw
     * photos of 27 megapixels and more, so they are made smaller, unless this one is only [forFile].
     */
    suspend fun decode(context: Context, uri: Uri, maxSize: Int, forFile: Boolean = false): Bitmap? = withContext(Dispatchers.IO) {
        guarded(forFile) {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                FileInputStream(descriptor.fileDescriptor).channel.use { decode(it, maxSize) }
            }
        }
    }

    suspend fun decode(data: ByteArray, maxSize: Int): Bitmap? = withContext(Dispatchers.Default) {
        guarded(forFile = false) { decodeEncoded(data, maxSize) }
    }

    private inline fun guarded(forFile: Boolean, block: () -> Bitmap?): Bitmap? = try {
        block()?.let { if (forFile) it else it.drawable() }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    } catch (_: OutOfMemoryError) {
        // A single very large photo must not end the app.
        null
    }

    private fun decode(channel: FileChannel, maxSize: Int): Bitmap? {
        val size = channel.size()
        val previews = findArwPreviews(size) { offset, length -> channel.readRange(offset, length) }
        if (previews != null && previews.jpegs.isNotEmpty()) return decodeArw(channel, previews, maxSize)
        if (size > MAX_FILE_BYTES) return null
        return decodeEncoded(channel.readRange(0, size.toInt()), maxSize)
    }

    internal fun decodeArw(channel: FileChannel, previews: ArwPreviews, maxSize: Int): Bitmap? {
        var data = ByteArray(0)
        for (jpeg in previews.jpegs) {
            data = channel.readRange(jpeg.offset, jpeg.length)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            if (maxOf(bounds.outWidth, bounds.outHeight) >= maxSize) break
        }
        return decodePlatform(data, maxSize).oriented(previews.orientation)
    }

    private fun decodeEncoded(data: ByteArray, maxSize: Int): Bitmap? {
        val isHeif = data.size > 12 && String(data, 4, 4, Charsets.US_ASCII) == "ftyp"
        return (if (isHeif) HeifDecoder.decode(data, maxSize) else null) ?: decodePlatform(data, maxSize)
    }

    private fun decodePlatform(data: ByteArray, maxSize: Int): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(data))) { decoder, info, _ ->
            val largest = maxOf(info.size.width, info.size.height)
            if (largest > maxSize) decoder.setTargetSampleSize(maxOf(1, largest / maxSize))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }

    /** Android refuses to draw a bitmap above this size and would end the app instead. */
    private fun Bitmap.drawable(): Bitmap {
        if (allocationByteCount <= MAX_DRAWABLE_BYTES) return this
        val factor = sqrt(MAX_DRAWABLE_BYTES.toDouble() / allocationByteCount)
        return Bitmap.createScaledBitmap(this, (width * factor).toInt(), (height * factor).toInt(), true)
    }

    /** The JPEGs inside a RAW file are stored unrotated, with the rotation noted separately. */
    private fun Bitmap.oriented(orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            3 -> matrix.setRotate(180f)
            6 -> matrix.setRotate(90f)
            8 -> matrix.setRotate(270f)
            else -> return this
        }
        return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
    }

    private const val MAX_FILE_BYTES = 256L * 1024 * 1024
    private const val MAX_DRAWABLE_BYTES = 100 * 1024 * 1024
}

/** Reads exactly this part of the file. */
internal fun FileChannel.readRange(offset: Long, length: Int): ByteArray {
    val buffer = ByteBuffer.allocate(length)
    while (buffer.hasRemaining()) {
        if (read(buffer, offset + buffer.position()) < 0) throw EOFException()
    }
    return buffer.array()
}
