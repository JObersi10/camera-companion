package io.github.jobersi10.cameracompanion.video

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import io.github.jobersi10.cameracompanion.core.takes.FrameRate
import io.github.jobersi10.cameracompanion.core.takes.Timecode
import io.github.jobersi10.cameracompanion.media.Fact
import io.github.jobersi10.cameracompanion.media.FactGroup
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the player needs to know about a video, and what people want to know about it. [cameraNotes] is what a Sony camera wrote. */
class VideoFacts(
    val width: Int, val height: Int, val codec: String, val framesPerSecond: Float, val durationMillis: Long, val bitsPerSecond: Long, val colors: String?, val sound: String?,
    val cameraNotes: List<Fact>, val start: Timecode?,
) {
    val frameMillis get() = 1000.0 / framesPerSecond

    /** The camera's own time at a place in the video, or null if it wrote none. */
    fun timecodeAt(millis: Long): Timecode? = start?.let {
        val counted = countedRate(framesPerSecond)
        val rate = FrameRate(if (isFractional(framesPerSecond)) counted * 1000 - counted else counted * 1000)
        Timecode.of(it.toFrames(counted) + (millis * rate.numerator / (rate.denominator * 1000.0) + 0.001).toLong(), counted, it.isDropFrame)
    }

    /** Without translation, because these are the names that every editor uses. */
    val groups get() = listOfNotNull(
        FactGroup("Video", listOfNotNull(
            Fact("Size", "$width × $height"), Fact("Codec", codec), Fact("Frame rate", String.format(Locale.US, "%.3f fps", framesPerSecond).replace(".000", "")),
            Fact("Bit rate", String.format(Locale.US, "%.0f Mbit/s", bitsPerSecond / 1e6)), colors?.let { Fact("Colours", it) }, sound?.let { Fact("Sound", it) },
            start?.let { Fact("Start timecode", it.toString()) },
        )),
        FactGroup("Written by the camera", cameraNotes).takeIf { cameraNotes.isNotEmpty() },
    )
}

private fun isFractional(rate: Float) = kotlin.math.abs(rate - rate.roundToInt()) > 0.005f

/** Timecode counts to 30 at most, also for faster videos. */
internal fun countedRate(rate: Float): Int {
    var counted = rate.roundToInt().coerceAtLeast(1)
    while (counted > 30) counted /= 2
    return counted
}

suspend fun readVideoFacts(context: Context, uri: Uri): VideoFacts? = withContext(Dispatchers.IO) {
    val extractor = MediaExtractor()
    try {
        val size = context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0
        extractor.setDataSource(context, uri, null)
        val formats = List(extractor.trackCount) { extractor.getTrackFormat(it) }
        val video = formats.firstOrNull { it.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/") } ?: return@withContext null
        val audio = formats.firstOrNull { it.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }
        val duration = video.long(MediaFormat.KEY_DURATION) / 1000
        val notes = context.contentResolver.openFileDescriptor(uri, "r")?.use { file -> FileInputStream(file.fileDescriptor).channel.use(::findSonyNotes) }
        val isTurned = video.int(MediaFormat.KEY_ROTATION) % 180 != 0
        val width = video.int(MediaFormat.KEY_WIDTH)
        val height = video.int(MediaFormat.KEY_HEIGHT)
        VideoFacts(
            if (isTurned) height else width, if (isTurned) width else height, codecName(video.getString(MediaFormat.KEY_MIME).orEmpty()),
            video.rate().takeIf { it > 1 } ?: notes?.let(::sonyRate) ?: 25f, duration, if (duration > 0) size * 8000 / duration else 0, colorsOf(video),
            audio?.let { "${codecName(it.getString(MediaFormat.KEY_MIME).orEmpty())}, ${it.int(MediaFormat.KEY_CHANNEL_COUNT)} channels, ${it.int(MediaFormat.KEY_SAMPLE_RATE) / 1000} kHz" },
            notes?.let(::sonyFacts).orEmpty(), notes?.let(::sonyStart),
        )
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } finally {
        extractor.release()
    }
}

private fun MediaFormat.int(key: String) = if (containsKey(key)) getInteger(key) else 0
private fun MediaFormat.long(key: String) = if (containsKey(key)) getLong(key) else 0

/** Phones store it as a whole number or with a fraction. */
private fun MediaFormat.rate(): Float = if (!containsKey(MediaFormat.KEY_FRAME_RATE)) 0f else try {
    getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
} catch (_: ClassCastException) {
    getFloat(MediaFormat.KEY_FRAME_RATE)
}

private fun codecName(mime: String) = when (mime) {
    "video/avc" -> "H.264"
    "video/hevc" -> "H.265"
    "video/av01" -> "AV1"
    "audio/mp4a-latm" -> "AAC"
    "audio/raw" -> "PCM"
    else -> mime.substringAfter('/').uppercase()
}

private fun colorsOf(video: MediaFormat): String? {
    val standard = when (video.int(MediaFormat.KEY_COLOR_STANDARD)) { MediaFormat.COLOR_STANDARD_BT2020 -> "BT.2020"; MediaFormat.COLOR_STANDARD_BT709 -> "BT.709"; else -> null }
    val curve = when (video.int(MediaFormat.KEY_COLOR_TRANSFER)) { MediaFormat.COLOR_TRANSFER_HLG -> "HLG"; MediaFormat.COLOR_TRANSFER_ST2084 -> "PQ"; else -> null }
    return listOfNotNull(standard, curve).joinToString(", ").ifEmpty { null }
}

/** Sony cameras write a text about the clip into a box of its own on the outermost level of the file. Boxes hold their size and four letters. */
internal fun findSonyNotes(file: FileChannel): String? {
    var at = 0L
    val head = ByteBuffer.allocate(16)
    repeat(MAX_BOXES) {
        if (at + 8 > file.size()) return null
        head.clear()
        if (file.read(head, at) < 8) return null
        head.flip()
        val short = head.getInt().toLong() and 0xffffffffL
        val name = ByteArray(4).also(head::get).toString(Charsets.ISO_8859_1)
        val size = when (short) { 0L -> file.size() - at; 1L -> if (head.remaining() >= 8) head.getLong() else return null; else -> short }
        if (size < 8) return null
        if (name == "meta" && size < MAX_NOTES) {
            val content = ByteBuffer.allocate(size.toInt())
            while (content.hasRemaining()) if (file.read(content, at + content.position()) < 0) break
            val text = String(content.array(), 0, content.position(), Charsets.UTF_8)
            val start = text.indexOf("<NonRealTimeMeta")
            val end = text.indexOf("</NonRealTimeMeta>")
            if (start in 0 until end) return text.substring(start, end + "</NonRealTimeMeta>".length)
        }
        at += size
    }
    return null
}

private const val MAX_BOXES = 64
private const val MAX_NOTES = 4_000_000L

private fun attributes(tag: String, text: String): Map<String, String>? =
    Regex("<$tag\\s([^>]*)>").find(text)?.groupValues?.get(1)?.let { all -> Regex("""(\w+)="([^"]*)"""").findAll(all).associate { it.groupValues[1] to it.groupValues[2] } }

private fun sonyRate(notes: String): Float? = attributes("VideoFrame", notes)?.get("captureFps")?.let { Regex("""[\d.]+""").find(it)?.value?.toFloatOrNull() }

/** The number in the file holds pictures, seconds, minutes and hours, two decimal digits each. */
internal fun sonyStart(notes: String): Timecode? {
    val isDropFrame = attributes("LtcChangeTable", notes)?.get("dropFrame") == "true" || notes.contains("isDropFrame=\"true\"")
    val value = attributes("LtcChange", notes)?.get("value")?.takeIf { text -> text.length == 8 && text.all { it.isLetterOrDigit() } } ?: return null
    val parts = value.chunked(2).map { it.toIntOrNull(16) ?: return null }
    fun decimal(part: Int, mask: Int) = (part and mask).let { (it shr 4) * 10 + (it and 0xf) }
    val timecode = Timecode(decimal(parts[3], 0x3f), decimal(parts[2], 0x7f), decimal(parts[1], 0x7f), decimal(parts[0], 0x3f), isDropFrame || parts[0] and 0x40 != 0)
    return timecode.takeIf { it.hours < 24 && it.minutes < 60 && it.seconds < 60 && it.frames < 60 }
}

internal fun sonyFacts(notes: String): List<Fact> = buildList {
    attributes("Device", notes)?.let { device -> listOfNotNull(device["manufacturer"], device["modelName"]).joinToString(" ").ifEmpty { null }?.let { add(Fact("Camera", it)) } }
    attributes("Lens", notes)?.get("modelName")?.let { add(Fact("Lens", it)) }
    attributes("CreationDate", notes)?.get("value")?.let { add(Fact("Recorded", it.replace('T', ' '))) }
    Regex("""<Item\s+name="([^"]+)"\s+value="([^"]*)"""").findAll(notes).forEach { found ->
        val (name, value) = found.destructured
        // From CaptureGammaEquation to Capture Gamma Equation.
        if (value.isNotBlank()) add(Fact(name.replace(Regex("(?<=[a-z])(?=[A-Z])"), " "), value))
    }
}.distinct()
