package app.jobersi10.cameracompanion.core

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.ceil
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Photos taken one after another. [places] has one entry per photo, which is null when the gimbal stays
 * out of it. [intervalMillis] runs from one photo to the next.
 */
data class SeriesPlan(val places: List<GimbalAngles?>, val intervalMillis: Long)

/** [missed] photos were refused by the camera, for example because it could not focus. */
data class SeriesProgress(val taken: Int, val missed: Int, val total: Int)

enum class SeriesEnd { Done, NoCard, MovieMode, CameraRefuses, GimbalStuck }

/** Photos at a steady pace. With [from] and [to], the gimbal turns a little between them. */
fun timeLapse(count: Int, intervalMillis: Long, from: GimbalAngles? = null, to: GimbalAngles? = null): SeriesPlan {
    require(count > 0)
    if (from == null || to == null) return SeriesPlan(List(count) { null }, intervalMillis)
    val pan = shortestTurn(from.pan, to.pan)
    return SeriesPlan(
        List(count) {
            val part = if (count == 1) 0f else it / (count - 1f)
            GimbalAngles(wrapped(from.pan + pan * part), from.tilt + (to.tilt - from.tilt) * part)
        },
        intervalMillis,
    )
}

/** How much one photo shows, in degrees. */
data class FieldOfView(val width: Float, val height: Float) {
    companion object {
        fun of(focalLength: Float, isFullFrame: Boolean, isUpright: Boolean): FieldOfView {
            fun degrees(millimetres: Float) = Math.toDegrees(2.0 * atan(millimetres / 2.0 / focalLength)).toFloat()
            val long = degrees(if (isFullFrame) 36f else 23.5f)
            val short = degrees(if (isFullFrame) 24f else 15.6f)
            return if (isUpright) FieldOfView(short, long) else FieldOfView(long, short)
        }
    }
}

/**
 * Photos that [overlap] by at least that part, which programs need to join them. They cover [width] degrees
 * around [center] in [rows] rows. Every second row runs backwards, so that the gimbal never travels for nothing.
 */
fun panorama(center: GimbalAngles, view: FieldOfView, width: Float, rows: Int, overlap: Float = OVERLAP): SeriesPlan {
    val step = view.width * (1 - overlap)
    val pans = when {
        width >= 360 -> ceil(360 / step).toInt().let { count -> List(count) { center.pan - 180 + 360f * it / count } }
        width <= view.width -> listOf(center.pan)
        else -> {
            val travel = width - view.width
            val gaps = ceil(travel / step).toInt()
            List(gaps + 1) { center.pan - travel / 2 + travel * it / gaps }
        }
    }
    val rowStep = view.height * (1 - overlap)
    val tilts = List(rows) { center.tilt + rowStep * ((rows - 1) / 2f - it) }
        .map { it.coerceIn(-MAX_TILT, MAX_TILT) }.distinct()
    return SeriesPlan(
        tilts.flatMapIndexed { row, tilt ->
            (if (row % 2 == 0) pans else pans.reversed()).map { GimbalAngles(wrapped(it), tilt) }
        },
        intervalMillis = 0,
    )
}

private fun wrapped(degrees: Float) = (degrees + 180).mod(360f) - 180
private fun shortestTurn(from: Float, to: Float) = wrapped(to - from).let { if (it == -180f) 180f else it }

/** Takes all photos of a plan. Nothing here repeats a photo that may already have been taken. */
class SeriesRunner(
    private val gimbal: Gimbal,
    private val now: () -> Long,
    private val capture: suspend () -> CaptureResult,
) {
    suspend fun run(plan: SeriesPlan, onProgress: (SeriesProgress) -> Unit): SeriesEnd {
        val total = plan.places.size
        var taken = 0
        var missed = 0
        var missedInRow = 0
        if (!arrive(plan.places.first())) return SeriesEnd.GimbalStuck
        val start = now()
        onProgress(SeriesProgress(0, 0, total))
        plan.places.indices.forEach { index ->
            delay(start + index * plan.intervalMillis - now())
            when (capture()) {
                CaptureResult.Captured, CaptureResult.Uncertain -> {
                    taken++
                    missedInRow = 0
                }
                CaptureResult.NotSaved -> return SeriesEnd.NoCard
                CaptureResult.MovieMode -> return SeriesEnd.MovieMode
                CaptureResult.Rejected, CaptureResult.Cancelled -> {
                    missed++
                    if (++missedInRow >= MAX_MISSED) return SeriesEnd.CameraRefuses
                }
            }
            onProgress(SeriesProgress(taken, missed, total))
            // Turning straight away leaves the rest of the interval for the camera to come to rest.
            val next = plan.places.getOrNull(index + 1)
            if (next != null && !arrive(next)) return SeriesEnd.GimbalStuck
        }
        return SeriesEnd.Done
    }

    /** Turns to [place] and waits until the gimbal says that it points there. */
    private suspend fun arrive(place: GimbalAngles?): Boolean {
        if (place == null) return true
        val here = gimbal.report.value.angles
        // The longer way round is assumed, because the gimbal decides which way it takes.
        val distance = here?.let { maxOf(abs(it.pan - place.pan), abs(it.tilt - place.tilt)) } ?: 180f
        if (distance < TOO_SMALL_TO_TURN) return true
        val seconds = (distance / DEGREES_PER_SECOND).coerceIn(1f, 20f)
        repeat(2) {
            gimbal.goTo(place, seconds)
            val hasArrived = withTimeoutOrNull((seconds * 1000).toLong() + PATIENCE_MILLIS) {
                gimbal.report.first { report -> report.angles?.let { it.isAt(place) } == true }
            } != null
            if (hasArrived) {
                delay(SETTLE_MILLIS)
                return true
            }
        }
        return false
    }

    private fun GimbalAngles.isAt(place: GimbalAngles) =
        abs(shortestTurn(pan, place.pan)) <= CLOSE_ENOUGH && abs(tilt - place.tilt) <= CLOSE_ENOUGH

    private companion object {
        const val MAX_MISSED = 3
        const val DEGREES_PER_SECOND = 30f
        const val TOO_SMALL_TO_TURN = 0.05f
        const val CLOSE_ENOUGH = 1.5f
        const val PATIENCE_MILLIS = 4_000L
        const val SETTLE_MILLIS = 600L
    }
}

private const val OVERLAP = 0.3f
private const val MAX_TILT = 55f
