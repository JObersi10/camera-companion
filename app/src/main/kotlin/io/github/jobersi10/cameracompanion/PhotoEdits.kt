package io.github.jobersi10.cameracompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import kotlin.math.log2
import kotlin.math.pow

/** Every slider runs from -1 to 1, where 0 changes nothing. [turns] counts quarter turns clockwise. */
data class PhotoEdits(
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val warmth: Float = 0f,
    val turns: Int = 0,
) {
    val isUnchanged get() = this == PhotoEdits()

    /** A 4 by 5 colour matrix in Android's order, used for both the preview and the saved photo. */
    fun colorMatrix(): FloatArray {
        val gain = 2f.pow(exposure * MAX_STOPS)
        val slope = 1 + contrast * 0.6f
        // Keeps middle grey where it is while the rest spreads around it.
        val shift = 127.5f * (1 - slope)
        val red = gain * slope * (1 + warmth * 0.18f)
        val green = gain * slope
        val blue = gain * slope * (1 - warmth * 0.18f)
        val scaled = ColorMatrix(
            floatArrayOf(
                red, 0f, 0f, 0f, shift,
                0f, green, 0f, 0f, shift,
                0f, 0f, blue, 0f, shift,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        scaled.postConcat(ColorMatrix().apply { setSaturation(1 + saturation) })
        return scaled.array
    }

    fun applyTo(source: Bitmap): Bitmap {
        val isSideways = turns % 2 != 0
        val width = if (isSideways) source.height else source.width
        val height = if (isSideways) source.width else source.height
        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val placement = Matrix().apply {
            postTranslate(-source.width / 2f, -source.height / 2f)
            postRotate(turns * 90f)
            postTranslate(width / 2f, height / 2f)
        }
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(this@PhotoEdits.colorMatrix()) }
        Canvas(result).drawBitmap(source, placement, paint)
        return result
    }

    companion object {
        const val MAX_STOPS = 2f

        /** Suggests exposure and contrast from the brightness of [pixels], ignoring the extreme one percent. */
        fun automatic(pixels: IntArray): PhotoEdits {
            if (pixels.isEmpty()) return PhotoEdits()
            val counts = IntArray(256)
            for (color in pixels) {
                val luma = ((color shr 16 and 0xff) * 54 + (color shr 8 and 0xff) * 183 + (color and 0xff) * 19) shr 8
                counts[luma]++
            }
            fun percentile(share: Float): Int {
                var left = (pixels.size * share).toInt()
                return counts.indexOfFirst { count -> left -= count; left < 0 }.coerceAtLeast(0)
            }

            val dark = percentile(0.01f)
            val middle = percentile(0.5f).coerceAtLeast(1)
            val bright = percentile(0.99f).coerceAtLeast(1)
            // Brightens towards a natural middle tone, but never so far that highlights are lost.
            val wanted = log2(TARGET_MIDDLE / middle)
            val room = log2(250f / bright)
            val stops = if (wanted > 0) minOf(wanted, maxOf(room, 0f)) else wanted / 2
            val range = (bright - dark) / 255f
            return PhotoEdits(
                exposure = (stops / MAX_STOPS).coerceIn(-0.5f, 0.5f),
                contrast = ((0.85f - range) * 0.6f).coerceIn(0f, 0.4f),
            )
        }

        private const val TARGET_MIDDLE = 112f
    }
}
