package app.jobersi10.cameracompanion.media

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import java.nio.channels.FileChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * An upright photo with 16 bits per colour, where a normal picture has 8. Shadows and skies hold many more
 * shades that way, which show up when they are brightened. [memory] holds red, green and blue in turn.
 */
class DeepPhoto(val width: Int, val height: Int, private val memory: ByteBuffer) {
    val pixels: ShortBuffer = memory.order(ByteOrder.nativeOrder()).asShortBuffer()

    /** A copy whose longer side has at most [size] pixels, or null if this one is hardly larger. */
    fun shrunk(size: Int): DeepPhoto? {
        val scale = size / maxOf(width, height).toFloat()
        if (scale >= 0.8f) return null
        val newWidth = (width * scale).toInt().coerceAtLeast(1)
        val newHeight = (height * scale).toInt().coerceAtLeast(1)
        val copy = ByteBuffer.allocateDirect(newWidth * newHeight * 6).order(ByteOrder.nativeOrder())
        val target = copy.asShortBuffer()
        for (row in 0 until newHeight) for (column in 0 until newWidth) {
            val x = ((column + 0.5f) / scale).toInt().coerceIn(0, width - 2)
            val y = ((row + 0.5f) / scale).toInt().coerceIn(0, height - 2)
            val at = (y * width + x) * 3
            for (color in 0..2) {
                val sum = (pixels.get(at + color).toInt() and 0xffff) + (pixels.get(at + 3 + color).toInt() and 0xffff) +
                    (pixels.get(at + width * 3 + color).toInt() and 0xffff) + (pixels.get(at + width * 3 + 3 + color).toInt() and 0xffff)
                target.put((row * newWidth + column) * 3 + color, (sum / 4).toShort())
            }
        }
        return DeepPhoto(newWidth, newHeight, copy)
    }

    /** With the usual 8 bits per colour, for looking at it. */
    internal fun toBitmap(): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val numbers = ShortArray(width * 3)
        val row = IntArray(width)
        for (y in 0 until height) {
            pixels.position(y * width * 3)
            pixels.get(numbers)
            for (x in 0 until width) {
                fun color(index: Int) = numbers[x * 3 + index].toInt() and 0xffff ushr 8
                row[x] = 0xff shl 24 or (color(0) shl 16) or (color(1) shl 8) or color(2)
            }
            bitmap.setPixels(row, 0, width, 0, y, width, 1)
        }
        pixels.rewind()
        return bitmap
    }

    /** Only for memory that the decoder took. The photo must not be used any more. */
    internal fun release() = DeepNative.free(memory)

    /** In memory that Java cleans up by itself. */
    internal fun detached(): DeepPhoto {
        val copy = ByteBuffer.allocateDirect(memory.capacity()).order(ByteOrder.nativeOrder())
        copy.put(memory.duplicate().apply { rewind() }).rewind()
        return DeepPhoto(width, height, copy)
    }
}

/** Opens RAW and HIF files with everything that is in them. */
object DeepDecoder {
    /** Null for files that hold no more than a normal picture, and for those that cannot be read. */
    suspend fun preview(context: Context, uri: Uri, maxSize: Int): DeepPhoto? = try {
        decode(context, uri, maxSize) { it.detached() }
    } catch (_: OutOfMemoryError) {
        null
    }

    /**
     * Lends the photo in full size to [use]. It takes 160 MB, which are given back straight afterwards. Throws an
     * [OutOfMemoryError] if the phone does not have them, because null means that the file has nothing more to give.
     */
    suspend fun <T> full(context: Context, uri: Uri, use: (DeepPhoto) -> T): T? = decode(context, uri, PhotoDecoder.FULL_SIZE, use)

    private suspend fun <T> decode(context: Context, uri: Uri, maxSize: Int, use: (DeepPhoto) -> T): T? = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { file ->
                FileInputStream(file.fileDescriptor).channel.use { open(file, it, maxSize) }
            }?.let { photo ->
                try {
                    use(photo)
                } finally {
                    photo.release()
                }
            }
        } catch (error: IOException) {
            Log.w(TAG, "Not readable", error)
            null
        } catch (_: SecurityException) {
            null
        }
    }

    private fun open(file: ParcelFileDescriptor, channel: FileChannel, maxSize: Int): DeepPhoto? {
        openRaw(file.fd, channel)?.let { return develop(file.fd, channel, it, maxSize) }
        if (channel.size() !in 12..MAX_HEIF_BYTES) return null
        val start = channel.readRange(4, 4)
        if (String(start, Charsets.US_ASCII) != "ftyp") return null
        return DeepNative.heif(channel.readRange(0, channel.size().toInt()), maxSize)
    }

    /** The caller has to release it. */
    internal fun develop(descriptor: Int, channel: FileChannel, raw: RawFile, maxSize: Int): DeepPhoto? {
        val faults = if (raw.isSony) findLensFaults(channel.size()) { offset, length -> channel.readRange(offset, length) } else LensFaults.None
        // Middle size, which says enough about brightness and colour.
        val look = PhotoDecoder.decodePreview(channel, raw, LOOK_SIZE)
        return DeepNative.raw(descriptor, maxSize, faults.distortion, faults.red, faults.blue, look)
    }

    private const val TAG = "DeepDecoder"
    private const val LOOK_SIZE = 1000
    private const val MAX_HEIF_BYTES = 256L * 1024 * 1024
}

/** The parts in C++. Loaded only once such a file is opened. */
internal object DeepNative {
    init {
        System.loadLibrary("companion_media")
    }

    external fun heif(data: ByteArray, maxSize: Int): DeepPhoto?

    /** What [previewsOf] reads, with the longer side of the developed photo as the second number, or null if LibRaw does not know the file. */
    external fun previews(file: Int): LongArray?

    /** [look] is the camera's own picture, whose brightness and colours the RAW file takes on. */
    external fun raw(file: Int, maxSize: Int, distortion: IntArray, red: IntArray, blue: IntArray, look: Bitmap?): DeepPhoto?
    external fun free(memory: ByteBuffer)
}
