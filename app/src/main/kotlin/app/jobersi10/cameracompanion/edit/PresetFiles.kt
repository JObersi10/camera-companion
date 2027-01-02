package app.jobersi10.cameracompanion.edit

import app.jobersi10.cameracompanion.PhotoEdits
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.zip.ZipInputStream
import org.json.JSONException
import org.json.JSONObject

/**
 * All presets in a file, whatever program it was made for: this app, Lightroom (XMP, lrtemplate, and DNG photos that carry a preset), Capture
 * One, curves for Photoshop, and ZIP files with any of them. Empty if there are none.
 */
internal fun presetsFrom(bytes: ByteArray, fileName: String): List<Preset> {
    val name = fileName.substringAfterLast('/').substringBeforeLast('.')
    if (bytes.startsWith(0x50, 0x4b, 0x03, 0x04)) return packed(bytes)
    if (fileName.endsWith(".acv", ignoreCase = true)) return listOfNotNull(photoshopCurves(bytes, name))
    // A photo with a preset is mostly pixels. The text in it is found as well if every byte counts as a letter.
    val isPhoto = bytes.startsWith(0x49, 0x49, 0x2a, 0x00) || bytes.startsWith(0x4d, 0x4d, 0x00, 0x2a)
    val text = if (isPhoto) inside(bytes) ?: return emptyList() else bytes.decodeToString().removePrefix("\uFEFF")
    if (text.trimStart().startsWith("{")) return try {
        presetsOf(JSONObject(text)).orEmpty()
    } catch (_: JSONException) {
        emptyList()
    }
    return listOfNotNull(if ("<SL" in text && "K=\"" in text) captureOneStyle(text, name) else lightroomPreset(text, name))
}

private fun ByteArray.startsWith(vararg values: Int) = size > values.size && values.indices.all { this[it] == values[it].toByte() }

private fun inside(photo: ByteArray): String? {
    val begin = photo.find("<x:xmpmeta".encodeToByteArray(), 0) ?: return null
    val end = photo.find("</x:xmpmeta>".encodeToByteArray(), begin) ?: return null
    return photo.decodeToString(begin, end)
}

private fun ByteArray.find(what: ByteArray, from: Int): Int? = (from..size - what.size).firstOrNull { at -> what.indices.all { this[at + it] == what[it] } }

/** Like `readNBytes`, which Android only knows since version 13. */
internal fun InputStream.readAtMost(count: Int): ByteArray {
    val content = ByteArrayOutputStream()
    val part = ByteArray(8_192)
    while (content.size() < count) {
        val read = read(part, 0, minOf(part.size, count - content.size()))
        if (read < 0) break
        content.write(part, 0, read)
    }
    return content.toByteArray()
}

private fun packed(bytes: ByteArray): List<Preset> {
    val found = mutableListOf<Preset>()
    try {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            // A file that was made to burst would otherwise fill the memory.
            var left = MOST_BYTES
            generateSequence { zip.nextEntry }.take(MOST_FILES).forEach { entry ->
                if (entry.isDirectory || left <= 0 || entry.name.substringAfterLast('/').startsWith(".")) return@forEach
                val content = zip.readAtMost(left)
                left -= content.size
                // What is packed once more stays packed.
                if (!content.startsWith(0x50, 0x4b, 0x03, 0x04)) found += presetsFrom(content, entry.name)
            }
        }
    } catch (_: IOException) {
        // Whatever was read until then is good.
    } catch (_: IllegalArgumentException) {
        // A name that is no text.
    }
    return found
}

/** One curve for all colours and one for each. Every point is where it goes and where it was, from 0 to 255. */
private fun photoshopCurves(bytes: ByteArray, name: String): Preset? = try {
    val data = ByteBuffer.wrap(bytes)
    data.short
    val curves = List(data.short.toInt().coerceIn(0, 4)) {
        val points = List(data.short.toInt().coerceIn(0, 19)) { data.short.toInt().let { to -> data.short.toInt() / 255f to to / 255f } }
        Curve(if (points.all { (from, to) -> from == to }) emptyList() else points.map { (from, to) -> from.coerceIn(0f, 1f) to to.coerceIn(0f, 1f) }.distinctBy { it.first }.sortedBy { it.first })
    }
    fun curve(index: Int) = curves.getOrNull(index) ?: Curve()
    PhotoEdits(curves = ChannelCurves(curve(0), curve(1), curve(2), curve(3))).takeUnless { it.isUnchanged }?.let { Preset(name.ifEmpty { "Curves" }.take(60), it) }
} catch (_: java.nio.BufferUnderflowException) {
    null
}

/** Names and numbers in a list. Like with Lightroom, the sliders are only about the same as ours. */
private fun captureOneStyle(text: String, fileName: String): Preset? {
    val values = ENTRY.findAll(text).associate { it.groupValues[1] to it.groupValues[2] }
    fun number(name: String) = values[name]?.toFloatOrNull()?.takeIf { it.isFinite() } ?: 0f
    fun share(name: String, most: Float) = (number(name) / most).coerceIn(-1f, 1f)
    fun curve(name: String): Curve {
        val points = values[name].orEmpty().split(';').mapNotNull { point -> point.split(',').mapNotNull { it.toFloatOrNull() }.takeIf { it.size == 2 }?.let { it[0].coerceIn(0f, 1f) to it[1].coerceIn(0f, 1f) } }
        return Curve(if (points.all { (x, y) -> x == y }) emptyList() else points.distinctBy { it.first }.sortedBy { it.first }.take(12))
    }
    val edits = PhotoEdits(
        exposure = (number("Exposure") / PhotoEdits.MAX_STOPS).coerceIn(-1f, 1f), contrast = share("Contrast", 50f), saturation = share("Saturation", 100f), clarity = share("Clarity", 100f),
        curves = ChannelCurves(curve("GradationCurve"), curve("GradationCurveRed"), curve("GradationCurveGreen"), curve("GradationCurveBlue")),
    )
    return if (edits.isUnchanged) null else Preset((values["Name"]?.takeIf { it.isNotBlank() } ?: fileName).ifEmpty { "Capture One" }.take(60), edits)
}

private val ENTRY = Regex("""<E K="(\w+)" V="([^"]*)"""")
private const val MOST_FILES = 500
private const val MOST_BYTES = 200 * 1024 * 1024
