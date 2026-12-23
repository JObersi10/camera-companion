package io.github.jobersi10.cameracompanion.core

import kotlin.math.abs
import kotlin.math.max

/**
 * Notices that somebody centred the gimbal with its own trigger while it was following a subject. It then turns to the
 * middle although nobody told it to, and the subject leaves the picture, so the app steers the other way.
 */
class RecentreWatch {
    private class Sample(val millis: Long, val angles: GimbalAngles, val steered: GimbalSpeed)

    private val samples = ArrayDeque<Sample>()
    private var steeredPan = 0f
    private var steeredTilt = 0f
    private var count = 0

    /** What the app tells the gimbal. */
    fun steer(speed: GimbalSpeed) {
        steeredPan += speed.pan
        steeredTilt += speed.tilt
        count++
    }

    fun reset() {
        samples.clear()
        steeredPan = 0f
        steeredTilt = 0f
        count = 0
    }

    /** Returns true once the gimbal was centred. */
    fun update(angles: GimbalAngles, nowMillis: Long): Boolean {
        val times = max(1, count)
        samples += Sample(nowMillis, angles, GimbalSpeed(steeredPan / times, steeredTilt / times))
        steeredPan = 0f
        steeredTilt = 0f
        count = 0
        while (nowMillis - samples.first().millis > WINDOW_MILLIS) samples.removeFirst()
        if (abs(angles.pan) > CENTRED || abs(angles.tilt) > CENTRED) return false
        val since = samples.drop(1)
        if (since.isEmpty()) return false
        val turnedPan = angles.pan - samples.first().angles.pan
        val turnedTilt = angles.tilt - samples.first().angles.tilt
        val (turned, steered) = if (abs(turnedPan) > abs(turnedTilt)) turnedPan to since.map { it.steered.pan }.average()
        else turnedTilt to since.map { it.steered.tilt }.average()
        if (abs(turned) < FAR) return false
        // If the app steered there itself, the subject just happens to be in the middle.
        return (if (turned > 0) steered else -steered) < SAME_WAY
    }

    private companion object {
        const val WINDOW_MILLIS = 3_500L

        /** Degrees. */
        const val CENTRED = 3f
        const val FAR = 10f
        const val SAME_WAY = 0.03
    }
}
