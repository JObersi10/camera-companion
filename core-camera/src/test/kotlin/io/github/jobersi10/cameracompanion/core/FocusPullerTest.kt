package io.github.jobersi10.cameracompanion.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FocusPullerTest {
    /** A lens whose large steps are 6.5 times as far as its small ones, which nobody tells. */
    private class Lens(private val scope: TestScope, private val millis: Long = 0) {
        var at = 0.0
        var isStuck = false
        val seen = mutableListOf<Pair<Long, Double>>()
        val puller = FocusPuller({ step ->
            delay(millis)
            if (!isStuck) at += mapOf(1 to 1.0, 2 to 6.5, -1 to -1.0, -2 to -6.5).getValue(step)
            seen += scope.currentTime to at
            !isStuck
        }, { scope.currentTime })
    }

    @Test
    fun `it comes back to exactly the same place, however it got there`() = runTest {
        val lens = Lens(this)
        repeat(12) { lens.puller.turn(1, isSmall = false) }
        repeat(5) { lens.puller.turn(-1, isSmall = true) }
        val far = lens.puller.place.value to lens.at
        repeat(20) { lens.puller.turn(-1, isSmall = false) }
        repeat(9) { lens.puller.turn(1, isSmall = true) }
        val near = lens.puller.place.value to lens.at
        assertTrue(lens.puller.pull(far.first, 2f))
        assertEquals(far.second, lens.at, 1e-9)
        assertTrue(lens.puller.pull(near.first, 0.5f))
        assertEquals(near.second, lens.at, 1e-9)
    }

    @Test
    fun `a pull takes as long as asked, and begins and ends softly`() = runTest {
        val lens = Lens(this)
        lens.puller.pull(FocusPlace(large = 40), 4f)
        assertEquals(4_000.0, currentTime.toDouble(), 30.0)
        fun wayIn(from: Long, until: Long) = lens.seen.filter { it.first in from until until }.size
        assertTrue(wayIn(1_750, 2_250) > 2 * wayIn(0, 500) && wayIn(1_750, 2_250) > 2 * wayIn(3_500, 4_000))
    }

    @Test
    fun `a slow connection makes it late, but not wrong, and a camera that refuses ends it`() = runTest {
        val lens = Lens(this, millis = 100)
        assertTrue(lens.puller.pull(FocusPlace(large = 30, small = -3), 1f))
        assertEquals(30 * 6.5 - 3, lens.at, 1e-9)
        lens.isStuck = true
        assertFalse(lens.puller.pull(FocusPlace(), 1f))
        assertEquals(FocusPlace(30, -3), lens.puller.place.value)
    }
}
