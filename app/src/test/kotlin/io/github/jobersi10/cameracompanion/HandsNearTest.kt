package io.github.jobersi10.cameracompanion

import android.graphics.Bitmap
import android.graphics.Color
import io.github.jobersi10.cameracompanion.core.BoxKind
import io.github.jobersi10.cameracompanion.core.FocusBox
import io.github.jobersi10.cameracompanion.core.OpenHand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class HandsNearTest {
    private val picture = Bitmap.createBitmap(1000, 600, Bitmap.Config.ARGB_8888)
    private fun face(x: Float, y: Float, width: Float) = FocusBox(BoxKind.Face, false, x, y, width, width * 1.5f)

    @Test
    fun `a small face is looked at enlarged, and the hand ends up where it is in the whole picture`() {
        var looked: Bitmap? = null
        val hands = handsNear(listOf(face(0.5f, 0.5f, 0.04f)), picture) { looked = it; listOf(OpenHand(0.5f, 0.5f, 0.5f, 0.25f)) }!!
        assertEquals(360, looked!!.width)
        assertTrue(looked!!.height < 300)
        val hand = hands.single()
        assertEquals(0.5f, hand.wristX, 0.01f)
        assertTrue(hand.wristY in 0.4f..0.5f && hand.tipY < hand.wristY)
    }

    @Test
    fun `a large face means the whole picture, and a face at the edge does not reach outside`() {
        var looked: Bitmap? = null
        handsNear(listOf(face(0.5f, 0.5f, 0.3f)), picture) { looked = it; emptyList() }
        assertEquals(picture, looked)
        handsNear(listOf(face(0.99f, 0.02f, 0.05f)), picture) { looked = it; emptyList() }
        assertTrue(looked!!.width < 400)
    }

    @Test
    fun `a head that is nearly out of the picture leaves nothing tiny to look at`() {
        for ((x, y) in listOf(1.2f to 0.5f, -0.2f to 0.5f, 0.5f to 1.3f, 1.19f to 1.2f)) {
            handsNear(listOf(face(x, y, 0.04f)), picture) { assertTrue("$x $y: ${it.width} x ${it.height}", it.width >= 48 && it.height >= 48); emptyList() }
        }
    }

    @Test
    fun `a flat log picture gets contrast, a normal one stays as it is`() {
        fun picture(dark: Int, bright: Int) = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).also { bitmap ->
            for (x in 0 until 200) for (y in 0 until 100) (dark + (bright - dark) * x / 199).let { bitmap.setPixel(x, y, Color.rgb(it, it, it)) }
        }
        val flat = Contrast().of(picture(90, 160))
        assertTrue(Color.red(flat.getPixel(3, 50)) < 40 && Color.red(flat.getPixel(196, 50)) > 210)
        val normal = picture(5, 250)
        assertEquals(normal, Contrast().of(normal))
    }

    @Test
    fun `a phone that cannot find hands says so`() = assertNull(handsNear(listOf(face(0.5f, 0.5f, 0.04f)), picture) { null })
}
