package io.github.jobersi10.cameracompanion.edit

import io.github.jobersi10.cameracompanion.PhotoEdits
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** How much full warmth and full tint change each colour. */
internal const val WARM_REACH = 0.3f
internal const val TINT_REACH = 0.16f

/** Factors for red, green and blue. A grey stays as bright as it was. */
internal fun balance(warmth: Float, tint: Float): FloatArray {
    val red = 1 + warmth * WARM_REACH + tint * TINT_REACH / 2
    val green = 1 - tint * TINT_REACH
    val blue = 1 - warmth * WARM_REACH + tint * TINT_REACH / 2
    val light = red * 0.2126f + green * 0.7152f + blue * 0.0722f
    return floatArrayOf(red / light, green / light, blue / light)
}

/** The warmth and tint that turn this colour into grey, as far as the sliders go. */
fun neutral(red: Float, green: Float, blue: Float): Pair<Float, Float> {
    if (min(red, min(green, blue)) < 1f) return 0f to 0f
    // red * (1 + W w + T/2 t) = green * (1 - T t) = blue * (1 - W w + T/2 t), solved for w and t.
    val a = WARM_REACH * red
    val b = TINT_REACH * (red / 2 + green)
    val c = -WARM_REACH * blue
    val d = TINT_REACH * (blue / 2 + green)
    val e = green - red
    val f = green - blue
    val under = a * d - b * c
    if (abs(under) < 1e-6f) return 0f to 0f
    return ((e * d - b * f) / under).coerceIn(-1f, 1f) to ((a * f - e * c) / under).coerceIn(-1f, 1f)
}

/** What a photo looks like in numbers from 0 to 1. */
private class Reading(pixels: IntArray) {
    private val counts = IntArray(256)
    private val size = pixels.size

    /** The average of nearly grey surfaces, which show the colour of the light, and how much of the photo they fill. */
    var greyRed = 0f
    var greyGreen = 0f
    var greyBlue = 0f
    var greyShare = 0f
    var colorfulness = 0f

    init {
        var weights = 0f
        for (color in pixels) {
            val r = color shr 16 and 0xff
            val g = color shr 8 and 0xff
            val b = color and 0xff
            counts[((r * 54 + g * 183 + b * 19) shr 8)]++
            val high = max(r, max(g, b))
            val spread = if (high == 0) 0f else (high - min(r, min(g, b))) / high.toFloat()
            colorfulness += spread / size
            // Dark places are mostly noise, and burnt ones have lost their colour.
            if (high !in 45..243 || spread > GREY) continue
            val weight = (1 - spread / GREY) * high / 255f
            greyRed += r * weight
            greyGreen += g * weight
            greyBlue += b * weight
            weights += weight
            greyShare += 1f / size
        }
        if (weights > 0) {
            greyRed /= weights
            greyGreen /= weights
            greyBlue /= weights
        }
    }

    fun at(share: Float): Float {
        var left = (size * share).toInt()
        return counts.indexOfFirst { count -> left -= count; left < 0 }.let { if (it < 0) 255 else it } / 255f
    }

    fun shareAbove(light: Float): Float {
        val from = (light * 255).toInt().coerceIn(0, 255)
        return (from..255).sumOf { counts[it] } / size.toFloat()
    }

    private companion object {
        const val GREY = 0.3f
    }
}

/**
 * Light and colour that suit a photo. It goes most of the way towards an evenly lit picture instead of all of it,
 * because a night should stay a night and a sunset warm.
 */
internal fun automaticEdits(pixels: IntArray): PhotoEdits {
    if (pixels.isEmpty()) return PhotoEdits()
    val photo = Reading(pixels)
    val dark = photo.at(0.005f)
    val low = photo.at(0.1f)
    val middle = photo.at(0.5f).coerceAtLeast(0.01f)
    val high = photo.at(0.9f)
    val bright = photo.at(0.98f).coerceAtLeast(0.02f)

    // Lamps in the dark are what a night looks like. Lifting it all would only show noise.
    val isNight = middle < 0.14f && bright > 0.45f
    // A bright photo is only made darker when large parts of it are close to being lost.
    val isWashedOut = middle > 0.72f && photo.shareAbove(0.94f) > 0.2f
    val wanted = log2(TARGET / middle).let { if (it < 0) (if (isWashedOut) it * 0.25f else 0f) else it * if (isNight) 0.3f else 0.65f }
    // Bright parts may come closer to white, but not all end up there.
    val room = log2(1.04f / bright).coerceAtLeast(0f)
    // A photo without anything bright looks grey, however bright it is on average.
    val dull = if (isNight || isWashedOut) 0f else (log2(0.93f / bright) * 0.8f).coerceIn(0f, 0.6f)
    val stops = max(wanted, dull).coerceIn(-0.5f, min(1.1f, room))
    val gain = 2f.pow(stops)
    val missing = (wanted - stops).coerceAtLeast(0f)

    val burnt = photo.shareAbove((0.94f / gain).coerceAtMost(0.98f))
    val spread = (high - low) * gain
    val floor = dark * gain
    val top = min(1f, photo.at(0.995f) * gain)
    // Haze lies over everything, so that nothing is really dark any more.
    val haze = if (floor > 0.13f && photo.colorfulness < 0.35f) ((floor - 0.1f) * 1.1f).coerceIn(0f, 0.3f) else 0f

    val (warmth, tint) = automaticBalance(photo)
    return PhotoEdits(
        exposure = tidy(stops / PhotoEdits.MAX_STOPS),
        contrast = tidy((0.06f + (0.6f - spread) * 0.4f).coerceIn(0.03f, 0.22f)),
        highlights = tidy(-(burnt * 2f).coerceIn(0f, 0.35f)),
        shadows = tidy((missing * 0.45f + if (isNight) 0f else ((0.12f - low * gain) * 1.6f).coerceIn(0f, 0.15f)).coerceIn(0f, 0.5f)),
        blacks = tidy(-((floor - 0.015f) / 0.14f * 0.6f).coerceIn(0f, 0.4f)),
        whites = tidy(((0.97f - top) / 0.14f * 0.8f).coerceIn(0f, 0.6f)),
        warmth = tidy(warmth), tint = tidy(tint), dehaze = tidy(haze), clarity = 0.08f,
        vibrance = tidy((0.32f - photo.colorfulness * 0.4f).coerceIn(0.04f, 0.26f)),
    )
}

/** Only colour, for photos whose light is fine. */
internal fun automaticColor(pixels: IntArray): Pair<Float, Float> = if (pixels.isEmpty()) 0f to 0f else automaticBalance(Reading(pixels))

private fun automaticBalance(photo: Reading): Pair<Float, Float> {
    // Without enough grey, any guess would be about the things in the photo and not about the light.
    val certainty = ((photo.greyShare - 0.04f) / 0.2f).coerceIn(0f, 1f)
    if (certainty == 0f) return 0f to 0f
    val (warmth, tint) = neutral(photo.greyRed, photo.greyGreen, photo.greyBlue)
    // Warm light is usually wanted, while a blue cast hardly ever is.
    val amount = if (warmth < 0) 0.45f else 0.85f
    return (warmth * amount * certainty).coerceIn(-0.35f, 0.5f) to (tint * 0.85f * certainty).coerceIn(-0.4f, 0.6f)
}

/** Whole steps, as if set by hand. Changes that nobody sees are left out. */
private fun tidy(value: Float): Float = (value * 100).toInt().let { if (abs(it) < 2) 0f else it / 100f }

private const val TARGET = 0.45f
