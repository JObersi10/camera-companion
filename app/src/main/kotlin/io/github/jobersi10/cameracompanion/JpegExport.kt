package io.github.jobersi10.cameracompanion

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.MediaKind
import io.github.jobersi10.cameracompanion.media.DeepDecoder
import io.github.jobersi10.cameracompanion.media.PhotoDecoder
import io.github.jobersi10.cameracompanion.media.copyPhotoDetails
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Saves an edited JPEG next to the imported photos. The original is never changed. */
suspend fun saveEditedCopy(context: Context, photo: Uri, name: String?, edits: PhotoEdits): Boolean =
    saveCopy(context, photo, baseName(name) + "-edited", edits) != null

suspend fun saveJpegCopy(context: Context, photo: Uri, name: String?): Boolean =
    saveCopy(context, photo, baseName(name), PhotoEdits()) != null

/** Other editors cannot open HIF and RAW, and can only save next to photos that are in the phone's gallery. */
suspend fun saveJpegForEditing(context: Context, photo: Uri, name: String?): Uri? {
    val copyName = baseName(name) + "-edit"
    // Editing the same photo again continues with the earlier copy instead of filling the gallery with more.
    val earlier = if (name == null) null else PhotoStore(context).find("$copyName.jpg")
    return earlier ?: saveCopy(context, photo, copyName, PhotoEdits())
}

/** Writes a JPEG to a place that the user picked. */
suspend fun saveJpegTo(context: Context, photo: Uri, target: Uri, edits: PhotoEdits = PhotoEdits()): Boolean {
    val copy = writeJpeg(context, photo, "save-as", edits) ?: return false
    return try {
        copyTo(context, target) { copy.inputStream() }
    } finally {
        copy.delete()
    }
}

/** Copies the file as it is, whatever its format. */
suspend fun saveOriginalTo(context: Context, photo: Uri, target: Uri): Boolean =
    copyTo(context, target) { context.contentResolver.openInputStream(photo) ?: throw IOException("Cannot read the photo") }

private suspend fun copyTo(context: Context, target: Uri, open: () -> InputStream): Boolean = withContext(Dispatchers.IO) {
    try {
        val output = context.contentResolver.openOutputStream(target, "wt") ?: throw IOException("Cannot write there")
        output.use { out -> open().use { it.copyTo(out) } }
        true
    } catch (error: IOException) {
        Log.w(TAG, "Not saved to the chosen place", error)
        false
    } catch (error: SecurityException) {
        Log.w(TAG, "Not allowed to save to the chosen place", error)
        false
    }
}

private fun baseName(name: String?) = name?.substringBeforeLast('.') ?: "photo"

private suspend fun saveCopy(context: Context, photo: Uri, name: String, edits: PhotoEdits): Uri? {
    val copy = writeJpeg(context, photo, name, edits) ?: return null
    val file = CameraFile(id = 0, name = copy.name, kind = MediaKind.Jpeg, size = copy.length())
    return try {
        PhotoStore(context).save(file) { write ->
            withContext(Dispatchers.IO) {
                copy.inputStream().use { input ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        write(buffer.copyOf(count))
                    }
                }
            }
        }
    } catch (error: IOException) {
        Log.w(TAG, "Copy not saved", error)
        null
    } finally {
        copy.delete()
    }
}

/** Makes a full-size JPEG copy for sharing. Only the latest copy is kept, in the app's cache. */
suspend fun exportJpeg(context: Context, photo: Uri, name: String?): Uri? =
    writeJpeg(context, photo, baseName(name), PhotoEdits())
        ?.let { FileProvider.getUriForFile(context, "${context.packageName}.shared", it) }

private const val TAG = "JpegExport"

private suspend fun writeJpeg(context: Context, photo: Uri, name: String, edits: PhotoEdits): File? {
    // An untouched copy looks best the way the camera made it. Edits start from everything the file holds.
    val developed = if (edits.isUnchanged) null else DeepDecoder.full(context, photo) { edits.applyTo(it) }
    val bitmap = developed ?: PhotoDecoder.decode(context, photo, PhotoDecoder.FULL_SIZE) ?: return null
    return withContext(Dispatchers.IO) {
        try {
            val edited = if (developed != null || edits.isUnchanged) bitmap else edits.applyTo(bitmap)
            val folder = File(context.cacheDir, "shared")
            folder.deleteRecursively()
            folder.mkdirs()
            val file = File(folder, "$name.jpg")
            file.outputStream().use { edited.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            copyPhotoDetails(context, photo, file)
            file
        } catch (error: IOException) {
            Log.w(TAG, "Conversion failed", error)
            null
        } catch (error: OutOfMemoryError) {
            // Editing needs two full-size copies in memory, which small phones may not have.
            Log.w(TAG, "Photo too large to convert", error)
            null
        }
    }
}
