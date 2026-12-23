package io.github.jobersi10.cameracompanion.core.takes

import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Pictures per second, as cameras note it: in a thousand seconds, so that 29.97 stays exact enough. */
@JvmInline
value class FrameRate(val perThousandSeconds: Int) {
    /** Fractional rates are not 29.97 but 30000 / 1001, which matters after an hour. */
    private val isFractional get() = perThousandSeconds % 1000 != 0

    /** What a second of timecode counts to: 30 for 29.97. */
    val nominal: Int get() = (perThousandSeconds / 1000f).roundToInt().coerceAtLeast(1)
    val numerator: Int get() = if (isFractional) nominal * 1000 else nominal
    val denominator: Int get() = if (isFractional) 1001 else 1
    val label: String get() = if (isFractional) "%.2f".format(java.util.Locale.US, numerator / denominator.toDouble()) else nominal.toString()

    fun framesIn(millis: Long): Long = (millis * numerator / (denominator * 1000.0)).roundToLong()
    fun millisOf(frames: Long): Long = (frames * denominator * 1000.0 / numerator).roundToLong()
}

/**
 * The time that a camera writes into its files, down to the picture. [isDropFrame] means that it leaves out some
 * numbers, though no pictures, to keep up with the clock at 29.97 pictures a second.
 */
data class Timecode(val hours: Int, val minutes: Int, val seconds: Int, val frames: Int, val isDropFrame: Boolean = false) {
    override fun toString() = "%02d:%02d:%02d%s%02d".format(hours, minutes, seconds, if (isDropFrame) ";" else ":", frames)

    /** Pictures since 00:00:00:00, when [perSecond] of them are counted. */
    fun toFrames(perSecond: Int): Long {
        val total = ((hours * 60L + minutes) * 60 + seconds) * perSecond + frames
        if (!isDropFrame) return total
        val allMinutes = hours * 60L + minutes
        return total - dropped(perSecond) * (allMinutes - allMinutes / 10)
    }

    companion object {
        private fun dropped(perSecond: Int) = perSecond / 15

        fun of(frames: Long, perSecond: Int, isDropFrame: Boolean): Timecode {
            val day = if (isDropFrame) Timecode(23, 59, 59, perSecond - 1, true).toFrames(perSecond) + 1 else 86_400L * perSecond
            var count = frames.mod(day)
            if (isDropFrame) {
                val drop = dropped(perSecond)
                val inMinute = perSecond * 60L - drop
                val inTenMinutes = inMinute * 10 + drop
                val rest = count % inTenMinutes
                count += drop * 9 * (count / inTenMinutes) + if (rest > drop) drop * ((rest - drop) / inMinute) else 0
            }
            val seconds = count / perSecond
            return Timecode((seconds / 3600).toInt(), (seconds / 60 % 60).toInt(), (seconds % 60).toInt(), (count % perSecond).toInt(), isDropFrame)
        }

        /** Sony's form: two decimal digits a byte, with the hours lowest and marks in the upper bits of the pictures. */
        fun ofSony(value: Int): Timecode? {
            fun part(shift: Int, mask: Int) = (value shr shift and mask).let { (it shr 4) * 10 + (it and 0xf) }
            val timecode = Timecode(part(0, 0x3f), part(8, 0x7f), part(16, 0x7f), part(24, 0x3f), value shr 30 and 1 == 1)
            return timecode.takeIf { it.hours < 24 && it.minutes < 60 && it.seconds < 60 && it.frames < 60 }
        }
    }
}

/** What a camera says about a finished video. Everything here comes from its files, so it is exact. */
data class ClipDetails(val start: Timecode, val end: Timecode, val rate: FrameRate) {
    /** Timecode counts to 30 at most, also when the video has 60 or 120 pictures a second. */
    val timecodeRate: Int get() = rate.nominal.let { if (it > 30) it / (it / 24).coerceAtLeast(1) else it }.let { if (it == 24 || it == 25 || it == 30) it else 30 }

    val durationMillis: Long
        get() {
            val pictures = (end.toFrames(timecodeRate) - start.toFrames(timecodeRate)).let { if (it < 0) it + 86_400L * timecodeRate else it } + 1
            val isFractional = rate.denominator == 1001
            return (pictures * (if (isFractional) 1001.0 else 1000.0) / timecodeRate).roundToLong()
        }
}
