package io.github.jobersi10.cameracompanion.sony.protocol

import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream

/** Splits Sony's preview stream into JPEG images. Each frame starts with a 16-byte offset table. */
internal class LiveViewReader(stream: InputStream) {
    private val input = DataInputStream(stream.buffered(64 * 1024))

    fun next(): ByteArray {
        val imageOffset = readLength()
        val imageSize = readLength()
        val focusOffset = readLength()
        val focusSize = readLength()
        val imageEnd = imageOffset.toLong() + imageSize
        val focusEnd = if (focusSize == 0) 0L else focusOffset.toLong() + focusSize
        if (imageOffset < HEADER_BYTES || imageSize == 0 || maxOf(imageEnd, focusEnd) > MAX_FRAME_BYTES) {
            throw IOException("Malformed live view frame")
        }
        skipFully(imageOffset - HEADER_BYTES)
        val image = ByteArray(imageSize).also(input::readFully)
        skipFully((focusEnd - imageEnd).coerceAtLeast(0).toInt())
        return image
    }

    private fun readLength(): Int {
        val value = Integer.reverseBytes(input.readInt())
        if (value < 0) throw IOException("Malformed live view frame")
        return value
    }

    private fun skipFully(count: Int) {
        var left = count
        while (left > 0) {
            val skipped = input.skipBytes(left)
            if (skipped > 0) left -= skipped else { input.readByte(); left-- }
        }
    }

    private companion object {
        const val HEADER_BYTES = 16
        const val MAX_FRAME_BYTES = 4 * 1024 * 1024
    }
}
