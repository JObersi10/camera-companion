package io.github.jobersi10.cameracompanion.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A small picture for tracking. Brightness runs from 0 to 255, row by row. [colors] holds the colour
 * group of every pixel, see [colorGroup].
 */
class TrackingPicture(val width: Int, val height: Int, val pixels: FloatArray, val colors: ByteArray) {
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

const val COLOR_GROUPS = 16

/** Twelve hues for colourful pixels, and four brightness levels for the rest. */
fun colorGroup(red: Int, green: Int, blue: Int): Byte {
    val high = maxOf(red, green, blue)
    val spread = high - minOf(red, green, blue)
    if (high < 40 || spread * 5 < high) return (12 + high / 64).toByte()
    val sixth = when (high) {
        red -> (green - blue).toFloat() / spread
        green -> 2 + (blue - red).toFloat() / spread
        else -> 4 + (red - green).toFloat() / spread
    }
    return ((sixth * 2 + 12).toInt() % 12).toByte()
}

/** What a neural network took for the subject. [certainty] runs from 0 to 1. */
data class SeenSubject(val box: FocusBox, val certainty: Float)

/**
 * Follows whatever the user chose by how it looks, without help from the camera's autofocus.
 *
 * It combines three things: a correlation filter for the shape, from "Visual Object Tracking using
 * Adaptive Correlation Filters" (Bolme and others, 2010); the mix of colours; and the direction the
 * subject was moving. A second filter that hardly changes remembers what the user chose. After the
 * subject was gone, only something that matches this memory and its colours is followed again.
 */
class VisualTracker {
    private class Target(var x: Float, var y: Float, var width: Float, var height: Float)

    private class Filter {
        val top = Spectrum()
        val bottom = FloatArray(AREA)

        fun clear() {
            top.real.fill(0f)
            top.imaginary.fill(0f)
            bottom.fill(0f)
        }
    }

    private var target: Target? = null
    private val recent = Filter()
    private val memory = Filter()
    private var chosenColors = FloatArray(COLOR_GROUPS)
    private var usualColorMatch = 1f
    private var speedX = 0f
    private var speedY = 0f
    private var isLost = false
    private var blurredFrames = 0
    private var scanStep = 0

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
    fun start(picture: TrackingPicture, x: Float, y: Float, width: Float, height: Float) {
        val chosen = Target(
            x * picture.width, y * picture.height,
            (width * picture.width).coerceAtLeast(MIN_SIZE), (height * picture.height).coerceAtLeast(MIN_SIZE),
        )
        target = chosen
        face = null
        isLost = false
        blurredFrames = 0
        speedX = 0f
        speedY = 0f
        recent.clear()
        memory.clear()
        // Slightly different views of the same thing teach the filters what may change.
        teach(picture, chosen, recent, memory)
        chosenColors = colorsOf(picture, chosen)
        usualColorMatch = 1f
    }

    private fun teach(picture: TrackingPicture, place: Target, vararg filters: Filter) {
        for (angle in listOf(0f, -0.1f, 0.1f, -0.05f, 0.05f)) for (scale in listOf(1f, 0.95f, 1.05f)) {
            val view = look(picture, place, scale, angle)
            filters.forEach { learn(it, view, 1f, keep = 1f) }
        }
    }

    /** Where the face sits in the followed box, once one was seen there. Tells that a person is followed. */
    private class Face(var x: Float, var y: Float, var size: Float, var seen: Int)

    private var face: Face? = null

    /** [known] is where the subject was recognised without the network. */
    private fun believe(picture: TrackingPicture, current: Target, seen: SeenSubject?, known: Match?): Match? {
        // Alone, it has to be certain. Where the other way agrees, it need not.
        if (seen == null || seen.certainty < if (known == null) CERTAIN else BELIEVABLE) return null
        val place = Target(
            seen.box.centerX * picture.width, seen.box.centerY * picture.height,
            (seen.box.width * picture.width).coerceAtLeast(MIN_SIZE), (seen.box.height * picture.height).coerceAtLeast(MIN_SIZE),
        )
        if (visibleShare(picture, place) < 0.3f) return null
        // It likes to jump to something else that is easier to see. What was recognised by its looks counts more.
        if (known != null && (abs(place.x - known.x) > current.width * 0.6f || abs(place.y - known.y) > current.height * 0.6f)) return null
        // While the subject is hidden, the network tends to settle for whatever stands in front of it.
        val needed = if (isLost) 0.6f else if (seen.certainty > CERTAIN) 0.2f else 0.45f
        if (colorMatch(picture, place) < usualColorMatch * needed) return null
        // Its shape may change too, for example when somebody sits down.
        val width = current.width + (place.width - current.width) * 0.3f
        val scale = place.height / current.height
        current.width = width / (1 + (scale - 1) * 0.5f)
        blurredFrames = 0
        return Match(place.x, place.y, scale, if (seen.certainty > CERTAIN) VERY_SURE + 1 else SURE)
    }

    private fun learnFace(picture: TrackingPicture, current: Target, faces: List<FocusBox>) {
        val inside = faces.singleOrNull {
            abs(it.centerX * picture.width - current.x) < current.width / 2 && abs(it.centerY * picture.height - current.y) < current.height / 2
        } ?: return
        val x = (inside.centerX * picture.width - current.x) / current.width
        val y = (inside.centerY * picture.height - current.y) / current.height
        val size = inside.height * picture.height / current.height
        val known = face ?: Face(x, y, size, 0).also { face = it }
        known.x += (x - known.x) * 0.2f
        known.y += (y - known.y) * 0.2f
        known.size += (size - known.size) * 0.2f
        known.seen++
    }

    /**
     * The camera finds faces much sooner than their looks can be compared, also in the dark and from the
     * side. A lone face is taken for the lost person, and among several the colours decide.
     */
    private fun returnByFace(picture: TrackingPicture, current: Target, faces: List<FocusBox>): Match? {
        val known = face?.takeIf { it.seen >= MIN_FACE_SIGHTINGS } ?: return null
        val candidates = faces.map { found ->
            val scale = (found.height * picture.height / known.size / current.height).coerceIn(0.4f, 2.5f)
            val place = Target(
                found.centerX * picture.width - known.x * current.width * scale,
                found.centerY * picture.height - known.y * current.height * scale,
                current.width * scale, current.height * scale,
            )
            Triple(place, scale, colorMatch(picture, place))
        }
        val (place, scale, colors) = candidates.maxByOrNull { it.third } ?: return null
        if (colors < usualColorMatch * if (candidates.size == 1) 0.35f else 0.7f) return null
        current.width *= scale
        current.height *= scale
        // Their looks may have changed with the light or the angle, so they are learned afresh.
        recent.clear()
        teach(picture, place, recent)
        return Match(place.x, place.y, 1f, SURE)
    }

    /**
     * Null while the subject cannot be recognised. It is found again wherever it reappears. [faces] are
     * those the camera reports, and help with people. [seen] comes from a neural network, which copes better
     * with turning and shapes that change. It refines what was recognised, and replaces it only when nothing was.
     */
    fun update(picture: TrackingPicture, faces: List<FocusBox> = emptyList(), seen: SeenSubject? = null): FocusBox? {
        val current = target ?: return null
        val known = if (isLost) null else follow(picture, current)
        val found = believe(picture, current, seen, known) ?: known ?: returnByFace(picture, current, faces) ?: if (isLost) searchEverywhere(picture, current) else null
        val wasLost = isLost
        isLost = found == null
        if (found == null) return null

        val movedX = found.x - current.x
        val movedY = found.y - current.y
        // Quick changes count at once. Small ones are evened out, because they are mostly noise.
        val isQuick = hypot(movedX - speedX, movedY - speedY) > minOf(current.width, current.height) * 0.15f
        val share = if (isQuick) 0.9f else 0.5f
        speedX = if (wasLost) 0f else speedX * (1 - share) + movedX * share
        speedY = if (wasLost) 0f else speedY * (1 - share) + movedY * share
        current.x = found.x
        current.y = found.y
        if (current.height * found.scale in MIN_SIZE..picture.height * 0.95f) {
            // Half steps keep the size from pumping.
            val step = 1 + (found.scale - 1) * 0.5f
            current.width *= step
            current.height *= step
        }
        // At the edge, part of the view is not the subject, and learning that would lead astray.
        if (visibleShare(picture, current) > 0.85f && !found.isBlurred) {
            val view = look(picture, current, 1f, 0f)
            learn(recent, view, LEARNING, keep = 1 - LEARNING)
            if (found.certainty > VERY_SURE) {
                learn(memory, view, SLOW_LEARNING, keep = 1 - SLOW_LEARNING)
                usualColorMatch = usualColorMatch * 0.95f + colorMatch(picture, current) * 0.05f
            }
        }
        learnFace(picture, current, faces)
        return FocusBox(
            BoxKind.Tracking, true, current.x / picture.width, current.y / picture.height,
            current.width / picture.width, current.height / picture.height,
        )
    }

    /** Starts where the subject should be by now, so that quick movements stay in view. */
    private fun follow(picture: TrackingPicture, current: Target): Match? {
        val expected = Target(current.x + speedX, current.y + speedY, current.width, current.height)
        var best = match(recent, picture, expected, 1f)
        for (scale in SCALES) {
            val other = match(recent, picture, expected, scale)
            if (other.certainty > best.certainty * 1.03f) best = other
        }
        if (best.certainty < SURE) {
            // It may have jumped further than one view shows, so look around before giving up. Colours rule
            // out most of the places, so that this stays quick.
            var hint: Match? = null
            for (row in -REACH..REACH) for (column in -REACH..REACH) if (row != 0 || column != 0) {
                val around = Target(
                    current.x + column * current.width, current.y + row * current.height, current.width, current.height,
                )
                if (colorMatch(picture, around) < usualColorMatch * 0.4f) continue
                val other = match(recent, picture, around, 1f)
                if (other.certainty > (hint?.certainty ?: HINT)) hint = other
            }
            // Something far off is only believed after looking straight at it.
            hint?.let { match(recent, picture, Target(it.x, it.y, current.width, current.height), 1f) }
                ?.takeIf { it.certainty > maxOf(best.certainty, VERY_SURE) }?.let { best = it }
        }
        if (best.certainty < SURE) return followBlur(picture, expected)
        blurredFrames = 0
        val place = Target(best.x, best.y, current.width, current.height)
        if (visibleShare(picture, place) < 0.5f) return null
        // Something else took its place if the colours changed at the same time as the shape.
        val hasOtherColors = colorMatch(picture, place) < usualColorMatch * 0.6f
        return best.takeUnless { hasOtherColors && best.certainty < VERY_SURE }
    }

    /**
     * Quick movements smear the shape away, but not the colours. For a few frames these are enough, as
     * long as they stand out from what is around.
     */
    private fun followBlur(picture: TrackingPicture, expected: Target): Match? {
        if (++blurredFrames > MAX_BLURRED) return null
        var best: Target? = null
        var bestMatch = usualColorMatch * 0.7f
        for (row in -BLUR_STEPS..BLUR_STEPS) for (column in -BLUR_STEPS..BLUR_STEPS) {
            val place = Target(
                expected.x + column * expected.width / 4, expected.y + row * expected.height / 4, expected.width, expected.height,
            )
            if (visibleShare(picture, place) < 0.5f) continue
            val match = colorMatch(picture, place)
            if (match > bestMatch + 0.001f || match > bestMatch - 0.001f && best != null && distance(place, expected) < distance(best, expected)) {
                best = place
                bestMatch = maxOf(match, bestMatch)
            }
        }
        val found = best ?: return null
        val around = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1).map { (x, y) ->
            Target(found.x + x * found.width * 1.5f, found.y + y * found.height * 1.5f, found.width, found.height)
        }.filter { visibleShare(picture, it) > 0.5f }
        // Similar colours next to it could be anything, for instance the wall behind.
        if (around.isEmpty() || around.any { colorMatch(picture, it) > bestMatch * 0.75f }) return null
        return Match(found.x, found.y, 1f, SURE, isBlurred = true)
    }

    private fun distance(a: Target, b: Target) = hypot(a.x - b.x, a.y - b.y)

    /** Colours rule out most places cheaply. Half of the picture is searched per frame to keep up with the camera. */
    private fun searchEverywhere(picture: TrackingPicture, current: Target): Match? {
        val columns = (picture.width / (current.width * 0.6f)).toInt().coerceIn(1, 14)
        val rows = (picture.height / (current.height * 0.6f)).toInt().coerceIn(1, 10)
        scanStep = 1 - scanStep
        var best: Match? = null
        for (row in 0 until rows) for (column in 0 until columns) {
            if ((row + column) % 2 != scanStep) continue
            val place = Target(
                (column + 0.5f) * picture.width / columns, (row + 0.5f) * picture.height / rows, current.width, current.height,
            )
            if (colorMatch(picture, place) < usualColorMatch * 0.5f) continue
            val found = match(memory, picture, place, 1f)
            if (found.certainty > (best?.certainty ?: SURE_AGAIN)) best = found
        }
        val found = best ?: return null
        val place = Target(found.x, found.y, current.width, current.height)
        val isAlike = colorMatch(picture, place) > usualColorMatch * 0.75f && visibleShare(picture, place) > 0.6f
        return found.takeIf { isAlike }
    }

    private fun visibleShare(picture: TrackingPicture, place: Target): Float {
        val across = minOf(place.x + place.width / 2, picture.width.toFloat()) - maxOf(place.x - place.width / 2, 0f)
        val down = minOf(place.y + place.height / 2, picture.height.toFloat()) - maxOf(place.y - place.height / 2, 0f)
        return if (across <= 0 || down <= 0) 0f else across * down / (place.width * place.height)
    }

    /** The share of every colour group. The corners are left out, because subjects are rarely square. */
    private fun colorsOf(picture: TrackingPicture, place: Target): FloatArray {
        val counts = FloatArray(COLOR_GROUPS)
        var total = 0
        for (row in 0 until COLOR_SAMPLES) for (column in 0 until COLOR_SAMPLES) {
            val x = (column + 0.5f) / COLOR_SAMPLES - 0.5f
            val y = (row + 0.5f) / COLOR_SAMPLES - 0.5f
            if (x * x + y * y > 0.2f) continue
            val pixelX = (place.x + x * place.width).toInt()
            val pixelY = (place.y + y * place.height).toInt()
            if (pixelX !in 0 until picture.width || pixelY !in 0 until picture.height) continue
            counts[picture.colors[pixelY * picture.width + pixelX].toInt()]++
            total++
        }
        if (total > 0) for (i in counts.indices) counts[i] /= total
        return counts
    }

    /** 1 for the same mix of colours as the chosen subject, 0 for nothing in common. */
    private fun colorMatch(picture: TrackingPicture, place: Target): Float {
        val colors = colorsOf(picture, place)
        var match = 0f
        for (i in colors.indices) match += sqrt(colors[i] * chosenColors[i])
        return match
    }

    private class Match(val x: Float, val y: Float, val scale: Float, val certainty: Float, val isBlurred: Boolean = false)

    /** The peak shows where the subject went. How far it stands out shows whether it is the subject at all. */
    private fun match(filter: Filter, picture: TrackingPicture, around: Target, scale: Float): Match {
        val top = filter.top
        val bottom = filter.bottom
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

    private fun learn(filter: Filter, view: Spectrum, share: Float, keep: Float) {
        val top = filter.top
        val bottom = filter.bottom
        for (i in 0 until AREA) {
            val real = wanted.real[i] * view.real[i] + wanted.imaginary[i] * view.imaginary[i]
            val imaginary = wanted.imaginary[i] * view.real[i] - wanted.real[i] * view.imaginary[i]
            top.real[i] = top.real[i] * keep + real * share
            top.imaginary[i] = top.imaginary[i] * keep + imaginary * share
            bottom[i] = bottom[i] * keep + (view.real[i] * view.real[i] + view.imaginary[i] * view.imaginary[i]) * share
        }
    }

    /** Cuts out the subject with some surroundings, evens out the light and fades towards the edges. */
    private fun look(picture: TrackingPicture, around: Target, scale: Float, angle: Float): Spectrum {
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
        /** Below this, the network looks at nothing in particular. */
        const val BELIEVABLE = 0.3f
        const val CERTAIN = 0.6f
        const val SIDE = 64
        const val AREA = SIDE * SIDE
        const val GOAL_WIDTH = 2f

        /** How much more than the subject itself is looked at. */
        const val VIEW = 2f
        const val MIN_SIZE = 12f
        const val LEARNING = 0.05f
        const val SLOW_LEARNING = 0.005f
        const val COLOR_SAMPLES = 24
        const val MIN_FACE_SIGHTINGS = 5
        /** How many of its own sizes away a subject that jumped is looked for. */
        const val REACH = 3
        const val BLUR_STEPS = 6
        const val MAX_BLURRED = 8
        const val CALM = 0.1f
        const val HINT = 5f
        const val SURE = 7f
        const val VERY_SURE = 9f

        /** Following something wrong is worse than waiting, so finding it again needs more proof. */
        const val SURE_AGAIN = 8f
        val SCALES = floatArrayOf(0.95f, 1.05f)
        val FADE = FloatArray(SIDE) { (0.5 - 0.5 * cos(2 * PI * it / (SIDE - 1))).toFloat() }
        val COSINES = FloatArray(SIDE / 2) { cos(2 * PI * it / SIDE).toFloat() }
        val SINES = FloatArray(SIDE / 2) { sin(2 * PI * it / SIDE).toFloat() }
    }
}
