package app.jobersi10.cameracompanion.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StickFeelTest {
    /** How many steps of 40 milliseconds it goes on after a second at full speed. */
    private fun stepsToRest(smoothing: Int): Int = StickGlide().run {
        repeat(25) { step(1f, 0f, 0f, smoothing, 40) }
        (1..500).first { step(0f, 0f, 0f, smoothing, 40); !isMoving }
    }

    @Test
    fun `without smoothing it stops with the finger, and with more of it later, but always`() {
        assertEquals(1, stepsToRest(0))
        val rests = listOf(0, 20, 50, 100).map(::stepsToRest)
        assertEquals(rests.sorted(), rests)
        assertTrue("${rests.last()}", rests.last() * 40 < 3_000)
    }

    @Test
    fun `it starts softly and reaches the whole speed`() {
        val glide = StickGlide()
        glide.step(1f, -0.5f, 0.2f, 50, 40)
        assertTrue("${glide.pan}", glide.pan in 0.1f..0.2f)
        repeat(100) { glide.step(1f, -0.5f, 0.2f, 50, 40) }
        assertEquals(1f, glide.pan, 0.01f)
        assertEquals(-0.5f, glide.tilt, 0.01f)
        assertEquals(0.2f, glide.roll, 0.01f)
    }

    @Test
    fun `one speed for all is only named if it is the same for all`() {
        assertEquals(55, StickFeel(tilt = 3).withSpeed(55).common)
        assertNull(StickFeel(pan = 30).common)
        assertFalse(StickGlide().isMoving)
    }
}
