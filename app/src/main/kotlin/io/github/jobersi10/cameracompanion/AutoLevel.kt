package io.github.jobersi10.cameracompanion

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Finds how far a photo has to be turned to look level, in degrees clockwise, or null if nothing in it
 * gives a clear answer.
 *
 * Horizons and buildings have long straight edges. When they are level, their pixels pile up on a few
 * rows or columns, so every small angle is tried and the one with the tallest piles wins.
 */
fun levelAngle(light: FloatArray, width: Int, height: Int): Float? {
    // Edges that are nearly horizontal or vertical, with their position and strength.
    val flat = ArrayList<FloatArray>()
    val steep = ArrayList<FloatArray>()
    for (y in 1 until height - 1) for (x in 1 until width - 1) {
        val i = y * width + x
        val across = light[i + 1] - light[i - 1]
        val down = light[i + width] - light[i - width]
        val strength = abs(across) + abs(down)
        if (strength < MIN_EDGE) continue
        val edge = floatArrayOf(x - width / 2f, y - height / 2f, minOf(strength, MAX_EDGE))
        if (abs(across) < abs(down) * MAX_SLOPE) flat += edge else if (abs(down) < abs(across) * MAX_SLOPE) steep += edge
    }
    if (flat.size + steep.size < width) return null

    val size = 2 * max(width, height)
    val piles = FloatArray(size)
    fun score(degrees: Float): Float {
        val angle = Math.toRadians(degrees.toDouble())
        val cosine = cos(angle).toFloat()
        val sine = sin(angle).toFloat()
        var total = 0f
        for (isFlat in listOf(true, false)) {
            piles.fill(0f)
            for ((x, y, strength) in if (isFlat) flat else steep) {
                val place = (if (isFlat) x * sine + y * cosine else x * cosine - y * sine) + size / 2f
                val index = place.toInt().coerceIn(0, size - 2)
                // Shared between two piles, so that the score changes smoothly with the angle.
                piles[index] += strength * (index + 1 - place)
                piles[index + 1] += strength * (place - index)
            }
            for (pile in piles) total += pile * pile
        }
        return total
    }

    val coarse = List(2 * STEPS + 1) { (it - STEPS) * STEP }
    val scores = coarse.map(::score)
    val best = scores.indices.maxBy { scores[it] }
    val typical = scores.sorted()[scores.size / 2]
    // At the end of the range the real answer lies outside, and then guessing would do harm.
    if (scores[best] < typical * CLEAR || best == 0 || best == scores.lastIndex) return null
    val fine = List(21) { coarse[best] + (it - 10) * STEP / 10 }
    return fine.maxBy(::score).takeIf { abs(it) >= 0.1f } ?: 0f
}

private const val MIN_EDGE = 24f
private const val MAX_EDGE = 120f
private const val MAX_SLOPE = 0.27f
private const val STEP = 0.5f
private const val STEPS = 22
private const val CLEAR = 1.25f
