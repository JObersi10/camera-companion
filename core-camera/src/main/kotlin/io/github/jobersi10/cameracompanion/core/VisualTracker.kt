package io.github.jobersi10.cameracompanion.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/** A small grey picture. Brightness runs from 0 to 255, row by row. */
class GreyPicture(val width: Int, val height: Int, val pixels: FloatArray) {
    /** Blends the four nearest pixels. Beyond the edge, the edge repeats. */
    fun at(x: Float, y: Float): Float {
        val safeX = x.coerceIn(0f, width - 1.001f)
        val safeY = y.coerceIn(0f, height - 1.001f)
        val column = safeX.toInt()
        val row = safeY.toInt()
        val right = safeX - column
        val down = safeY - row
        val index = row * width + column
        val top = pixels[index] * (1 - right) + pixels[index + 1] * right
        val bottom = pixels[index + width] * (1 - right) + pixels[index + width + 1] * right
        return top * (1 - down) + bottom * down
    }
}

/**
 * Follows whatever the user chose by how it looks, without help from the camera's autofocus.
 *
 * This is the correlation filter from "Visual Object Tracking using Adaptive Correlation Filters"
 * (Bolme and others, 2010), extended with a search over size. It learns the subject a little more with
 * every frame, but only while it is sure, so that it never slowly learns the background instead.
 */
class VisualTracker {
    private class Target(var x: Float, var y: Float, var width: Float, var height: Float)

    private var target: Target? = null
    private val top = Spectrum()
    private val bottom = FloatArray(AREA)
    private val wanted = Spectrum().also { goal ->
        for (row in 0 until SIDE) for (column in 0 until SIDE) {
            val x = column - SIDE / 2f
            val y = row - SIDE / 2f
            goal.real[row * SIDE + column] = exp(-(x * x + y * y) / (2 * GOAL_WIDTH * GOAL_WIDTH))
        }
        goal.transform()
    }

    val isActive get() = target != null

    fun stop() {
        target = null
    }

    /** Position and size run from 0 to 1 across the picture. */
    fun start(picture: GreyPicture, x: Float, y: Float, width: Float, height: Float) {
        val chosen = Target(
            x * picture.width, y * picture.height,
            (width * picture.width).coerceAtLeast(MIN_SIZE), (height * picture.height).coerceAtLeast(MIN_SIZE),
        )
        target = chosen
        top.real.fill(0f)
        top.imaginary.fill(0f)
        bottom.fill(0f)
        // Slightly different views of the same thing teach the filter what may change.
        for (angle in listOf(0f, -0.1f, 0.1f, -0.05f, 0.05f)) for (scale in listOf(1f, 0.95f, 1.05f)) {
            learn(look(picture, chosen, scale, angle), 1f, keep = 1f)
        }
    }

    /** Null while the subject cannot be recognised. It is found again if it reappears close by. */
    fun update(picture: GreyPicture): FocusBox? {
        val current = target ?: return null
        var best = match(picture, current, 1f)
        for (scale in SCALES) {
            val other = match(picture, current, scale)
            if (other.certainty > best.certainty * 1.03f) best = other
        }
        if (best.certainty < SURE) {
            // It may have jumped further than one view shows, so look around it before giving up.
            for (row in -1..1) for (column in -1..1) if (row != 0 || column != 0) {
                val around = Target(
                    current.x + column * current.width, current.y + row * current.height, current.width, current.height,
                )
                val other = match(picture, around, 1f)
                if (other.certainty > maxOf(best.certainty, VERY_SURE)) best = other
            }
        }
        val isInside = best.x in 0f..picture.width.toFloat() && best.y in 0f..picture.height.toFloat()
        if (best.certainty < SURE || !isInside) return null

        current.x = best.x
        current.y = best.y
        if (current.height * best.scale in MIN_SIZE..picture.height * 0.95f) {
            // Half steps keep the size from pumping.
            val step = 1 + (best.scale - 1) * 0.5f
            current.width *= step
            current.height *= step
        }
        learn(look(picture, current, 1f, 0f), LEARNING, keep = 1 - LEARNING)
        return FocusBox(
            BoxKind.Tracking, true, current.x / picture.width, current.y / picture.height,
            current.width / picture.width, current.height / picture.height,
        )
    }

    private class Match(val x: Float, val y: Float, val scale: Float, val certainty: Float)

    /** The peak shows where the subject went. How far it stands out shows whether it is the subject at all. */
    private fun match(picture: GreyPicture, around: Target, scale: Float): Match {
        val view = look(picture, around, scale, 0f)
        for (i in 0 until AREA) {
            val real = (top.real[i] * view.real[i] - top.imaginary[i] * view.imaginary[i]) / (bottom[i] + CALM)
            val imaginary = (top.real[i] * view.imaginary[i] + top.imaginary[i] * view.real[i]) / (bottom[i] + CALM)
            view.real[i] = real
            view.imaginary[i] = imaginary
        }
        view.transform(isInverse = true)
        val answer = view.real
        val peak = answer.indices.maxBy { answer[it] }
        val peakX = peak % SIDE
        val peakY = peak / SIDE
        var sum = 0.0
        var squares = 0.0
        var count = 0
        for (i in answer.indices) {
            if (i % SIDE - peakX in -5..5 && i / SIDE - peakY in -5..5) continue
            sum += answer[i]
            squares += answer[i].toDouble() * answer[i]
            count++
        }
        val mean = sum / count
        val spread = sqrt((squares / count - mean * mean).coerceAtLeast(1e-12))
        return Match(
            around.x + (peakX - SIDE / 2) * around.width * VIEW * scale / SIDE,
            around.y + (peakY - SIDE / 2) * around.height * VIEW * scale / SIDE,
            scale, ((answer[peak] - mean) / spread).toFloat(),
        )
    }

    private fun learn(view: Spectrum, share: Float, keep: Float) {
        for (i in 0 until AREA) {
            val real = wanted.real[i] * view.real[i] + wanted.imaginary[i] * view.imaginary[i]
            val imaginary = wanted.imaginary[i] * view.real[i] - wanted.real[i] * view.imaginary[i]
            top.real[i] = top.real[i] * keep + real * share
            top.imaginary[i] = top.imaginary[i] * keep + imaginary * share
            bottom[i] = bottom[i] * keep + (view.real[i] * view.real[i] + view.imaginary[i] * view.imaginary[i]) * share
        }
    }

    /** Cuts out the subject with some surroundings, evens out the light and fades towards the edges. */
    private fun look(picture: GreyPicture, around: Target, scale: Float, angle: Float): Spectrum {
        val view = Spectrum()
        val stepX = around.width * VIEW * scale / SIDE
        val stepY = around.height * VIEW * scale / SIDE
        val cosine = cos(angle)
        val sine = sin(angle)
        var sum = 0f
        for (row in 0 until SIDE) for (column in 0 until SIDE) {
            val x = (column - SIDE / 2) * stepX
            val y = (row - SIDE / 2) * stepY
            val light = ln(1 + picture.at(around.x + x * cosine - y * sine, around.y + x * sine + y * cosine))
            view.real[row * SIDE + column] = light
            sum += light
        }
        val mean = sum / AREA
        var squares = 0f
        for (value in view.real) squares += (value - mean) * (value - mean)
        val spread = sqrt(squares / AREA) + 0.01f
        for (row in 0 until SIDE) for (column in 0 until SIDE) {
            val i = row * SIDE + column
            view.real[i] = (view.real[i] - mean) / spread * FADE[row] * FADE[column]
        }
        view.transform()
        return view
    }

    /** Complex numbers on a square, with a fast Fourier transform. */
    private class Spectrum {
        val real = FloatArray(AREA)
        val imaginary = FloatArray(AREA)

        fun transform(isInverse: Boolean = false) {
            for (row in 0 until SIDE) line(row * SIDE, 1, isInverse)
            for (column in 0 until SIDE) line(column, SIDE, isInverse)
            if (isInverse) for (i in 0 until AREA) {
                real[i] /= AREA
                imaginary[i] /= AREA
            }
        }

        private fun line(start: Int, step: Int, isInverse: Boolean) {
            var reversed = 0
            for (i in 1 until SIDE) {
                var bit = SIDE shr 1
                while (reversed and bit != 0) {
                    reversed = reversed xor bit
                    bit = bit shr 1
                }
                reversed = reversed or bit
                if (i < reversed) {
                    val a = start + i * step
                    val b = start + reversed * step
                    real[a] = real[b].also { real[b] = real[a] }
                    imaginary[a] = imaginary[b].also { imaginary[b] = imaginary[a] }
                }
            }
            var size = 2
            while (size <= SIDE) {
                val half = size / 2
                for (offset in 0 until half) {
                    val turn = offset * (SIDE / size)
                    val turnReal = COSINES[turn]
                    val turnImaginary = if (isInverse) SINES[turn] else -SINES[turn]
                    for (group in offset until SIDE step size) {
                        val a = start + group * step
                        val b = start + (group + half) * step
                        val r = real[b] * turnReal - imaginary[b] * turnImaginary
                        val i = real[b] * turnImaginary + imaginary[b] * turnReal
                        real[b] = real[a] - r
                        imaginary[b] = imaginary[a] - i
                        real[a] += r
                        imaginary[a] += i
                    }
                }
                size *= 2
            }
        }
    }

    private companion object {
        const val SIDE = 64
        const val AREA = SIDE * SIDE
        const val GOAL_WIDTH = 2f

        /** How much more than the subject itself is looked at. */
        const val VIEW = 2f
        const val MIN_SIZE = 12f
        const val LEARNING = 0.05f
        const val CALM = 0.1f
        const val SURE = 7f
        const val VERY_SURE = 9f
        val SCALES = floatArrayOf(0.95f, 1.05f)
        val FADE = FloatArray(SIDE) { (0.5 - 0.5 * cos(2 * PI * it / (SIDE - 1))).toFloat() }
        val COSINES = FloatArray(SIDE / 2) { cos(2 * PI * it / SIDE).toFloat() }
        val SINES = FloatArray(SIDE / 2) { sin(2 * PI * it / SIDE).toFloat() }
    }
}
