package app.jobersi10.cameracompanion.core

import kotlin.math.abs
import kotlin.math.max

/** A place on the way of the gimbal. It turns there within [moveSeconds] and stays for [staySeconds]. */
data class Waypoint(val angles: GimbalAngles, val moveSeconds: Int = 5, val staySeconds: Int = 0)

/** How long the turn to [to] takes at least, so that a long way never becomes a dangerous swing. */
fun secondsFor(from: GimbalAngles?, to: Waypoint): Float {
    val way = if (from == null) 0f else max(abs(to.angles.pan - from.pan), abs(to.angles.tilt - from.tilt))
    return max(max(1f, to.moveSeconds.toFloat()), way / FASTEST_DEGREES)
}

/** For a look at the whole way: brisk, but calm enough to see where it goes, and without staying anywhere. */
fun previewSecondsFor(from: GimbalAngles?, to: GimbalAngles): Float =
    max(1f, if (from == null) 0f else max(abs(to.pan - from.pan), abs(to.tilt - from.tilt)) / PREVIEW_DEGREES)

/** The whole way in seconds, beginning at the first place. */
fun durationOf(route: List<Waypoint>): Int =
    route.zipWithNext { from, to -> secondsFor(from.angles, to) + to.staySeconds }.sum().toInt() + (route.firstOrNull()?.staySeconds ?: 0)

/** Per second. */
private const val FASTEST_DEGREES = 60f
private const val PREVIEW_DEGREES = 40f
