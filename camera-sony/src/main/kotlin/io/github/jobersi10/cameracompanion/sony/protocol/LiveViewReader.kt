package io.github.jobersi10.cameracompanion.sony.protocol

import io.github.jobersi10.cameracompanion.core.LiveViewFrame
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream

/** Splits Sony's preview stream into frames. Each frame starts with a 16-byte offset table. */
internal class LiveViewReader(stream: InputStream) {
    private val input = DataInputStream(stream.buffered(64 * 1024))

    fun next(): LiveViewFrame {
        val imageOffset = readLength()
        val imageSize = readLength()
        val focusOffset = readLength()
        val focusSize = readLength()
        val imageEnd = imageOffset.toLong() + imageSize
        val focusEnd = if (focusSize == 0) imageEnd else focusOffset.toLong() + focusSize
        val end = maxOf(imageEnd, focusEnd)
        val hasBadOffset = imageOffset < HEADER_BYTES || focusSize > 0 && focusOffset < HEADER_BYTES
        if (hasBadOffset || imageSize == 0 || end > MAX_FRAME_BYTES) throw IOException("Malformed live view frame")

        val frame = ByteArray((end - HEADER_BYTES).toInt()).also(input::readFully)
        fun part(offset: Int, size: Int) = frame.copyOfRange(offset - HEADER_BYTES, offset - HEADER_BYTES + size)
        val focus = if (focusSize == 0) null else parseFocusInfo(part(focusOffset, focusSize))
        return LiveViewFrame(part(imageOffset, imageSize), focus?.boxes.orEmpty(), focus?.tilt)
    }

    private fun readLength(): Int {
        val value = Integer.reverseBytes(input.readInt())
        if (value < 0) throw IOException("Malformed live view frame")
        return value
    }

    private companion object {
        const val HEADER_BYTES = 16
        const val MAX_FRAME_BYTES = 4 * 1024 * 1024
    }
}
