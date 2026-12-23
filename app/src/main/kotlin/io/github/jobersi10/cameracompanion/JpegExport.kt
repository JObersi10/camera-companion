package io.github.jobersi10.cameracompanion

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import io.github.jobersi10.cameracompanion.media.DeepDecoder
import io.github.jobersi10.cameracompanion.media.PhotoDecoder
import io.github.jobersi10.cameracompanion.media.copyPhotoDetails
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Saves an edited copy next to the imported photos. The original is never changed. */
suspend fun saveEditedCopy(context: Context, photo: Uri, name: String?, edits: PhotoEdits, options: ExportOptions = ExportOptions()): Boolean =
    saveCopy(context, photo, baseName(name) + "-edited", edits, options) != null

suspend fun saveJpegCopy(context: Context, photo: Uri, name: String?): Boolean =
    saveCopy(context, photo, baseName(name), PhotoEdits()) != null

/** Other editors cannot open HIF and RAW, and can only save next to photos that are in the phone's gallery. */
suspend fun saveJpegForEditing(context: Context, photo: Uri, name: String?): Uri? {
    val copyName = baseName(name) + "-edit"
    // Editing the same photo again continues with the earlier copy instead of filling the gallery with more.
    val earlier = if (name == null) null else PhotoStore(context).find("$copyName.jpg")
    return earlier ?: saveCopy(context, photo, copyName, PhotoEdits())
}

/** Writes a copy to a place that the user picked. */
suspend fun saveCopyTo(context: Context, photo: Uri, target: Uri, edits: PhotoEdits = PhotoEdits(), options: ExportOptions = ExportOptions()): Boolean {
    val copy = writeCopy(context, photo, "save-as", edits, options) ?: return false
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

private suspend fun saveCopy(context: Context, photo: Uri, name: String, edits: PhotoEdits, options: ExportOptions = ExportOptions()): Uri? {
    val copy = writeCopy(context, photo, name, edits, options) ?: return null
    return try {
        PhotoStore(context).add(copy, options.format.mimeType)
    } catch (error: IOException) {
        Log.w(TAG, "Copy not saved", error)
        null
    } finally {
        copy.delete()
    }
}

/** Makes a copy for sharing. Only the latest one is kept, in the app's cache. */
suspend fun exportCopy(context: Context, photo: Uri, name: String?, edits: PhotoEdits = PhotoEdits(), options: ExportOptions = ExportOptions()): Uri? =
    writeCopy(context, photo, baseName(name), edits, options)
        ?.let { FileProvider.getUriForFile(context, "${context.packageName}.shared", it) }

private const val TAG = "JpegExport"

private suspend fun writeCopy(context: Context, photo: Uri, name: String, edits: PhotoEdits, options: ExportOptions): File? {
    val table = edits.lut?.let { LutStore(context).table(it) }
    // An untouched copy looks best the way the camera made it. Edits start from everything the file holds.
    val developed = if (edits.isUnchanged) null else DeepDecoder.full(context, photo) { edits.applyTo(it, table).limitedTo(options.maxSize) }
    val bitmap = developed ?: PhotoDecoder.decode(context, photo, PhotoDecoder.FULL_SIZE) ?: return null
    return withContext(Dispatchers.IO) {
        try {
            val edited = if (developed != null || edits.isUnchanged) bitmap else edits.applyTo(bitmap, table)
            val folder = File(context.cacheDir, "shared")
            folder.deleteRecursively()
            folder.mkdirs()
            val file = File(folder, "$name.${options.format.ending}")
            file.outputStream().buffered().use { edited.limitedTo(options.maxSize).writeAs(options.format, options.quality, it) }
            // Android can write details into all formats but TIFF.
            if (options.keepsDetails && options.format != ExportFormat.Tiff) copyPhotoDetails(context, photo, file, options.keepsPlace)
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
