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
fun softSeconds(from: GimbalAngles, to: Waypoint): Float =
    max(max(1f, to.moveSeconds.toFloat()), max(abs(turnBetween(from.pan, to.angles.pan)), max(abs(to.angles.tilt - from.tilt), abs(to.angles.roll - from.roll))) / SOFT_DEGREES)

/** One flowing movement through all places. It only comes to rest where it stays or turns back. A preview stays nowhere and takes no longer than it has to. */
fun movementThrough(route: List<Waypoint>, isPreview: Boolean = false): Movement {
    val points = mutableListOf<MovementPoint>()
    route.forEach { place ->
        val last = points.lastOrNull()
        if (last == null) points += MovementPoint(0, place.angles)
        else points += MovementPoint(
            last.atMillis + (softSeconds(last.angles, if (isPreview) place.copy(moveSeconds = 1) else place) * 1000).toLong(),
            place.angles.copy(pan = last.angles.pan + turnBetween(last.angles.pan, place.angles.pan)),
        )
        if (!isPreview && place.staySeconds > 0) points += points.last().run { copy(atMillis = atMillis + place.staySeconds * 1000L) }
    }
    return Movement("", "", points)
}

/** A calm speed for a turn of this size, which can be changed afterwards. */
fun usualSeconds(from: GimbalAngles, to: GimbalAngles): Int = ceil(max(abs(turnBetween(from.pan, to.pan)), abs(to.tilt - from.tilt)) / USUAL_DEGREES).toInt().coerceIn(2, 30)

/** The whole way in seconds, beginning at the first place. */
fun durationOf(route: List<Waypoint>): Int = movementThrough(route).seconds.roundToInt()

/** Per second. */
private const val FASTEST_DEGREES = 60f
private const val SOFT_DEGREES = 26f
private const val USUAL_DEGREES = 12f
