package io.github.jobersi10.cameracompanion.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BackgroundShiftTest {
    private val room = Random(4).let { random -> List(120 * 80) { random.nextFloat() * 180 + 30 } }

    /** A room seen from [x], [y] in pixels, with somebody of [size] in front of it at [who]. */
    private fun picture(x: Float, y: Float, who: Float = 160f, size: Int = 0, light: Float = 1f, noise: Random = Random(1)): TrackingPicture {
        fun wall(atX: Float, atY: Float): Float {
            val column = atX / 10 + 40
            val row = atY / 10 + 25
            val i = row.toInt() * 120 + column.toInt()
            val right = column - column.toInt()
            val down = row - row.toInt()
            return (room[i] * (1 - right) + room[i + 1] * right) * (1 - down) + (room[i + 120] * (1 - right) + room[i + 121] * right) * down
        }
        return TrackingPicture(320, 213, FloatArray(320 * 213) { index ->
            val column = index % 320
            val row = index / 320
            val isSomebody = column - who in -size / 2f..size / 2f && row > 213 - size * 1.5f
            (if (isSomebody) wall(column - who, row.toFloat() + 60) else wall(column + x, row + y)) * light + noise.nextFloat() * 8
        }, ByteArray(320 * 213))
    }

    @Test
    fun `measures how far the camera turned, also slowly and with somebody walking in front`() {
        for (step in listOf(0.4f, 3f, 9f)) {
            val shift = BackgroundShift()
            val steps = minOf(30, (200 / step).toInt())
            for (i in 0..steps) shift.update(picture(i * step, i * step * 0.2f, who = 80f + i * 4, size = 90, light = 1f + i * 0.004f, noise = Random(i)), null)
            // The camera turns right, so everything moves to the left.
            assertEquals("$step", -steps * step / 320, shift.x, 0.012f + steps * step / 320 * 0.05f)
            assertEquals("$step", -steps * step * 0.2f / 213, shift.y, 0.02f)
        }
    }

    @Test
    fun `says nothing about a plain wall or a cut to something else`() {
        val plain = TrackingPicture(320, 213, FloatArray(320 * 213) { 90f }, ByteArray(320 * 213))
        val shift = BackgroundShift()
        assertFalse(shift.update(plain, null))
        assertFalse(shift.update(plain, null))
        assertTrue(shift.run { update(picture(0f, 0f), null); update(picture(2f, 0f), null) })
        assertFalse(shift.update(picture(300f, 200f), null))
    }
}
