package io.github.jobersi10.cameracompanion

import android.graphics.Bitmap

/** Which helpers lie over a photo. */
data class InspectionOptions(val histogram: Boolean = false, val clipping: Boolean = false, val peaking: Boolean = false, val sampling: Boolean = false) {
    val needsPixels get() = histogram || clipping || peaking
}

/** [marks] has the size of the photo that was looked at. The shares run from 0 to 1. */
class Inspection(val marks: Bitmap?, val histogram: FloatArray?, val colorHistogram: List<FloatArray>?, val blownShare: Float, val crushedShare: Float)

/** Marks lost highlights red and lost shadows blue, and the edges that are sharp. */
fun inspect(photo: Bitmap, options: InspectionOptions): Inspection {
    val width = photo.width
    val height = photo.height
    val pixels = IntArray(width * height)
    photo.getPixels(pixels, 0, width, 0, 0, width, height)
    val analysis = analyzeFrame(pixels, width, height, MonitorOptions(peaking = options.peaking, histogram = options.histogram))
    val marks = analysis.marks ?: if (options.clipping) IntArray(pixels.size) else null
    var blown = 0
    var crushed = 0
    for (index in pixels.indices) {
        val color = pixels[index]
        val red = color shr 16 and 0xff
        val green = color shr 8 and 0xff
        val blue = color and 0xff
        // One full colour already means that its detail is gone.
        if (maxOf(red, green, blue) >= BLOWN) {
            blown++
            if (options.clipping) marks!![index] = BLOWN_COLOR
        } else if (maxOf(red, green, blue) <= CRUSHED) {
            crushed++
            if (options.clipping) marks!![index] = CRUSHED_COLOR
        }
    }
    return Inspection(
        marks?.let { Bitmap.createBitmap(it, width, height, Bitmap.Config.ARGB_8888) }, analysis.histogram, analysis.colorHistogram,
        blown / pixels.size.toFloat(), crushed / pixels.size.toFloat(),
    )
}

private const val BLOWN = 254
private const val CRUSHED = 1
private const val BLOWN_COLOR = 0xd0ff2d20.toInt()
private const val CRUSHED_COLOR = 0xd02a6bff.toInt()
