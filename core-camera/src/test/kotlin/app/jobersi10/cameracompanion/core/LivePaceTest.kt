package app.jobersi10.cameracompanion.core

import org.junit.Assert.assertEquals
import org.junit.Test

class LivePaceTest {
    private fun told(vararg pauses: Long, pictures: Int = 2_000): Int {
        val pace = LivePace()
        var now = 1_000L
        return (0 until pictures).count { now += pauses[it % pauses.size]; pace.isSlow(now) }
    }

    @Test
    fun `says once that the live view is slow, and nothing while it is smooth or only stutters`() {
        assertEquals(1, told(140))
        assertEquals(0, told(45))
        assertEquals(0, told(30, 30, 30, 200))
        assertEquals("an import in between is no slow picture", 0, told(45, 45, 45, 20_000))
    }
}
