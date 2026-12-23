package io.github.jobersi10.cameracompanion

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import android.util.Log
import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.MediaKind
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

data class SavedPhoto(val uri: Uri, val name: String, val mimeType: String, val size: Long, val addedAtSeconds: Long) {
    val isVideo get() = mimeType.startsWith("video/")

    /** Saved where galleries show it, although they cannot draw it. */
    val isBrokenInGalleries get() = name.isHeif && MediaStore.Images.Media.EXTERNAL_CONTENT_URI.path!! in uri.path!!
}

private val String.isHeif get() = endsWith(".HIF", ignoreCase = true) || endsWith(".HEIF", ignoreCase = true)

/** Imported photos live in the phone's shared storage, so they stay if the app is removed. */
class PhotoStore(private val context: Context) {
    private val resolver = context.contentResolver

    /** Saves a file that only becomes visible to other apps once [download] has finished. */
    suspend fun save(file: CameraFile, download: suspend (write: suspend (ByteArray) -> Unit) -> Unit): Uri =
        withContext(Dispatchers.IO) {
            val collection = when (file.kind) {
                MediaKind.Video -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                MediaKind.Heif -> HIDDEN.also { hideFolder() }
                else -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            create(collection, file.name, file.kind.mimeType, download)
        }

    /** Puts a finished copy next to the imported photos. */
    suspend fun add(copy: File, mimeType: String): Uri = withContext(Dispatchers.IO) {
        create(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, copy.name, mimeType) { write ->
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

    private suspend fun create(collection: Uri, name: String, mimeType: String, download: suspend (write: suspend (ByteArray) -> Unit) -> Unit): Uri {
        val uri = resolver.insert(collection, ContentValues().apply {
            put(MediaColumns.DISPLAY_NAME, name)
            put(MediaColumns.MIME_TYPE, mimeType)
            put(MediaColumns.RELATIVE_PATH, if (collection == HIDDEN) HIDDEN_FOLDER else FOLDER)
            put(MediaColumns.IS_PENDING, 1)
        }) ?: throw IOException("Android refused to create the file")
        var isSaved = false
        try {
            val stream = resolver.openOutputStream(uri, "w") ?: throw IOException("Cannot write the file")
            stream.use { output -> download { bytes -> withContext(Dispatchers.IO) { output.write(bytes) } } }
            val published = resolver.update(uri, ContentValues().apply { put(MediaColumns.IS_PENDING, 0) }, null, null)
            if (published != 1) throw IOException("Android did not publish the file")
            isSaved = true
        } finally {
            if (!isSaved) withContext(NonCancellable) { resolver.delete(uri, null, null) }
        }
        return uri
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
     * Android cannot draw Sony's HIF files, so galleries would show each as a grey error tile. This file
     * tells them to skip the folder. Without it the photos are still saved, just not hidden.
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

    /** Moves HIF files that earlier versions saved among the visible photos. Returns how many could not be moved. */
    suspend fun hideOlder(photos: List<SavedPhoto>): Int = withContext(Dispatchers.IO) {
        hideFolder()
        photos.count { photo ->
            val change = ContentValues().apply { put(MediaColumns.RELATIVE_PATH, HIDDEN_FOLDER) }
            try {
                resolver.update(ContentUris.withAppendedId(HIDDEN, ContentUris.parseId(photo.uri)), change, null, null) != 1
            } catch (error: RuntimeException) {
                Log.w("PhotoStore", "Could not move a photo", error)
                true
            }
        }
    }

    private fun query(): List<SavedPhoto> =
        (query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI) + query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI) +
            query(HIDDEN, HIDDEN_FOLDER))
            .sortedWith(compareByDescending(SavedPhoto::addedAtSeconds).thenByDescending(SavedPhoto::name))

    private fun query(collection: Uri, folder: String = FOLDER): List<SavedPhoto> = buildList {
        val columns = arrayOf(
            MediaColumns._ID, MediaColumns.DISPLAY_NAME, MediaColumns.MIME_TYPE, MediaColumns.SIZE, MediaColumns.DATE_ADDED,
        )
        resolver.query(
            collection, columns, "${MediaColumns.RELATIVE_PATH} = ? AND ${MediaColumns.OWNER_PACKAGE_NAME} = ?",
            arrayOf(folder, context.packageName), null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(1).orEmpty()
                add(SavedPhoto(
                    uri = ContentUris.withAppendedId(collection, cursor.getLong(0)),
                    name = name,
                    // Android does not keep the type of files in hidden folders.
                    mimeType = if (name.isHeif) MediaKind.Heif.mimeType else cursor.getString(2).orEmpty(),
                    size = cursor.getLong(3),
                    addedAtSeconds = cursor.getLong(4),
                ))
            }
        }
    }

    companion object {
        const val FOLDER = "DCIM/Camera Companion/"
        private const val HIDDEN_FOLDER = "Documents/Camera Companion/"
        private val HIDDEN: Uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    }
}
