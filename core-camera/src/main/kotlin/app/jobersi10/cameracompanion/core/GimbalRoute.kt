package app.jobersi10.cameracompanion.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** A place on the way of the gimbal. It turns there within [moveSeconds] and stays for [staySeconds]. */
data class Waypoint(val angles: GimbalAngles, val moveSeconds: Int = 5, val staySeconds: Int = 0)

/** How long the turn to [to] takes at least, so that a long way never becomes a dangerous swing. */
fun secondsFor(from: GimbalAngles?, to: Waypoint): Float {
    val way = if (from == null) 0f else max(abs(to.angles.pan - from.pan), abs(to.angles.tilt - from.tilt))
    return max(max(1f, to.moveSeconds.toFloat()), way / FASTEST_DEGREES)
}

/** How long a turn takes that begins and ends softly. In its middle, it is half as fast again as on average. */
fun softSeconds(from: GimbalAngles, to: Waypoint): Float = max(max(1f, to.moveSeconds.toFloat()), quickestSeconds(from, to, SOFT_DEGREES))

/** What a turn really takes in whole seconds. A long one needs more than it may have been given. */
fun realSeconds(from: GimbalAngles, to: Waypoint): Int = ceil(softSeconds(from, to) - 0.05f).toInt()

private fun quickestSeconds(from: GimbalAngles, to: Waypoint, degrees: Float) =
    max(abs(turnBetween(from.pan, to.angles.pan)), max(abs(to.angles.tilt - from.tilt), abs(to.angles.roll - from.roll))) / degrees

/** One flowing movement through all places. It only comes to rest where it stays or turns back. A preview stays nowhere and takes no longer than it has to. */
fun movementThrough(route: List<Waypoint>, isPreview: Boolean = false): Movement {
    val points = mutableListOf<MovementPoint>()
    route.forEach { place ->
        val last = points.lastOrNull()
        if (last == null) points += MovementPoint(0, place.angles)
        else points += MovementPoint(
            last.atMillis + ((if (isPreview) max(0.5f, quickestSeconds(last.angles, place, PREVIEW_DEGREES)) else softSeconds(last.angles, place)) * 1000).toLong(),
            place.angles.copy(pan = last.angles.pan + turnBetween(last.angles.pan, place.angles.pan)),
        )
        if (!isPreview && place.staySeconds > 0) points += points.last().run { copy(atMillis = atMillis + place.staySeconds * 1000L) }
    }
    return Movement("", "", points)
}

/**
 * The places that make up a way, so that it can be changed afterwards: where it rested, turned back or changed its speed. What was recorded holds one
 * point for each second, and most of them lie on the way between two others. Those are left out.
 */
fun placesOf(way: List<MovementPoint>): List<Waypoint> {
    if (way.size < 2) return way.map { Waypoint(it.angles) }
    var tolerance = 2f
    var kept = if (way.size > MOST_PLACES * 2) cornersOf(way, tolerance) else way
    while (kept.size > MOST_PLACES * 2 && tolerance < 30) {
        tolerance *= 1.5f
        kept = cornersOf(way, tolerance)
    }
    // Two within the same second would each be given one of their own.
    val apart = kept.filterIndexed { index, point -> index == 0 || index == kept.lastIndex || kept.subList(0, index).last().second != point.second && point.second != kept.last().second }
    val places = mutableListOf(Waypoint(kept.first().angles.straight))
    // Whole seconds, counted from the beginning, so that rounding does not add up.
    var second = 0
    apart.zipWithNext { from, to ->
        val next = max(second + 1, to.second)
        val last = places.last()
        if (wayBetween(from.angles, to.angles) < RESTING) places[places.lastIndex] = last.copy(staySeconds = last.staySeconds + next - second)
        else places += Waypoint(to.angles.straight, next - second)
        second = next
    }
    return places
}

private val MovementPoint.second get() = (atMillis / 1000f).roundToInt()
private val GimbalAngles.straight get() = copy(pan = turnBetween(0f, pan))
private fun wayBetween(from: GimbalAngles, to: GimbalAngles) = max(abs(to.pan - from.pan), max(abs(to.tilt - from.tilt), abs(to.roll - from.roll)))

/** Leaves out every point that the time between two others explains to within [tolerance] degrees. */
private fun cornersOf(way: List<MovementPoint>, tolerance: Float): List<MovementPoint> {
    val kept = sortedSetOf(0, way.lastIndex)
    fun look(first: Int, last: Int) {
        if (last - first < 2) return
        val (from, to) = way[first] to way[last]
        fun off(index: Int): Float {
            val share = (way[index].atMillis - from.atMillis) / (to.atMillis - from.atMillis).toFloat()
            return wayBetween(way[index].angles, GimbalAngles(from.angles.pan + (to.angles.pan - from.angles.pan) * share, from.angles.tilt + (to.angles.tilt - from.angles.tilt) * share, from.angles.roll + (to.angles.roll - from.angles.roll) * share))
        }
        val worst = (first + 1 until last).maxBy(::off)
        // Places are reached the short way round, so a long turn needs one in between.
        val middle = if (off(worst) > tolerance) worst else if (abs(to.angles.pan - from.angles.pan) > 150) (first + last) / 2 else return
        kept += middle
        look(first, middle)
        look(middle, last)
    }
    look(0, way.lastIndex)
    return kept.map { way[it] }
}

/** The same way from its end to its beginning. */
fun reversed(route: List<Waypoint>): List<Waypoint> = route.indices.reversed().map { index -> route[index].copy(moveSeconds = route.getOrNull(index + 1)?.moveSeconds ?: route[index].moveSeconds) }

/** What a new place begins with, unless the one before it was given another time. */
const val NEW_PLACE_SECONDS = 3

/** The whole way in seconds, beginning at the first place. */
fun durationOf(route: List<Waypoint>): Int = movementThrough(route).seconds.roundToInt()

/** Per second. */
private const val FASTEST_DEGREES = 60f
private const val SOFT_DEGREES = 26f

/** Only to see the places, so it need not look good. */
private const val PREVIEW_DEGREES = 38f
private const val RESTING = 1f

/** More could not be set up by hand any more. */
private const val MOST_PLACES = 12
