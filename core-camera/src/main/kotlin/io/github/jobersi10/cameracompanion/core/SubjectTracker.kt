package io.github.jobersi10.cameracompanion.core

import kotlin.math.abs
import kotlin.math.hypot

/** Gimbal speeds from -1 to 1, where right and up are positive. */
data class GimbalSpeed(val pan: Float, val tilt: Float) {
    companion object {
        val Stop = GimbalSpeed(0f, 0f)
    }
}

/** Where the subject should sit, from 0 to 1 across and down the picture. */
data class Framing(val x: Float = 0.5f, val y: Float = 0.5f)

/**
 * Follows one subject through the boxes that the camera reports, and works out how the gimbal has to
 * turn to keep it at the chosen place. Boxes must be given the way the picture is shown, upright.
 */
class SubjectTracker {
    var framing = Framing()

    /** The highest speed used, from 0 to 1. */
    var maxSpeed = 0.6f

    private var position: Framing? = null
    private var lastSeenMillis = 0L
    private var speed = GimbalSpeed.Stop

    /** The box being followed, for showing it to the user. */
    var subject: FocusBox? = null
        private set

    /** Follows whatever is at this place, instead of what the camera prefers. */
    fun choose(x: Float, y: Float) {
        position = Framing(x, y)
        subject = null
        lastSeenMillis = 0
    }

    fun reset() {
        position = null
        subject = null
        lastSeenMillis = 0
        speed = GimbalSpeed.Stop
    }

    fun update(boxes: List<FocusBox>, nowMillis: Long): GimbalSpeed {
        val found = pick(boxes)
        if (found != null) {
            subject = found
            position = Framing(found.centerX, found.centerY)
            lastSeenMillis = nowMillis
        } else if (nowMillis - lastSeenMillis > LOST_MILLIS) {
            // Never search for a lost subject: turning blindly could swing the camera into something.
            subject = null
            if (lastSeenMillis != 0L) position = null
            speed = GimbalSpeed.Stop
            return speed
        } else {
            return speed
        }
        speed = GimbalSpeed(
            pan = approach(speed.pan, speedFor(found.centerX - framing.x)),
            tilt = approach(speed.tilt, speedFor(framing.y - found.centerY)),
        )
        return speed
    }

    private fun pick(boxes: List<FocusBox>): FocusBox? {
        val last = position ?: return boxes.minByOrNull { preference(it) }
        // A box around the last place wins. Otherwise the subject may have moved a little.
        return boxes.filter { distance(it, last) < MAX_JUMP || contains(it, last) }
            .minByOrNull { distance(it, last) + preference(it) * 0.05f }
    }

    /** What the camera tracks itself is the most reliable, then faces, then plain focus points. */
    private fun preference(box: FocusBox): Int = when (box.kind) {
        BoxKind.Tracking -> 0
        BoxKind.Face -> if (box.isFocused) 1 else 2
        BoxKind.FocusPoint -> if (box.isFocused) 3 else 4
    }

    private fun distance(box: FocusBox, to: Framing) = hypot(box.centerX - to.x, box.centerY - to.y)

    private fun contains(box: FocusBox, point: Framing) =
        abs(box.centerX - point.x) <= box.width / 2 && abs(box.centerY - point.y) <= box.height / 2

    /** Small errors are ignored, because constant tiny corrections look worse than a slight offset. */
    private fun speedFor(error: Float): Float {
        val beyond = abs(error) - DEAD_ZONE
        if (beyond <= 0) return 0f
        return (beyond * GAIN).coerceAtMost(maxSpeed) * if (error > 0) 1 else -1
    }

    /** Speeds up gently for a smooth picture, but brakes at once. */
    private fun approach(from: Float, to: Float): Float {
        val isBraking = to == 0f || from * to < 0 || abs(to) < abs(from)
        return if (isBraking) to else from + (to - from).coerceIn(-MAX_STEP, MAX_STEP)
    }

    private companion object {
        const val DEAD_ZONE = 0.04f
        const val GAIN = 1.8f
        const val MAX_STEP = 0.12f
        const val MAX_JUMP = 0.25f
        const val LOST_MILLIS = 700L
    }
}
