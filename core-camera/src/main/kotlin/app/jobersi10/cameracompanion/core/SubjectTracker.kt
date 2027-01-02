package app.jobersi10.cameracompanion.core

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
        set(value) {
            if (field == value) return
            field = value
            // Otherwise the subject would seem to have jumped.
            panAxis.forgetSubject()
            tiltAxis.forgetSubject()
            panAxis.roomAhead = 1 - value.x
            panAxis.roomBehind = value.x
            tiltAxis.roomAhead = value.y
            tiltAxis.roomBehind = 1 - value.y
        }

    /** The highest speed used, from 0 to 1. */
    var maxSpeed = 0.6f

    /** From 0 to 1. The highest speed alone makes hardly a difference, because it is seldom reached. */
    var vigour = 1f
        set(value) {
            field = value
            panAxis.vigour = value
            // People move sideways. Up and down is mostly nodding and walking, which should not rock the picture.
            tiltAxis.vigour = value * 0.9f
            panAxis.patience = (1 - value) * 0.4f
            tiltAxis.patience = (1.1f - value) * 0.7f
        }

    /** Keeps an eye on the subject, but lets the gimbal stand still. */
    var isPaused = false

    /** Whoever is followed may be anywhere in the picture. The gimbal only turns when they are about to leave it. */
    var isFree = false

    /** A hand steers the gimbal. It means every movement, so it is followed at full speed, up and down as well, and without waiting. */
    var isSteered = false
        set(value) {
            if (field == value) return
            field = value
            for (axis in listOf(panAxis, tiltAxis)) {
                axis.isDirect = value
                axis.directness = if (axis === tiltAxis) 1.1f else 1f
                axis.forgetSubject()
            }
        }

    private var position: Framing? = null
    private var lastSeenMillis = 0L

    /** Whether the user picked the subject, and whether they have to do so before anything moves again. */
    private var isChosen = false
    private var isWaiting = false
    private var speed = GimbalSpeed.Stop
    private val aim = EyeAim()

    /** The eyes of the subject, or the middle of it, as it was seen last. */
    var aimedAt: Framing? = null
        private set

    /** Faces, given the way the picture is shown. If one belongs to the subject, its eyes are aimed at.
     *  [subjectThen] is where the subject was in the very picture the faces were found in. */
    fun onFaces(faces: List<FocusBox>, nowMillis: Long, subjectThen: FocusBox? = null) {
        (subjectThen ?: subject)?.let { aim.onFaces(faces, it, nowMillis, isExact = subjectThen != null) }
    }

    private val panAxis = DelayedAxis()
    private val tiltAxis = DelayedAxis().apply { fallPatience = FALL_SECONDS; urgent = CLEARLY_MOVED }

    private var lens = 0f

    /** Tells the focal length before anything was measured. DJI's gimbals turn the picture of an APS-C camera about this far. */
    fun onLens(focalLength: Float, isSideways: Boolean = false) {
        if (focalLength == lens) return
        lens = focalLength
        panAxis.expect(focalLength * REACH_PER_MILLIMETRE * if (isSideways) 1.5f else 1f)
        tiltAxis.expect(focalLength * REACH_PER_MILLIMETRE * 3.3f)
    }

    /** The lens was zoomed, so that everything is [factor] times as large as in the picture before. */
    fun onZoom(factor: Float) {
        panAxis.zoomed(factor)
        tiltAxis.zoomed(factor)
        aim.zoomed(factor)
    }

    /** How high the head of the subject is in the picture. 0 if nobody knows. */
    val headHeight get() = aim.faceHeight
    val headWidth get() = aim.faceWidth

    /** How far the subject may sway without the gimbal, depending on how large the head is, and with it on the lens and the distance. */
    private fun giveRoom(found: FocusBox) {
        // Somebody large reaches the edge sooner.
        val width = if (aim.faceWidth > 0f) aim.faceWidth * 2 else found.width
        val height = if (aim.faceHeight > 0f) aim.faceHeight * 1.5f else found.height
        panAxis.freedom = if (isFree && !isSteered) (0.5f - MARGIN - width / 2).coerceIn(LEAST_FREEDOM, MOST_FREEDOM) else 0f
        tiltAxis.freedom = if (isFree && !isSteered) (0.5f - MARGIN - height / 2).coerceIn(LEAST_FREEDOM, MOST_FREEDOM) else 0f
        val share = 1.3f - 0.7f * vigour
        panAxis.room = (if (aim.faceWidth == 0f) ROOM else aim.faceWidth * 0.45f).coerceIn(ROOM, MOST_ROOM) * share
        // A face is nobody's mug on a table. So whoever shows it is followed down without waiting whether they come up again.
        tiltAxis.fallPatience = if (aim.faceHeight > 0f) FALL_SECONDS_WITH_FACE else FALL_SECONDS
        // From so close, leaning forward looks like standing up.
        tiltAxis.urgent = CLEARLY_MOVED + ((aim.faceHeight - RIGHT_IN_FRONT) * 0.8f).coerceIn(0f, 0.14f)
        tiltAxis.room = (if (aim.faceHeight == 0f) ROOM_ABOVE else aim.faceHeight * 0.5f).coerceIn(ROOM_ABOVE, MOST_ROOM_ABOVE) * share
    }

    /** How far everything behind the subject moved since the beginning, given the way the picture is shown. Null if nobody can tell. */
    fun onBackground(moved: Framing?, nowMillis: Long) {
        if (moved == null) {
            panAxis.forgetBackground()
            tiltAxis.forgetBackground()
        } else {
            panAxis.background(moved.x, nowMillis)
            tiltAxis.background(-moved.y, nowMillis)
        }
    }

    /** Whether the subject stands about where it should be, and the gimbal hardly turns. */
    val isCalm get() = max(abs(speed.pan), abs(speed.tilt)) < 0.05f && if (isFree) !panAxis.isFetching && !tiltAxis.isFetching else max(abs(panAxis.distanceNow), abs(tiltAxis.distanceNow)) < 0.12f

    private var movedMillis = 0L

    /** Whether neither the gimbal nor the subject moved for so long that the late picture shows them where they really are. */
    fun isSettled(nowMillis: Long): Boolean {
        val isMoving = max(abs(speed.pan), abs(speed.tilt)) > 0.03f || max(abs(panAxis.ownSpeed), abs(tiltAxis.ownSpeed)) > CALM_SPEED
        if (isMoving || subject == null) movedMillis = nowMillis
        return nowMillis - movedMillis > max(panAxis.delay, tiltAxis.delay) * 1000
    }

    /** Where the subject is by now, although the picture is late. Null while it moves too fast to say. */
    val placeNow: Framing?
        get() = Framing(framing.x + panAxis.distanceNow, framing.y - tiltAxis.distanceNow)
            .takeIf { place ->
                val seen = aimedAt ?: return null
                // While the gimbal is still on its way, a guess would focus beside them.
                max(abs(panAxis.ownSpeed), abs(tiltAxis.ownSpeed)) < CALM_SPEED && distance(seen, place) < SURE_PLACE && place.x in 0.03f..0.97f && place.y in 0.03f..0.97f
            }

    /** What was learned about the gimbal and the lens, for the log. */
    val learned get() = "%.1f/%.2f s %.1f/%.2f s, sure %.1f %.1f".format(java.util.Locale.ROOT, panAxis.reach, panAxis.delay, tiltAxis.reach, tiltAxis.delay, panAxis.trust, tiltAxis.trust)
    /** Which way the gimbal went after losing the subject: 1 to the right, -1 to the left. */
    private var lostSide = 0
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
        aim.forget()
        aimedAt = null
        hasLeft = false
        lostHeight = 0
        lostSide = 0
        panAxis.forgetSubject()
        tiltAxis.forgetSubject()
        velocityX = 0f
        velocityY = 0f
    }

    /** Follows one of the boxes that the camera reports. */
    fun update(boxes: List<FocusBox>, nowMillis: Long): GimbalSpeed {
        if (isWaiting) return GimbalSpeed.Stop
        val found = pick(boxes) ?: return follow(null, nowMillis)
        if (!isFixed(found, nowMillis)) return follow(found, nowMillis)
        // It seemed to walk along with the gimbal, which must not be followed on.
        panAxis.forgetSubject()
        tiltAxis.forgetSubject()
        return follow(null, nowMillis)
    }

    /** Follows a subject found by other means. Null means that it is not visible at the moment. */
    fun follow(found: FocusBox?, nowMillis: Long): GimbalSpeed {
        if (found == null) {
            val missingMillis = nowMillis - lastSeenMillis
            noticeHowTheyLeft()
            val leaving = if (missingMillis <= PURSUE_MILLIS && (lostHeight == 0 || isSideways) && !isFarBehind(nowMillis)) pursuit() else null
            val pursuit = leaving ?: continued(missingMillis)
            if (pursuit != null) {
                speed = GimbalSpeed(panAxis.speedTowards(pursuit.pan, nowMillis), tiltAxis.speedTowards(pursuit.tilt, nowMillis))
                // Only whoever went out of the picture has to be searched. Lost in the middle, they are most likely still there.
                if (leaving != null && leaving.pan != 0f) lostSide = if (leaving.pan > 0) 1 else -1
            } else if (lostSide != 0 && missingMillis in PURSUE_MILLIS..SEARCH_MILLIS) {
                // Not where they went, so back again, slowly enough to be recognised, to a bit beyond where they were lost.
                speed = GimbalSpeed(panAxis.speedTowards(-lostSide * min(maxSpeed, searchSpeed(panAxis)), nowMillis), 0f)
            } else if (lostSide != 0 && missingMillis in SEARCH_MILLIS..RETURN_MILLIS) {
                // On neither side. Whoever comes back mostly does so where they went.
                val left = panAxis.turnedUntil(lastSeenMillis) - panAxis.turnedUntil(nowMillis)
                val most = searchSpeed(panAxis)
                speed = GimbalSpeed(if (abs(left) * panAxis.reach < 0.02f) 0f else panAxis.speedTowards((left * 4).coerceIn(-most, most), nowMillis), 0f)
                subject = null
            } else if (missingMillis >= LOST_MILLIS) {
                // Turning further without seeing anything could swing the camera into something.
                subject = null
                speed = GimbalSpeed.Stop
                // Whatever turns up later is probably something else, so the user has to choose again.
                if (lastSeenMillis != 0L && missingMillis > GIVE_UP_MILLIS) isWaiting = true
            }
            if (lostHeight != 0 && missingMillis <= SEARCH_MILLIS) speed = speed.copy(tilt = afterThem(missingMillis, nowMillis))
            else if (missingMillis in PURSUE_MILLIS..SEARCH_MILLIS) speed = speed.copy(tilt = backDown(nowMillis))
            remember(nowMillis)
            return speed
        }
        wayUp = null
        hasLeft = false
        lostHeight = 0
        updateVelocity(found, nowMillis)
        subject = found
        position = Framing(found.centerX, found.centerY)
        lastSeenMillis = nowMillis
        lostSide = 0
        // Up and down is hardly ever turned enough to learn from, but how it compares to the side is always about the same.
        if (isSteered && panAxis.trust > 0.3f) tiltAxis.keepReach(panAxis.reach * LEAST_TILT..panAxis.reach * MOST_TILT)
        val point = if (isSteered) Framing(found.centerX, found.centerY) else aim.of(found, nowMillis)
        aimedAt = point
        giveRoom(found)
        speed = GimbalSpeed(
            pan = panAxis.speedFor(point.x - framing.x, maxSpeed, nowMillis),
            tilt = tiltAxis.speedFor(framing.y - point.y, maxSpeed, nowMillis),
        )
        remember(nowMillis)
        return speed
    }

    /** Slowly enough to recognise somebody on the way, also through a long lens. */
    private fun searchSpeed(axis: DelayedAxis) = min(if (axis.reach < WIDE) WIDE_SEARCH_SPEED else SEARCH_SPEED, SEARCH_PACE / axis.reach)

    /** With a long lens, the same turn goes much further in the picture, and soon passes somebody who only leaned out of it. */
    private fun isFarBehind(nowMillis: Long) =
        abs(panAxis.turnedUntil(nowMillis) - panAxis.turnedUntil(lastSeenMillis)) * panAxis.reach > PURSUIT_WAY

    /** Whether it was already worked out how the subject was lost, and if so, whether they went up (1) or down (-1) out of the picture. */
    private var hasLeft = false
    private var lostHeight = 0
    private var tiltWay = 0f
    private var isSideways = false

    /** For the log. */
    val lostWay get() = if (lostHeight < 0) " went down," else if (lostHeight > 0) " went up," else ""

    /**
     * Whoever sits down or stands up is out of the picture before the late picture shows it. Only for somebody whose face was seen, because
     * things on a table are taken for people now and then, and have none.
     */
    private fun noticeHowTheyLeft() {
        if (hasLeft || lastSeenMillis == 0L) return
        hasLeft = true
        lostHeight = 0
        val eyes = aimedAt ?: return
        val last = subject ?: return
        if (isSteered || aim.faceHeight == 0f) return
        val next = eyes.y + velocityY * EXIT_SECONDS
        // At a corner of the picture, they went both ways.
        isSideways = abs(velocityX) > abs(velocityY) + 0.2f || last.centerX !in 0.1f..0.9f
        lostHeight = if (next > max(LOW, framing.y + 0.12f)) -1 else if (next < HIGH) 1 else return
        // To where they would be at their place again, and a bit further.
        tiltWay = (abs(eyes.y - framing.y) + BEYOND).coerceAtMost(MOST_WAY)
    }

    /** Looks where they went, waits there for a moment, and returns to the view from before if nobody is there. */
    private fun afterThem(missingMillis: Long, nowMillis: Long): Float {
        // Right in front of the camera, a head touches the edge with every movement, and is missed for a moment without going anywhere.
        if (aim.faceHeight > RIGHT_IN_FRONT && missingMillis < UNSURE_MILLIS) return tiltAxis.speedTowards(0f, nowMillis)
        val goal = if (missingMillis < WAIT_MILLIS) lostHeight * tiltWay / tiltAxis.reach else 0f
        val left = goal - (tiltAxis.turnedUntil(nowMillis) - tiltAxis.turnedUntil(lastSeenMillis - (tiltAxis.delay * 1000).toLong()))
        if (abs(left) * tiltAxis.reach < 0.02f) return 0f
        val limit = if (missingMillis < WAIT_MILLIS) min(maxSpeed, AFTER_PACE / tiltAxis.reach) else min(maxSpeed, searchSpeed(tiltAxis))
        return tiltAxis.speedTowards((left * 4).coerceIn(-limit, limit), nowMillis)
    }

    private var wayUp: Float? = null

    /** Just before somebody is lost, the gimbal often went up after something else. Going back shows more of the room, and them. */
    private fun backDown(nowMillis: Long): Float {
        val before = wayUp ?: tiltAxis.turnedUntil(lastSeenMillis - BEFORE_MILLIS).also { wayUp = it }
        val tooHigh = tiltAxis.turnedUntil(nowMillis) - before
        return if (tooHigh < 0.02f) 0f else -min(min(maxSpeed, searchSpeed(tiltAxis)), tooHigh * 3)
    }

    private fun remember(nowMillis: Long) {
        if (isPaused) speed = GimbalSpeed.Stop
        panAxis.order(speed.pan, nowMillis)
        tiltAxis.order(speed.tilt, nowMillis)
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

    /** Somebody who was walking when they were lost walks on, so the gimbal glides on with them and comes to rest. */
    private fun continued(missingMillis: Long): GimbalSpeed? {
        if (missingMillis >= GLIDE_MILLIS) return null
        val limit = min(maxSpeed, PURSUIT_SPEED) * (1 - missingMillis / GLIDE_MILLIS.toFloat())
        val pan = panAxis.walkSpeed.coerceIn(-limit, limit)
        // Up or down, they mostly only seemed to go, and the gimbal would end at the floor.
        return GimbalSpeed(pan, 0f).takeIf { pan != 0f }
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
        // Nobody leaves upwards. Turning up or down without seeing anybody only ended at the ceiling or the floor.
        // A subject that fills the picture touches the edge without leaving.
        if (last.width > 0.7f || pan == 0f) return null
        // Whoever just stepped out stands right beside the picture, and turning quickly would pass them by.
        // The picture is late, so whatever is too quick for the lens swings back once they are seen again.
        val isWide = panAxis.reach < WIDE
        val most = min(if (isWide) WIDE_PURSUIT_SPEED else PURSUIT_SPEED, max(PURSUIT_PACE / panAxis.reach, abs(panAxis.walkSpeed)))
        // Through a wide lens, the same turn moves the picture so little that the chosen speed would never catch up.
        val pace = min(if (isWide) max(maxSpeed, WIDE_PURSUIT_SPEED) else maxSpeed, min(most, max(abs(panAxis.walkSpeed), abs(velocityX) / panAxis.reach) + if (isWide) PURSUIT_PACE else STEP_OUT_SPEED))
        return GimbalSpeed(pan * pace, 0f)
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

    private fun distance(a: Framing, b: Framing) = hypot(a.x - b.x, a.y - b.y)
    private fun distance(box: FocusBox, to: Framing) = hypot(box.centerX - to.x, box.centerY - to.y)

    private fun contains(box: FocusBox, point: Framing) =
        abs(box.centerX - point.x) <= box.width / 2 && abs(box.centerY - point.y) <= box.height / 2

    private companion object {
        const val EXIT_SECONDS = 0.2f

        /** Nodding and talking stay below this. */
        const val CLEARLY_MOVED = 0.18f

        /** Eyes this low or high are about to leave the picture. */
        const val LOW = 0.74f
        const val HIGH = 0.14f
        const val BEYOND = 0.25f
        const val MOST_WAY = 0.85f
        const val WAIT_MILLIS = 3_500L

        /** As a part of the height of the picture. */
        const val RIGHT_IN_FRONT = 0.4f
        const val UNSURE_MILLIS = 650L

        /** Pictures a second. */
        const val AFTER_PACE = 1f

        /** Measured 0.036 to 0.045 at 17 mm. A little too high is only slower, too low would swing. */
        const val REACH_PER_MILLIMETRE = 0.05f
        /** On a wide and on a long lens it was 3.3 times as far, measured in heights and widths of the picture. */
        const val LEAST_TILT = 2.6f
        const val MOST_TILT = 4.2f
        /** Longer than it takes to lose somebody who was confused with a thing. */
        const val FALL_SECONDS = 0.7f
        const val FALL_SECONDS_WITH_FACE = 0.1f

        /** As parts of the picture. The picture is late, so there has to be some way left to the edge. */
        const val MARGIN = 0.12f
        const val LEAST_FREEDOM = 0.12f
        const val MOST_FREEDOM = 0.3f
        const val ROOM = 0.06f
        const val MOST_ROOM = 0.1f
        const val ROOM_ABOVE = 0.06f
        const val MOST_ROOM_ABOVE = 0.1f

        /** In pictures. Whoever is not seen by then turned round, and the late picture may show them soon. */
        const val PURSUIT_WAY = 0.8f

        /** Pictures a second. */
        const val PURSUIT_PACE = 0.8f
        const val SEARCH_PACE = 0.45f
        const val CALM_SPEED = 0.15f
        const val SURE_PLACE = 0.06f
        const val SLOW = 0.1f
        const val EDGE = 0.06f
        const val PURSUE_MILLIS = 1_500L
        const val SEARCH_MILLIS = 6_000L
        const val SEARCH_SPEED = 0.2f
        const val RETURN_MILLIS = 11_000L

        /** A lens that shows so much that a full turn for a second moves less than one picture. */
        const val WIDE = 1f
        const val WIDE_SEARCH_SPEED = 0.45f
        const val WIDE_PURSUIT_SPEED = 0.8f
        const val BEFORE_MILLIS = 1_500L
        const val PURSUIT_SPEED = 0.5f
        const val STEP_OUT_SPEED = 0.2f
        const val GLIDE_MILLIS = 500L
        const val MAX_JUMP = 0.25f
        const val LOST_MILLIS = 500L
        const val GIVE_UP_MILLIS = 7_000L

        /** Focus spread over this much of the picture is not on one subject. */
        const val BROAD = 0.45f
        const val CLEAR_SPEED = 0.03f
        const val SAME_PLACE = 0.004f
        const val FIXED_MILLIS = 1_000L
    }
}
