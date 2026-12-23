package io.github.jobersi10.cameracompanion.core

import org.junit.Assert.assertEquals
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
}
