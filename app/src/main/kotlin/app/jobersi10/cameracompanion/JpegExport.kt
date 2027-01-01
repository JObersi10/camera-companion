package app.jobersi10.cameracompanion

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import app.jobersi10.cameracompanion.media.DeepDecoder
import app.jobersi10.cameracompanion.media.PhotoDecoder
import app.jobersi10.cameracompanion.media.PhotoNotes
import app.jobersi10.cameracompanion.media.copyPhotoDetails
import app.jobersi10.cameracompanion.media.toXmp
import app.jobersi10.cameracompanion.media.writePhotoNotes
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Saves an edited copy next to the imported photos. The original is never changed. */
suspend fun saveEditedCopy(context: Context, photo: Uri, name: String?, edits: PhotoEdits, options: ExportOptions = ExportOptions()): Boolean =
    saveCopy(context, photo, baseName(name) + "-edited", edits, options) != null

suspend fun saveJpegCopy(context: Context, photo: Uri, name: String?): Boolean =
    saveCopy(context, photo, baseName(name), PhotoEdits()) != null

/** For galleries that cannot show HIF and RAW. */
suspend fun saveGalleryCopy(context: Context, photo: Uri, name: String): Boolean =
    saveCopy(context, photo, baseName(name), PhotoEdits(), automatically = true) != null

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
        copy.parentFile?.deleteRecursively()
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

private suspend fun saveCopy(context: Context, photo: Uri, name: String, edits: PhotoEdits, options: ExportOptions = ExportOptions(), automatically: Boolean = false): Uri? {
    val copy = writeCopy(context, photo, name, edits, options) ?: return null
    return try {
        PhotoStore(context).add(copy, options.format.mimeType, automatically)
    } catch (error: IOException) {
        Log.w(TAG, "Copy not saved", error)
        null
    } finally {
        copy.parentFile?.deleteRecursively()
    }
}

/** Makes a copy for sharing. Only the latest one is kept, in the app's cache. */
suspend fun exportCopy(context: Context, photo: Uri, name: String?, edits: PhotoEdits = PhotoEdits(), options: ExportOptions = ExportOptions()): Uri? =
    writeCopy(context, photo, baseName(name), edits, options)
        ?.let { FileProvider.getUriForFile(context, "${context.packageName}.shared", it) }

/**
 * Keeps [notes] about a photo, whose own file is never changed. JPEG, PNG and WebP get a copy with the very same picture. Others
 * get a small file with the notes that belongs next to them. Returns false if neither worked.
 */
suspend fun savePhotoNotes(context: Context, photo: Uri, name: String?, type: String, notes: PhotoNotes): Boolean = withContext(Dispatchers.IO) {
    val base = baseName(name)
    val ending = mapOf("image/jpeg" to "jpg", "image/png" to "png", "image/webp" to "webp")[type]
    val folder = freshSharedFolder(context)
    try {
        if (ending == null) PhotoStore(context).addNotes("$base.xmp", notes.toXmp())
        else {
            val copy = File(folder, "$base-notes.$ending")
            (context.contentResolver.openInputStream(photo) ?: throw IOException("Cannot read the photo")).use { input -> copy.outputStream().use { input.copyTo(it) } }
            writePhotoNotes(copy, notes)
            PhotoStore(context).add(copy, type)
        }
        true
    } catch (error: IOException) {
        Log.w(TAG, "Notes not saved", error)
        false
    } catch (error: SecurityException) {
        Log.w(TAG, "Notes not saved", error)
        false
    } finally {
        folder.deleteRecursively()
    }
}

private const val TAG = "JpegExport"

/** Android may still read what was shared before, and several copies can be made at once, so each gets a folder of its own. Old ones go after a day. */
internal fun freshSharedFolder(context: Context): File {
    val shared = File(context.cacheDir, "shared")
    val now = System.currentTimeMillis()
    shared.listFiles().orEmpty().forEach { if (now - it.lastModified() > KEPT_MILLIS) it.deleteRecursively() }
    return File(shared, UUID.randomUUID().toString()).apply { mkdirs() }
}

private suspend fun writeCopy(context: Context, photo: Uri, name: String, edits: PhotoEdits, options: ExportOptions): File? = withContext(Dispatchers.IO) {
    var folder: File? = null
    try {
        val table = edits.lut?.let { LutStore(context).table(it) }
        // An untouched copy looks best the way the camera made it. Edits start from everything the file holds.
        val developed = if (edits.isUnchanged) null else DeepDecoder.full(context, photo) { edits.applyTo(it, table).limitedTo(options.maxSize) }
        val finished = developed ?: PhotoDecoder.decode(context, photo, PhotoDecoder.FULL_SIZE, forFile = true)
            ?.let { (if (edits.isUnchanged) it else edits.applyTo(it, table)).limitedTo(options.maxSize) } ?: return@withContext null
        folder = freshSharedFolder(context)
        val file = File(folder, "$name.${options.format.ending}")
        file.outputStream().buffered().use { finished.writeAs(options.format, options.quality, it) }
        // Android can write details into all formats but TIFF.
        if (options.keepsDetails && options.format != ExportFormat.Tiff) keepDetails(context, photo, file, options)
        file.check(finished.width, finished.height, options.format)
        file
    } catch (error: IOException) {
        Log.w(TAG, "Conversion failed", error)
        folder?.deleteRecursively()
        null
    } catch (error: OutOfMemoryError) {
        // Editing needs two full-size copies in memory, which small phones may not have. Saying so beats a copy of lower quality.
        Log.w(TAG, "Photo too large to convert", error)
        folder?.deleteRecursively()
        null
    }
}

/** Without its details, a copy is still worth having. They are written into a second file, so that a failure cannot break the first one. */
private fun keepDetails(context: Context, photo: Uri, file: File, options: ExportOptions) {
    val withDetails = File(file.parentFile, "details-" + file.name)
    try {
        file.copyTo(withDetails, overwrite = true)
        copyPhotoDetails(context, photo, withDetails, options.keepsPlace)
        if (!withDetails.renameTo(file)) throw IOException("Cannot replace the copy")
    } catch (error: IOException) {
        Log.w(TAG, "Details not kept", error)
        withDetails.delete()
    }
}

/** Opens the finished file once more. A copy that is broken or has another size must not count as saved. */
internal fun File.check(width: Int, height: Int, format: ExportFormat) {
    if (format == ExportFormat.Tiff) {
        // Nothing is compressed, so its length says everything. Android cannot open it.
        if (length() != TIFF_HEAD + width.toLong() * height * 3) throw IOException("The TIFF has ${length()} bytes")
        return
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth != width || bounds.outHeight != height) throw IOException("The copy is ${bounds.outWidth} x ${bounds.outHeight} instead of $width x $height")
    if (format == ExportFormat.Jpeg && !endsWith(JPEG_END) || format == ExportFormat.Png && !endsWith(PNG_END)) throw IOException("The copy ends too early")
}

private fun File.endsWith(end: ByteArray): Boolean = RandomAccessFile(this, "r").use { file ->
    if (file.length() < end.size) return false
    file.seek(file.length() - end.size)
    ByteArray(end.size).also(file::readFully).contentEquals(end)
}

private const val KEPT_MILLIS = 24 * 60 * 60_000L
private val JPEG_END = byteArrayOf(0xff.toByte(), 0xd9.toByte())
private val PNG_END = byteArrayOf(0x49, 0x45, 0x4e, 0x44, 0xae.toByte(), 0x42, 0x60, 0x82.toByte())
