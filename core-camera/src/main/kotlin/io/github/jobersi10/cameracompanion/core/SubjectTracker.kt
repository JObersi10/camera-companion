package io.github.jobersi10.cameracompanion.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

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
    private val across = Distance()
    private val down = Distance()
    private val panForce = Force()
    private val tiltForce = Force()

    /** How much of its force the gimbal uses for pan and tilt, from 0 to 1. Less than 1 means that it had begun to swing. */
    val force get() = panForce.value to tiltForce.value
    private var velocityX = 0f
    private var velocityY = 0f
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
        velocityX = 0f
        velocityY = 0f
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
            val pursuit = if (missingMillis <= PURSUE_MILLIS) pursuit() else null
            if (pursuit != null) {
                speed = pursuit
            } else if (missingMillis > LOST_MILLIS) {
                // Turning further without seeing anything could swing the camera into something.
                subject = null
                speed = GimbalSpeed.Stop
                // Whatever turns up later is probably something else, so the user has to choose again.
                if (lastSeenMillis != 0L && missingMillis > GIVE_UP_MILLIS) isWaiting = true
            }
            return speed
        }
        updateVelocity(found, nowMillis)
        subject = found
        position = Framing(found.centerX, found.centerY)
        lastSeenMillis = nowMillis
        // Aiming at where the subject will be makes up for the delay of the picture.
        speed = GimbalSpeed(
            pan = approach(speed.pan, speedFor(found.centerX - framing.x, velocityX, across.urgency(found.centerX - framing.x, nowMillis), panForce.update(found.centerX - framing.x, nowMillis))),
            tilt = approach(speed.tilt, speedFor(framing.y - found.centerY, -velocityY, down.urgency(framing.y - found.centerY, nowMillis), tiltForce.update(framing.y - found.centerY, nowMillis))),
        )
        return speed
    }

    private fun updateVelocity(found: FocusBox, nowMillis: Long) {
        val last = subject
        val seconds = (nowMillis - lastSeenMillis) / 1000f
        if (last == null || seconds !in 0.01f..0.5f) {
            velocityX = 0f
            velocityY = 0f
            return
        }
        velocityX = velocityX * 0.6f + (found.centerX - last.centerX) / seconds * 0.4f
        velocityY = velocityY * 0.6f + (found.centerY - last.centerY) / seconds * 0.4f
    }

    /** A subject that left over the edge is probably just outside, so keep turning that way for a moment. */
    private fun pursuit(): GimbalSpeed? {
        val last = subject ?: return null
        fun direction(center: Float, size: Float, velocity: Float): Float {
            // Something quick can be gone before it was ever seen at the edge.
            val next = center + velocity * EXIT_SECONDS
            return when {
                next + size / 2 > 1 - EDGE && velocity > -SLOW -> 1f
                next - size / 2 < EDGE && velocity < SLOW -> -1f
                else -> 0f
            }
        }
        val pan = direction(last.centerX, last.width, velocityX)
        val tilt = -direction(last.centerY, last.height, velocityY)
        // A subject that fills the picture touches the edge without leaving.
        if (last.width > 0.7f || last.height > 0.8f && pan == 0f || pan == 0f && tilt == 0f) return null
        val pace = min(min(1f, maxSpeed * (1 + HURRY)), PURSUIT_SPEED + max(abs(velocityX), abs(velocityY)) * 0.3f)
        return GimbalSpeed(pan * pace, if (last.height > 0.8f) 0f else tilt * pace)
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
    private fun speedFor(distance: Float, velocity: Float, urgency: Float, force: Float): Float {
        val error = if (abs(distance) <= DEAD_ZONE && abs(velocity) < SLOW) 0f else distance + velocity * LOOK_AHEAD_SECONDS
        val beyond = abs(error) - DEAD_ZONE
        if (beyond <= 0) return 0f
        // The chosen speed is for calm movements. Before losing the subject, the gimbal may go faster.
        val hurry = 1 + urgency * HURRY * force
        return (beyond * GAIN * hurry * force).coerceAtMost(min(1f, maxSpeed * hurry) * force) * if (error > 0) 1 else -1
    }

    /** Knows for how long the subject has been far off on the same side, which means the gimbal is too slow for it. */
    private class Distance {
        private var side = 0
        private var sinceMillis = 0L

        /** From 0 when all is calm to 1 when it is time to hurry. */
        fun urgency(distance: Float, nowMillis: Long): Float {
            val now = if (distance > FAR) 1 else if (distance < -FAR) -1 else 0
            if (now != side) {
                side = now
                sinceMillis = nowMillis
            }
            return if (now == 0) 0f else ((nowMillis - sinceMillis - PATIENCE_MILLIS).toFloat() / HURRY_MILLIS).coerceIn(0f, 1f)
        }
    }

    /**
     * Notices when the gimbal swings around its aim, and takes back its force until that stops. With a long lens, or when
     * the picture arrives late, the same turn is much too large. It stays that way for the next subject, because the lens does too.
     */
    private class Force {
        var value = 1f
            private set
        private var side = 0
        private var lastMillis = 0L
        private val changes = ArrayDeque<Long>()

        fun update(distance: Float, nowMillis: Long): Float {
            if (lastMillis != 0L) value = min(1f, value + (nowMillis - lastMillis).coerceIn(0, 1_000) / 1000f * RECOVERY)
            lastMillis = nowMillis
            val now = if (distance > SWING_SIZE) 1 else if (distance < -SWING_SIZE) -1 else side
            if (now != side) {
                if (side != 0) changes += nowMillis
                side = now
            }
            while (changes.isNotEmpty() && nowMillis - changes.first() > SWING_MILLIS) changes.removeFirst()
            if (changes.size >= SWINGS) {
                value = max(LEAST_FORCE, value * 0.6f)
                changes.clear()
            }
            return value
        }
    }

    /** Speeds up gently for a smooth picture, but brakes at once. */
    private fun approach(from: Float, to: Float): Float {
        val isBraking = to == 0f || from * to < 0 || abs(to) < abs(from)
        return if (isBraking) to else from + (to - from).coerceIn(-MAX_STEP, MAX_STEP)
    }

    private companion object {
        const val DEAD_ZONE = 0.04f
        /** Tried against a simulated gimbal that is seen up to a quarter of a second late. More makes it swing. */
        const val GAIN = 1.8f
        const val MAX_STEP = 0.2f
        const val SWING_MILLIS = 5_000L
        const val SWINGS = 3
        const val SWING_SIZE = 0.07f
        const val LEAST_FORCE = 0.08f

        /** Per second. */
        const val RECOVERY = 0.004f
        const val HURRY = 0.7f
        const val FAR = 0.2f
        const val PATIENCE_MILLIS = 100L
        const val HURRY_MILLIS = 200L
        const val EXIT_SECONDS = 0.2f
        const val LOOK_AHEAD_SECONDS = 0.15f
        const val SLOW = 0.1f
        const val EDGE = 0.06f
        const val PURSUE_MILLIS = 1_500L
        const val PURSUIT_SPEED = 0.5f
        const val MAX_JUMP = 0.25f
        const val LOST_MILLIS = 500L
        const val GIVE_UP_MILLIS = 3_000L

        /** Focus spread over this much of the picture is not on one subject. */
        const val BROAD = 0.45f
        const val CLEAR_SPEED = 0.1f
        const val SAME_PLACE = 0.004f
        const val FIXED_MILLIS = 1_000L
    }
}
