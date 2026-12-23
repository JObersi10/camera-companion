package io.github.jobersi10.cameracompanion

import kotlin.math.roundToInt

/** A LUT worked out for 64 steps per colour, so that a whole live view frame only takes a few milliseconds. */
class ColorTable private constructor(private val table: IntArray) {
    fun look(color: Int): Int = table[(color shr 18 and 0x3f shl 12) or (color shr 10 and 0x3f shl 6) or (color shr 2 and 0x3f)]

    /** The same for colours in between, from 0 to 255. Blends the neighbours, so that skies show no steps. */
    fun look(red: Float, green: Float, blue: Float, into: FloatArray) {
        val r = (red / 255f).coerceIn(0f, 1f) * 63
        val g = (green / 255f).coerceIn(0f, 1f) * 63
        val b = (blue / 255f).coerceIn(0f, 1f) * 63
        val lowR = r.toInt().coerceAtMost(62)
        val lowG = g.toInt().coerceAtMost(62)
        val lowB = b.toInt().coerceAtMost(62)
        into.fill(0f)
        for (corner in 0..7) {
            val highR = corner and 1
            val highG = corner shr 1 and 1
            val highB = corner shr 2
            val weight = (if (highR == 1) r - lowR else 1 - r + lowR) * (if (highG == 1) g - lowG else 1 - g + lowG) * (if (highB == 1) b - lowB else 1 - b + lowB)
            if (weight <= 0f) continue
            val color = table[(lowR + highR shl 12) or (lowG + highG shl 6) or (lowB + highB)]
            into[0] += (color shr 16 and 0xff) * weight
            into[1] += (color shr 8 and 0xff) * weight
            into[2] += (color and 0xff) * weight
        }
    }

    companion object {
        /** Null for anything but a complete three-dimensional .cube file. */
        fun parse(lines: Sequence<String>): ColorTable? {
            var size = 0
            val values = ArrayList<Float>()
            for (line in lines) {
                val text = line.trim()
                if (text.isEmpty() || text[0] == '#') continue
                val words = text.split(' ', '\t').filter { it.isNotEmpty() }
                if (words[0] == "LUT_3D_SIZE") size = words.getOrNull(1)?.toIntOrNull()?.takeIf { it in 2..129 } ?: return null
                val first = words[0].toFloatOrNull() ?: continue
                if (words.size < 3 || size == 0) return null
                values += first
                values += words[1].toFloatOrNull() ?: return null
                values += words[2].toFloatOrNull() ?: return null
            }
            if (size == 0 || values.size != size * size * size * 3) return null
            return ColorTable(IntArray(64 * 64 * 64) { blend(values, size, it shr 12, it shr 6 and 0x3f, it and 0x3f) })
        }

        /** Blends the eight table entries around a colour. Red changes fastest in .cube files. */
        private fun blend(values: List<Float>, size: Int, red: Int, green: Int, blue: Int): Int {
            val place = floatArrayOf(red / 63f * (size - 1), green / 63f * (size - 1), blue / 63f * (size - 1))
            val low = IntArray(3) { place[it].toInt().coerceAtMost(size - 2) }
            var result = 0xff
            for (channel in 0..2) {
                var sum = 0f
                for (corner in 0..7) {
                    var weight = 1f
                    var index = 0
                    var step = 1
                    for (axis in 0..2) {
                        val isHigh = corner shr axis and 1
                        val part = place[axis] - low[axis]
                        weight *= if (isHigh == 1) part else 1 - part
                        index += (low[axis] + isHigh) * step
                        step *= size
                    }
                    if (weight > 0) sum += weight * values[index * 3 + channel]
                }
                result = (result shl 8) or (sum * 255).roundToInt().coerceIn(0, 255)
            }
            return result
        }
    }
}
