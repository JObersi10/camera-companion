package io.github.jobersi10.cameracompanion.tracking

import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs the real network on the computer, with drawn pictures. */
class VitTrackerTest {
    private val tracker = VitTracker(File("src/main/assets/vittrack.onnx").readBytes())

    /** Soft stripes with a checkered, coloured ball on them, or without it. */
    private class Drawn(val ballX: Float, val ballY: Float, val radius: Float, val turn: Float = 0f, val hasBall: Boolean = true) : PictureSource {
        override val width = 640
        override val height = 424

        private fun color(x: Float, y: Float): Int {
            if (x < 0 || y < 0 || x >= width || y >= height) return 0
            val dx = (x - ballX) / radius
            val dy = (y - ballY) / radius
            if (hasBall && dx * dx + dy * dy < 1) {
                val across = dx * cos(turn) - dy * sin(turn)
                val down = dx * sin(turn) + dy * cos(turn)
                return if ((across > 0) == (down > 0)) 0xe0a020 else 0x3040c0
            }
            val shade = (110 + 30 * sin(x / 37) + 20 * sin(y / 23)).toInt()
            return (shade shl 16) or (shade + 10 shl 8) or shade
        }

        override fun square(left: Int, top: Int, size: Int, side: Int) = IntArray(side * side) {
            color(left + (it % side + 0.5f) * size / side, top + (it / side + 0.5f) * size / side)
        }
    }

    @Test
    fun `follows a ball that moves, turns and comes closer`() {
        fun at(step: Int): Drawn {
            val angle = step / 40f * 2 * PI.toFloat()
            return Drawn(320 + 180 * sin(angle), 212 + 90 * sin(2 * angle), 34 + step * 0.4f, turn = step * 0.05f)
        }
        val first = at(0)
        tracker.start(first, Box(first.ballX - 34, first.ballY - 34, 68f, 68f))
        for (step in 1..40) {
            val picture = at(step)
            val (box, certainty) = tracker.find(picture)!!
            assertTrue("step $step: $certainty", certainty > 0.3f)
            assertTrue("step $step: $box", abs(box.centerX - picture.ballX) < picture.radius * 0.6f && abs(box.centerY - picture.ballY) < picture.radius * 0.6f)
        }
        val last = tracker.find(at(40))!!.box
        assertTrue("grew to ${last.width}", last.width > 80)
    }

    @Test
    fun `is less certain when the subject is gone, and finds it again where it left`() {
        val here = Drawn(300f, 200f, 40f)
        tracker.start(here, Box(260f, 160f, 80f, 80f))
        val seen = tracker.find(here)!!.certainty
        val gone = List(5) { tracker.find(Drawn(300f, 200f, 40f, hasBall = false))!!.certainty }.last()
        assertTrue("seen $seen, gone $gone", gone < seen * 0.5f)
        tracker.moveTo(Box(260f, 160f, 80f, 80f))
        assertTrue(tracker.find(Drawn(330f, 210f, 40f))!!.certainty > 0.3f)
    }
}
