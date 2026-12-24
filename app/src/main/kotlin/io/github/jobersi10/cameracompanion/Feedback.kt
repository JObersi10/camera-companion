package io.github.jobersi10.cameracompanion

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Something the user may want to hear or feel without looking. [tones] are pitch and length in milliseconds. [pulses] are lengths of silence and vibration in turn. */
enum class Signal(val tones: List<Pair<Int, Int>>, val pulses: LongArray) {
    Photo(listOf(1800 to 25, 1200 to 35), longArrayOf(0, 25)),
    RecordStart(listOf(660 to 70, 990 to 110), longArrayOf(0, 40, 60, 40)),
    RecordStop(listOf(990 to 70, 660 to 110), longArrayOf(0, 90)),
    Found(listOf(880 to 45, 1320 to 60), longArrayOf(0, 20)),
    Lost(listOf(440 to 90, 330 to 140), longArrayOf(0, 30, 80, 30, 80, 30)),
    Refused(listOf(300 to 120), longArrayOf(0, 60, 50, 60)),
    Step(listOf(1500 to 18), longArrayOf(0, 12)),
}

/** Beeps and vibrates. Whether it may is asked every time, because both can be turned off, and a camera that records would hear the beeps. */
class Feedback(context: Context, private val scope: CoroutineScope, private val isSoundOn: () -> Boolean, private val isVibrationOn: () -> Boolean) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val vibrator = context.getSystemService(Vibrator::class.java)

    fun give(signal: Signal, isQuiet: Boolean = false) {
        if (isVibrationOn() && vibrator?.hasVibrator() == true) vibrator.vibrate(VibrationEffect.createWaveform(signal.pulses, -1))
        if (!isQuiet && isSoundOn() && audio?.ringerMode == AudioManager.RINGER_MODE_NORMAL) scope.launch(Dispatchers.Default) { play(waveOf(signal.tones)) }
    }

    private suspend fun play(wave: ShortArray) {
        try {
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(wave.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
            try {
                track.write(wave, 0, wave.size)
                track.play()
                delay(wave.size * 1000L / RATE + 60)
            } finally {
                track.release()
            }
        } catch (error: RuntimeException) {
            // Not worth more than a beep that is missing.
            Log.i("Feedback", "No sound: ${error.javaClass.simpleName}")
        }
    }

    internal companion object {
        const val RATE = 22_050

        /** Each tone swells and fades within a few milliseconds, because it would click otherwise. */
        fun waveOf(tones: List<Pair<Int, Int>>): ShortArray = tones.flatMap { (pitch, millis) ->
            val count = RATE * millis / 1000
            List(count) { index ->
                val edge = min(1f, min(index, count - 1 - index) / (RATE * 0.004f))
                (sin(2 * PI * pitch * index / RATE) * edge * 0.35 * Short.MAX_VALUE).toInt().toShort()
            }
        }.toShortArray()
    }
}
