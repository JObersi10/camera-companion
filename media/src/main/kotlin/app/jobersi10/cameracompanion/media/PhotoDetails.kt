package app.jobersi10.cameracompanion.media

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What is known about how a photo was taken, also for CR3 files. */
internal fun openExif(file: ParcelFileDescriptor): ExifInterface {
    val stream = FileInputStream(file.fileDescriptor)
    val exif = try {
        val channel = stream.channel
        findCr3Exif(channel.size()) { offset, length -> channel.readRange(offset, length) }
    } catch (_: IOException) {
        // Not every app hands over a file that can be read at any place.
        null
    } ?: return ExifInterface(stream)
    return ExifInterface(ByteArrayInputStream("Exif\u0000\u0000".toByteArray() + exif), ExifInterface.STREAM_TYPE_EXIF_DATA_ONLY)
}

data class PhotoDetails(
    val camera: String?,
    val lens: String?,
    val exposure: String?,
    val takenAt: String?,
)

suspend fun readPhotoDetails(context: Context, uri: Uri): PhotoDetails? = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
            val exif = openExif(descriptor)
            PhotoDetails(
                camera = exif.text(ExifInterface.TAG_MODEL),
                lens = exif.text(ExifInterface.TAG_LENS_MODEL),
                exposure = exif.exposure(),
                takenAt = exif.text(ExifInterface.TAG_DATETIME_ORIGINAL),
            )
        }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}

/** When a photo was taken by the clock of its camera, or null if it does not say so. Only good for comparing photos with each other. */
suspend fun readTakenMillis(context: Context, uri: Uri): Long? = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
            openExif(descriptor).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
        }?.let { LocalDateTime.parse(it.trim(), EXIF_TIME).toInstant(ZoneOffset.UTC).toEpochMilli() }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    } catch (_: DateTimeParseException) {
        null
    }
}

private val EXIF_TIME = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss", Locale.ROOT)

/** Copies how and when a photo was taken into a new JPEG or PNG, and where if [withPlace]. */
fun copyPhotoDetails(context: Context, from: Uri, to: File, withPlace: Boolean = true) {
    context.contentResolver.openFileDescriptor(from, "r")?.use { descriptor ->
        val source = openExif(descriptor)
        val target = ExifInterface(to)
        COPIED_TAGS.filter { withPlace || !it.startsWith("GPS") }.forEach { tag -> source.getAttribute(tag)?.let { target.setAttribute(tag, it) } }
        target.saveAttributes()
    }
}

/** Orientation is left out on purpose, because converted pictures are already upright. */
private val COPIED_TAGS = listOf(
    ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_LENS_MODEL,
    ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
    ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
    ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_EXPOSURE_BIAS_VALUE, ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
    ExifInterface.TAG_IMAGE_DESCRIPTION, ExifInterface.TAG_ARTIST, ExifInterface.TAG_COPYRIGHT,
    ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
    ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
)

private fun ExifInterface.text(tag: String) = getAttribute(tag)?.trim()?.takeIf { it.isNotEmpty() }

private fun ExifInterface.number(tag: String) = getAttributeDouble(tag, 0.0).takeIf { it > 0 }

private fun ExifInterface.exposure(): String? = listOfNotNull(
    number(ExifInterface.TAG_FOCAL_LENGTH)?.let { "${it.roundToInt()} mm" },
    number(ExifInterface.TAG_F_NUMBER)?.let { "f/" + String.format(Locale.US, "%.1f", it).removeSuffix(".0") },
    number(ExifInterface.TAG_EXPOSURE_TIME)?.let {
        if (it < 0.35) "1/${(1 / it).roundToInt()} s" else String.format(Locale.US, "%.1f s", it)
    },
    number(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { "ISO ${it.toInt()}" },
).joinToString("  ").ifEmpty { null }
