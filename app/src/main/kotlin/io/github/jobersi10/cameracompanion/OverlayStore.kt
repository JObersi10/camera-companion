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
    suspend fun set(uri: Uri): Boolean = PhotoDecoder.decode(context, uri, SIZE)?.let { set(it) } ?: false

    suspend fun set(picture: Bitmap): Boolean = withContext(Dispatchers.IO) {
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

/** Only the outlines of a picture, white on nothing, so that they show on whatever lies below. */
fun outlinesOf(picture: Bitmap): Bitmap {
    val scale = minOf(1f, 960f / maxOf(picture.width, picture.height))
    val small = Bitmap.createScaledBitmap(picture, maxOf(3, (picture.width * scale).toInt()), maxOf(3, (picture.height * scale).toInt()), true)
    val width = small.width
    val height = small.height
    val pixels = IntArray(width * height).also { small.getPixels(it, 0, width, 0, 0, width, height) }
    val light = IntArray(pixels.size) { ((pixels[it] shr 16 and 0xff) * 54 + (pixels[it] shr 8 and 0xff) * 183 + (pixels[it] and 0xff) * 19) shr 8 }
    // A little softer first. Otherwise every bit of noise and cloth has an outline.
    val soft = IntArray(light.size)
    for (y in 1 until height - 1) for (x in 1 until width - 1) {
        val i = y * width + x
        soft[i] = (light[i] * 4 + (light[i - 1] + light[i + 1] + light[i - width] + light[i + width]) * 2 + light[i - width - 1] + light[i - width + 1] + light[i + width - 1] + light[i + width + 1]) / 16
    }
    val strength = IntArray(light.size)
    for (y in 2 until height - 2) for (x in 2 until width - 2) {
        val i = y * width + x
        strength[i] = kotlin.math.abs(soft[i + 1] - soft[i - 1]) + kotlin.math.abs(soft[i + width] - soft[i - width])
    }
    // The strongest tenth counts, so that a flat picture shows something too.
    val sorted = strength.copyOf().apply { sort() }
    val strong = maxOf(10, sorted[sorted.size * 9 / 10])
    for (i in pixels.indices) pixels[i] = ((strength[i] - strong / 2) * 255 / strong).coerceIn(0, 255) shl 24 or 0xffffff
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}
