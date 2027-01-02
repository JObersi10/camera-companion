package app.jobersi10.cameracompanion.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BodyTest {
    private fun somebody(x: Float, y: Float, head: Float) =
        Body(FocusBox(BoxKind.Face, false, x, y, head * 0.53f, head), FocusBox(BoxKind.Tracking, false, x, y + head * 0.55f, head * 1.25f, head * 2.4f))

    @Test
    fun `things beside somebody close to the camera can be tapped`() {
        // As it was in the log: the box around them was 50 % wide and 96 % high.
        val near = somebody(0.45f, 0.42f, 0.4f)
        assertTrue("the box holds it", near.isAt(0.66f, 0.4f))
        assertFalse("beside the head", near.isMeantBy(0.66f, 0.4f))
        assertFalse("above the shoulder", near.isMeantBy(0.22f, 0.3f))
        assertTrue("the face", near.isMeantBy(0.47f, 0.38f) && near.isMeantBy(0.47f, 0.38f, isFollowed = true))
        assertTrue("the chest", near.isMeantBy(0.5f, 0.85f))
        assertFalse("what they hold, once they are followed", near.isMeantBy(0.5f, 0.85f, isFollowed = true))
    }

    @Test
    fun `somebody far away need not be tapped exactly`() {
        val far = somebody(0.5f, 0.4f, 0.1f)
        assertTrue(far.isMeantBy(0.56f, 0.4f) && far.isMeantBy(0.5f, 0.7f) && far.isMeantBy(0.5f, 0.7f, isFollowed = true))
        assertFalse(far.isMeantBy(0.7f, 0.4f))
    }
}
