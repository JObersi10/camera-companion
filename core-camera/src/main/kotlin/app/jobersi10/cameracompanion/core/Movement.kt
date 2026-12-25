package app.jobersi10.cameracompanion.core

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sign
import kotlinx.coroutines.delay

/** Where the gimbal pointed, [atMillis] after the movement began. Pan goes on beyond 180 degrees instead of jumping back. */
data class MovementPoint(val atMillis: Long, val angles: GimbalAngles)

/** A recorded way of the gimbal, with its own timing. */
data class Movement(val id: String, val name: String, val points: List<MovementPoint>) {
    val seconds get() = (points.lastOrNull()?.atMillis ?: 0) / 1000f

    /** The shortest time it can be done in without being too fast for the gimbal. */
    val leastSeconds: Float
        get() = max(1f, seconds * points.zipWithNext { from, to -> max(abs(to.angles.pan - from.angles.pan), abs(to.angles.tilt - from.angles.tilt)) * 1000f / max(1, to.atMillis - from.atMillis) }.maxOrNull().let { it ?: 0f } / BRISK)

    fun backwards() = copy(points = points.reversed().map { it.copy(atMillis = points.last().atMillis - it.atMillis) })

    /** Runs smoothly through all points, and never beyond them. */
    fun at(millis: Float): GimbalAngles {
        val next = points.indexOfFirst { it.atMillis > millis }
        if (next <= 0) return (if (next == 0) points.first() else points.last()).angles
        return GimbalAngles(between(next - 1, millis) { it.pan }, between(next - 1, millis) { it.tilt }, between(next - 1, millis) { it.roll })
    }

    private fun slope(from: Int, axis: (GimbalAngles) -> Float) = (axis(points[from + 1].angles) - axis(points[from].angles)) / max(1, points[from + 1].atMillis - points[from].atMillis)

    /** How fast it is at a point. Zero where it turns back or rests, so that nothing swings too far. */
    private fun speedAt(index: Int, axis: (GimbalAngles) -> Float): Float {
        if (index == 0 || index == points.lastIndex) return 0f
        val before = slope(index - 1, axis)
        val after = slope(index, axis)
        return if (before * after <= 0) 0f else 2 * before * after / (before + after)
    }

    private fun between(from: Int, millis: Float, axis: (GimbalAngles) -> Float): Float {
        val span = (points[from + 1].atMillis - points[from].atMillis).toFloat()
        val t = (millis - points[from].atMillis) / span
        val rest = 1 - t
        return axis(points[from].angles) * (1 + 2 * t) * rest * rest + axis(points[from + 1].angles) * t * t * (3 - 2 * t) +
            speedAt(from, axis) * span * t * rest * rest - speedAt(from + 1, axis) * span * t * t * rest
    }

    private companion object {
        /** Degrees per second. A little less than the gimbal can do, so that it can still catch up. */
        const val BRISK = 26f
    }
}

/** Collects where the gimbal points while somebody moves it. It says so only once a second, which is enough for a smooth way. */
class MovementRecorder {
    private val points = mutableListOf<MovementPoint>()
    private var began = 0L

    /** Call it often. [angles] is what the gimbal said last. Returns false once nothing more fits. */
    fun add(angles: GimbalAngles, now: Long): Boolean {
        val last = points.lastOrNull()
        if (last == null) began = now
        val at = now - began
        if (last == null) points += MovementPoint(0, angles)
        else {
            val unwound = angles.copy(pan = last.angles.pan + turnBetween(last.angles.pan, angles.pan))
            if (at - last.atMillis >= REST_MILLIS || unwound != last.angles && at - last.atMillis >= LEAST_MILLIS) points += MovementPoint(at, unwound)
        }
        return at < MOST_MILLIS
    }

    /** Without the time at both ends when nothing moved. Null if nothing moved at all. */
    fun finish(): List<MovementPoint>? {
        fun MovementPoint.isAway(other: MovementPoint) = abs(angles.pan - other.angles.pan) > STILL || abs(angles.tilt - other.angles.tilt) > STILL || abs(angles.roll - other.angles.roll) > STILL
        val first = points.indexOfFirst { it.isAway(points.first()) }
        if (first < 0) return null
        val last = points.indexOfLast { it.isAway(points.last()) }
        val kept = points.subList(max(0, first - 1), minOf(points.size, last + 2))
        return kept.map { it.copy(atMillis = it.atMillis - kept.first().atMillis) }.takeIf { it.size > 1 }
    }

    private companion object {
        const val REST_MILLIS = 1_000L
        const val LEAST_MILLIS = 250L
        const val MOST_MILLIS = 5 * 60_000L

        /** Degrees that a gimbal may wander while it rests. */
        const val STILL = 0.6f
    }
}

/** The shorter way round from one direction to the other, in degrees. */
fun turnBetween(from: Float, to: Float): Float = (to - from + 180).mod(360f) - 180

/**
 * Finds the speed that brings the gimbal along a moving target. The gimbal says only once a second where it points, so in
 * between this reckons it from the speeds it was given.
 */
class AngleChaser {
    private var reckoned: GimbalAngles? = null
    private var heard: GimbalAngles? = null
    private val past = ArrayDeque<Pair<Long, GimbalAngles>>()
    private var speed = 0f to 0f
    private var lastMillis = 0L

    /** What to give to [Gimbal.lean] beside the speeds. */
    var lean = 0f
        private set

    /** [reported] is what the gimbal said last, [target] where it should be now, [pace] how fast the target moves in degrees a second. */
    fun speed(reported: GimbalAngles, target: GimbalAngles, pace: GimbalAngles, now: Long): Pair<Float, Float> {
        val seconds = ((now - lastMillis) / 1000f).coerceIn(0f, 0.3f)
        lastMillis = now
        var here = reckoned?.let { GimbalAngles(it.pan + speed.first * FULL_PAN * seconds, it.tilt + speed.second * FULL_TILT * seconds, it.roll + lean * FULL_LEAN * seconds) } ?: reported
        // The very object tells whether this is news. Resting, the gimbal may say the same numbers again.
        if (heard !== reported) {
            // The news is a little old when it arrives, so it is held against where the gimbal was thought to be back then.
            val then = past.firstOrNull { it.first >= now - NEWS_MILLIS }?.second ?: here
            if (heard != null) here = GimbalAngles(here.pan + turnBetween(then.pan, reported.pan) * TRUST, here.tilt + (reported.tilt - then.tilt) * TRUST, here.roll + (reported.roll - then.roll) * TRUST)
            heard = reported
        }
        reckoned = here
        past.addLast(now to here)
        if (past.size > PAST) past.removeFirst()
        val pan = turnBetween(here.pan, target.pan)
        val tilt = target.tilt - here.tilt
        fun drive(away: Float, pace: Float, full: Float) = if (abs(away) < CLOSE && pace == 0f) 0f else ((pace + away * EAGER).coerceIn(-MOST, MOST) / full).coerceIn(-1f, 1f)
        lean = drive(target.roll - here.roll, pace.roll, FULL_LEAN)
        return (drive(pan, pace.pan, FULL_PAN) to drive(tilt, pace.tilt, FULL_TILT)).also { speed = it }
    }

    private companion object {
        /** Degrees per second at full speed, as measured on an RS 4 Mini. Taken for too little, the gimbal swings to and fro. */
        const val FULL_PAN = 53f
        const val FULL_TILT = 101f
        const val FULL_LEAN = 26f

        /** Nobody turns a camera faster than this on purpose. */
        const val MOST = 53f
        const val NEWS_MILLIS = 250L
        const val PAST = 20
        const val TRUST = 0.5f
        const val EAGER = 1.5f
        const val CLOSE = 0.3f
    }
}

/** Repeats [movement] within [seconds]. Goes to its beginning first, as fast as is safe. Whatever happens, the gimbal stands still afterwards. */
suspend fun Gimbal.play(movement: Movement, seconds: Float, now: () -> Long): StepProblem? {
    val start = movement.points.firstOrNull()?.angles ?: return null
    val straight = start.copy(pan = turnBetween(0f, start.pan))
    val way = secondsFor(report.value.angles, Waypoint(straight, moveSeconds = 1))
    var isUnderWay = true
    try {
        goTo(straight, way)
        delay((way * 1000).toLong() + SETTLE_MILLIS)
        isUnderWay = false
        val total = max(seconds, movement.leastSeconds)
        val stretch = movement.seconds / total
        val chaser = AngleChaser()
        val began = now()
        while (true) {
            val at = (now() - began) / 1000f
            if (state.value != GimbalState.Ready || report.value.isAsleep) return StepProblem.NoGimbal
            if (report.value.isStuck) return StepProblem.GimbalStuck
            if (at > total) {
                // The last bit as an exact angle, so that it always ends at the same place.
                move(0f, 0f)
                lean(0f)
                val end = movement.at(movement.seconds * 1000)
                goTo(end.copy(pan = turnBetween(0f, end.pan)), 1f)
                isUnderWay = true
                delay(LAST_MILLIS)
                isUnderWay = false
                return null
            }
            val target = movement.at(at * stretch * 1000)
            val soon = movement.at((at + PACE_SECONDS) * stretch * 1000)
            val pace = GimbalAngles((soon.pan - target.pan) / PACE_SECONDS, (soon.tilt - target.tilt) / PACE_SECONDS, (soon.roll - target.roll) / PACE_SECONDS)
            val (pan, tilt) = chaser.speed(report.value.angles ?: target, target, pace, now())
            move(pan, tilt)
            lean(chaser.lean)
            delay(ROUND_MILLIS)
        }
    } finally {
        // Asking for the present place ends a turn that is under way.
        if (isUnderWay) report.value.angles?.let { goTo(it, 1f) }
        move(0f, 0f)
        lean(0f)
    }
}

private const val SETTLE_MILLIS = 400L
private const val ROUND_MILLIS = 40L
private const val PACE_SECONDS = 0.2f
private const val LAST_MILLIS = 1_100L

/**
 * Where the back of a phone looks, in degrees: right and up are positive, and roll is how far it leans to the right. [rotation] is Android's matrix of three by three.
 * It does not matter whether the phone is held upright or sideways, because only changes of the roll count. Null when it looks so steeply up or down that there
 * is no left and right.
 */
fun aimOf(rotation: FloatArray): GimbalAngles? {
    val up = -rotation[8]
    if (abs(up) > STEEP) return null
    val east = -rotation[2]
    val north = -rotation[5]
    val flat = hypot(east, north)
    // How the upper edge of the phone lies between level and straight up, seen along the way that its back looks.
    val level = (rotation[0] * north - rotation[3] * east) / flat
    val rise = rotation[6] * flat - (rotation[0] * east + rotation[3] * north) * up / flat
    return GimbalAngles(
        Math.toDegrees(atan2(east, north).toDouble()).toFloat(), Math.toDegrees(asin(up).toDouble()).toFloat(), Math.toDegrees(atan2(-rise, level).toDouble()).toFloat(),
    )
}

private const val STEEP = 0.97f

/** Turns the movements of a phone into places for the gimbal. If it [leans], the picture leans with the phone. */
class PhoneAim(private val strength: Float, private val leans: Boolean = false, private val smoothing: Float = 0.35f) {
    private var phone: GimbalAngles? = null
    private var target: GimbalAngles? = null
    private var smooth: GimbalAngles? = null
    private var lastMillis = 0L
    private var leaned = 0f
    private var level = 0f

    /** Degrees per second. */
    var pace = GimbalAngles(0f, 0f)
        private set

    /** After this, the gimbal goes on from where it is, however the phone is held by then. */
    fun letGo() {
        phone = null
        target = null
        smooth = null
        pace = GimbalAngles(0f, 0f)
    }

    /** Where the gimbal should point when the phone looks to [aim], with [here] as the place that it had when this began. */
    fun follow(aim: GimbalAngles, here: GimbalAngles, now: Long): GimbalAngles {
        val before = phone
        val old = smooth ?: here
        val wanted = target ?: here
        phone = aim
        if (before == null) {
            leaned = 0f
            level = here.roll
        } else if (leans) leaned += turnBetween(before.roll, aim.roll)
        // Nobody holds a phone quite level, and the picture should not be crooked because of that.
        val roll = (level + sign(leaned) * max(0f, abs(leaned) - LEVEL)).coerceIn(-MOST_LEAN, MOST_LEAN)
        val moved = if (before == null) wanted else GimbalAngles(
            wanted.pan + turnBetween(before.pan, aim.pan) * strength, (wanted.tilt + (aim.tilt - before.tilt) * strength).coerceIn(-MOST_TILT, MOST_TILT), roll,
        )
        target = moved
        val new = GimbalAngles(old.pan + (moved.pan - old.pan) * smoothing, old.tilt + (moved.tilt - old.tilt) * smoothing, old.roll + (moved.roll - old.roll) * smoothing)
        val seconds = max(1, now - lastMillis) / 1000f
        pace = if (before == null) GimbalAngles(0f, 0f) else GimbalAngles((new.pan - old.pan) / seconds, (new.tilt - old.tilt) / seconds, (new.roll - old.roll) / seconds)
        lastMillis = now
        smooth = new
        return new
    }

    private companion object {
        /** Steeper, a camera that is not balanced well tips over by itself. */
        const val MOST_TILT = 45f

        /** The gimbal itself ends at 30 degrees. */
        const val MOST_LEAN = 28f
        const val LEVEL = 5f
    }
}
