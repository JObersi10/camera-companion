package io.github.jobersi10.cameracompanion

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import android.util.Log
import android.view.Surface
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.concurrent.thread
import kotlin.math.min
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Records the live view as a video on the phone, for looking at a take when the camera's own recording is not
 * at hand. It has the live view's size, and no sound because the camera sends none.
 */
class LiveRecorder(private val context: Context) {
    private val mutableSince = MutableStateFlow<Long?>(null)

    /** When the running recording began, by the clock that counts since the phone started. */
    val since = mutableSince.asStateFlow()
    private var video: Video? = null
    private var isWanted = false

    @Synchronized
    fun start() {
        isWanted = true
        mutableSince.value = SystemClock.elapsedRealtime()
    }

    /** Returns false when nothing could be recorded. */
    @Synchronized
    fun stop(): Boolean {
        isWanted = false
        mutableSince.value = null
        val finished = video
        video = null
        return finished?.finish() ?: false
    }

    /** Adds one picture, turned by [quarters] clockwise. Does nothing while no recording is wanted. */
    @Synchronized
    fun add(picture: Bitmap, quarters: Int) {
        if (!isWanted) return
        try {
            val isSideways = quarters % 2 != 0
            val target = video ?: Video(
                context, if (isSideways) picture.height else picture.width, if (isSideways) picture.width else picture.height,
            ).also { video = it }
            target.draw(picture, quarters)
        } catch (error: IOException) {
            fail(error)
        } catch (error: IllegalStateException) {
            fail(error)
        } catch (error: IllegalArgumentException) {
            fail(error)
        }
    }

    private fun fail(error: Exception) {
        Log.w(TAG, "Recording failed", error)
        stop()
    }

    private class Video(private val context: Context, width: Int, height: Int) {
        // Video encoders want even sizes, and most prefer whole blocks of 16.
        private val width = (width + 8) / 16 * 16
        private val height = (height + 8) / 16 * 16
        private val uri: Uri
        private val file: ParcelFileDescriptor
        private val muxer: MediaMuxer
        private val encoder: MediaCodec
        private val surface: Surface
        private val writer: Thread

        @Volatile
        private var frames = 0

        init {
            val name = "Live view " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss")) + ".mp4"
            uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaColumns.DISPLAY_NAME, name)
                put(MediaColumns.MIME_TYPE, "video/mp4")
                put(MediaColumns.RELATIVE_PATH, PhotoStore.FOLDER)
                put(MediaColumns.IS_PENDING, 1)
            }) ?: throw IOException("Android refused to create the video")
            file = context.contentResolver.openFileDescriptor(uri, "rw") ?: throw IOException("Cannot write the video")
            muxer = MediaMuxer(file.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            encoder.configure(
                MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, this.width, this.height).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
                    setInteger(MediaFormat.KEY_FRAME_RATE, 30)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                },
                null, null, MediaCodec.CONFIGURE_FLAG_ENCODE,
            )
            surface = encoder.createInputSurface()
            encoder.start()
            writer = thread(name = "live view recording") { write() }
        }

        fun draw(picture: Bitmap, quarters: Int) {
            val canvas = surface.lockHardwareCanvas()
            try {
                draw(canvas, picture, quarters)
            } finally {
                surface.unlockCanvasAndPost(canvas)
            }
        }

        /** Fits the picture in, also when the camera was turned after the recording began. */
        private fun draw(canvas: Canvas, picture: Bitmap, quarters: Int) {
            canvas.drawColor(Color.BLACK)
            val isSideways = quarters % 2 != 0
            val shownWidth = if (isSideways) picture.height else picture.width
            val shownHeight = if (isSideways) picture.width else picture.height
            val scale = min(width.toFloat() / shownWidth, height.toFloat() / shownHeight)
            canvas.drawBitmap(picture, Matrix().apply {
                postTranslate(-picture.width / 2f, -picture.height / 2f)
                postRotate(quarters * 90f)
                postScale(scale, scale)
                postTranslate(width / 2f, height / 2f)
            }, Paint(Paint.FILTER_BITMAP_FLAG))
        }

        private fun write() {
            val info = MediaCodec.BufferInfo()
            var track = -1
            var first = -1L
            while (true) {
                val index = encoder.dequeueOutputBuffer(info, 100_000)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(encoder.outputFormat)
                    muxer.start()
                } else if (index >= 0) {
                    val data = encoder.getOutputBuffer(index)
                    val isSetup = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (data != null && info.size > 0 && !isSetup && track >= 0) {
                        if (first < 0) first = info.presentationTimeUs
                        info.presentationTimeUs -= first
                        muxer.writeSampleData(track, data, info)
                        frames++
                    }
                    encoder.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }

        fun finish(): Boolean {
            var isSaved = false
            try {
                encoder.signalEndOfInputStream()
                writer.join(5_000)
                if (frames > 0) {
                    muxer.stop()
                    isSaved = true
                }
            } catch (error: IllegalStateException) {
                Log.w(TAG, "The video could not be closed", error)
            } finally {
                encoder.release()
                surface.release()
                muxer.release()
                file.close()
            }
            if (isSaved) {
                context.contentResolver.update(uri, ContentValues().apply { put(MediaColumns.IS_PENDING, 0) }, null, null)
            } else {
                context.contentResolver.delete(uri, null, null)
            }
            return isSaved
        }
    }

    private companion object {
        const val TAG = "LiveRecorder"
        const val BIT_RATE = 8_000_000
    }
}
