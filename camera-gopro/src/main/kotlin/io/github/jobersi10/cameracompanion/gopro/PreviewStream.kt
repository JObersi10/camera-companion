package io.github.jobersi10.cameracompanion.gopro

import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.net.Network
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException

const val PREVIEW_PORT = 8554

/** Receives the preview of a GoPro and turns it into single pictures. Not for more than one thread. */
internal class PreviewStream(network: Network) : AutoCloseable {
    private val socket = DatagramSocket(null).apply {
        reuseAddress = true
        bind(InetSocketAddress(PREVIEW_PORT))
        receiveBufferSize = 1 shl 20
        soTimeout = 1_000
        network.bindSocket(this)
    }
    private var decoder: MediaCodec? = null
    private var lastGreetingMillis = 0L
    private var silentSeconds = 0

    /** Counted for the log, which then tells whether the camera, the radio or the phone is slow. */
    private var packets = 0
    private var pictures = 0
    private var decoded = 0
    private var shown = 0
    private var longestGapMillis = 0L
    private var workMillis = 0L
    private var lastPacketMillis = 0L
    private var countedSinceMillis = 0L

    /** Hands every decoded picture to [onJpeg] until it returns false. Throws when nothing arrives any more. */
    fun run(onJpeg: (ByteArray) -> Boolean) {
        var isWanted = true
        val stream = TransportStream { picture -> if (isWanted) isWanted = decode(picture, onJpeg) }
        val packet = DatagramPacket(ByteArray(65_536), 65_536)
        while (isWanted) {
            greet()
            try {
                packet.length = packet.data.size
                socket.receive(packet)
                silentSeconds = 0
                packets++
                val now = System.nanoTime() / 1_000_000
                if (lastPacketMillis != 0L) longestGapMillis = maxOf(longestGapMillis, now - lastPacketMillis)
                lastPacketMillis = now
                stream.add(packet.data, packet.length)
            } catch (_: SocketTimeoutException) {
                if (++silentSeconds >= MAX_SILENT_SECONDS) throw IOException("The preview stopped")
                isWanted = onJpeg(ByteArray(0))
            }
        }
    }

    /** Older cameras stop sending unless they hear this every few seconds. */
    private fun greet() {
        val now = System.nanoTime() / 1_000_000
        if (lastGreetingMillis != 0L && now - lastGreetingMillis < GREETING_MILLIS) return
        lastGreetingMillis = now
        if (now - countedSinceMillis >= COUNT_MILLIS) {
            if (countedSinceMillis != 0L) {
                val seconds = (now - countedSinceMillis) / 1000f
                Log.i(
                    "GoPro", "Preview: %.0f packets, %.0f pictures, %.0f decoded, %.0f shown a second. Longest silence %d ms, %d ms of work each"
                        .format(packets / seconds, pictures / seconds, decoded / seconds, shown / seconds, longestGapMillis, workMillis / shown.coerceAtLeast(1)),
                )
            }
            countedSinceMillis = now
            packets = 0
            pictures = 0
            decoded = 0
            shown = 0
            longestGapMillis = 0
            workMillis = 0
        }
        val text = "_GPHD_:0:0:2:0.000000\n".toByteArray()
        socket.send(DatagramPacket(text, text.size, InetAddress.getByAddress(byteArrayOf(10, 5, 5, 9)), PREVIEW_PORT))
    }

    private fun decode(picture: ByteArray, onJpeg: (ByteArray) -> Boolean): Boolean {
        pictures++
        val codec = decoder ?: start(picture) ?: return true
        codec.dequeueInputBuffer(WAIT_MICROS).takeIf { it >= 0 }?.let { index ->
            val buffer = codec.getInputBuffer(index)!!
            val fits = picture.size <= buffer.capacity()
            if (fits) buffer.put(picture)
            codec.queueInputBuffer(index, 0, if (fits) picture.size else 0, System.nanoTime() / 1_000, 0)
        }
        // Only the newest picture counts. Showing all that waited would make the preview lag behind.
        val info = MediaCodec.BufferInfo()
        var newest = -1
        while (true) {
            val index = codec.dequeueOutputBuffer(info, if (newest < 0) WAIT_MICROS else 0)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) continue
            if (index < 0) break
            decoded++
            if (newest >= 0) codec.releaseOutputBuffer(newest, false)
            newest = index
        }
        if (newest < 0) return true
        val began = System.nanoTime()
        val jpeg = codec.getOutputImage(newest)?.toJpeg()
        workMillis += (System.nanoTime() - began) / 1_000_000
        shown++
        codec.releaseOutputBuffer(newest, false)
        return jpeg == null || onJpeg(jpeg)
    }

    private fun start(picture: ByteArray): MediaCodec? {
        val settings = videoSettings(picture) ?: return null
        // The real size is in the settings. This one only has to be large enough.
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, 1920, 1080)
        format.setByteBuffer("csd-0", java.nio.ByteBuffer.wrap(settings))
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        format.setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
        val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        decoder = codec
        codec.configure(format, null, null, 0)
        codec.start()
        return codec
    }

    override fun close() {
        socket.close()
        decoder?.release()
        decoder = null
    }

    private companion object {
        const val GREETING_MILLIS = 2_500L
        const val WAIT_MICROS = 10_000L
        const val COUNT_MILLIS = 10_000L
        const val MAX_SILENT_SECONDS = 8
    }
}

private fun Image.toJpeg(): ByteArray {
    val area = cropRect
    val pixels = nv21(
        area.width(), area.height(), area.left, area.top,
        planes.map { plane ->
            val bytes = ByteArray(plane.buffer.remaining()).also(plane.buffer::get)
            Plane(bytes, plane.rowStride, plane.pixelStride)
        },
    )
    return ByteArrayOutputStream().also { output ->
        YuvImage(pixels, ImageFormat.NV21, area.width(), area.height(), null).compressToJpeg(Rect(0, 0, area.width(), area.height()), 85, output)
    }.toByteArray()
}

class Plane(val bytes: ByteArray, val rowStride: Int, val pixelStride: Int)

/** Brightness first, then both colours in turns. Phones lay out decoded pictures in different ways. */
fun nv21(width: Int, height: Int, left: Int, top: Int, planes: List<Plane>): ByteArray {
    val evenWidth = width and 1.inv()
    val evenHeight = height and 1.inv()
    val result = ByteArray(evenWidth * evenHeight * 3 / 2)
    val (light, blue, red) = planes
    for (row in 0 until evenHeight) for (column in 0 until evenWidth) {
        result[row * evenWidth + column] = light.bytes[(top + row) * light.rowStride + (left + column) * light.pixelStride]
    }
    var index = evenWidth * evenHeight
    for (row in 0 until evenHeight / 2) for (column in 0 until evenWidth / 2) {
        result[index++] = red.bytes[(top / 2 + row) * red.rowStride + (left / 2 + column) * red.pixelStride]
        result[index++] = blue.bytes[(top / 2 + row) * blue.rowStride + (left / 2 + column) * blue.pixelStride]
    }
    return result
}
