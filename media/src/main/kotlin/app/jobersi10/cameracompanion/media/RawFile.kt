package app.jobersi10.cameracompanion.media

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/** A RAW file, and the JPEGs that the camera put into it. Only for Sony it is known where the faults of the lens are noted. */
internal class RawFile(val previews: ArwPreviews, val isSony: Boolean)

/** Null if this is something else, such as a JPEG, or a RAW file that nobody here knows. */
internal fun openRaw(descriptor: Int, channel: FileChannel): RawFile? {
    val size = channel.size()
    if (size < 16 || !mayBeRaw(channel.readRange(0, 16))) return null
    val listed = findArwPreviews(size) { offset, length -> channel.readRange(offset, length) }
    if (listed != null && listed.isSony && listed.jpegs.isNotEmpty()) return RawFile(listed, isSony = true)
    // Every other maker hides its previews elsewhere. LibRaw knows where.
    val found = DeepNative.previews(descriptor)?.let { previewsOf(it, size) }
    return (found ?: listed?.takeIf { it.jpegs.isNotEmpty() })?.let { RawFile(it, isSony = false) }
}

/** [numbers] are the turn of the picture as LibRaw counts it, the length of its longer side, then the place and length of every JPEG. */
internal fun previewsOf(numbers: LongArray, fileSize: Long): ArwPreviews {
    val jpegs = (2 until numbers.size - 1 step 2)
        .filter { numbers[it] > 0 && numbers[it + 1] in 4..MAX_JPEG_BYTES && numbers[it] + numbers[it + 1] <= fileSize }
        .map { EmbeddedJpeg(numbers[it], numbers[it + 1].toInt()) }
    val orientation = when (numbers.firstOrNull()) { 3L -> 3; 5L -> 8; 6L -> 6; else -> 1 }
    return ArwPreviews(jpegs.sortedBy { it.length }, orientation, isSony = false)
}

/** Whether a file that begins like this is worth a closer look. The usual pictures are not, because Android opens them faster. */
internal fun mayBeRaw(head: ByteArray): Boolean {
    val text = String(head, Charsets.ISO_8859_1)
    return when {
        text.startsWith("II*\u0000") || text.startsWith("MM\u0000*") -> true
        // Canon's CR3 is built like a video.
        text.startsWith("ftypcrx ", 4) -> true
        text.startsWith("FUJIFILMCCD-RAW") -> true
        // Panasonic and Leica, Olympus and OM System, Canon until 2004, Minolta.
        listOf("IIU\u0000", "IIRO", "IIRS", "MMOR", "\u0000MRM").any(text::startsWith) -> true
        else -> text.startsWith("HEAPCCDR", 6)
    }
}

private const val MAX_JPEG_BYTES = 64L * 1024 * 1024

/**
 * How a CR3 was taken, put together as the usual Exif data, because Android's reader does not know these files. Canon keeps
 * the parts as small TIFF files in a box of its own. Null for all other files.
 */
internal fun findCr3Exif(fileSize: Long, read: (offset: Long, length: Int) -> ByteArray): ByteArray? {
    if (fileSize < 16 || String(read(4, 8), Charsets.ISO_8859_1) != "ftypcrx ") return null

    class Box(val type: String, val start: Long, val end: Long)
    fun boxes(from: Long, until: Long): List<Box> = buildList {
        var at = from
        while (at + 8 <= until && size < MAX_BOXES) {
            val head = ByteBuffer.wrap(read(at, 8))
            var start = at + 8
            var length = head.getInt(0).toLong() and 0xffffffffL
            if (length == 1L && at + 16 <= until) {
                length = ByteBuffer.wrap(read(start, 8)).long
                start += 8
            } else if (length == 0L) length = until - at
            if (length < start - at || length > until - at) break
            add(Box(String(head.array(), 4, 4, Charsets.ISO_8859_1), start, at + length))
            at += length
        }
    }

    val movie = boxes(0, fileSize).firstOrNull { it.type == "moov" } ?: return null
    val canon = boxes(movie.start, movie.end).firstOrNull { it.type == "uuid" && it.end - it.start > 16 && read(it.start, 16).contentEquals(CANON) } ?: return null
    val parts = boxes(canon.start + 16, canon.end).filter { it.end - it.start in 14..MAX_PART }.associate { it.type to read(it.start, (it.end - it.start).toInt()) }
    val main = parts["CMT1"] ?: return null
    val order = orderOf(main) ?: return null
    fun entries(name: String) = parts[name]?.takeIf { orderOf(it) == order }?.let { entriesOf(it, order) }.orEmpty()

    val out = Tiff(order)
    val details = entries("CMT2").filter { it.tag != TAG_MAKER_NOTE }
    val place = entries("CMT4")
    val links = listOfNotNull(
        details.takeIf { it.isNotEmpty() }?.let { TAG_DETAILS to it }, place.takeIf { it.isNotEmpty() }?.let { TAG_PLACE to it },
    )
    return out.write(entries("CMT1").filter { it.tag != TAG_DETAILS && it.tag != TAG_PLACE }, links)
}

private class TiffEntry(val tag: Int, val type: Int, val count: Int, val value: ByteArray)

private fun orderOf(tiff: ByteArray): ByteOrder? = when (String(tiff, 0, 2, Charsets.ISO_8859_1)) {
    "II" -> ByteOrder.LITTLE_ENDIAN
    "MM" -> ByteOrder.BIG_ENDIAN
    else -> null
}

/** The entries of the first directory, each with its value wherever that stands. Broken ones are left out. */
private fun entriesOf(tiff: ByteArray, order: ByteOrder): List<TiffEntry> {
    val data = ByteBuffer.wrap(tiff).order(order)
    val directory = data.getInt(4)
    if (directory !in 8..tiff.size - 2) return emptyList()
    val count = data.getShort(directory).toInt() and 0xffff
    return (0 until count).mapNotNull { index ->
        val at = directory + 2 + index * 12
        if (at + 12 > tiff.size) return@mapNotNull null
        val type = data.getShort(at + 2).toInt()
        val amount = data.getInt(at + 4)
        val length = (TYPE_BYTES.getOrNull(type) ?: return@mapNotNull null).toLong() * amount
        if (amount < 1 || length !in 1..tiff.size) return@mapNotNull null
        val place = if (length <= 4) at + 8 else data.getInt(at + 8)
        if (place < 0 || place + length > tiff.size) return@mapNotNull null
        TiffEntry(data.getShort(at).toInt() and 0xffff, type, amount, tiff.copyOfRange(place, place + length.toInt()))
    }
}

/** Writes a TIFF file without a picture. */
private class Tiff(private val order: ByteOrder) {
    fun write(main: List<TiffEntry>, links: List<Pair<Int, List<TiffEntry>>>): ByteArray {
        var next = 8 + lengthOf(main.size + links.size, main)
        val pointers = links.map { (tag, entries) ->
            TiffEntry(tag, 4, 1, ByteBuffer.allocate(4).order(order).putInt(next).array()).also { next += lengthOf(entries.size, entries) }
        }
        val out = ByteBuffer.allocate(next).order(order)
        out.put((if (order == ByteOrder.LITTLE_ENDIAN) "II" else "MM").toByteArray()).putShort(42).putInt(8)
        directory(out, main + pointers)
        links.forEach { (_, entries) -> directory(out, entries) }
        return out.array()
    }

    private fun lengthOf(count: Int, entries: List<TiffEntry>) = 2 + count * 12 + 4 + entries.sumOf { outside(it) }

    /** Values of more than four bytes stand behind the directory, at even places. */
    private fun outside(entry: TiffEntry) = if (entry.value.size <= 4) 0 else (entry.value.size + 1) / 2 * 2

    private fun directory(out: ByteBuffer, entries: List<TiffEntry>) {
        val begin = out.position()
        var place = begin + 2 + entries.size * 12 + 4
        out.putShort(entries.size.toShort())
        entries.sortedBy { it.tag }.forEach { entry ->
            out.putShort(entry.tag.toShort()).putShort(entry.type.toShort()).putInt(entry.count)
            if (entry.value.size <= 4) out.put(entry.value.copyOf(4))
            else {
                out.putInt(place)
                entry.value.forEachIndexed { index, byte -> out.put(place + index, byte) }
                place += outside(entry)
            }
        }
        out.putInt(0)
        out.position(place)
    }
}

private val CANON = byteArrayOf(0x85.toByte(), 0xc0.toByte(), 0xb6.toByte(), 0x87.toByte(), 0x82.toByte(), 0x0f, 0x11, 0xe0.toByte(), 0x81.toByte(), 0x11, 0xf4.toByte(), 0xce.toByte(), 0x46, 0x2b, 0x6a, 0x48)
private val TYPE_BYTES = listOf(null, 1, 1, 2, 4, 8, 1, 1, 2, 4, 8, 4, 8)
private const val MAX_BOXES = 64
private const val MAX_PART = 1L shl 20
private const val TAG_DETAILS = 0x8769
private const val TAG_PLACE = 0x8825
private const val TAG_MAKER_NOTE = 0x927c
