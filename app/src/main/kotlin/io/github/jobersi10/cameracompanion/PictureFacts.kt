package io.github.jobersi10.cameracompanion

import android.graphics.Bitmap
import io.github.jobersi10.cameracompanion.core.LookPrint
import io.github.jobersi10.cameracompanion.core.detailOf

fun lookPrintOf(picture: Bitmap): LookPrint {
    val small = Bitmap.createScaledBitmap(picture, 64, 48, true)
    return LookPrint.of(IntArray(64 * 48).also { small.getPixels(it, 0, 64, 0, 0, 64, 48) }, 64, 48)
}

fun detailOf(picture: Bitmap): FloatArray {
    val pixels = IntArray(picture.width * picture.height).also { picture.getPixels(it, 0, picture.width, 0, 0, picture.width, picture.height) }
    for (i in pixels.indices) pixels[i] = ((pixels[i] shr 16 and 0xff) * 54 + (pixels[i] shr 8 and 0xff) * 183 + (pixels[i] and 0xff) * 19) shr 8
    return detailOf(pixels, picture.width, picture.height)
}
