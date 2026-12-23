package io.github.jobersi10.cameracompanion.media

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** What the camera noted about the lens, from the middle of the picture to its corners. Empty when nothing is to be corrected. */
internal class LensFaults(val distortion: IntArray, val red: IntArray, val blue: IntArray) {
    companion object {
        val None = LensFaults(IntArray(0), IntArray(0), IntArray(0))
    }
}

/**
 * Reads the correction that Sony stores in a RAW file, in the directory that describes the sensor's picture.
 * The camera's own JPEGs have it applied, unless the photographer switched it off.
 */
internal fun findLensFaults(fileSize: Long, read: (offset: Long, length: Int) -> ByteArray): LensFaults {
    if (fileSize < 8) return LensFaults.None
    val order = if (read(0, 2)[0] == 'M'.code.toByte()) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN

    /** The entries of one directory: for each tag its type, count, and where its value or its place stands. */
    fun directory(offset: Long): Map<Int, ByteBuffer> {
        if (offset !in 8..fileSize - 2) return emptyMap()
        val count = ByteBuffer.wrap(read(offset, 2)).order(order).short.toInt() and 0xffff
        if (offset + 2 + count * 12L > fileSize) return emptyMap()
        val entries = read(offset + 2, count * 12)
        return (0 until count).associate { index ->
            val entry = ByteBuffer.wrap(entries, index * 12, 12).slice().order(order)
            (entry.getShort(0).toInt() and 0xffff) to entry
        }
    }

    /** The first number says how many follow. */
    fun numbers(entry: ByteBuffer?): IntArray {
        val count = entry?.getInt(4) ?: return IntArray(0)
        val place = entry.getInt(8).toLong() and 0xffffffffL
        if (count !in 3..64 || place + count * 2 > fileSize) return IntArray(0)
        val values = ByteBuffer.wrap(read(place, count * 2)).order(order).asShortBuffer()
        val used = values[0].toInt()
        return if (used in 2 until count) IntArray(used) { values[it + 1].toInt() } else IntArray(0)
    }

    val main = directory(ByteBuffer.wrap(read(4, 4)).order(order).int.toLong() and 0xffffffffL)
    val sensor = directory((main[TAG_SUB_DIRECTORY] ?: return LensFaults.None).getInt(8).toLong() and 0xffffffffL)
    fun isWanted(tag: Int) = sensor[tag]?.let { (it.getShort(8).toInt() and 0xffff) !in listOf(SWITCHED_OFF, UNKNOWN_LENS) } == true
    val fringes = if (isWanted(TAG_FRINGES)) numbers(sensor[TAG_FRINGES + 1]) else IntArray(0)
    return LensFaults(
        distortion = if (isWanted(TAG_DISTORTION)) numbers(sensor[TAG_DISTORTION + 1]) else IntArray(0),
        red = fringes.copyOfRange(0, fringes.size / 2),
        blue = fringes.copyOfRange(fringes.size / 2, fringes.size / 2 * 2),
    )
}

private const val TAG_SUB_DIRECTORY = 0x014a
private const val TAG_FRINGES = 0x7034
private const val TAG_DISTORTION = 0x7036
private const val SWITCHED_OFF = 0
private const val UNKNOWN_LENS = 255
