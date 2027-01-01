package app.jobersi10.cameracompanion.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.sqrt

/** Opens JPEG, PNG, WebP, HEIF, HIF and RAW. A RAW file shows the JPEG that the camera stored in it, and is only developed if that is too small. */
object PhotoDecoder {
    const val FULL_SIZE = 16384

    /**
     * [maxSize] is the wanted length of the longer side. Returns null if the photo cannot be read. Android cannot draw
     * photos of 27 megapixels and more, so they are made smaller, unless this one is only [forFile]. Then a RAW file whose own JPEG
     * is much smaller than the photo is developed, so that nobody keeps a tiny copy.
     */
    suspend fun decode(context: Context, uri: Uri, maxSize: Int, forFile: Boolean = false): Bitmap? = withContext(Dispatchers.IO) {
        guarded(forFile) {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                FileInputStream(descriptor.fileDescriptor).channel.use { decode(descriptor.fd, it, maxSize, forFile) }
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

    private fun decode(descriptor: Int, channel: FileChannel, maxSize: Int, forFile: Boolean): Bitmap? {
        val size = channel.size()
        openRaw(descriptor, channel)?.let { raw ->
            val preview = decodePreview(channel, raw, maxSize)
            val wanted = if (forFile) DeepNative.previews(descriptor)?.getOrNull(1)?.let { (it * ENOUGH_OF_IT).toInt() } ?: 0 else 0
            if (preview != null && maxOf(preview.width, preview.height) >= minOf(maxSize, maxOf(wanted, SMALLEST_PREVIEW))) return preview
            return try {
                val photo = DeepDecoder.develop(descriptor, channel, raw, maxSize) ?: return preview
                try { photo.toBitmap() } finally { photo.release() }
            } catch (error: OutOfMemoryError) {
                preview ?: throw error
            }
        }
        if (size > MAX_FILE_BYTES) return null
        return decodeEncoded(channel.readRange(0, size.toInt()), maxSize)
    }

    /** The smallest JPEG of a RAW file that is large enough, or the largest there is. Null if it has none that can be read. */
    internal fun decodePreview(channel: FileChannel, raw: RawFile, maxSize: Int): Bitmap? {
        var best: ByteArray? = null
        var bestSize = 0
        for (jpeg in raw.previews.jpegs) {
            val data = channel.readRange(jpeg.offset, jpeg.length)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            val size = maxOf(bounds.outWidth, bounds.outHeight)
            if (size > bestSize) {
                best = data
                bestSize = size
            }
            if (size >= maxSize) break
        }
        val data = best ?: return null
        val picture = decodePlatform(data, maxSize)
        val orientation = raw.previews.orientation
        return if (raw.isSony || needsTurn(picture.width, picture.height, orientation) && !saysOrientation(data)) picture.oriented(orientation) else picture
    }

    /** Some makers note the rotation in the JPEG too, and Android has followed it already. */
    private fun saysOrientation(jpeg: ByteArray): Boolean =
        ExifInterface(ByteArrayInputStream(jpeg)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0) > ExifInterface.ORIENTATION_NORMAL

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

    /** Smaller ones are only meant for the lists on a camera. */
    private const val SMALLEST_PREVIEW = 1000

    /** A JPEG with this part of the length has half of the pixels, and the look that the camera gave it. */
    private const val ENOUGH_OF_IT = 0.7f
    private const val MAX_FILE_BYTES = 256L * 1024 * 1024
    private const val MAX_DRAWABLE_BYTES = 100 * 1024 * 1024
}

/** Sensors are wider than high, so a picture that is higher than wide was turned on its side already. */
internal fun needsTurn(width: Int, height: Int, orientation: Int): Boolean = if (orientation == 6 || orientation == 8) width >= height else true

/** Reads exactly this part of the file. */
internal fun FileChannel.readRange(offset: Long, length: Int): ByteArray {
    val buffer = ByteBuffer.allocate(length)
    while (buffer.hasRemaining()) {
        if (read(buffer, offset + buffer.position()) < 0) throw EOFException()
    }
    return buffer.array()
}
