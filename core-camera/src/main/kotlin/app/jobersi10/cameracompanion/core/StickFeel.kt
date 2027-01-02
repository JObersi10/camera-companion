package app.jobersi10.cameracompanion.core

import kotlin.math.abs
import kotlin.math.exp

/** How a stick moves the gimbal, on the screen or on a controller. The speeds at its edge and the [smoothing] go from 0 to 100. */
data class StickFeel(val pan: Int = 100, val tilt: Int = 100, val roll: Int = 100, val smoothing: Int = 0) {
    /** The speed of all three, if they are the same. */
    val common get() = pan.takeIf { it == tilt && it == roll }

    fun withSpeed(speed: Int) = copy(pan = speed, tilt = speed, roll = speed)
}

/** Lets the gimbal start and come to rest more softly than the finger does. Without smoothing, it does exactly what the finger does. */
class StickGlide {
    var pan = 0f
        private set
    var tilt = 0f
        private set
    var roll = 0f
        private set
    val isMoving get() = pan != 0f || tilt != 0f || roll != 0f

    fun step(wantedPan: Float, wantedTilt: Float, wantedRoll: Float, smoothing: Int, millis: Long) {
        val share = if (smoothing <= 0) 1f else 1 - exp(-millis / (smoothing.coerceAtMost(100) * MILLIS_PER_PERCENT))
        fun next(now: Float, wanted: Float) = (now + (wanted - now) * share).let { if (wanted == 0f && abs(it) < STILL) 0f else it }
        pan = next(pan, wantedPan)
        tilt = next(tilt, wantedTilt)
        roll = next(roll, wantedRoll)
    }

    private companion object {
        /** At 100, two thirds of a change take half a second. */
        const val MILLIS_PER_PERCENT = 5f
        const val STILL = 0.01f
    }
}
