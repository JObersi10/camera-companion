package io.github.jobersi10.cameracompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import io.github.jobersi10.cameracompanion.media.DeepPhoto
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking

enum class CropShape(val label: String, val ratio: Float) {
    Square("1:1", 1f), Portrait("4:5", 4f / 5), Classic("3:2", 3f / 2), ClassicUpright("2:3", 2f / 3),
    Wide("16:9", 16f / 9), Story("9:16", 9f / 16),
}

/** Every slider runs from -1 to 1, where 0 changes nothing. [sharpness] and [vignette] only use 0 to 1. */
data class PhotoEdits(
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val whites: Float = 0f,
    val blacks: Float = 0f,
    val saturation: Float = 0f,
    val vibrance: Float = 0f,
    val warmth: Float = 0f,
    val tint: Float = 0f,
    val sharpness: Float = 0f,
    val vignette: Float = 0f,
    /** Quarter turns clockwise. */
    val turns: Int = 0,
    /** Degrees clockwise. The picture is enlarged just enough to leave no empty corners. */
    val angle: Float = 0f,
    val crop: CropShape? = null,
) {
    val isUnchanged get() = this == PhotoEdits()

    /** What only needs the pixel itself or its neighbours, in contrast to turning and cropping. */
    private val hasShape get() = turns % 4 != 0 || angle != 0f || crop != null
    private val hasLook get() = copy(turns = 0, angle = 0f, crop = null) != PhotoEdits()

    fun applyTo(source: Bitmap): Bitmap {
        val shaped = if (hasShape) shape(source) else source
        return if (hasLook) develop(BitmapRows(shaped)) else shaped
    }

    /** Works with all shades that the photo holds. Only the result is a normal picture. */
    fun applyTo(photo: DeepPhoto): Bitmap = develop(DeepRows(photo, placement(photo.width, photo.height)))

    /** How large the result is, and how much the original is enlarged for that. */
    private class Placement(val width: Int, val height: Int, val scale: Float)

    private fun placement(sourceWidth: Int, sourceHeight: Int): Placement {
        val isSideways = turns % 2 != 0
        val uprightWidth = if (isSideways) sourceHeight else sourceWidth
        val uprightHeight = if (isSideways) sourceWidth else sourceHeight
        var width = uprightWidth
        var height = uprightHeight
        crop?.let {
            if (width.toFloat() / height > it.ratio) width = (height * it.ratio).roundToInt()
            else height = (width / it.ratio).roundToInt()
        }
        val radians = Math.toRadians(abs(angle).toDouble())
        // How large the turned picture must be so that the crop still fits inside it.
        val scale = max(
            (width * cos(radians) + height * sin(radians)) / uprightWidth,
            (width * sin(radians) + height * cos(radians)) / uprightHeight,
        ).toFloat().coerceAtLeast(1f)
        return Placement(max(width, 1), max(height, 1), if (angle == 0f) 1f else scale)
    }

    /** Turns, straightens and crops. */
    fun shape(source: Bitmap): Bitmap {
        val place = placement(source.width, source.height)
        val result = Bitmap.createBitmap(place.width, place.height, Bitmap.Config.ARGB_8888)
        val matrix = Matrix().apply {
            postTranslate(-source.width / 2f, -source.height / 2f)
            postRotate(turns * 90f + angle)
            postScale(place.scale, place.scale)
            postTranslate(place.width / 2f, place.height / 2f)
        }
        Canvas(result).drawBitmap(source, matrix, Paint(if (angle != 0f) Paint.FILTER_BITMAP_FLAG else 0))
        return result
    }

    /** Where the pixels come from: red, green and blue in turn, from 0 to 255 with everything in between. */
    private interface Rows {
        val width: Int
        val height: Int
        fun read(top: Int, count: Int): FloatArray
    }

    private class BitmapRows(private val source: Bitmap) : Rows {
        override val width = source.width
        override val height = source.height
        override fun read(top: Int, count: Int): FloatArray {
            val colors = IntArray(width * count)
            source.getPixels(colors, 0, width, 0, top, width, count)
            val result = FloatArray(colors.size * 3)
            for (index in colors.indices) {
                result[index * 3] = (colors[index] shr 16 and 0xff).toFloat()
                result[index * 3 + 1] = (colors[index] shr 8 and 0xff).toFloat()
                result[index * 3 + 2] = (colors[index] and 0xff).toFloat()
            }
            return result
        }
    }

    /** Turns and crops while reading, because a second copy of so large a photo would not fit into memory. */
    private inner class DeepRows(private val source: DeepPhoto, place: Placement) : Rows {
        override val width = place.width
        override val height = place.height
        private val radians = Math.toRadians((turns * 90 + angle).toDouble())
        private val across = (cos(radians) / place.scale).toFloat()
        private val down = (sin(radians) / place.scale).toFloat()

        override fun read(top: Int, count: Int): FloatArray {
            val result = FloatArray(width * count * 3)
            var out = 0
            for (row in top until top + count) for (column in 0 until width) {
                val x = column + 0.5f - width / 2f
                val y = row + 0.5f - height / 2f
                val sourceX = (x * across + y * down + source.width / 2f - 0.5f).coerceIn(0f, source.width - 1f)
                val sourceY = (y * across - x * down + source.height / 2f - 0.5f).coerceIn(0f, source.height - 1f)
                if (angle == 0f) {
                    val index = (sourceY.roundToInt() * source.width + sourceX.roundToInt()) * 3
                    for (color in 0..2) result[out++] = at(index + color)
                    continue
                }
                val left = sourceX.toInt().coerceAtMost(max(source.width - 2, 0))
                val above = sourceY.toInt().coerceAtMost(max(source.height - 2, 0))
                val u = sourceX - left
                val v = sourceY - above
                val index = (above * source.width + left) * 3
                val right = if (source.width > 1) 3 else 0
                val below = if (source.height > 1) source.width * 3 else 0
                for (color in 0..2) {
                    val first = at(index + color) * (1 - u) + at(index + right + color) * u
                    val second = at(index + below + color) * (1 - u) + at(index + below + right + color) * u
                    result[out++] = first * (1 - v) + second * v
                }
            }
            return result
        }

        private fun at(index: Int) = (source.pixels.get(index).toInt() and 0xffff) * (255f / 65535f)
    }

    /** Changes light, colour and detail. Works in strips, so that full-size photos fit into memory. */
    private fun develop(source: Rows): Bitmap {
        val width = source.width
        val height = source.height
        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val look = Look(this, width, height)
        val strips = (0 until height step STRIP_ROWS).toList()
        runBlocking {
            coroutineScope {
                // As many strips at once as there are processor cores.
                for (group in strips.chunked(Runtime.getRuntime().availableProcessors().coerceIn(2, 8))) {
                    group.map { top ->
                        async(Dispatchers.Default) {
                            val rows = min(STRIP_ROWS, height - top)
                            // One row more on each side, which sharpening looks at.
                            val above = if (top > 0) 1 else 0
                            val below = if (top + rows < height) 1 else 0
                            val input = source.read(top - above, rows + above + below)
                            Triple(top, rows, look.develop(input, width, rows, above, below, top))
                        }
                    }.awaitAll().forEach { (top, rows, output) -> result.setPixels(output, 0, width, 0, top, width, rows) }
                }
            }
        }
        return result
    }

    private class Look(private val edits: PhotoEdits, width: Int, height: Int) {
        /** The new brightness for every old one. Colours follow in proportion, which keeps their hue. */
        private val tone = FloatArray(TONES + 1) { edits.tone(it / TONES.toFloat()) * 255f }
        private val red = 1 + edits.warmth * 0.18f + edits.tint * 0.06f
        private val green = 1 - edits.tint * 0.12f
        private val blue = 1 - edits.warmth * 0.18f + edits.tint * 0.06f
        private val centerX = width / 2f
        private val centerY = height / 2f
        private val reach = centerX * centerX + centerY * centerY

        fun develop(input: FloatArray, width: Int, rows: Int, above: Int, below: Int, top: Int): IntArray {
            val output = IntArray(width * rows)
            val amount = edits.sharpness * 1.2f
            fun lumaAt(index: Int) = luma(input[index * 3], input[index * 3 + 1], input[index * 3 + 2])
            for (row in 0 until rows) for (column in 0 until width) {
                val index = (row + above) * width + column
                var r = input[index * 3]
                var g = input[index * 3 + 1]
                var b = input[index * 3 + 2]
                val before = luma(r, g, b)
                if (amount > 0) {
                    val left = if (column > 0) index - 1 else index
                    val right = if (column < width - 1) index + 1 else index
                    val up = if (row + above > 0) index - width else index
                    val down = if (row + 1 < rows + below) index + width else index
                    val around = (lumaAt(left) + lumaAt(right) + lumaAt(up) + lumaAt(down)) / 4
                    // Limited, so that hard edges get no glowing outlines.
                    val detail = ((before - around) * amount).coerceIn(-24f, 24f)
                    r += detail
                    g += detail
                    b += detail
                }
                r *= red
                g *= green
                b *= blue
                val light = luma(r, g, b).coerceIn(0f, 255f)
                val gain = if (light < 0.25f) 1f else toneAt(light) / light
                val lift = if (light < 0.25f) tone[0] else 0f
                r = r * gain + lift
                g = g * gain + lift
                b = b * gain + lift
                val after = luma(r, g, b)
                val high = max(r, max(g, b))
                val spread = if (high <= 0f) 0f else (high - min(r, min(g, b))) / high
                // Vibrance helps dull colours most and leaves strong ones alone.
                val color = (1 + edits.saturation) * (1 + edits.vibrance * (1 - spread.coerceIn(0f, 1f)) * 0.8f)
                var shade = 1f
                if (edits.vignette > 0) {
                    val x = column - centerX
                    val y = row + top - centerY
                    val distance = (x * x + y * y) / reach
                    shade = 1 - edits.vignette * 0.75f * distance * distance
                }
                output[row * width + column] = 0xff000000.toInt() or
                    (byte((after + (r - after) * color) * shade) shl 16) or
                    (byte((after + (g - after) * color) * shade) shl 8) or
                    byte((after + (b - after) * color) * shade)
            }
            return output
        }

        private fun toneAt(light: Float): Float {
            val place = light * (TONES / 255f)
            val below = place.toInt().coerceIn(0, TONES - 1)
            return tone[below] + (tone[below + 1] - tone[below]) * (place - below)
        }

        private fun byte(value: Float) = value.roundToInt().coerceIn(0, 255)
        private fun luma(r: Float, g: Float, b: Float) = r * 0.2126f + g * 0.7152f + b * 0.0722f
    }

    /** Brightness from 0 to 1 after all light sliders. */
    fun tone(light: Float): Float {
        var value = light
        // Exposure bends towards white instead of cutting off, except for the part that has room anyway.
        val gain = 2f.pow(exposure * MAX_STOPS)
        value *= gain
        if (gain > 1f && value > SHOULDER) {
            val top = gain - SHOULDER
            val over = (value - SHOULDER) / top
            value = SHOULDER + (1 - SHOULDER) * (over * (1 + top / (1 - SHOULDER))) / (1 + over * top / (1 - SHOULDER))
        }
        value = value.coerceIn(0f, 1f)
        value += shadows * 0.6f * value.pow(0.8f) * (1 - value).pow(3)
        value += highlights * 0.6f * (1 - value).pow(0.8f) * value.pow(3)
        value += blacks * 0.14f * (1 - value).pow(6)
        value += whites * 0.14f * value.coerceAtLeast(0f).pow(6)
        value = value.coerceIn(0f, 1f)
        if (contrast != 0f) {
            // An S around the middle for more contrast, and a flatter line for less.
            val bent = if (value < 0.5f) 2 * value * value else 1 - 2 * (1 - value) * (1 - value)
            value = if (contrast > 0) value + (bent - value) * contrast else 0.5f + (value - 0.5f) * (1 + contrast * 0.6f)
        }
        return value.coerceIn(0f, 1f)
    }

    companion object {
        const val MAX_STOPS = 2f
        const val MAX_ANGLE = 15f
        private const val STRIP_ROWS = 128
        private const val TONES = 1024
        private const val SHOULDER = 0.75f

        /** Suggests light and colour from [pixels], ignoring the most extreme one percent. */
        fun automatic(pixels: IntArray): PhotoEdits {
            if (pixels.isEmpty()) return PhotoEdits()
            val counts = IntArray(256)
            var red = 0L
            var green = 0L
            var blue = 0L
            var greys = 0
            var strength = 0f
            for (color in pixels) {
                val r = color shr 16 and 0xff
                val g = color shr 8 and 0xff
                val b = color and 0xff
                counts[(r * 54 + g * 183 + b * 19) shr 8]++
                val high = maxOf(r, g, b)
                val low = minOf(r, g, b)
                strength += if (high == 0) 0f else (high - low).toFloat() / high
                // Nearly grey surfaces show the colour of the light best.
                if (high in 40..240 && (high - low) * 4 < high) {
                    red += r
                    green += g
                    blue += b
                    greys++
                }
            }
            fun percentile(share: Float): Float {
                var left = (pixels.size * share).toInt()
                return counts.indexOfFirst { count -> left -= count; left < 0 }.coerceAtLeast(0) / 255f
            }

            val dark = percentile(0.01f)
            val lowerQuarter = percentile(0.25f)
            val middle = percentile(0.5f).coerceAtLeast(0.004f)
            val upperQuarter = percentile(0.75f)
            val bright = percentile(0.99f).coerceAtLeast(0.004f)
            // Brightens towards a natural middle tone, but not so far that highlights are lost.
            val wanted = kotlin.math.log2(TARGET_MIDDLE / middle)
            val room = kotlin.math.log2(0.98f / bright)
            val stops = if (wanted > 0) min(wanted, max(room, 0f)) else wanted / 2
            // What exposure could not lift without losing highlights is left to the shadows.
            val missing = if (wanted > 0) wanted - stops else 0f
            val hasEnoughGreys = greys > pixels.size / 20
            val balance = if (hasEnoughGreys) (red - blue).toFloat() / (red + blue) else 0f
            val greenCast = if (hasEnoughGreys) green * 2f / (red + blue) - 1 else 0f
            return PhotoEdits(
                exposure = (stops / MAX_STOPS).coerceIn(-0.5f, 0.5f),
                contrast = ((0.4f - (upperQuarter - lowerQuarter)) * 0.6f).coerceIn(0f, 0.25f),
                shadows = (missing * 0.3f).coerceIn(0f, 0.6f),
                highlights = if (bright > 0.97f && percentile(0.9f) > 0.9f) -0.35f else 0f,
                blacks = (-(dark - 0.02f) * 5f).coerceIn(-0.8f, 0f),
                whites = if (wanted <= 0 || bright > 0.95f) 0f else 0.2f,
                // Only part of the cast is removed, because evening light should stay warm.
                warmth = (-balance / 0.18f * 0.5f).coerceIn(-0.35f, 0.35f),
                tint = (greenCast / 0.18f * 0.6f).coerceIn(-0.4f, 0.4f),
                vibrance = ((0.35f - strength / pixels.size) * 0.8f).coerceIn(0f, 0.25f),
            ).let { if (it.blacks > -0.02f) it.copy(blacks = 0f) else it }
        }

        private const val TARGET_MIDDLE = 0.44f
    }
}
