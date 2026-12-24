package io.github.jobersi10.cameracompanion

import android.graphics.Bitmap
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.json.JSONObject

enum class ExportFormat(val label: String, val ending: String, val mimeType: String) {
    Jpeg("JPEG", "jpg", "image/jpeg"), Png("PNG", "png", "image/png"), Tiff("TIFF", "tif", "image/tiff")
}

/** [maxSize] is the longest side in pixels, or null for the size of the photo. [quality] only matters for JPEG. */
data class ExportOptions(
    val format: ExportFormat = ExportFormat.Jpeg, val quality: Int = 95, val maxSize: Int? = null,
    /** Camera, lens and exposure. The place is a separate choice, because it can give away where someone lives. */
    val keepsDetails: Boolean = true, val keepsPlace: Boolean = true,
) {
    fun toJson(): JSONObject = JSONObject().put("format", format.name).put("quality", quality).put("maxSize", maxSize ?: 0)
        .put("details", keepsDetails).put("place", keepsPlace)

    companion object {
        fun ofJson(json: JSONObject) = ExportOptions(
            ExportFormat.entries.find { it.name == json.optString("format") } ?: ExportFormat.Jpeg, json.optInt("quality", 95).coerceIn(50, 100),
            json.optInt("maxSize").takeIf { it > 0 }, json.optBoolean("details", true), json.optBoolean("place", true),
        )
    }
}

/** Makes it smaller if it is larger than [maxSize]. Halving first keeps fine patterns from flickering. */
fun Bitmap.limitedTo(maxSize: Int?): Bitmap {
    val largest = maxOf(width, height)
    if (maxSize == null || largest <= maxSize) return this
    var current = this
    while (maxOf(current.width, current.height) >= maxSize * 2) current = Bitmap.createScaledBitmap(current, current.width / 2, current.height / 2, true)
    val scale = maxSize / maxOf(current.width, current.height).toFloat()
    return Bitmap.createScaledBitmap(current, (current.width * scale).toInt().coerceAtLeast(1), (current.height * scale).toInt().coerceAtLeast(1), true)
}

fun Bitmap.writeAs(format: ExportFormat, quality: Int, output: OutputStream) = when (format) {
    ExportFormat.Jpeg -> if (!compress(Bitmap.CompressFormat.JPEG, quality, output)) throw IOException("Cannot write a JPEG") else Unit
    ExportFormat.Png -> if (!compress(Bitmap.CompressFormat.PNG, 100, output)) throw IOException("Cannot write a PNG") else Unit
    ExportFormat.Tiff -> writeTiff(output)
}

/** Everything in our TIFF files that comes before the pixels, in bytes. */
internal const val TIFF_HEAD = 180

/** The plainest kind of TIFF, which every program reads: one strip, 8 bits per colour, not compressed. */
private fun Bitmap.writeTiff(output: OutputStream) {
    val tags = 12
    val directory = 8
    val extras = directory + 2 + tags * 12 + 4
    val pixels = extras + 6 + 16
    check(pixels == TIFF_HEAD)
    val head = ByteBuffer.allocate(pixels).order(ByteOrder.LITTLE_ENDIAN)
    head.put('I'.code.toByte()).put('I'.code.toByte()).putShort(42).putInt(directory).putShort(tags.toShort())
    fun tag(number: Int, type: Int, count: Int, value: Int) {
        head.putShort(number.toShort()).putShort(type.toShort()).putInt(count)
        if (type == SHORT && count == 1) head.putShort(value.toShort()).putShort(0) else head.putInt(value)
    }
    tag(256, LONG, 1, width)
    tag(257, LONG, 1, height)
    tag(258, SHORT, 3, extras)
    tag(259, SHORT, 1, 1)
    tag(262, SHORT, 1, 2)
    tag(273, LONG, 1, pixels)
    tag(277, SHORT, 1, 3)
    tag(278, LONG, 1, height)
    tag(279, LONG, 1, width * height * 3)
    tag(282, RATIONAL, 1, extras + 6)
    tag(283, RATIONAL, 1, extras + 14)
    tag(296, SHORT, 1, 2)
    head.putInt(0)
    repeat(3) { head.putShort(8) }
    repeat(2) { head.putInt(300).putInt(1) }
    output.write(head.array())
    val row = IntArray(width)
    val bytes = ByteArray(width * 3)
    for (y in 0 until height) {
        getPixels(row, 0, width, 0, y, width, 1)
        for (x in 0 until width) {
            bytes[x * 3] = (row[x] shr 16).toByte()
            bytes[x * 3 + 1] = (row[x] shr 8).toByte()
            bytes[x * 3 + 2] = row[x].toByte()
        }
        output.write(bytes)
    }
}

private const val SHORT = 3
private const val LONG = 4
private const val RATIONAL = 5
