package io.github.jobersi10.cameracompanion

import kotlin.math.abs

/** [marks] is a transparent picture of zebra stripes and focus edges, drawn over the live view. */
class FrameAnalysis(val marks: IntArray?, val histogram: FloatArray?)

/** Looks at one live view frame. [pixels] holds opaque ARGB values, row by row. */
fun analyzeFrame(pixels: IntArray, width: Int, height: Int, options: MonitorOptions): FrameAnalysis {
    require(pixels.size == width * height)
    val luma = ByteArray(pixels.size)
    for (index in pixels.indices) {
        val color = pixels[index]
        val red = color shr 16 and 0xff
        val green = color shr 8 and 0xff
        val blue = color and 0xff
        luma[index] = ((red * 54 + green * 183 + blue * 19) shr 8).toByte()
    }
    val marks = if (options.zebra || options.peaking) IntArray(pixels.size) else null
    if (marks != null) {
        if (options.zebra) markZebra(luma, width, marks)
        if (options.peaking) markEdges(luma, width, height, marks)
    }
    return FrameAnalysis(marks, if (options.histogram) histogram(luma) else null)
}

private fun markZebra(luma: ByteArray, width: Int, marks: IntArray) {
    for (index in luma.indices) {
        val isStripe = (index % width + index / width) and 7 < 4
        if (isStripe && luma[index].toInt() and 0xff >= ZEBRA_LEVEL) marks[index] = ZEBRA_COLOR
    }
}

private fun markEdges(luma: ByteArray, width: Int, height: Int, marks: IntArray) {
    for (y in 1 until height - 1) {
        for (index in y * width + 1 until (y + 1) * width - 1) {
            val horizontal = (luma[index + 1].toInt() and 0xff) - (luma[index - 1].toInt() and 0xff)
            val vertical = (luma[index + width].toInt() and 0xff) - (luma[index - width].toInt() and 0xff)
            if (abs(horizontal) + abs(vertical) > EDGE_LEVEL) marks[index] = EDGE_COLOR
        }
    }
}

/** 64 bars from dark to bright, where the tallest is 1. */
private fun histogram(luma: ByteArray): FloatArray {
    val counts = IntArray(64)
    for (value in luma) counts[(value.toInt() and 0xff) shr 2]++
    val tallest = counts.max().coerceAtLeast(1).toFloat()
    return FloatArray(64) { counts[it] / tallest }
}

/** 95 percent brightness, just before highlights lose detail. */
private const val ZEBRA_LEVEL = 242
private const val EDGE_LEVEL = 90
private const val ZEBRA_COLOR = 0xb0000000.toInt()
private const val EDGE_COLOR = 0xffff3b30.toInt()
