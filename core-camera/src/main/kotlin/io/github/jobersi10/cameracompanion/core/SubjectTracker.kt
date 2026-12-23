package io.github.jobersi10.cameracompanion.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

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

    /** Whether the user picked the subject, and whether they have to do so before anything moves again. */
    private var isChosen = false
    private var isWaiting = false
    private var speed = GimbalSpeed.Stop
    private var still: Framing? = null
        set(value) {
            field = value
            isStillPlaceFixed = false
        }
    private var stillSinceMillis = 0L
    private var isStillPlaceFixed = false

    /** The box being followed, for showing it to the user. */
    var subject: FocusBox? = null
        private set

    /** Follows whatever is at this place, instead of what the camera prefers. */
    fun choose(x: Float, y: Float) {
        reset()
        position = Framing(x, y)
        isChosen = true
    }

    fun reset() {
        position = null
        subject = null
        still = null
        isChosen = false
        isWaiting = false
        lastSeenMillis = 0
        speed = GimbalSpeed.Stop
    }

    /** Follows one of the boxes that the camera reports. */
    fun update(boxes: List<FocusBox>, nowMillis: Long): GimbalSpeed {
        if (isWaiting) return GimbalSpeed.Stop
        return follow(pick(boxes)?.takeUnless { isFixed(it, nowMillis) }, nowMillis)
    }

    /** Follows a subject found by other means. Null means that it is not visible at the moment. */
    fun follow(found: FocusBox?, nowMillis: Long): GimbalSpeed {
        if (found == null) {
            val missingMillis = nowMillis - lastSeenMillis
            if (missingMillis > LOST_MILLIS) {
                // Never search for a lost subject: turning blindly could swing the camera into something.
                subject = null
                speed = GimbalSpeed.Stop
                // Whatever turns up later is probably something else, so the user has to choose again.
                if (lastSeenMillis != 0L && missingMillis > GIVE_UP_MILLIS) isWaiting = true
            }
            return speed
        }
        subject = found
        position = Framing(found.centerX, found.centerY)
        lastSeenMillis = nowMillis
        speed = GimbalSpeed(
            pan = approach(speed.pan, speedFor(found.centerX - framing.x)),
            tilt = approach(speed.tilt, speedFor(framing.y - found.centerY)),
        )
        return speed
    }

    /** What the camera tracks itself is the most reliable, then faces, then where it found focus. */
    private fun pick(boxes: List<FocusBox>): FocusBox? {
        val last = position
        // A box around the last place counts. Otherwise the subject may have moved a little.
        val near = if (last == null) boxes else boxes.filter { distance(it, last) < MAX_JUMP || contains(it, last) }
        fun closest(kind: BoxKind) = near.filter { it.kind == kind }
            .minByOrNull { (if (last == null) 0f else distance(it, last)) + if (it.isFocused) 0f else 0.05f }
        // Where the camera happens to focus says nothing about a subject, unless the user pointed at it.
        return closest(BoxKind.Tracking) ?: closest(BoxKind.Face)
            ?: if (isChosen) around(near.filter { it.kind == BoxKind.FocusPoint && it.isFocused }) else null
    }

    /** Cameras often report many small points on one subject. Following them all is steadier than hopping between them. */
    private fun around(points: List<FocusBox>): FocusBox? {
        if (points.isEmpty()) return null
        val left = points.minOf { it.centerX - it.width / 2 }
        val right = points.maxOf { it.centerX + it.width / 2 }
        val top = points.minOf { it.centerY - it.height / 2 }
        val bottom = points.maxOf { it.centerY + it.height / 2 }
        if (right - left > BROAD || bottom - top > BROAD) return null
        return FocusBox(
            BoxKind.FocusPoint, true,
            points.map { it.centerX }.average().toFloat(), points.map { it.centerY }.average().toFloat(),
            right - left, bottom - top,
        )
    }

    /**
     * A focus point may belong to the picture instead of the subject. Turning never brings such a point
     * closer, so the gimbal would turn forever. It gives itself away by not moving at all meanwhile.
     */
    private fun isFixed(box: FocusBox, nowMillis: Long): Boolean {
        if (box.kind != BoxKind.FocusPoint) {
            still = null
            return false
        }
        val start = still
        val isTurning = max(abs(speed.pan), abs(speed.tilt)) >= CLEAR_SPEED
        if (start == null || distance(box, start) > SAME_PLACE) {
            still = Framing(box.centerX, box.centerY)
            stillSinceMillis = nowMillis
            return false
        }
        if (isStillPlaceFixed) return true
        if (!isTurning) stillSinceMillis = nowMillis
        isStillPlaceFixed = nowMillis - stillSinceMillis > FIXED_MILLIS
        return isStillPlaceFixed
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
        const val GIVE_UP_MILLIS = 3_000L

        /** Focus spread over this much of the picture is not on one subject. */
        const val BROAD = 0.45f
        const val CLEAR_SPEED = 0.1f
        const val SAME_PLACE = 0.004f
        const val FIXED_MILLIS = 1_000L
    }
}
