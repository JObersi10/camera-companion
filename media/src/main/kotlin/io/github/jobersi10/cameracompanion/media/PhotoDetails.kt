package io.github.jobersi10.cameracompanion.media

import android.content.Context
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale
import kotlin.math.roundToInt

data class PhotoDetails(
    val camera: String?,
    val lens: String?,
    val exposure: String?,
    val takenAt: String?,
)

suspend fun readPhotoDetails(context: Context, uri: Uri): PhotoDetails? = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
            val exif = ExifInterface(descriptor.fileDescriptor)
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
