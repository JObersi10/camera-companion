package io.github.jobersi10.cameracompanion

import kotlin.math.abs

/**
 * [marks] is a transparent picture of zebra stripes and focus edges, drawn over the live view. [recolored]
 * replaces the picture itself. [colorHistogram] holds red, green and blue. [waveform] is a picture of
 * [WAVE_WIDTH] by [WAVE_HEIGHT] with bright values at the top. [vectorscope] is a square of [VECTOR_SIZE] that
 * shows how many pixels have each colour: grey in the middle, strong colours further out.
 */
class FrameAnalysis(
    val marks: IntArray?,
    val histogram: FloatArray?,
    val colorHistogram: List<FloatArray>? = null,
    val waveform: IntArray? = null,
    val recolored: IntArray? = null,
    val vectorscope: IntArray? = null,
)

/** Looks at one live view frame. [pixels] holds opaque ARGB values, row by row. */
fun analyzeFrame(pixels: IntArray, width: Int, height: Int, options: MonitorOptions, lut: ColorTable? = null): FrameAnalysis {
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
    // False colour shows exposure, which a LUT would hide, so it wins when both are on.
    val recolored = when {
        options.falseColor -> IntArray(pixels.size) { FALSE_COLORS[luma[it].toInt() and 0xff] }
        options.greenScreen -> IntArray(pixels.size) { if (isGreenScreen(pixels[it])) 0 else lut?.look(pixels[it]) ?: pixels[it] }
        lut != null -> IntArray(pixels.size) { lut.look(pixels[it]) }
        else -> null
    }
    return FrameAnalysis(
        marks,
        if (options.histogram) histogram(luma) else null,
        if (options.histogram) colorHistogram(pixels) else null,
        if (options.waveform) waveform(luma, width) else null,
        recolored,
        if (options.vectorscope) vectorscope(pixels) else null,
    )
}

/** Clearly greener than anything else in it, and bright enough not to be a shadow. */
internal fun isGreenScreen(color: Int): Boolean {
    val red = color shr 16 and 0xff
    val green = color shr 8 and 0xff
    val blue = color and 0xff
    return green > 70 && green * 10 > maxOf(red, blue) * 14
}

const val VECTOR_SIZE = 96

private fun vectorscope(pixels: IntArray): IntArray {
    val counts = IntArray(VECTOR_SIZE * VECTOR_SIZE)
    val middle = VECTOR_SIZE / 2
    // Every third pixel gives the same picture in a third of the time.
    for (index in pixels.indices step 3) {
        val color = pixels[index]
        val red = color shr 16 and 0xff
        val green = color shr 8 and 0xff
        val blue = color and 0xff
        val right = (-0.1146f * red - 0.3854f * green + 0.5f * blue) / 128
        val up = (0.5f * red - 0.4542f * green - 0.0458f * blue) / 128
        val x = (middle + right * middle).toInt().coerceIn(0, VECTOR_SIZE - 1)
        val y = (middle - up * middle).toInt().coerceIn(0, VECTOR_SIZE - 1)
        counts[y * VECTOR_SIZE + x]++
    }
    val full = (pixels.size / 3 / 400).coerceAtLeast(1)
    return IntArray(counts.size) { place ->
        if (counts[place] == 0) return@IntArray 0
        val right = (place % VECTOR_SIZE - middle) / middle.toFloat() * 128
        val up = (middle - place / VECTOR_SIZE) / middle.toFloat() * 128
        // Each place is drawn in the colour that it stands for.
        fun part(value: Float) = value.toInt().coerceIn(0, 255)
        val red = part(150 + 1.5748f * up)
        val green = part(150 - 0.1873f * right - 0.4681f * up)
        val blue = part(150 + 1.8556f * right)
        (90 + minOf(counts[place], full) * 165 / full shl 24) or (red shl 16) or (green shl 8) or blue
    }
}

const val WAVE_WIDTH = 160
const val WAVE_HEIGHT = 96

/** For every part of the width, how often each brightness occurs there. */
private fun waveform(luma: ByteArray, width: Int): IntArray {
    val counts = IntArray(WAVE_WIDTH * WAVE_HEIGHT)
    for (index in luma.indices) {
        val column = index % width * WAVE_WIDTH / width
        val row = WAVE_HEIGHT - 1 - (luma[index].toInt() and 0xff) * WAVE_HEIGHT / 256
        counts[row * WAVE_WIDTH + column]++
    }
    // A column where all brightness is spread evenly should still be visible.
    val full = (luma.size / WAVE_WIDTH / 10).coerceAtLeast(1)
    return IntArray(counts.size) {
        if (counts[it] == 0) 0 else (60 + minOf(counts[it], full) * 195 / full shl 24) or 0x9be7a8
    }
}

private fun colorHistogram(pixels: IntArray): List<FloatArray> {
    val counts = List(3) { IntArray(64) }
    for (color in pixels) {
        counts[0][color shr 18 and 0x3f]++
        counts[1][color shr 10 and 0x3f]++
        counts[2][color shr 2 and 0x3f]++
    }
    val tallest = counts.maxOf { it.max() }.coerceAtLeast(1).toFloat()
    return counts.map { channel -> FloatArray(64) { channel[it] / tallest } }
}

/** The bands cinematographers know: purple crushed, blue dark, green middle grey, pink skin, yellow bright, red clipped. */
private val FALSE_COLORS = IntArray(256) { level ->
    val percent = level * 100 / 255
    when {
        percent < 3 -> 0xff7a1fa2.toInt()
        percent < 10 -> 0xff1565c0.toInt()
        percent in 38..42 -> 0xff43a047.toInt()
        percent in 52..56 -> 0xfff48fb1.toInt()
        percent in 84..93 -> 0xfffdd835.toInt()
        percent > 97 -> 0xffe53935.toInt()
        percent > 93 -> 0xfffb8c00.toInt()
        else -> 0xff000000.toInt() or (level * 0x010101)
    }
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
