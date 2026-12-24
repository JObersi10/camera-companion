package io.github.jobersi10.cameracompanion.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EyeAimTest {
    private val body = FocusBox(BoxKind.Tracking, true, 0.5f, 0.6f, 0.2f, 0.4f)
    private fun face(x: Float, y: Float) = FocusBox(BoxKind.Face, false, x, y, 0.08f, 0.16f)

    @Test
    fun `aims at the eyes, also while the face is not seen for a moment, and moves with the body`() {
        val aim = EyeAim()
        assertEquals(Framing(0.5f, 0.6f), aim.of(body, 0))
        aim.onFaces(listOf(face(0.52f, 0.4f)), body, 100)
        assertEquals(0.38f, aim.of(body, 200).y, 0.001f)
        assertEquals(0.62f, aim.of(body.copy(centerX = 0.6f), 1_500).x, 0.001f)
    }

    @Test
    fun `goes back to the middle calmly once no face was seen for long`() {
        val aim = EyeAim().apply { onFaces(listOf(face(0.5f, 0.4f)), body, 0) }
        val places = (0..150).map { aim.of(body, 2_100L + it * 33).y }
        assertTrue(places.zipWithNext().all { (a, b) -> b - a in 0f..0.02f })
        assertEquals(0.6f, places.last(), 0.01f)
    }

    @Test
    fun `the face of somebody else is ignored, one above a tapped shirt is not`() {
        val shirt = FocusBox(BoxKind.Tracking, true, 0.5f, 0.6f, 0.15f, 0.2f)
        val aim = EyeAim().apply { onFaces(listOf(face(0.8f, 0.4f)), shirt, 0) }
        assertEquals(Framing(0.5f, 0.6f), aim.of(shirt, 0))
        aim.onFaces(listOf(face(0.8f, 0.4f), face(0.51f, 0.35f)), shirt, 0)
        assertEquals(0.33f, aim.of(shirt, 0).y, 0.001f)
    }

    @Test
    fun `stays on the eyes of somebody who walks, although people are found a little late`() {
        val aim = EyeAim()
        // The frame around the shoulders wobbles. The eyes are 0.2 above its middle, and the finder is three pictures late.
        fun eyes(step: Int) = Framing(0.2f + step * 0.012f, 0.4f)
        fun frame(step: Int) = FocusBox(BoxKind.Tracking, true, eyes(step).x + (step % 4 - 1.5f) * 0.01f, 0.6f, 0.3f, 0.5f)
        for (step in 0..45) {
            if (step >= 3 && step % 3 == 0) {
                val then = step - 3
                aim.onFaces(listOf(FocusBox(BoxKind.Face, false, eyes(then).x, eyes(then).y + 0.25f * 0.125f, 0.15f, 0.25f)), frame(then), step * 33L, isExact = true)
            }
            if (step < 6) continue
            val point = aim.of(frame(step), step * 33L)
            assertEquals("$step", eyes(step).x, point.x, 0.035f)
            assertEquals("$step", eyes(step).y, point.y, 0.01f)
        }
    }

    @Test
    fun `the eyes stay with a large face, although a small one is seen inside its box`() {
        val aim = EyeAim()
        val box = FocusBox(BoxKind.Tracking, false, 0.5f, 0.6f, 0.8f, 0.9f)
        aim.onFaces(listOf(FocusBox(BoxKind.Face, false, 0.5f, 0.45f, 0.3f, 0.5f)), box, 1_000)
        val before = aim.of(box, 1_000)
        aim.onFaces(listOf(FocusBox(BoxKind.Face, false, 0.7f, 0.5f, 0.03f, 0.05f)), box, 1_500, isExact = true)
        assertEquals(before, aim.of(box, 1_500))
        assertEquals(0.5f, aim.faceHeight)
    }
}
