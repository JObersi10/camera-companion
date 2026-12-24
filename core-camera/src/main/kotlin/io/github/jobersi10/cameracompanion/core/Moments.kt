package io.github.jobersi10.cameracompanion.core

import kotlin.math.abs
import kotlin.math.min

/**
 * Puts together what was taken of the same thing, one after the other: single photos, bursts and videos alike. [stacks]
 * are in the order of time, either way round. Only neighbours are compared, so whatever was photographed in between keeps
 * two visits to the same place apart. [look] is a [LookPrint], or null if nobody knows it yet.
 */
fun <T> groupMoments(stacks: List<List<T>>, time: (T) -> Long, look: (T) -> LookPrint?): List<List<T>> {
    val groups = mutableListOf<MutableList<T>>()
    var last: List<T>? = null
    for (stack in stacks) {
        val before = last
        if (before != null && belongsTogether(gap(before, stack, time), look(before.first()), look(stack.first()))) groups.last() += stack else groups += stack.toMutableList()
        last = stack
    }
    return groups
}

private fun <T> gap(a: List<T>, b: List<T>, time: (T) -> Long): Long {
    val fromA = a.minOf(time)..a.maxOf(time)
    val fromB = b.minOf(time)..b.maxOf(time)
    return maxOf(0, fromB.first - fromA.last, fromA.first - fromB.last)
}

/** The longer the break, the more alike they have to look. */
internal fun belongsTogether(gapMillis: Long, a: LookPrint?, b: LookPrint?): Boolean {
    if (a == null || b == null) return gapMillis <= AT_ONCE
    val needed = if (gapMillis <= AT_ONCE) 0.55f else if (gapMillis <= 60_000) 0.72f else if (gapMillis <= LONGEST_BREAK) 0.85f else return false
    return a.likeness(b) >= needed
}

private const val AT_ONCE = 8_000L

/** Whoever comes back later than this made a new picture of it. */
const val LONGEST_BREAK = 5 * 60_000L

/** The colours of a picture and roughly where they are. [colors] adds up to one. [places] holds red, green and blue of sixteen fields, from 0 to 1. */
class LookPrint(private val colors: FloatArray, private val places: FloatArray) {
    /** From 0 for nothing in common to 1 for the same. */
    fun likeness(other: LookPrint): Float {
        var shared = 0f
        for (i in colors.indices) shared += min(colors[i], other.colors[i])
        var away = 0f
        for (i in places.indices) away += abs(places[i] - other.places[i])
        return shared * 0.5f + (1 - away / places.size * 3).coerceAtLeast(0f) * 0.5f
    }

    companion object {
        /** [pixels] holds opaque colours, row by row. A small picture is enough. */
        fun of(pixels: IntArray, width: Int, height: Int): LookPrint {
            val colors = FloatArray(COLOR_GROUPS)
            val places = FloatArray(48)
            val counts = IntArray(16)
            for (y in 0 until height) for (x in 0 until width) {
                val color = pixels[y * width + x]
                val red = color shr 16 and 0xff
                val green = color shr 8 and 0xff
                val blue = color and 0xff
                colors[colorGroup(red, green, blue).toInt()] += 1f / pixels.size
                val field = y * 4 / height * 4 + x * 4 / width
                counts[field]++
                places[field * 3] += red / 255f
                places[field * 3 + 1] += green / 255f
                places[field * 3 + 2] += blue / 255f
            }
            for (i in places.indices) places[i] /= maxOf(1, counts[i / 3])
            return LookPrint(colors, places)
        }
    }
}
