package io.github.jobersi10.cameracompanion.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * Steers one axis of a gimbal although every picture is old when it arrives. It remembers what it told the gimbal, and
 * takes off what is under way but not to be seen yet, which is known as a Smith predictor. How far the gimbal turns the
 * picture, which depends on the lens, and how late that shows, is learned while it moves.
 */
internal class DelayedAxis {
    /** Pictures a second at full speed. Beginning too high is only slow, beginning too low would overshoot. */
    var reach = 2f
        private set

    /** In seconds. */
    var delay = 0.7f
        private set

    private class Sample(val time: Float, val distance: Float, val background: Float?)

    private val seen = ArrayDeque<Sample>()

    /** How far everything behind the subject has moved, if that can be told, and when that was. */
    private val behind = ArrayDeque<Sample>()

    /** From 0 to 1, how eagerly it goes after the subject and how quickly it gets up to speed. */
    var vigour = 1f

    /** From 0 to 1, how well reach and delay are known. Whoever knows them well can steer harder without swinging. */
    var trust = 0f
        private set

    /** How far the subject is from its place by now, although the picture does not show it yet. */
    var distanceNow = 0f
        private set

    /** Pictures a second, by itself. */
    val ownSpeed get() = own

    /** [moved] is the way of the background since the beginning, in the same direction as the distance of the subject. */
    fun background(moved: Float, millis: Long) {
        val time = seconds(millis)
        if (behind.isNotEmpty() && time - behind.last().time > GAP) behind.clear()
        behind += Sample(time, moved, moved)
        while (time - behind.first().time > MEMORY) behind.removeFirst()
        if (time - lastFit > 0.5f && behind.size > 40) {
            lastFit = time
            learn(behind, isBackground = true)
        }
    }

    /** What is measured in jumps, because it could not be followed for a moment, is worth nothing. */
    fun forgetBackground() = behind.clear()

    /** When a speed was set, how far everything until then turned at reach 1, and the speed since. */
    private class Order(val time: Float, val turned: Float, val speed: Float)

    private val orders = ArrayDeque<Order>()
    private var own = 0f
    private var since = 0f
    private var lastFit = 0f
    private val speed get() = orders.lastOrNull()?.speed ?: 0f

    /** The speed that keeps up with a subject that walks on as it did. 0 if it was standing. */
    val walkSpeed get() = if (abs(own) < WALKING) 0f else own.coerceIn(-1.2f, 1.2f) / reach

    /** Forgets the subject, but not the gimbal, which may still be turning. */
    fun forgetSubject() {
        seen.clear()
        own = 0f
    }

    private var zeroMillis = -1L

    /** Since it was first used. Phones count from when they were switched on, which is too coarse for a Float after some days. */
    private fun seconds(millis: Long): Float {
        if (zeroMillis < 0) zeroMillis = millis
        return (millis - zeroMillis) / 1000f
    }

    /** What was told to the gimbal, also when it was not worked out here. */
    fun order(speed: Float, millis: Long) {
        val time = seconds(millis)
        orders += Order(time, turned(time), speed)
        while (orders.size > 2 && time - orders.first().time > MEMORY + LONGEST_DELAY + 1) orders.removeFirst()
    }

    /** How far it was told to turn until then, in seconds at full speed. */
    fun turnedUntil(millis: Long) = turned(seconds(millis))

    private fun turned(time: Float): Float {
        val index = orders.indexOfLast { it.time <= time }
        if (index < 0) return orders.firstOrNull()?.turned ?: 0f
        return orders[index].run { turned + (time - this.time) * speed }
    }

    /** [distance] is how far the subject was from its place when the picture was made. Returns the speed that brings it there. */
    fun speedFor(distance: Float, limit: Float, millis: Long): Float {
        val time = seconds(millis)
        if (seen.isNotEmpty() && time - seen.last().time > GAP) forgetSubject()
        if (seen.isEmpty()) since = time
        seen += Sample(time, distance, behind.lastOrNull()?.takeIf { it.time == time }?.distance)
        while (time - seen.first().time > MEMORY) seen.removeFirst()
        val before = seen.getOrNull(seen.size - 1 - WINDOW)
        if (before != null && time > before.time) {
            // What the picture moved although the gimbal did not cause it, was the subject itself.
            val span = time - before.time
            val behindNow = seen.last().background
            val turnedAway = if (behindNow != null && before.background != null) before.background - behindNow
            else reach * (turned(time - delay) - turned(before.time - delay))
            val moved = (distance - before.distance + turnedAway) / span
            own += (moved - own) * min(1f, 3.5f * (time - seen[seen.size - 2].time))
        }
        if (time - lastFit > 0.5f && seen.size > 40) {
            lastFit = time
            trust *= 0.9f
            if (trust < 0.4f) learn(seen, isBackground = false)
        }
        val walk = if (abs(own) < STANDING) 0f else own.coerceIn(-1.2f, 1.2f)
        val now = distance - reach * (turned(time) - turned(time - delay)) + walk * delay * 0.6f
        distanceNow = now
        val error = max(0f, abs(now) - DEAD_ZONE) * sign(now)
        // Whoever was just found again is approached softly, in case it was somebody else.
        val calm = limit * (0.35f + 0.65f * ((time - since) / SOFT_START).coerceIn(0f, 1f))
        val wanted = ((error * (FORCE + trust * MORE_FORCE) * vigour + walk * WALK_SHARE) / reach).coerceIn(-calm, calm)
        val passed = (time - (orders.lastOrNull()?.time ?: (time - 0.033f))).coerceIn(0.005f, 0.1f)
        val isBraking = abs(wanted) < abs(speed) || wanted * speed < 0
        val step = passed * if (isBraking) BRAKING else SPEEDING_UP * vigour
        return speed + (wanted - speed).coerceIn(-step, step)
    }

    /** Looks for the delay at which the turning explains best how the picture moved. */
    private fun learn(seen: List<Sample>, isBackground: Boolean) {
        var best = 0f
        var bestReach = 0f
        var bestDelay = 0f
        val pairs = (WINDOW until seen.size).map { seen[it - WINDOW] to seen[it] }.filter { (from, to) -> to.time - from.time in 0.03f..0.5f }
        if (pairs.size < 30) return
        val moves = pairs.map { (from, to) -> (to.distance - from.distance) / (to.time - from.time) }
        val meanMove = moves.average().toFloat()
        for (step in 0..26) {
            val late = SHORTEST_DELAY + step * (LONGEST_DELAY - SHORTEST_DELAY) / 26
            val turns = pairs.map { (from, to) -> (turned(to.time - late) - turned(from.time - late)) / (to.time - from.time) }
            val meanTurn = turns.average().toFloat()
            var turnsSquared = 0f
            var movesSquared = 0f
            var both = 0f
            for (i in turns.indices) {
                turnsSquared += (turns[i] - meanTurn) * (turns[i] - meanTurn)
                movesSquared += (moves[i] - meanMove) * (moves[i] - meanMove)
                both += (turns[i] - meanTurn) * (moves[i] - meanMove)
            }
            // Without much turning there is nothing to learn from.
            if (turnsSquared / turns.size < (if (isBackground) 0.001f else 0.004f) || movesSquared == 0f) continue
            val fit = -both / sqrt(turnsSquared * movesSquared)
            if (fit > best) {
                best = fit
                // Somebody who moves quickly looks like a stronger or weaker gimbal. What was known before keeps its weight.
                val prior = if (isBackground) TRUST / 10 else TRUST
                bestReach = (-both + reach * prior * turns.size) / (turnsSquared + prior * turns.size)
                bestDelay = late
            }
        }
        if (best < if (isBackground) 0.8f else 0.7f) return
        if (isBackground) trust += ((best - 0.8f) * 6 - trust).coerceIn(-0.3f, 0.3f)
        trust = trust.coerceIn(0f, 1f)
        // A subject that moves by itself makes the gimbal look weaker than it is, which must not make it swing.
        reach += (bestReach.coerceIn(if (isBackground) LEAST_REACH / 4 else LEAST_REACH, MOST_REACH) - reach) * 0.4f
        delay += (bestDelay - delay) * if (isBackground) 0.4f else 0.2f
    }

    private companion object {
        /** Seconds of the past that are learned from. */
        const val MEMORY = 5f
        const val GAP = 0.4f
        const val SOFT_START = 0.8f

        /** So many pictures lie between two places that are compared, because neighbours differ mostly by chance. */
        const val WINDOW = 4
        const val SHORTEST_DELAY = 0.2f
        const val LONGEST_DELAY = 1.24f
        const val LEAST_REACH = 1.6f
        const val MOST_REACH = 12f
        const val TRUST = 0.006f
        const val WALKING = 0.12f
        const val FORCE = 1.8f

        /** With more, it swings when the delay is suddenly 0.2 seconds shorter than what was learned. */
        const val MORE_FORCE = 0.6f
        const val DEAD_ZONE = 0.05f

        /** How much of the subject's own speed is added. More follows quicker, but makes somebody who sways look as if on a swing. */
        const val WALK_SHARE = 0.3f
        const val STANDING = 0.05f

        /** Per second. */
        const val SPEEDING_UP = 2.5f
        const val BRAKING = 4f
    }
}
