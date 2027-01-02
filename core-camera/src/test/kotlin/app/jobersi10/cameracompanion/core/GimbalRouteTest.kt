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
    fun `a preview stays nowhere and is brisk, and a new place gets a calm time of its own`() {
        val route = listOf(Waypoint(GimbalAngles(0f, 0f), 30, 30), Waypoint(GimbalAngles(52f, 0f), 30, 30), Waypoint(GimbalAngles(0f, 0f), 30, 30))
        assertEquals(4f, movementThrough(route, isPreview = true).seconds, 0.01f)
        assertEquals(4, usualSeconds(GimbalAngles(0f, 0f), GimbalAngles(40f, 5f)))
        assertEquals(2, usualSeconds(GimbalAngles(0f, 0f), GimbalAngles(3f, 0f)))
    }
}
