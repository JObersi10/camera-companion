package io.github.jobersi10.cameracompanion.gopro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewPaceTest {
    /** Six pictures at once, five times a second, as Wi-Fi delivers them. Returns when each is shown. */
    private fun shownTimes(burst: Int, everyMillis: Long, bursts: Int): List<Long> {
        val pace = PreviewPace()
        val shown = mutableListOf<Long>()
        var now = 0L
        for (number in 0 until bursts) repeat(burst) {
            val arrived = number * everyMillis
            now = maxOf(now, arrived)
            pace.waitFor(arrived, now)?.let { now += it; shown += now }
        }
        return shown
    }

    @Test
    fun `bursts are spread out and every picture is shown`() {
        val shown = shownTimes(burst = 6, everyMillis = 200, bursts = 20)
        assertEquals(120, shown.size)
        val gaps = shown.zipWithNext { a, b -> b - a }
        assertTrue("$gaps", gaps.max() <= 60 && gaps.count { it == 0L } == 0)
        assertTrue("late by ${shown.last() - 19 * 200}", shown.last() - 19 * 200 < 200)
    }

    @Test
    fun `steady pictures are not held back`() = assertTrue(shownTimes(burst = 1, everyMillis = 33, bursts = 50).withIndex().all { (index, at) -> at == index * 33L })

    @Test
    fun `pictures that waited too long are left out`() {
        val pace = PreviewPace()
        assertNull(pace.waitFor(arrivedMillis = 0, now = 500))
        assertEquals(0L, pace.waitFor(arrivedMillis = 490, now = 500))
    }
}
