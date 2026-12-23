package io.github.jobersi10.cameracompanion.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class VisualTrackerTest {
    private val background = texture(seed = 1)
    private val subject = texture(seed = 2)
    private val other = texture(seed = 3)

    /** Soft random blotches, a little like real surfaces. */
    private fun texture(seed: Int): GreyPicture {
        val random = Random(seed)
        val coarse = GreyPicture(41, 31, FloatArray(41 * 31) { random.nextFloat() * 200 + 20 })
        return GreyPicture(WIDTH, HEIGHT, FloatArray(WIDTH * HEIGHT) { coarse.at(it % WIDTH / 8f, it / WIDTH / 8f) })
    }

    private inner class Scene(val shift: Float = 0f, val light: Float = 1f, val noise: Random = Random(9)) {
        private val pixels = FloatArray(WIDTH * HEIGHT) { background.at((it % WIDTH + shift).mod(WIDTH - 1f), (it / WIDTH).toFloat()) }

        fun put(what: GreyPicture, x: Float, y: Float, size: Float = 40f) = apply {
            for (row in 0 until HEIGHT) for (column in 0 until WIDTH) {
                val inX = (column - x) / size + 0.5f
                val inY = (row - y) / size + 0.5f
                if (inX in 0f..1f && inY in 0f..1f) pixels[row * WIDTH + column] = what.at(inX * 40, inY * 40)
            }
        }

        fun picture() = GreyPicture(
            WIDTH, HEIGHT, FloatArray(pixels.size) { (pixels[it] * light + noise.nextFloat() * 10).coerceIn(0f, 255f) },
        )
    }

    private fun started(x: Float = 100f, y: Float = 100f) = VisualTracker().apply {
        start(Scene().put(subject, x, y).picture(), x / WIDTH, y / HEIGHT, 40f / WIDTH, 40f / HEIGHT)
    }

    private fun assertNear(x: Float, y: Float, box: FocusBox?, tolerance: Float = 4f) {
        assertNotNull("lost at $x, $y", box)
        assertEquals(x, box!!.centerX * WIDTH, tolerance)
        assertEquals(y, box.centerY * HEIGHT, tolerance)
    }

    @Test
    fun `follows the subject while background and light change`() {
        val tracker = started()
        for (step in 1..40) {
            val x = 100f + step * 3
            val y = 100f + step
            assertNear(x, y, tracker.update(Scene(shift = step * 2f, light = 1 - step * 0.01f).put(subject, x, y).picture()))
        }
    }

    @Test
    fun `follows a subject that comes closer`() {
        val tracker = started()
        var box: FocusBox? = null
        for (step in 1..40) box = tracker.update(Scene().put(subject, 100f + step, 100f, 40f + step * 0.6f).picture())
        assertNear(140f, 100f, box, tolerance = 6f)
        assertEquals(64f, box!!.height * HEIGHT, 12f)
    }

    @Test
    fun `reports a hidden subject as lost, ignores others and finds it again`() {
        val tracker = started()
        repeat(5) { assertNotNull(tracker.update(Scene().put(subject, 100f, 100f).picture())) }
        repeat(20) { assertNull(tracker.update(Scene().put(other, 110f, 100f).picture())) }
        repeat(5) { assertNull(tracker.update(Scene().picture())) }
        assertNear(112f, 104f, tracker.update(Scene().put(subject, 112f, 104f).picture()))
    }

    private companion object {
        const val WIDTH = 320
        const val HEIGHT = 213
    }
}
