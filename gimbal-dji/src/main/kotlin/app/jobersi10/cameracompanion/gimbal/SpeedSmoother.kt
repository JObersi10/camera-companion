package app.jobersi10.cameracompanion.gimbal

import kotlin.math.abs
import kotlin.math.exp

/**
 * Rounds off every change of speed, so that the motors neither jerk when they start nor when they stop. Speeds arrive in
 * jumps, from a finger on a stick or with every picture, but a heavy camera should not feel that.
 */
internal class SpeedSmoother {
    private class Axis {
        private var between = 0f
        var speed = 0f
            private set

        /** Two after each other, so that not only the speed but also its change begins softly. */
        fun step(wanted: Float, share: Float) {
            between += (wanted - between) * share
            speed += (between - speed) * share
            if (wanted == 0f && abs(speed) < STILL && abs(between) < STILL) stop()
        }

        fun stop() {
            between = 0f
            speed = 0f
        }
    }

    private val panAxis = Axis()
    private val tiltAxis = Axis()
    val pan get() = panAxis.speed
    val tilt get() = tiltAxis.speed
    val isMoving get() = pan != 0f || tilt != 0f

    fun step(pan: Float, tilt: Float, millis: Long) {
        val share = 1 - exp(-millis / SOFTNESS_MILLIS)
        panAxis.step(pan, share)
        tiltAxis.step(tilt, share)
    }

    fun stop() {
        panAxis.stop()
        tiltAxis.stop()
    }

    private companion object {
        /** Longer is softer, but the gimbal then answers later. Following learns how late it is by itself. */
        const val SOFTNESS_MILLIS = 65f
        const val STILL = 0.004f
    }
}
