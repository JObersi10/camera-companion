package io.github.jobersi10.cameracompanion

import androidx.compose.ui.geometry.Offset
import io.github.jobersi10.cameracompanion.ui.Turn
import io.github.jobersi10.cameracompanion.ui.following
import io.github.jobersi10.cameracompanion.ui.selectRange
import org.junit.Assert.assertEquals
import org.junit.Test

class SelectionTest {
    private val order = listOf(9L, 7L, 5L, 3L, 1L)

    @Test
    fun `dragging selects everything in between and shrinks again when dragged back`() {
        val before = setOf(1L)
        assertEquals(setOf(1L, 9L, 7L, 5L), selectRange(order, before, from = 9, to = 5))
        assertEquals(setOf(1L, 9L), selectRange(order, before, from = 9, to = 9))
        assertEquals(setOf(1L, 5L, 7L), selectRange(order, before, from = 5, to = 7))
    }

    @Test
    fun `taps land on the same spot however the picture is turned`() {
        val corner = Offset(0f, 0f)
        // Turned clockwise, the picture's bottom left corner is shown at the top left.
        assertEquals(Offset(0f, 1f), Turn(1).toPicture(corner))
        assertEquals(Offset(1f, 1f), Turn(2).toPicture(corner))
        assertEquals(Offset(1f, 0f), Turn(3).toPicture(corner))
        assertEquals(corner, Turn(0).toPicture(corner))
        val point = Offset(0.2f, 0.7f)
        repeat(4) { turn ->
            val back = Turn(turn).toPicture(Turn(turn).toShown(point.x, point.y))
            assertEquals(point.x, back.x, 0.001f)
            assertEquals(point.y, back.y, 0.001f)
        }
    }

    @Test
    fun `picture follows the camera without flickering in between`() {
        // Readings from a real camera: level, held upright, then upside down.
        assertEquals(Turn(0), Turn(0).following(-24))
        assertEquals(Turn(3), Turn(0).following(-92))
        assertEquals(Turn(0), Turn(0).following(-55))
        assertEquals(Turn(3), Turn(3).following(-40))
        assertEquals(Turn(2), Turn(3).following(-178))
        assertEquals(Turn(2), Turn(2).following(179))
        assertEquals(Turn(1), Turn(0).following(88))
        assertEquals(Turn(3), Turn(3).following(32767))
        assertEquals(Turn(3), Turn(3).following(null))
    }
}
