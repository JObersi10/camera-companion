package io.github.jobersi10.cameracompanion

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.MediaKind
import io.github.jobersi10.cameracompanion.media.PhotoDecoder
import io.github.jobersi10.cameracompanion.media.copyPhotoDetails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Saves an edited JPEG next to the imported photos. The original is never changed. */
suspend fun saveEditedCopy(context: Context, photo: Uri, name: String?, edits: PhotoEdits): Boolean =
    saveCopy(context, photo, baseName(name) + "-edited", edits) != null

/** Other editors cannot open HIF and RAW, and can only save next to photos that are in the phone's gallery. */
suspend fun saveJpegForEditing(context: Context, photo: Uri, name: String?): Uri? =
    saveCopy(context, photo, baseName(name) + "-edit", PhotoEdits())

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
    val original = PhotoDecoder.decode(context, photo, PhotoDecoder.FULL_SIZE) ?: return null
    return withContext(Dispatchers.IO) {
        try {
            val bitmap = if (edits.isUnchanged) original else edits.applyTo(original)
            val folder = File(context.cacheDir, "shared")
            folder.deleteRecursively()
            folder.mkdirs()
            val file = File(folder, "$name.jpg")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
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
