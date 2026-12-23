package io.github.jobersi10.cameracompanion

import android.location.Location
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PaceKeeperTest {
    /** A place so many [meters] north of the start. */
    private fun fix(seconds: Int, meters: Double = 0.0, accuracy: Float = 8f, speed: Float? = null) = Location("test").apply {
        latitude = 10 + meters / 111_000
        longitude = 20.0
        this.accuracy = accuracy
        speed?.let { this.speed = it }
        elapsedRealtimeNanos = seconds * 1_000_000_000L
    }

    @Test
    fun `the satellites rest once the phone has not moved for two minutes`() {
        val keeper = PaceKeeper(canNoticeMotion = true)
        assertEquals(Pace.Searching, keeper.pace)
        assertTrue(keeper.onFix(fix(0)))
        assertEquals(Pace.Walking, keeper.pace)
        // Positions always jump a little.
        for (second in 20..100 step 20) assertTrue(keeper.onFix(fix(second, meters = second % 40 / 2.0)))
        assertEquals(Pace.Walking, keeper.pace)
        keeper.onFix(fix(120))
        assertEquals(Pace.Still, keeper.pace)
        assertFalse(Pace.Still.needsSatellites)
    }

    @Test
    fun `resting keeps the good position, and ends when somebody walks off or is suddenly elsewhere`() {
        val keeper = PaceKeeper(canNoticeMotion = true)
        fun rest(from: Int, meters: Double) = listOf(from, from + 121).forEach { keeper.onFix(fix(it, meters)) }
        rest(0, 0.0)
        assertFalse("a rough position does not replace a good one", keeper.onFix(fix(150, meters = 400.0, accuracy = 800f)))
        assertEquals(Pace.Still, keeper.pace)
        keeper.onMotion()
        assertEquals(Pace.Searching, keeper.pace)
        rest(200, 50.0)
        assertEquals(Pace.Still, keeper.pace)
        assertFalse(keeper.onFix(fix(400, meters = 900.0, accuracy = 40f)))
        assertEquals(Pace.Searching, keeper.pace)
    }

    @Test
    fun `walking never rests, and driving looks more often`() {
        val keeper = PaceKeeper(canNoticeMotion = true)
        for (step in 0..20) keeper.onFix(fix(step * 20, meters = step * 28.0, speed = 1.4f))
        assertEquals(Pace.Walking, keeper.pace)
        keeper.onFix(fix(500, meters = 2_000.0, speed = 20f))
        assertEquals(Pace.Riding, keeper.pace)
        assertTrue(Pace.Riding.intervalMillis < Pace.Walking.intervalMillis)
    }

    @Test
    fun `a bad position keeps it searching, but not forever`() {
        val keeper = PaceKeeper(canNoticeMotion = true)
        assertTrue("better than nothing", keeper.onFix(fix(0, accuracy = 90f)))
        assertEquals(Pace.Searching, keeper.pace)
        keeper.stopSearching()
        assertEquals(Pace.Walking, keeper.pace)
    }

    @Test
    fun `without a sensor for motion it never rests, because nothing would wake it`() {
        val keeper = PaceKeeper(canNoticeMotion = false)
        for (second in 0..600 step 20) keeper.onFix(fix(second))
        assertEquals(Pace.Walking, keeper.pace)
    }
}
