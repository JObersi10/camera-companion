package io.github.jobersi10.cameracompanion.media

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A JPEG that the camera stored inside a RAW file. */
internal data class EmbeddedJpeg(val offset: Long, val length: Int)

internal class ArwPreviews(val jpegs: List<EmbeddedJpeg>, val orientation: Int)

/**
 * Lists the JPEGs in a Sony RAW file, smallest first. An ARW is a TIFF file: a chain of
 * directories, each of which can point at one JPEG.
 */
internal fun findArwPreviews(fileSize: Long, read: (offset: Long, length: Int) -> ByteArray): ArwPreviews? {
    if (fileSize < 8) return null
    val header = read(0, 8)
    val order = when {
        header[0] == 'I'.code.toByte() && header[1] == 'I'.code.toByte() -> ByteOrder.LITTLE_ENDIAN
        header[0] == 'M'.code.toByte() && header[1] == 'M'.code.toByte() -> ByteOrder.BIG_ENDIAN
        else -> return null
    }
    val start = ByteBuffer.wrap(header).order(order)
    if (start.getShort(2).toInt() != TIFF_MAGIC) return null

    var directory = start.getInt(4).toLong() and 0xffffffffL
    var orientation = 1
    val jpegs = mutableListOf<EmbeddedJpeg>()
    var visited = 0
    while (directory in 8..fileSize - 2 && visited++ < MAX_DIRECTORIES) {
        val count = ByteBuffer.wrap(read(directory, 2)).order(order).short.toInt() and 0xffff
        val length = count * ENTRY_BYTES + 4
        if (directory + 2 + length > fileSize) break
        val entries = ByteBuffer.wrap(read(directory + 2, length)).order(order)
        var offset = 0L
        var size = 0L
        repeat(count) { index ->
            val at = index * ENTRY_BYTES
            val value = entries.getInt(at + 8).toLong() and 0xffffffffL
            when (entries.getShort(at).toInt() and 0xffff) {
                TAG_ORIENTATION -> if (visited == 1) orientation = entries.getShort(at + 8).toInt()
                TAG_JPEG_OFFSET -> offset = value
                TAG_JPEG_LENGTH -> size = value
            }
        }
        if (offset > 0 && size in 4..MAX_JPEG_BYTES && offset + size <= fileSize) {
            jpegs += EmbeddedJpeg(offset, size.toInt())
        }
        directory = entries.getInt(count * ENTRY_BYTES).toLong() and 0xffffffffL
    }
    return ArwPreviews(jpegs.sortedBy { it.length }, orientation)
}

private const val TIFF_MAGIC = 42
private const val ENTRY_BYTES = 12
private const val MAX_DIRECTORIES = 8
private const val MAX_JPEG_BYTES = 64L * 1024 * 1024
private const val TAG_ORIENTATION = 0x0112
private const val TAG_JPEG_OFFSET = 0x0201
private const val TAG_JPEG_LENGTH = 0x0202
