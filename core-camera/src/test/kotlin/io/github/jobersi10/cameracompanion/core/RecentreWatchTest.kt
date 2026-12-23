package io.github.jobersi10.cameracompanion.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentreWatchTest {
    private val watch = RecentreWatch()

    /** The gimbal reports its angles once a second. Returns whether it was taken for centred at any time. */
    private fun run(vararg pans: Float, steered: Float, tilt: Float = 0f) = pans.withIndex().map { (second, pan) ->
        repeat(15) { watch.steer(GimbalSpeed(steered, 0f)) }
        watch.update(GimbalAngles(pan, tilt), 1_000L * second)
    }.any { it }

    @Test
    fun `turning to the middle against the app is centring`() {
        assertTrue(run(40f, 41f, 12f, 0.5f, steered = 0.3f))
        watch.reset()
        assertTrue("also when the app was not steering", run(-30f, -30f, 1f, steered = 0f))
    }

    @Test
    fun `following somebody through the middle is not`() {
        assertFalse(run(-30f, -18f, -8f, 1f, 12f, steered = 0.3f))
    }

    @Test
    fun `staying near the middle, or turning elsewhere by hand, is not`() {
        assertFalse(run(1f, -2f, 2f, 0f, steered = 0.02f))
        watch.reset()
        assertFalse(run(40f, 30f, 20f, steered = 0.2f))
        watch.reset()
        assertFalse("the other axis is still far out", run(40f, 20f, 0f, steered = 0f, tilt = 25f))
    }
}
