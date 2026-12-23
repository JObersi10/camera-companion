package io.github.jobersi10.cameracompanion.video

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import java.io.IOException
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** The loudest moment of every [STEP_MILLIS], for left and right, from 0 to 1. */
class Waveform(val left: FloatArray, val right: FloatArray) {
    val size get() = left.size

    fun levelAt(millis: Long): Pair<Float, Float> {
        val index = (millis / STEP_MILLIS).toInt()
        return if (index in left.indices) left[index] to right[index] else 0f to 0f
    }

    /** As many bars as fit on the screen, each as high as its loudest moment. */
    fun bars(count: Int): FloatArray {
        if (size == 0 || count <= 0) return FloatArray(max(count, 0))
        return FloatArray(count) { bar ->
            val from = (bar.toLong() * size / count).toInt()
            val until = max(from + 1, ((bar + 1L) * size / count).toInt())
            var loudest = 0f
            for (index in from until min(until, size)) loudest = max(loudest, max(left[index], right[index]))
            loudest
        }
    }

    companion object {
        const val STEP_MILLIS = 20L
    }
}

/** From a peak to how full a meter is: 0 at 60 decibels below the loudest sound there is. */
fun meterLevel(peak: Float): Float = if (peak <= 0.001f) 0f else (1 + 20 * log10(peak) / 60).coerceIn(0f, 1f)

/** Listens through the whole sound of a video, which takes a second or two for some minutes. Null without sound. */
suspend fun readWaveform(context: Context, uri: Uri): Waveform? = withContext(Dispatchers.IO) {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        extractor.setDataSource(context, uri, null)
        val track = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") } ?: return@withContext null
        val format = extractor.getTrackFormat(track)
        val millis = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) / 1000 else 0
        if (millis !in 1..MAX_MILLIS) return@withContext null
        extractor.selectTrack(track)
        val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).also { codec = it }
        decoder.configure(format, null, null, 0)
        decoder.start()
        val steps = (millis / Waveform.STEP_MILLIS + 1).toInt()
        val left = FloatArray(steps)
        val right = FloatArray(steps)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val info = MediaCodec.BufferInfo()
        var isFed = false
        while (true) {
            ensureActive()
            if (!isFed) decoder.dequeueInputBuffer(0).takeIf { it >= 0 }?.let { index ->
                val count = extractor.readSampleData(decoder.getInputBuffer(index)!!, 0)
                if (count < 0) {
                    decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    isFed = true
                } else {
                    decoder.queueInputBuffer(index, 0, count, extractor.sampleTime, 0)
                    extractor.advance()
                }
            }
            val index = decoder.dequeueOutputBuffer(info, 5_000)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                channels = decoder.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                rate = decoder.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            }
            if (index < 0) continue
            val samples = decoder.getOutputBuffer(index)!!.order(ByteOrder.nativeOrder()).asShortBuffer()
            val startMicros = info.presentationTimeUs
            for (frame in 0 until info.size / 2 / channels) {
                val step = ((startMicros / 1000 + frame * 1000L / rate) / Waveform.STEP_MILLIS).toInt()
                if (step !in 0 until steps) continue
                val first = abs(samples.get(frame * channels).toInt()) / 32768f
                val second = if (channels > 1) abs(samples.get(frame * channels + 1).toInt()) / 32768f else first
                if (first > left[step]) left[step] = first
                if (second > right[step]) right[step] = second
            }
            decoder.releaseOutputBuffer(index, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
        Waveform(left, right)
    } catch (error: IOException) {
        fail(error)
    } catch (error: IllegalStateException) {
        fail(error)
    } catch (error: IllegalArgumentException) {
        fail(error)
    } catch (error: SecurityException) {
        fail(error)
    } finally {
        codec?.release()
        extractor.release()
    }
}

private fun fail(error: Exception): Waveform? {
    Log.w("Waveform", "No waveform for this video", error)
    return null
}

/** Longer ones would take too much time and battery. */
private const val MAX_MILLIS = 60 * 60_000L
