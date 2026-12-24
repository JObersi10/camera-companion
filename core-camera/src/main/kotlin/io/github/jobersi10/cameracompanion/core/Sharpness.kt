package io.github.jobersi10.cameracompanion.core

import kotlin.math.abs
import kotlin.math.sqrt

/** How much fine detail each field of a picture has, [SHARP_COLUMNS] by [SHARP_ROWS]. [light] is its brightness from 0 to 255, row by row. */
fun detailOf(light: IntArray, width: Int, height: Int): FloatArray {
    val sums = FloatArray(SHARP_COLUMNS * SHARP_ROWS)
    val counts = IntArray(sums.size)
    for (y in 2 until height - 2) for (x in 2 until width - 2) {
        val i = y * width + x
        // Two pixels away, because grain lives between neighbours and a blurred edge does not get this far.
        val bend = abs(4 * light[i] - light[i - 2] - light[i + 2] - light[i - 2 * width] - light[i + 2 * width])
        val field = y * SHARP_ROWS / height * SHARP_COLUMNS + x * SHARP_COLUMNS / width
        // Strong edges count for more, because a field of noise has many weak ones.
        if (bend > 12) sums[field] += bend.toFloat() * bend / 255f
        counts[field]++
    }
    return FloatArray(sums.size) { sqrt(sums[it] / maxOf(1, counts[it])) }
}

const val SHARP_COLUMNS = 12
const val SHARP_ROWS = 8

/**
 * How sharp each picture of a burst is, from 0 to 1 for the best. [details] are from [detailOf], and null for pictures that
 * could not be read. Only the fields that differ between the pictures count: a sharp background is the same in all of
 * them, and says nothing about whether the runner in front of it is.
 */
fun rankSharpness(details: List<FloatArray?>): List<Float> {
    val known = details.filterNotNull()
    if (known.isEmpty()) return details.map { 0f }
    val weights = FloatArray(known.first().size) { field ->
        val values = known.map { it[field] }
        val mean = values.average().toFloat()
        val spread = sqrt(values.sumOf { ((it - mean) * (it - mean)).toDouble() } / values.size).toFloat()
        // How much it varies, and how much there is to see at all.
        if (mean < 0.5f) 0f else spread * (0.3f + spread / mean)
    }
    val best = FloatArray(weights.size) { field -> known.maxOf { it[field] }.coerceAtLeast(1e-3f) }
    val total = weights.sum()
    if (total < 1e-3f) return details.map { if (it == null) 0f else 1f }
    val scores = details.map { detail -> if (detail == null) 0f else detail.indices.sumOf { (weights[it] * detail[it] / best[it]).toDouble() }.toFloat() / total }
    val highest = scores.max()
    return scores.map { it / highest }
}

/** The sharpest ones, best first: those that are nearly as good as the best, but never more than a third of them all. */
fun sharpest(scores: List<Float>): List<Int> = scores.indices.filter { scores[it] >= 0.94f }.sortedByDescending { scores[it] }.take(maxOf(1, scores.size / 3))
