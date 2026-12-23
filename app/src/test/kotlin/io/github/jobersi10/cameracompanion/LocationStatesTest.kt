package io.github.jobersi10.cameracompanion

import org.junit.Assert.assertEquals
import org.junit.Test

class LocationStatesTest {
    @Test
    fun `every camera has a state of its own`() {
        val states = locationStates(setOf("a", "b"), hasPosition = true, linked = setOf("b"))
        assertEquals(mapOf("a" to GpsState.WaitingForCamera, "b" to GpsState.Sending), states)
        assertEquals(GpsState.Sending, states.values.maxBy { it.ordinal })
    }

    @Test
    fun `without a position nothing is sent`() {
        assertEquals(mapOf("a" to GpsState.WaitingForPosition), locationStates(setOf("a"), hasPosition = false, linked = setOf("a")))
    }

    @Test
    fun `the position is only looked for once a camera listens`() {
        assertEquals(mapOf("a" to GpsState.WaitingForCamera), locationStates(setOf("a"), hasPosition = false, linked = emptySet()))
    }
}
