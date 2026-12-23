package io.github.jobersi10.cameracompanion

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException

data class SavedPhoto(val uri: Uri, val name: String, val mimeType: String, val size: Long, val addedAtSeconds: Long) {
    val isVideo get() = mimeType.startsWith("video/")
}

/** Imported photos live in the phone's shared gallery, so they stay if the app is removed. */
class PhotoStore(private val context: Context) {
    private val resolver = context.contentResolver

    /** Saves a file that only becomes visible to other apps once [download] has finished. */
    suspend fun save(file: CameraFile, download: suspend (write: suspend (ByteArray) -> Unit) -> Unit): Uri =
        withContext(Dispatchers.IO) {
            val collection = if (file.kind == MediaKind.Video) {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val uri = resolver.insert(collection, ContentValues().apply {
                put(MediaColumns.DISPLAY_NAME, file.name)
                put(MediaColumns.MIME_TYPE, file.kind.mimeType)
                put(MediaColumns.RELATIVE_PATH, FOLDER)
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
            uri
        }

    /** Everything this installation imported, newest first. Needs no permission. */
    val photos: Flow<List<SavedPhoto>> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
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

    private fun query(): List<SavedPhoto> =
        (query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI) + query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI))
            .sortedWith(compareByDescending(SavedPhoto::addedAtSeconds).thenByDescending(SavedPhoto::name))

    private fun query(collection: Uri): List<SavedPhoto> = buildList {
        val columns = arrayOf(
            MediaColumns._ID, MediaColumns.DISPLAY_NAME, MediaColumns.MIME_TYPE, MediaColumns.SIZE, MediaColumns.DATE_ADDED,
        )
        resolver.query(
            collection, columns, "${MediaColumns.RELATIVE_PATH} = ? AND ${MediaColumns.OWNER_PACKAGE_NAME} = ?",
            arrayOf(FOLDER, context.packageName), null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                add(SavedPhoto(
                    uri = ContentUris.withAppendedId(collection, cursor.getLong(0)),
                    name = cursor.getString(1).orEmpty(),
                    mimeType = cursor.getString(2).orEmpty(),
                    size = cursor.getLong(3),
                    addedAtSeconds = cursor.getLong(4),
                ))
            }
        }
    }

    private companion object {
        const val FOLDER = "DCIM/Camera Companion/"
    }
}
