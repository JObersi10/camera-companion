package io.github.jobersi10.cameracompanion.gopro

import java.io.ByteArrayOutputStream

/**
 * Takes the H.264 pictures out of an MPEG transport stream, the way GoPros send their preview: small
 * packets, each marked with the stream it belongs to. Two tables at the start of the stream, repeated
 * now and then, tell which one is the video.
 */
class TransportStream(private val onPicture: (ByteArray) -> Unit) {
    private var tablePid = -1
    private var videoPid = -1
    private var picture: ByteArrayOutputStream? = null
    private var counter = -1

    /** [data] holds whole packets, as cameras never split one between two messages. */
    fun add(data: ByteArray, length: Int = data.size) {
        var start = 0
        while (start + PACKET <= length) {
            // After damage, look for the next packet instead of giving up.
            if (data[start] == SYNC) {
                packet(data, start)
                start += PACKET
            } else start++
        }
    }

    private fun packet(data: ByteArray, start: Int) {
        fun at(index: Int) = data[start + index].toInt() and 0xff
        val begins = at(1) and 0x40 != 0
        val pid = (at(1) and 0x1f shl 8) or at(2)
        if (at(3) and 0x10 == 0) return
        val payload = if (at(3) and 0x20 != 0) 5 + at(4) else 4
        if (payload >= PACKET) return
        when (pid) {
            0 -> if (begins) section(data, start, payload)?.let { tablePid = programTable(it) ?: tablePid }
            tablePid -> if (begins) section(data, start, payload)?.let { videoPid = videoStream(it) ?: videoPid }
            videoPid -> video(data, start, payload, begins, at(3) and 0x0f)
        }
    }

    private fun video(data: ByteArray, start: Int, payload: Int, begins: Boolean, count: Int) {
        val isComplete = counter < 0 || count == (counter + 1 and 0x0f)
        counter = count
        // A picture with a hole in it only shows smeared blocks, so it is left out.
        if (!isComplete) picture = null
        var from = payload
        if (begins) {
            finish()
            if (payload + 9 > PACKET) return
            // Each picture has a header of its own, with a variable length.
            from = payload + 9 + (data[start + payload + 8].toInt() and 0xff)
            picture = ByteArrayOutputStream(16_384)
        }
        if (from < PACKET) picture?.write(data, start + from, PACKET - from)
    }

    private fun finish() {
        picture?.takeIf { it.size() > 0 }?.let { onPicture(it.toByteArray()) }
        picture = null
    }

    /** Both tables fit into one packet, because there are only one or two streams. */
    private fun section(data: ByteArray, start: Int, payload: Int): ByteArray? {
        val begin = start + payload + 1 + (data[start + payload].toInt() and 0xff)
        if (begin + 3 > start + PACKET) return null
        val length = (data[begin + 1].toInt() and 0x0f shl 8) or (data[begin + 2].toInt() and 0xff)
        // The last four bytes are a checksum.
        return if (length in 9..start + PACKET - begin - 3) data.copyOfRange(begin, begin + 3 + length - 4) else null
    }

    private fun ByteArray.number(index: Int, mask: Int) = (this[index].toInt() and mask shl 8) or (this[index + 1].toInt() and 0xff)

    private fun programTable(section: ByteArray): Int? =
        (8..section.size - 4 step 4).firstOrNull { section.number(it, 0xff) != 0 }?.let { section.number(it + 2, 0x1f) }

    private fun videoStream(section: ByteArray): Int? {
        if (section.size < 12) return null
        var index = 12 + section.number(10, 0x0f)
        while (index + 5 <= section.size) {
            if (section[index] == H264) return section.number(index + 1, 0x1f)
            index += 5 + section.number(index + 3, 0x0f)
        }
        return null
    }

    private companion object {
        const val PACKET = 188
        const val SYNC: Byte = 0x47
        const val H264: Byte = 0x1b
    }
}

/** The settings of the video, which a decoder needs before anything else. Null in most pictures. */
fun videoSettings(picture: ByteArray): ByteArray? {
    val parts = nalUnits(picture)
    val settings = parts.filter { (start, _) -> picture[start].toInt() and 0x1f in 7..8 }
    if (settings.none { (start, _) -> picture[start].toInt() and 0x1f == 7 }) return null
    return settings.fold(ByteArray(0)) { all, (start, end) -> all + byteArrayOf(0, 0, 0, 1) + picture.copyOfRange(start, end) }
}

/** Parts of a picture are separated by 00 00 01. */
private fun nalUnits(picture: ByteArray): List<Pair<Int, Int>> {
    val starts = (0..picture.size - 4).filter { picture[it].toInt() == 0 && picture[it + 1].toInt() == 0 && picture[it + 2].toInt() == 1 }
    return starts.mapIndexed { index, start ->
        var end = starts.getOrNull(index + 1) ?: picture.size
        while (end > start + 4 && picture[end - 1].toInt() == 0) end--
        start + 3 to end
    }
}
