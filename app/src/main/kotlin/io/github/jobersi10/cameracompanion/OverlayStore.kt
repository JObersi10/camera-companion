package io.github.jobersi10.cameracompanion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import io.github.jobersi10.cameracompanion.media.PhotoDecoder
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** One picture to lay over the live view, such as an earlier photo that a new one has to match. */
class OverlayStore(private val context: Context) {
    private val file = File(context.filesDir, "overlay.png")
    private val mutablePicture = MutableStateFlow<Bitmap?>(null)
    val picture = mutablePicture.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        if (file.exists()) mutablePicture.value = BitmapFactory.decodeFile(file.path)
    }

    /** Keeps a small copy, so that the original may move or disappear. */
    suspend fun set(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val picture = PhotoDecoder.decode(context, uri, SIZE) ?: return@withContext false
        try {
            // PNG keeps transparent areas, which drawings and frame lines have.
            file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
            mutablePicture.value = picture
            true
        } catch (_: IOException) {
            false
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        file.delete()
        mutablePicture.value = null
    }

    private companion object {
        const val SIZE = 1280
    }
}
