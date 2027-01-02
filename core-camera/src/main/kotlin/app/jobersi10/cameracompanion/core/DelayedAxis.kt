package app.jobersi10.cameracompanion.core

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

    /** Keeps what was learned within what is possible. Too low makes it bounce, too high makes it lame. */
    fun keepReach(within: ClosedFloatingPointRange<Float>) {
        reach = reach.coerceIn(within)
    }

    /** In seconds. */
    var delay = 0.7f
        private set

    private class Sample(val time: Float, val distance: Float, val background: Float?)

    private val seen = ArrayDeque<Sample>()

    /** How far everything behind the subject has moved, if that can be told, and when that was. */
    private val behind = ArrayDeque<Sample>()

    /** From 0 to 1, how eagerly it goes after the subject. The less eager, the softer it also starts and stops. */
    var vigour = 1f

    /** How far it is from the place of the subject to the edges of the picture, in both directions. Close to one, there is less time to react. */
    var roomAhead = 0.5f
    var roomBehind = 0.5f

    /** 1 in the middle of the picture, and less for somebody whose place is closer to the edge that they move to. */
    private fun nearness(away: Float) = ((if (away > 0) roomAhead else roomBehind) / 0.5f).coerceIn(0.4f, 1f)

    /** Goes after every movement at full speed, without room, patience or a soft start. */
    var isDirect = false

    /** How much stronger it does so. There is less room for a hand above and below the middle than beside it. */
    var directness = 1f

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

    /** What the background showed the last times. A single one is off now and then, but not most of them. */
    private val measured = ArrayDeque<Pair<Float, Float>>()

    /** Begins with what is usual for such a lens, instead of slowly finding out. Only while nothing was measured yet. */
    fun expect(usual: Float) {
        if (measured.isEmpty()) reach = usual.coerceIn(LEAST_REACH / 4, MOST_REACH)
    }
    private val speed get() = orders.lastOrNull()?.speed ?: 0f

    /** The speed that keeps up with a subject that walks on as it did. 0 if it was standing. */
    val walkSpeed get() = if (abs(own) < WALKING) 0f else own.coerceIn(-1.2f, 1.2f) / reach

    /** Forgets the subject, but not the gimbal, which may still be turning. */
    fun forgetSubject() {
        seen.clear()
        own = 0f
        fastest = 0f
        usual = 0f
        isResting = false
        isFetching = false
        lowSince = -1f
    }

    private var zeroMillis = -1L

    /** Since it was first used. Phones count from when they were switched on, which is too coarse for a Float after some days. */
    private fun seconds(millis: Long): Float {
        if (zeroMillis < 0) zeroMillis = millis
        return (millis - zeroMillis) / 1000f
    }

    /**
     * How far the subject may be from its place before the gimbal starts to turn. Whoever talks or sways should not move
     * the picture. Once it turns, it goes all the way to the middle.
     */
    var room = 0f

    /** For how many seconds somebody may be outside of that room. Whoever ducks and comes up again needs no turning at all. */
    var patience = 0f
    private var outsideSince = -1f

    /** From this distance on, nobody waits whether they come back by themselves. */
    var urgent = URGENT

    /**
     * For how many seconds the subject has to stay below its place before it is followed down. Whoever drops within a moment was
     * mostly confused with something on a table, or ducked. 0 follows at once.
     */
    var fallPatience = 0f
    private var lowSince = -1f

    /**
     * How far the subject may be from the middle while the gimbal stands still, for somebody who wants to move freely in the picture.
     * 0 if they belong to one place. Once it turns, it only brings them back to half of that.
     */
    var freedom = 0f

    /** Whether somebody who moves freely went too far, and is brought back. */
    var isFetching = false
        private set
    private var isResting = false

    /** Where the subject is on average. Swaying evens out, but standing beside the middle does not. */
    private var usual = 0f

    /** Since when the subject keeps moving the same way, and how fast it was at most. */
    private var sameWaySince = 0f
    private var fastest = 0f

    /** The lens was zoomed, so that everything in the picture is [factor] times as large, and moves so much further. */
    fun zoomed(factor: Float) {
        reach = (reach * factor).coerceIn(LEAST_REACH / 4, MOST_REACH)
        for (i in measured.indices) measured[i] = measured[i].run { (first * factor).coerceIn(LEAST_REACH / 4, MOST_REACH) to second }
        own *= factor
        fastest *= factor
        usual *= factor
        for (i in seen.indices) seen[i] = seen[i].run { Sample(time, distance * factor, null) }
        behind.clear()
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
        // The gimbal stops by itself when nothing new comes, for example because the pictures do not.
        return orders[index].run { turned + min(time - this.time, HELD) * speed }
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
            // Whoever moves by themselves is a bad measure, so only as long as there is no better one.
            if (trust < 0.4f && measured.size < KNOWN) learn(seen, isBackground = false)
        }
        val passed = if (seen.size < 2) 0f else time - seen[seen.size - 2].time
        val walk = if (abs(own) < STANDING) 0f else own.coerceIn(-1.2f, 1.2f) * sureOfWay(time)
        val still = distance - reach * (turned(time) - turned(time - delay))
        val now = still + walk * delay * 0.6f
        distanceNow = now
        // Swaying looks like the beginning of a walk, so what it would lead to does not count here.
        usual += (still - usual) * min(1f, passed / USUAL_SECONDS)
        if (isDirect) return towards(directly(still), time, SPEEDING_UP * 0.75f)
        if (still > -FALLEN) lowSince = -1f
        // Whoever is followed down already goes on, without stopping again and again.
        else if (lowSince < 0f) lowSince = if (speed < -0.01f) time - fallPatience else time
        if (lowSince >= 0f && time - lowSince < fallPatience) return towards(0f, time, SPEEDING_UP)
        if (abs(still) < room) outsideSince = -1f else if (outsideSince < 0f) outsideSince = time
        // Close to the edge there is no time to wait.
        val isInRoom = outsideSince < 0f || time - outsideSince < patience && abs(still) < urgent * nearness(still)
        if (isResting) isResting = isInRoom && abs(usual) < max(DEAD_ZONE, room * 0.6f)
        else if (abs(now) < DEAD_ZONE && abs(own) < WALKING) {
            isResting = true
            usual = still
        }
        if (freedom > 0f) {
            if (max(abs(now), abs(still)) > freedom) isFetching = true else if (abs(now) < freedom / 2) isFetching = false
            if (!isFetching) return towards(0f, time, SPEEDING_UP)
        }
        val error = if (freedom > 0f) max(0f, abs(now) - freedom * 0.4f) * sign(now) else if (isResting) 0f else max(0f, abs(now) - CENTRED) * sign(now)
        // Whoever was just found again is approached softly, in case it was somebody else.
        // Too little force at the edge, and somebody who sits down is gone before the picture shows that the gimbal follows.
        val force = vigour + (1f - vigour) * EDGE_FORCE * ((abs(still) / nearness(still) - FAR_OUT) / FAR_OUT_ROOM).coerceIn(0f, 1f)
        val calm = hurried(limit, now) * (0.35f + 0.65f * ((time - since) / SOFT_START).coerceIn(0f, 1f))
        // By its force alone it would creep over the last bit.
        val finish = min(FINISH, abs(error) * 2.5f) * sign(error)
        val wanted = ((error * (FORCE + trust * MORE_FORCE) * force + finish + (if (isResting && freedom == 0f) 0f else walk) * WALK_SHARE) / reach).coerceIn(-calm, calm)
        return towards(wanted, time, SPEEDING_UP * force * force)
    }

    /** Gently around the middle, so that one can aim, and more and more towards the edge. */
    private fun directly(now: Float): Float {
        val error = max(0f, abs(now) - DIRECT_ZONE) * sign(now)
        return (directness * error * (DIRECT_FORCE + abs(error) * DIRECT_MORE) / reach.coerceAtMost(MOST_DIRECT_REACH)).coerceIn(-1f, 1f)
    }

    /** Whoever is about to leave the picture is worth more than a calm turn. Close to the camera, a single step is enough for that. */
    private fun hurried(limit: Float, now: Float) = limit + (1f - limit) * ((abs(now) / nearness(now) - FAR_OUT) / FAR_OUT_ROOM).coerceIn(0f, 1f) * (0.4f + 0.6f * vigour)

    /**
     * From 0 to 1, how sure it is that the subject goes on the way it does. Somebody who turns round or stops again and
     * again would otherwise be passed every time.
     */
    private fun sureOfWay(time: Float): Float {
        if (own * fastest <= 0f || abs(own) < abs(fastest) * 0.6f) {
            sameWaySince = time
            fastest = own
        } else if (abs(own) > abs(fastest)) fastest = own
        return ((time - sameWaySince - 0.2f) / SURE_SECONDS).coerceIn(0f, 1f)
    }

    /** The next speed on the way to [wanted] for a subject that is not seen, which would be gone if it started too softly. */
    fun speedTowards(wanted: Float, millis: Long) = towards(wanted, seconds(millis), max(HURRY, SPEEDING_UP * vigour * vigour))

    private fun towards(wanted: Float, time: Float, speedingUp: Float): Float {
        val passed = (time - (orders.lastOrNull()?.time ?: (time - 0.033f))).coerceIn(0.005f, 0.1f)
        val isBraking = abs(wanted) < abs(speed) || wanted * speed < 0
        val step = passed * if (isBraking) BRAKING * (0.25f + 0.75f * vigour) else speedingUp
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
        if (isBackground) {
            measured += bestReach.coerceIn(LEAST_REACH / 4, MOST_REACH) to bestDelay
            if (measured.size > MOST_MEASURED) measured.removeFirst()
            bestReach = measured.map { it.first }.sorted()[measured.size / 2]
            bestDelay = measured.map { it.second }.sorted()[measured.size / 2]
        }
        // A subject that moves by itself makes the gimbal look weaker than it is, which must not make it swing.
        reach += (bestReach.coerceIn(if (isBackground) LEAST_REACH / 4 else LEAST_REACH, MOST_REACH) - reach) * 0.4f
        delay += (bestDelay - delay) * if (isBackground) 0.4f else 0.2f
    }

    private companion object {
        /** Seconds of the past that are learned from. */
        const val MEMORY = 5f
        const val GAP = 0.4f

        /** For how long the gimbal goes on after an order. */
        const val HELD = 0.4f
        const val SOFT_START = 0.8f

        /** So many pictures lie between two places that are compared, because neighbours differ mostly by chance. */
        const val WINDOW = 4
        const val SHORTEST_DELAY = 0.2f
        const val LONGEST_DELAY = 1.24f
        const val LEAST_REACH = 1.6f
        const val MOST_REACH = 12f
        const val TRUST = 0.006f
        const val KNOWN = 4
        const val MOST_MEASURED = 9
        const val WALKING = 0.12f
        const val FORCE = 1.8f

        /** With more, it swings when the delay is suddenly 0.2 seconds shorter than what was learned. */
        const val MORE_FORCE = 0.6f
        const val DEAD_ZONE = 0.05f
        const val CENTRED = 0.03f
        const val FALLEN = 0.12f
        const val URGENT = 0.36f
        const val FAR_OUT = 0.24f
        const val DIRECT_ZONE = 0.06f
        const val DIRECT_FORCE = 1.2f
        const val DIRECT_MORE = 1.5f

        /** What was learned wrongly must not make a hand powerless. */
        const val MOST_DIRECT_REACH = 5f
        const val FAR_OUT_ROOM = 0.14f
        const val EDGE_FORCE = 0.6f

        /** Pictures a second. */
        const val FINISH = 0.06f
        const val USUAL_SECONDS = 2.5f
        const val SURE_SECONDS = 0.6f

        /** How much of the subject's own speed is added. More follows quicker, but makes somebody who sways look as if on a swing. */
        const val WALK_SHARE = 0.3f
        const val STANDING = 0.05f

        /** Per second. */
        const val SPEEDING_UP = 4f
        const val HURRY = 1.5f
        const val BRAKING = 4f
    }
}
