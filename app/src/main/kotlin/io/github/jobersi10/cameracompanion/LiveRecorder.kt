package io.github.jobersi10.cameracompanion

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import android.util.Log
import android.view.Surface
import java.io.IOException
import java.nio.ByteBuffer
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.concurrent.thread
import kotlin.math.min
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Records the live view as a video on the phone, for looking at a take when the camera's own recording is not
 * at hand. It has the live view's size. The camera sends no sound, so it can take what the phone hears instead.
 */
class LiveRecorder(private val context: Context) {
    private val mutableSince = MutableStateFlow<Long?>(null)

    /** When the running recording began, by the clock that counts since the phone started. */
    val since = mutableSince.asStateFlow()
    private var video: Video? = null
    private var isWanted = false
    private var hasSound = false

    @Synchronized
    fun start(withSound: Boolean = false) {
        isWanted = true
        hasSound = withSound && context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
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
                context, if (isSideways) picture.height else picture.width, if (isSideways) picture.width else picture.height, hasSound,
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

    private class Video(private val context: Context, width: Int, height: Int, withSound: Boolean) {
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

        /** The file may only begin once it is known what goes into it. */
        private val tracks = Any()
        private val sound: Sound?
        private val wanted: Int
        private var ready = 0
        private var isOpen = false
        private var firstPicture = -1L

        private fun addTrack(format: MediaFormat): Int = synchronized(tracks) {
            val track = muxer.addTrack(format)
            if (++ready == wanted) {
                muxer.start()
                isOpen = true
            }
            track
        }

        /** Nothing is written before all parts are there. A fraction of a second is lost, but picture and sound stay together. */
        private fun write(track: Int, data: ByteBuffer, info: MediaCodec.BufferInfo, isPicture: Boolean): Boolean = synchronized(tracks) {
            if (!isOpen) return false
            // The picture gives the beginning, and has to begin with a whole one.
            if (firstPicture < 0) {
                if (!isPicture || info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME == 0) return false
                firstPicture = info.presentationTimeUs
            }
            info.presentationTimeUs -= firstPicture
            if (info.presentationTimeUs < 0) return false
            muxer.writeSampleData(track, data, info)
            true
        }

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
            sound = if (withSound) Sound.create(::addTrack) { track, data, info -> write(track, data, info, isPicture = false) } else null
            wanted = if (sound == null) 1 else 2
            sound?.start()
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
            while (true) {
                val index = encoder.dequeueOutputBuffer(info, 100_000)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = addTrack(encoder.outputFormat)
                } else if (index >= 0) {
                    val data = encoder.getOutputBuffer(index)
                    val isSetup = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    val isEnd = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    if (data != null && info.size > 0 && !isSetup && track >= 0 && write(track, data, info, isPicture = true)) frames++
                    encoder.releaseOutputBuffer(index, false)
                    if (isEnd) return
                }
            }
        }

        fun finish(): Boolean {
            var isSaved = false
            try {
                sound?.finish()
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

    /** What the phone hears. Its times are by the same clock as those of the pictures. */
    private class Sound private constructor(
        private val microphone: AudioRecord, private val encoder: MediaCodec, private val addTrack: (MediaFormat) -> Int, private val write: (Int, ByteBuffer, MediaCodec.BufferInfo) -> Unit,
    ) {
        @Volatile
        private var isRunning = true
        private lateinit var worker: Thread

        fun start() {
            microphone.startRecording()
            encoder.start()
            worker = thread(name = "live view sound") {
                try {
                    run()
                } catch (error: IllegalStateException) {
                    Log.w(TAG, "The sound ended early", error)
                }
            }
        }

        private fun run() {
            val info = MediaCodec.BufferInfo()
            var track = -1
            var hasEnded = false
            while (true) {
                if (!hasEnded) encoder.dequeueInputBuffer(10_000).takeIf { it >= 0 }?.let { index ->
                    val buffer = encoder.getInputBuffer(index)!!
                    val count = microphone.read(buffer, minOf(buffer.capacity(), CHUNK)).coerceAtLeast(0)
                    val time = System.nanoTime() / 1000 - count / 2 * 1_000_000L / RATE
                    hasEnded = !isRunning
                    encoder.queueInputBuffer(index, 0, count, time, if (hasEnded) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                }
                while (true) {
                    val index = encoder.dequeueOutputBuffer(info, 0)
                    if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) track = addTrack(encoder.outputFormat)
                    if (index < 0) break
                    val isEnd = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    if (track >= 0 && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) write(track, encoder.getOutputBuffer(index)!!, info)
                    encoder.releaseOutputBuffer(index, false)
                    if (isEnd) return
                }
            }
        }

        fun finish() {
            isRunning = false
            worker.join(2_000)
            try {
                microphone.stop()
                encoder.stop()
            } catch (error: IllegalStateException) {
                Log.i(TAG, "The sound was over already: ${error.message}")
            }
            microphone.release()
            encoder.release()
        }

        companion object {
            private const val RATE = 48_000
            private const val CHUNK = 4_096

            /** Null if the microphone is not free. Then the pictures are recorded alone. */
            @SuppressLint("MissingPermission")
            fun create(addTrack: (MediaFormat) -> Int, write: (Int, ByteBuffer, MediaCodec.BufferInfo) -> Unit): Sound? = try {
                val size = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                val microphone = AudioRecord(MediaRecorder.AudioSource.CAMCORDER, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(size, CHUNK) * 4)
                if (microphone.state != AudioRecord.STATE_INITIALIZED) null.also { microphone.release() }
                else {
                    val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                    encoder.configure(
                        MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1).apply {
                            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                            setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
                            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, CHUNK * 2)
                        },
                        null, null, MediaCodec.CONFIGURE_FLAG_ENCODE,
                    )
                    Sound(microphone, encoder, addTrack, write)
                }
            } catch (error: IOException) {
                null.also { Log.w(TAG, "No sound", error) }
            } catch (error: RuntimeException) {
                null.also { Log.w(TAG, "No sound", error) }
            }
        }
    }

    private companion object {
        const val TAG = "LiveRecorder"
        const val BIT_RATE = 8_000_000
    }
}
