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

    @Volatile
    private var decoder: MediaCodec? = null
    private var lastGreetingMillis = 0L
    private var silentSeconds = 0

    /** Counted for the log, which then tells whether the camera, the radio or the phone is slow. */
    private var packets = 0
    private var pictures = 0

    @Volatile
    private var decoded = 0

    @Volatile
    private var shown = 0
    private var longestGapMillis = 0L

    @Volatile
    private var workMillis = 0L
    private var lastPacketMillis = 0L
    private var countedSinceMillis = 0L

    @Volatile
    private var isWanted = true

    /**
     * Hands every decoded picture to [onJpeg] until it returns false. Throws when nothing arrives any more.
     * Receiving and showing run side by side: while one picture is prepared, the next ones still come in.
     */
    fun run(onJpeg: (ByteArray) -> Boolean) {
        val stream = TransportStream { picture -> if (isWanted) feed(picture) }
        val packet = DatagramPacket(ByteArray(65_536), 65_536)
        val showing = Thread({ show(onJpeg) }, "gopro-preview").apply { isDaemon = true }
        try {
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
                    if (decoder != null && !showing.isAlive && showing.state == Thread.State.NEW) showing.start()
                } catch (_: SocketTimeoutException) {
                    if (++silentSeconds >= MAX_SILENT_SECONDS) throw IOException("The preview stopped")
                    if (!onJpeg(ByteArray(0))) isWanted = false
                }
            }
        } finally {
            isWanted = false
            // The decoder may only be closed once nobody uses it any more.
            if (showing.isAlive) showing.join(2_000)
        }
        failure?.let { throw it }
    }

    @Volatile
    private var failure: IllegalStateException? = null

    /** Prepares each decoded picture and hands it on when its time has come. */
    private fun show(onJpeg: (ByteArray) -> Boolean) {
        val codec = decoder ?: return
        val info = MediaCodec.BufferInfo()
        val pace = PreviewPace()
        try {
            while (isWanted) {
                val index = codec.dequeueOutputBuffer(info, WAIT_MICROS)
                if (index < 0) continue
                decoded++
                val now = System.nanoTime() / 1_000_000
                val wait = pace.waitFor(arrivedMillis = info.presentationTimeUs / 1_000, now = now)
                if (wait == null) {
                    codec.releaseOutputBuffer(index, false)
                    continue
                }
                val jpeg = codec.getOutputImage(index)?.toJpeg()
                codec.releaseOutputBuffer(index, false)
                val done = System.nanoTime() / 1_000_000
                workMillis += done - now
                (wait - (done - now)).takeIf { it > 0 }?.let(Thread::sleep)
                shown++
                if (jpeg != null && !onJpeg(jpeg)) isWanted = false
            }
        } catch (error: IllegalStateException) {
            failure = error
            isWanted = false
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

    private fun feed(picture: ByteArray) {
        pictures++
        val codec = decoder ?: start(picture) ?: return
        val index = codec.dequeueInputBuffer(WAIT_MICROS)
        if (index < 0) return
        val buffer = codec.getInputBuffer(index)!!
        val fits = picture.size <= buffer.capacity()
        if (fits) buffer.put(picture)
        codec.queueInputBuffer(index, 0, if (fits) picture.size else 0, System.nanoTime() / 1_000, 0)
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

/**
 * Spreads pictures evenly. They often arrive several at once, because Wi-Fi delivers in bursts, and showing only
 * the last of each looks like a few pictures a second.
 */
internal class PreviewPace {
    private var nextMillis = 0L

    /** How long to wait before showing a picture, or null to leave it out because it is too old. */
    fun waitFor(arrivedMillis: Long, now: Long): Long? {
        val age = now - arrivedMillis
        if (age > TOO_OLD_MILLIS) return null
        // The longer pictures had to wait, the faster they follow each other, until the delay is gone.
        val gap = if (age > LATE_MILLIS) CATCH_UP_MILLIS else NORMAL_MILLIS
        val at = maxOf(now, nextMillis)
        nextMillis = at + gap
        return at - now
    }

    private companion object {
        const val NORMAL_MILLIS = 32L
        const val CATCH_UP_MILLIS = 16L
        const val LATE_MILLIS = 120L
        const val TOO_OLD_MILLIS = 400L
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
