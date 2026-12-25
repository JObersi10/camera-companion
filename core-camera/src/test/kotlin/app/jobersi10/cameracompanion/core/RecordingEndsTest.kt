package app.jobersi10.cameracompanion.core

import org.junit.Assert.assertEquals
import org.junit.Test

class RecordingEndsTest {
    @Test
    fun `only recordings that the camera ended itself are counted`() {
        val ends = RecordingEnds()
        ends.begin()
        assertEquals(0, ends.update(false, 0))
        ends.update(true, 1_000)
        ends.onAskedToStop(20_000)
        assertEquals(0, ends.update(false, 21_500))
        ends.update(true, 30_000)
        assertEquals("the card is full", 1, ends.update(false, 39_000))
        assertEquals(1, ends.update(false, 40_000))
        // The connection broke during a recording. What the camera did meanwhile is not known.
        ends.update(true, 50_000)
        ends.begin()
        assertEquals(1, ends.update(false, 60_000))
    }
}
