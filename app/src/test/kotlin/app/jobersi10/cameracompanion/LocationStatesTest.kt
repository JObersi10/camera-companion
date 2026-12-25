package app.jobersi10.cameracompanion

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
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

    @Test
    fun `waiting for a time ends soon after a phone wakes that slept past it`() = runTest {
        var slept = 0L
        val waiting = launch { awaitTime(900_000) { testScheduler.currentTime + slept } }
        advanceTimeBy(60_000)
        assertTrue(waiting.isActive)
        slept = 1_000_000
        advanceTimeBy(20_001)
        assertTrue(waiting.isCompleted)
    }
}
