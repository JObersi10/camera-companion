package app.jobersi10.cameracompanion.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GimbalRouteTest {
    @Test
    fun `a long way takes longer than asked for, so that the camera never swings dangerously`() {
        assertEquals(3f, secondsFor(GimbalAngles(-90f, 0f), Waypoint(GimbalAngles(90f, 0f), moveSeconds = 1)), 0.01f)
        assertEquals(10f, secondsFor(GimbalAngles(-90f, 0f), Waypoint(GimbalAngles(90f, 0f), moveSeconds = 10)), 0.01f)
        assertEquals(1f, secondsFor(null, Waypoint(GimbalAngles(0f, 0f), moveSeconds = 0)), 0.01f)
    }

    @Test
    fun `the duration counts turning and staying, but not the way to the first place`() {
        val route = listOf(Waypoint(GimbalAngles(0f, 0f), moveSeconds = 30, staySeconds = 2), Waypoint(GimbalAngles(20f, 0f), 5, 1), Waypoint(GimbalAngles(40f, 0f), 10, 0))
        assertEquals(18, durationOf(route))
        assertEquals(0, durationOf(emptyList()))
    }

    @Test
    fun `the way through places begins and ends softly, rests where it should, and flows through the others`() {
        val way = movementThrough(listOf(Waypoint(GimbalAngles(170f, 0f)), Waypoint(GimbalAngles(-170f, 4f), 4, 2), Waypoint(GimbalAngles(-150f, 8f), 4), Waypoint(GimbalAngles(-130f, 8f), 4)))
        assertEquals(14f, way.seconds, 0.01f)
        fun speedAt(second: Float) = (way.at(second * 1000 + 20).pan - way.at(second * 1000 - 20).pan) / 0.04f
        // Over the back, the short way round.
        assertEquals(190f, way.at(5_000f).pan, 0.01f)
        assertEquals(0f, speedAt(0.03f), 0.5f)
        assertEquals(0f, speedAt(5f), 0.01f)
        assertEquals(5f, speedAt(10f), 0.5f)
        assertEquals(0f, speedAt(13.97f), 0.5f)
        // No sudden change of the speed anywhere, in degrees a second within a tenth of one.
        val speeds = (1..139).map { speedAt(it / 10f) }
        assertTrue("${speeds.zipWithNext { a, b -> b - a }.max()}", speeds.zipWithNext { a, b -> kotlin.math.abs(b - a) }.max() < 1f)
    }

    @Test
    fun `a recorded way becomes a few places with their pauses, that can be changed and saved`() {
        // To the right for ten seconds, a rest of four, up for five, and back over the rear. One point for each second, a little shaky.
        fun at(second: Int): GimbalAngles = when {
            second <= 10 -> GimbalAngles(second * 4f, 0f)
            second <= 14 -> GimbalAngles(40f, 0f)
            second <= 19 -> GimbalAngles(40f, (second - 14) * 3f)
            else -> GimbalAngles(40f + (second - 19) * 20f, 15f)
        }
        val way = (0..29).map { second -> MovementPoint(second * 1000L, at(second).run { copy(pan = pan + second % 2 * 0.3f) }) }
        val places = placesOf(way)
        assertTrue("$places", places.size in 4..7)
        assertEquals(4, places.sumOf { it.staySeconds })
        assertEquals("rests at the right place", 40f, places.single { it.staySeconds > 0 }.angles.pan, 1f)
        assertEquals("takes as long as before", 29, places.drop(1).sumOf { it.moveSeconds } + places.sumOf { it.staySeconds })
        assertTrue("all lie where the gimbal can go", places.all { it.angles.pan in -180f..180f })
        // Played again, it goes the same way round.
        assertEquals(240f, movementThrough(places).points.last().angles.pan, 2f)
    }

    @Test
    fun `what was set up by hand comes back as it was, and can be turned around`() {
        val route = listOf(Waypoint(GimbalAngles(0f, 0f), 5, 2), Waypoint(GimbalAngles(20f, 0f), 4), Waypoint(GimbalAngles(40f, 0f), 4, 3), Waypoint(GimbalAngles(60f, 10f), 6))
        assertEquals(route, placesOf(movementThrough(route).points))
        val back = reversed(route)
        assertEquals(listOf(60f, 40f, 20f, 0f), back.map { it.angles.pan })
        assertEquals(listOf(6, 4, 4), back.drop(1).map { it.moveSeconds })
        assertEquals(route.sumOf { it.staySeconds }, back.sumOf { it.staySeconds })
    }

    @Test
    fun `a preview stays nowhere, and the times of the places do not matter to it`() {
        val route = listOf(Waypoint(GimbalAngles(0f, 0f), 30, 30), Waypoint(GimbalAngles(57f, 0f), 30, 30), Waypoint(GimbalAngles(0f, 0f), 30, 30))
        assertEquals(3f, movementThrough(route, isPreview = true).seconds, 0.01f)
        val close = route.mapIndexed { index, place -> place.copy(angles = GimbalAngles(index * 3f, 0f)) }
        assertEquals(1f, movementThrough(close, isPreview = true).seconds, 0.01f)
    }
}
