package io.github.jobersi10.cameracompanion.video

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** How far the second video has to be moved so that both show the same moment, and how sure that is from 0 to 1. */
data class Sync(val shiftMillis: Long, val certainty: Float)

/**
 * Finds the moment at which two recordings heard the same. It compares when sounds begin and not how loud they are,
 * because one camera may stand far away. The place in the second video is the place in the first one plus the shift.
 */
fun syncBySound(first: Waveform, second: Waveform): Sync? {
    val a = beginnings(first)
    val b = beginnings(second)
    // Roughly at first, a tenth of a second at a time. That is fast enough for ten minutes of each.
    val roughA = coarse(a).let { it.copyOf(min(it.size, ROUGH_MOST)) }
    val roughB = coarse(b).let { it.copyOf(min(it.size, ROUGH_MOST)) }
    val least = min(min(roughA.size, roughB.size) / 3, ROUGH_LEAST)
    if (least < 10) return null
    var best = 0
    var bestMatch = -1f
    var second2 = -1f
    val matches = FloatArray(roughA.size + roughB.size)
    for (shift in -(roughA.size - least)..(roughB.size - least)) {
        val match = match(roughA, roughB, shift)
        matches[shift + roughA.size] = match
        if (match > bestMatch) {
            bestMatch = match
            best = shift
        }
    }
    // A match only counts if nothing else fits nearly as well.
    for (index in matches.indices) if (index - roughA.size !in best - 3..best + 3) second2 = max(second2, matches[index])
    var fine = best * STEP
    var fineMatch = -1f
    for (shift in best * STEP - 2 * STEP..best * STEP + 2 * STEP) match(a, b, shift).let { if (it > fineMatch) { fineMatch = it; fine = shift } }
    val certainty = (bestMatch * (1 - max(0f, second2) / max(bestMatch, 1e-6f)) * 2.5f).coerceIn(0f, 1f)
    return if (bestMatch < 0.15f || certainty < 0.15f) null else Sync(fine * Waveform.STEP_MILLIS, certainty)
}

private const val STEP = 5
private const val ROUGH_MOST = 6_000
private const val ROUGH_LEAST = 50

/** Large where something becomes louder. */
private fun beginnings(wave: Waveform): FloatArray {
    val loud = FloatArray(wave.size) { ln(max(wave.left[it], wave.right[it]) + 0.003f) }
    return FloatArray(loud.size) { if (it == 0) 0f else max(0f, loud[it] - loud[it - 1]) }
}

private fun coarse(values: FloatArray) = FloatArray(values.size / STEP) { index -> (0 until STEP).maxOf { values[index * STEP + it] } }

/** How alike both are if the second one is moved by [shift], from -1 to 1. */
private fun match(a: FloatArray, b: FloatArray, shift: Int): Float {
    val from = max(0, -shift)
    val until = min(a.size, b.size - shift)
    val count = until - from
    if (count < 10) return -1f
    var sumA = 0f
    var sumB = 0f
    for (i in from until until) {
        sumA += a[i]
        sumB += b[i + shift]
    }
    val meanA = sumA / count
    val meanB = sumB / count
    var both = 0f
    var squareA = 0f
    var squareB = 0f
    for (i in from until until) {
        val x = a[i] - meanA
        val y = b[i + shift] - meanB
        both += x * y
        squareA += x * x
        squareB += y * y
    }
    // A short overlap fits by chance more easily.
    return if (squareA < 1e-6f || squareB < 1e-6f) -1f else both / sqrt(squareA * squareB) * (count / (count + 100f))
}

/** From the timecodes that both cameras wrote, if their clocks were set to each other. Null if they do not overlap at all. */
fun syncByTimecode(first: VideoFacts, second: VideoFacts): Sync? {
    fun millis(facts: VideoFacts) = facts.start?.let { it.toFrames(countedRate(facts.framesPerSecond)) * 1000L / countedRate(facts.framesPerSecond) }
    val a = millis(first) ?: return null
    val b = millis(second) ?: return null
    val shift = a - b
    return Sync(shift, 1f).takeIf { shift > -first.durationMillis && shift < second.durationMillis }
}
