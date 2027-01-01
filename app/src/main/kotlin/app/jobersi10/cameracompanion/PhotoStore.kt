package app.jobersi10.cameracompanion

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import android.util.Log
import android.webkit.MimeTypeMap
import app.jobersi10.cameracompanion.core.CameraFile
import app.jobersi10.cameracompanion.core.MediaKind
import app.jobersi10.cameracompanion.core.isRawName
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.SyncFailedException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

data class SavedPhoto(val uri: Uri, val name: String, val mimeType: String, val size: Long, val addedAtSeconds: Long, /** Null if Android does not know it. */ val takenAtMillis: Long? = null) {
    val isVideo get() = mimeType.startsWith("video/")

    val isInGallery get() = "/file/" !in uri.path.orEmpty()

    /** Cameras write their names in capitals, and this app the endings of its own copies in small letters. */
    val isFromCamera get() = name.substringAfterLast('.', "").let { it.isNotEmpty() && it == it.uppercase() }

    /** The gallery shows it, although it was not meant to, or cannot draw it. */
    fun isWronglyInGallery(mode: GalleryMode) = isInGallery && (name.isHeif || isFromCamera && when (mode) {
        GalleryMode.Nothing -> true
        GalleryMode.Jpeg -> !isVideo && mimeType != MediaKind.Jpeg.mimeType
        GalleryMode.Originals -> false
    })
}

/** Whether the file itself is saved where galleries find it. Android cannot draw HIF, and loses sight of kinds of RAW that it does not know. */
internal fun isForGallery(file: CameraFile, mode: GalleryMode): Boolean = when (mode) {
    GalleryMode.Nothing -> false
    GalleryMode.Jpeg -> file.kind == MediaKind.Jpeg || file.kind == MediaKind.Video
    GalleryMode.Originals -> file.kind != MediaKind.Heif && galleryType(file) != null
}

/** Whether the gallery needs a JPEG made from this file. Not if the camera took one too, which comes with the same import. */
internal fun needsGalleryCopy(file: CameraFile, all: List<CameraFile>): Boolean {
    val better = when (file.kind) {
        MediaKind.Raw -> setOf(MediaKind.Jpeg, MediaKind.Heif)
        MediaKind.Heif -> setOf(MediaKind.Jpeg)
        else -> return false
    }
    return all.none { it.kind in better && it.name.substringBeforeLast('.') == file.name.substringBeforeLast('.') }
}

private val String.isHeif get() = endsWith(".HIF", ignoreCase = true) || endsWith(".HEIF", ignoreCase = true)

/** What Android calls such a file, or null if it does not know the kind and would lose sight of the photo. */
internal fun galleryType(file: CameraFile): String? {
    val ending = file.name.substringAfterLast('.', "").lowercase()
    if (file.kind != MediaKind.Raw || ending == "arw") return file.kind.mimeType
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ending)?.takeIf { it.startsWith("image/") }
}

private const val OTHER_RAW = "image/x-dcraw"

/** Android does not keep the type of files in hidden folders. Null if it is no photo or video. */
internal fun hiddenType(name: String): String? = when (name.substringAfterLast('.', "").lowercase()) {
    "jpg", "jpeg" -> MediaKind.Jpeg.mimeType
    "mp4", "mov", "m4v", "mts", "lrv" -> MediaKind.Video.mimeType
    "hif", "heif", "heic" -> MediaKind.Heif.mimeType
    "arw" -> MediaKind.Raw.mimeType
    else -> OTHER_RAW.takeIf { isRawName(name) }
}

/** Imported photos live in the phone's shared storage, so they stay if the app is removed. */
class PhotoStore(
    private val context: Context, private val verifies: suspend () -> Boolean = { false }, private val galleryMode: suspend () -> GalleryMode = { GalleryMode.Nothing },
) {
    private val resolver = context.contentResolver

    /** Saves a file that only becomes visible to other apps once [download] has finished. */
    suspend fun save(file: CameraFile, download: suspend (write: suspend (ByteArray) -> Unit) -> Unit): Uri =
        withContext(Dispatchers.IO) {
            val collection = when {
                !isForGallery(file, galleryMode()) -> HIDDEN.also { hideFolder() }
                file.kind == MediaKind.Video -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                else -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            create(collection, file.name, galleryType(file) ?: OTHER_RAW, file.size, download = download)
        }

    /** Puts a finished copy into the gallery. One that was made [automatically] has a folder of its own, because the library shows its original already. */
    suspend fun add(copy: File, mimeType: String, automatically: Boolean = false): Uri = withContext(Dispatchers.IO) {
        create(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, copy.name, mimeType, copy.length(), if (automatically) COPIES_FOLDER else FOLDER) { write ->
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

    /** [size] is how many bytes have to arrive. A file with fewer or more of them is never shown. */
    private suspend fun create(collection: Uri, name: String, mimeType: String, size: Long, folder: String = if (collection == HIDDEN) HIDDEN_FOLDER else FOLDER, download: suspend (write: suspend (ByteArray) -> Unit) -> Unit): Uri {
        val uri = resolver.insert(collection, ContentValues().apply {
            put(MediaColumns.DISPLAY_NAME, name)
            put(MediaColumns.MIME_TYPE, mimeType)
            put(MediaColumns.RELATIVE_PATH, folder)
            put(MediaColumns.IS_PENDING, 1)
        }) ?: throw IOException("Android refused to create the file")
        var isSaved = false
        try {
            var written = 0L
            val sent = if (verifies()) MessageDigest.getInstance("SHA-256") else null
            val file = resolver.openFileDescriptor(uri, "w") ?: throw IOException("Cannot write the file")
            file.use {
                FileOutputStream(file.fileDescriptor).use { output ->
                    download { bytes ->
                        withContext(Dispatchers.IO) { output.write(bytes) }
                        written += bytes.size
                        sent?.update(bytes)
                    }
                    if (written != size) throw IOException("$written of $size bytes arrived")
                    // It really lies on the phone before it counts as imported. Otherwise an empty battery could leave an empty file.
                    try {
                        file.fileDescriptor.sync()
                    } catch (_: SyncFailedException) {
                        // Not every kind of storage can say so.
                    }
                }
            }
            // Read back from the storage, which finds broken memory and what went wrong on the way there.
            if (sent != null && !sent.digest().contentEquals(checksumOf(uri))) throw IOException("The file on the phone differs from what the camera sent")
            val published = resolver.update(uri, ContentValues().apply { put(MediaColumns.IS_PENDING, 0) }, null, null)
            if (published != 1) throw IOException("Android did not publish the file")
            isSaved = true
        } finally {
            if (!isSaved) withContext(NonCancellable) { resolver.delete(uri, null, null) }
        }
        return uri
    }

    /**
     * Removes the halves of files that were on their way when the app was ended by force. Nobody can see them, but they
     * take up space for a week. Call it before anything new is saved.
     */
    suspend fun removeHalves(): Int = withContext(Dispatchers.IO) {
        listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI to FOLDER, MediaStore.Images.Media.EXTERNAL_CONTENT_URI to COPIES_FOLDER, MediaStore.Video.Media.EXTERNAL_CONTENT_URI to FOLDER, HIDDEN to HIDDEN_FOLDER).sumOf { (collection, folder) ->
            try {
                val which = Bundle().apply {
                    putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaColumns.IS_PENDING} = 1 AND ${MediaColumns.RELATIVE_PATH} = ? AND ${MediaColumns.OWNER_PACKAGE_NAME} = ?")
                    putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf(folder, context.packageName))
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_ONLY)
                }
                @Suppress("DEPRECATION")
                val place = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) MediaStore.setIncludePending(collection) else collection
                val halves = resolver.query(place, arrayOf(MediaColumns._ID), which, null)?.use { cursor ->
                    buildList { while (cursor.moveToNext()) add(ContentUris.withAppendedId(collection, cursor.getLong(0))) }
                }.orEmpty()
                halves.count { resolver.delete(it, null, null) > 0 }
            } catch (error: RuntimeException) {
                Log.w("PhotoStore", "Could not look for halves", error)
                0
            }
        }
    }

    private fun checksumOf(uri: Uri): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        val stream = resolver.openInputStream(uri) ?: throw IOException("Cannot read the file again")
        stream.use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) digest.update(buffer, 0, input.read(buffer).takeIf { it >= 0 } ?: break)
        }
        return digest.digest()
    }

    /** Puts notes next to photos whose own format this app does not write to. */
    suspend fun addNotes(name: String, text: String): Uri = withContext(Dispatchers.IO) {
        val bytes = text.toByteArray()
        create(HIDDEN.also { hideFolder() }, name, "application/rdf+xml", bytes.size.toLong()) { write -> write(bytes) }
    }

    /** Everything this installation imported, newest first. Needs no permission. */
    val photos: Flow<List<SavedPhoto>> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, HIDDEN)
            .forEach { resolver.registerContentObserver(it, true, observer) }
        trySend(Unit)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }.conflate().map { query() }.flowOn(Dispatchers.IO)

    /** A photo of this app with exactly this name. */
    suspend fun find(name: String): Uri? = withContext(Dispatchers.IO) {
        query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI).firstOrNull { it.name == name }?.uri
    }

    suspend fun delete(photo: SavedPhoto): Boolean = withContext(Dispatchers.IO) {
        try {
            resolver.delete(photo.uri, null, null) > 0
        } catch (_: SecurityException) {
            false
        }
    }

    /**
     * This file tells galleries to skip the folder. Without it the photos are still saved, just not hidden.
     */
    private fun hideFolder() {
        val marker = File(Environment.getExternalStorageDirectory(), "$HIDDEN_FOLDER.nomedia")
        try {
            marker.parentFile?.mkdirs()
            if (!marker.exists() && !marker.createNewFile()) Log.w("PhotoStore", "Could not hide the folder")
        } catch (error: IOException) {
            Log.w("PhotoStore", "Could not hide the folder", error)
        }
    }

    /** Moves files out of the gallery. Returns the old and new addresses of those that could be moved. */
    suspend fun hide(photos: List<SavedPhoto>): Map<Uri, Uri> = withContext(Dispatchers.IO) {
        hideFolder()
        val change = ContentValues().apply { put(MediaColumns.RELATIVE_PATH, HIDDEN_FOLDER) }
        photos.associate { it.uri to ContentUris.withAppendedId(HIDDEN, ContentUris.parseId(it.uri)) }.filterValues { new ->
            try {
                resolver.update(new, change, null, null) == 1
            } catch (error: RuntimeException) {
                Log.w("PhotoStore", "Could not move a photo", error)
                false
            }
        }
    }

    private fun query(): List<SavedPhoto> =
        (query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI) + query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI) +
            query(HIDDEN, HIDDEN_FOLDER))
            .sortedWith(compareByDescending(SavedPhoto::addedAtSeconds).thenByDescending(SavedPhoto::name))

    private fun query(collection: Uri, folder: String = FOLDER): List<SavedPhoto> = buildList {
        val columns = arrayOf(
            MediaColumns._ID, MediaColumns.DISPLAY_NAME, MediaColumns.MIME_TYPE, MediaColumns.SIZE, MediaColumns.DATE_ADDED, MediaColumns.DATE_TAKEN,
        )
        resolver.query(
            collection, columns, "${MediaColumns.RELATIVE_PATH} = ? AND ${MediaColumns.OWNER_PACKAGE_NAME} = ?",
            arrayOf(folder, context.packageName), null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(1).orEmpty()
                // Notes lie in the hidden folder too.
                val type = (if (collection == HIDDEN) hiddenType(name) else if (name.isHeif) MediaKind.Heif.mimeType else cursor.getString(2).orEmpty()) ?: continue
                add(SavedPhoto(
                    uri = ContentUris.withAppendedId(collection, cursor.getLong(0)),
                    name = name,
                    mimeType = type,
                    size = cursor.getLong(3),
                    addedAtSeconds = cursor.getLong(4),
                    takenAtMillis = cursor.getLong(5).takeIf { it > 0 },
                ))
            }
        }
    }

    companion object {
        const val FOLDER = "DCIM/Camera Companion/"
        private const val COPIES_FOLDER = "Pictures/Camera Companion/"
        private const val HIDDEN_FOLDER = "Documents/Camera Companion/"
        private val HIDDEN: Uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    }
}
