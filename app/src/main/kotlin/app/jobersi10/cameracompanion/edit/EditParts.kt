package app.jobersi10.cameracompanion.edit

import app.jobersi10.cameracompanion.PhotoEdits
import kotlin.math.abs
import kotlin.math.sign

/** A line from dark to bright through [points], each an old and a new brightness from 0 to 1. Straight without any. */
data class Curve(val points: List<Pair<Float, Float>> = emptyList()) {
    val isStraight get() = points.isEmpty()

    /** New values for evenly spaced old ones. Goes smoothly through all points without swinging beyond them. */
    fun table(size: Int): FloatArray {
        val knots = (listOf(0f to 0f).filter { points.none { it.first <= 0.001f } } + points + listOf(1f to 1f).filter { points.none { it.first >= 0.999f } })
            .sortedBy { it.first }.distinctBy { it.first }
        val count = knots.size
        val slopes = FloatArray(count - 1) { (knots[it + 1].second - knots[it].second) / (knots[it + 1].first - knots[it].first) }
        val tangents = FloatArray(count) { index ->
            when {
                index == 0 -> slopes[0]
                index == count - 1 -> slopes[count - 2]
                slopes[index - 1] * slopes[index] <= 0 -> 0f
                // The harmonic mean keeps the line between its points, as Fritsch and Carlson showed.
                else -> 2 / (1 / slopes[index - 1] + 1 / slopes[index])
            }
        }
        var part = 0
        return FloatArray(size) { step ->
            val x = step / (size - 1f)
            while (part < count - 2 && x > knots[part + 1].first) part++
            val (x0, y0) = knots[part]
            val (x1, y1) = knots[part + 1]
            val width = x1 - x0
            val t = ((x - x0) / width).coerceIn(0f, 1f)
            val t2 = t * t
            val t3 = t2 * t
            ((2 * t3 - 3 * t2 + 1) * y0 + (t3 - 2 * t2 + t) * width * tangents[part] + (3 * t2 - 2 * t3) * y1 + (t3 - t2) * width * tangents[part + 1])
                .coerceIn(0f, 1f)
        }
    }
}

data class ChannelCurves(val all: Curve = Curve(), val red: Curve = Curve(), val green: Curve = Curve(), val blue: Curve = Curve())

/** The middles of the eight colours of the mixer, in degrees around the colour wheel. */
val HUES = listOf(0f, 30f, 60f, 120f, 180f, 225f, 275f, 320f)

data class HueChange(val hue: Float = 0f, val saturation: Float = 0f, val light: Float = 0f) {
    val isNothing get() = hue == 0f && saturation == 0f && light == 0f
}

/** How much a colour belongs to each of [HUES]. At most two are not zero, and together they make one. */
internal fun hueShare(hue: Float, index: Int): Float {
    val here = HUES[index]
    val before = HUES[(index + HUES.size - 1) % HUES.size].let { if (it >= here) it - 360 else it }
    val after = HUES[(index + 1) % HUES.size].let { if (it <= here) it + 360 else it }
    var place = hue
    if (place - here > 180) place -= 360
    if (here - place > 180) place += 360
    return when {
        place <= before || place >= after -> 0f
        place < here -> (place - before) / (here - before)
        else -> (after - place) / (after - here)
    }
}

/** A colour that is mixed in. [hue] in degrees, [amount] from 0 to 1. */
data class Tone(val hue: Float = 0f, val amount: Float = 0f)

/** Different colours for the dark, middle and bright parts. */
data class ColorGrade(val shadows: Tone = Tone(), val middle: Tone = Tone(), val highlights: Tone = Tone()) {
    val isNothing get() = shadows.amount == 0f && middle.amount == 0f && highlights.amount == 0f
}

/** The part that is kept, measured on the upright photo from 0 to 1. */
data class CropFrame(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top

    companion object {
        /** The largest one with this shape in the middle of a photo with [photoRatio]. */
        fun centered(ratio: Float, photoRatio: Float): CropFrame {
            val width = if (ratio < photoRatio) ratio / photoRatio else 1f
            val height = if (ratio < photoRatio) 1f else photoRatio / ratio
            return CropFrame((1 - width) / 2, (1 - height) / 2, (1 + width) / 2, (1 + height) / 2)
        }
    }
}

/** As it says up to the middle, where most edits are, and then more and more, so that the end of a slider is an effect of its own. */
internal fun heavier(value: Float, more: Float = 0.6f): Float {
    val beyond = (abs(value) - 0.5f).coerceAtLeast(0f) * 2
    return value + more * beyond * beyond * sign(value)
}

/** What the sliders do in the end. Less than no colour at all does not exist, so that end stays as it is. Warmth has to stay exact, because it makes things white. */
internal fun PhotoEdits.heavier(): PhotoEdits {
    fun colour(value: Float) = if (value < 0) value else heavier(value)
    fun tone(tone: Tone) = tone.copy(amount = heavier(tone.amount))
    return copy(
        exposure = heavier(exposure, 0.5f), contrast = heavier(contrast), highlights = heavier(highlights), shadows = heavier(shadows), whites = heavier(whites), blacks = heavier(blacks),
        saturation = colour(saturation), vibrance = colour(vibrance), sharpness = heavier(sharpness), vignette = heavier(vignette, 0.3f),
        clarity = heavier(clarity), dehaze = heavier(dehaze, 0.35f), grain = heavier(grain),
        mixer = mixer.mapValues { (_, change) -> HueChange(heavier(change.hue, 0.4f), colour(change.saturation), heavier(change.light, 0.4f)) },
        grade = ColorGrade(tone(grade.shadows), tone(grade.middle), tone(grade.highlights)),
        locals = locals.map { part ->
            part.copy(
                exposure = heavier(part.exposure, 0.5f), contrast = heavier(part.contrast), highlights = heavier(part.highlights), shadows = heavier(part.shadows), whites = heavier(part.whites),
                blacks = heavier(part.blacks), saturation = colour(part.saturation), clarity = heavier(part.clarity),
                dehaze = heavier(part.dehaze, 0.35f), sharpness = if (part.sharpness < 0) part.sharpness else heavier(part.sharpness), blur = heavier(part.blur),
            )
        },
    )
}

@Suppress("FunctionName")
internal fun PhotoEditsOf(local: LocalEdit) = PhotoEdits(
    exposure = local.exposure, contrast = local.contrast, highlights = local.highlights, shadows = local.shadows, whites = local.whites, blacks = local.blacks,
    warmth = local.warmth, tint = local.tint, saturation = local.saturation, clarity = local.clarity, dehaze = local.dehaze, sharpness = abs(local.sharpness),
)
