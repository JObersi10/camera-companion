package io.github.jobersi10.cameracompanion

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import io.github.jobersi10.cameracompanion.media.PhotoDecoder
import io.github.jobersi10.cameracompanion.media.copyPhotoDetails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Makes a full-size JPEG copy for sharing. Only the latest copy is kept, in the app's cache. */
suspend fun exportJpeg(context: Context, photo: Uri, name: String?): Uri? {
    val bitmap = PhotoDecoder.decode(context, photo, PhotoDecoder.FULL_SIZE) ?: return null
    return withContext(Dispatchers.IO) {
        try {
            val folder = File(context.cacheDir, "shared")
            folder.deleteRecursively()
            folder.mkdirs()
            val file = File(folder, (name?.substringBeforeLast('.') ?: "photo") + ".jpg")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            copyPhotoDetails(context, photo, file)
            FileProvider.getUriForFile(context, "${context.packageName}.shared", file)
        } catch (error: IOException) {
            Log.w("JpegExport", "Conversion failed", error)
            null
        }
    }
}
