package app.jobersi10.cameracompanion.gimbal

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedSmootherTest {
    private fun SpeedSmoother.run(pan: Float, rounds: Int) = List(rounds) { step(pan, 0f, 40); this.pan }

    @Test
    fun `a stick pushed to its edge starts softly, arrives soon, and stops softly`() {
        val smoother = SpeedSmoother()
        val start = smoother.run(1f, 12)
        assertTrue("starts with ${start.first()}", start.first() in 0.05f..0.42f)
        assertTrue("$start", start[7] > 0.9f)
        assertTrue("never goes back", start.zipWithNext().all { (a, b) -> b >= a })
        val end = smoother.run(0f, 25)
        assertTrue("brakes by ${1 - end.first()}", end.first() > 0.1f)
        // At full speed, up and down goes 101 degrees a second. What is sent after the finger is gone is how far it glides on.
        assertTrue("glides on by ${end.sum() * 0.04f * 101} degrees", end.sum() * 0.04f * 101 < 2f)
        assertEquals(0f, end.last())
        assertFalse(smoother.isMoving)
    }

    @Test
    fun `leaning goes on beside the other axes, and stops with them`() {
        val smoother = SpeedSmoother()
        repeat(20) { smoother.step(0f, 0f, 40, roll = -0.4f) }
        assertEquals(-0.4f, smoother.roll, 0.01f)
        assertEquals(0f, smoother.pan)
        assertTrue(smoother.isMoving)
        repeat(30) { smoother.step(0f, 0f, 40) }
        assertFalse(smoother.isMoving)
    }

    @Test
    fun `steps that come with every picture become a slope`() {
        val smoother = SpeedSmoother()
        val jumpy = List(50) { if (it / 5 % 2 == 0) 0.2f else 0.3f }
        smoother.run(0.25f, 30)
        val sent = jumpy.map { smoother.step(it, 0f, 40); smoother.pan }
        assertTrue(sent.zipWithNext { a, b -> abs(b - a) }.max() < 0.055f)
        smoother.stop()
        assertFalse(smoother.isMoving)
    }
}
