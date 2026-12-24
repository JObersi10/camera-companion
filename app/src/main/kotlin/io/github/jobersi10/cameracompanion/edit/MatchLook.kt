package io.github.jobersi10.cameracompanion.edit

import io.github.jobersi10.cameracompanion.PhotoEdits
import kotlin.math.max
import kotlin.math.min

/**
 * The edits that give a photo the light and colours of another one. For red, green and blue it finds out how bright the
 * darkest hundredth is, the next few hundredths and so on, in both photos, and draws a curve from one to the other. That
 * carries over brightness, contrast, warmth and toned shadows at once, and can still be changed like any other curve.
 */
internal fun matchLook(photo: IntArray, wanted: IntArray): PhotoEdits {
    if (photo.isEmpty() || wanted.isEmpty()) return PhotoEdits()
    val curves = listOf(16, 8, 0).map { shift -> curveBetween(sharesOf(photo, shift), sharesOf(wanted, shift)) }
    val tables = curves.map { it.table(256) }
    fun colorfulness(pixels: IntArray, isChanged: Boolean): Float {
        var sum = 0.0
        for (color in pixels) {
            var high = 0f
            var low = 1f
            for (channel in 0..2) {
                val value = (color shr (16 - 8 * channel)) and 0xff
                val now = if (isChanged) tables[channel][value] else value / 255f
                high = max(high, now)
                low = min(low, now)
            }
            sum += high - low
        }
        return (sum / pixels.size).toFloat()
    }
    val now = colorfulness(photo, isChanged = true)
    val goal = colorfulness(wanted, isChanged = false)
    val saturation = if (now < 0.01f) 0f else ((goal / now - 1) * 0.7f).coerceIn(-0.9f, 0.5f)
    return PhotoEdits(curves = ChannelCurves(red = curves[0], green = curves[1], blue = curves[2]), saturation = if (saturation in -0.03f..0.03f) 0f else saturation)
}

private val SHARES = floatArrayOf(0.005f, 0.04f, 0.12f, 0.27f, 0.5f, 0.73f, 0.88f, 0.96f, 0.995f)

/** How bright a colour is at each of [SHARES], from 0 to 1. */
private fun sharesOf(pixels: IntArray, shift: Int): FloatArray {
    val counts = IntArray(256)
    for (color in pixels) counts[color shr shift and 0xff]++
    return FloatArray(SHARES.size) { index ->
        var left = (pixels.size * SHARES[index]).toInt()
        var value = 0
        while (value < 255 && left >= counts[value]) left -= counts[value++]
        value / 255f
    }
}

private fun curveBetween(from: FloatArray, to: FloatArray): Curve {
    val points = mutableListOf<Pair<Float, Float>>()
    for (i in from.indices) {
        val x = from[i].coerceIn(0.01f, 0.99f)
        // Flat surfaces fill several shares with the same value. One point is enough there.
        if (points.isNotEmpty() && x - points.last().first < 0.04f) continue
        // Most of the way, and never so far that shades tear apart.
        val y = (x + ((to[i] - x) * 0.9f).coerceIn(-0.35f, 0.35f)).coerceIn(0f, 1f)
        val before = points.lastOrNull()
        points += x to if (before == null) y else y.coerceIn(before.second, before.second + (x - before.first) * 3)
    }
    return Curve(points)
}
