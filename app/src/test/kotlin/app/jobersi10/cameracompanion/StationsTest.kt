package app.jobersi10.cameracompanion

import androidx.compose.ui.geometry.Offset
import app.jobersi10.cameracompanion.ui.stepped
import app.jobersi10.cameracompanion.ui.straightened
import org.junit.Assert.assertEquals
import org.junit.Test

class StationsTest {
    @Test
    fun `times go in small steps first, and in larger ones the longer they get`() {
        fun way(smallest: Float, vararg from: Float) = from.map { stepped(it, smallest, isUp = true) to stepped(it, smallest, isUp = false) }
        assertEquals(listOf(1f to 0f, 2.5f to 1.5f, 6f to 4.5f, 25f to 19f, 35f to 25f), way(0.5f, 0.5f, 2f, 5f, 20f, 30f))
        assertEquals(listOf(3f to 1f, 6f to 4f), way(1f, 2f, 5f))
        // From between two steps it goes to the next one, not beyond it.
        assertEquals(listOf(2.5f to 2f), way(0.5f, 2.3f))
    }

    @Test
    fun `a finger that goes almost straight to a side turns only to that side`() {
        assertEquals(Offset(0.8f, 0f), straightened(Offset(0.8f, 0.1f)))
        assertEquals(Offset(0f, -0.9f), straightened(Offset(-0.1f, -0.9f)))
        assertEquals(Offset(0.5f, 0.3f), straightened(Offset(0.5f, 0.3f)))
    }
}
