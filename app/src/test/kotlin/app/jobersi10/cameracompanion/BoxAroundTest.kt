package app.jobersi10.cameracompanion

import app.jobersi10.cameracompanion.core.BoxKind
import app.jobersi10.cameracompanion.core.FocusBox
import app.jobersi10.cameracompanion.edit.boxAround
import app.jobersi10.cameracompanion.gestures.ThingMask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BoxAroundTest {
    /** A thing in the middle, and another one at the right that does not touch it. */
    private val mask = ThingMask(100, 50, FloatArray(5_000) { if (it % 100 in 40..59 && it / 100 in 20..29 || it % 100 > 80) 0.9f else 0.1f })
    private fun head(x: Float, y: Float) = FocusBox(BoxKind.Face, false, x, y, 0.1f, 0.2f)

    @Test
    fun `only the tapped thing is outlined, and never together with a head`() {
        val box = boxAround(mask, 0.5f, 0.5f, listOf(head(0.2f, 0.5f)))!!
        assertEquals(0.5f, box.centerX, 0.001f)
        assertEquals(0.2f, box.width, 0.001f)
        assertEquals(0.2f, box.height, 0.001f)
        assertNull("a head is in it", boxAround(mask, 0.5f, 0.5f, listOf(head(0.52f, 0.45f))))
        assertNull("nothing is there", boxAround(mask, 0.1f, 0.5f, emptyList()))
        assertNull("as high as the picture", boxAround(mask, 0.9f, 0.5f, emptyList()))
    }
}
