package io.github.jobersi10.cameracompanion

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class PhotoEditsTest {
    /** Four by two, with a red pixel in the top left corner on grey. */
    private val photo = Bitmap.createBitmap(4, 2, Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.rgb(60, 60, 60))
        setPixel(0, 0, Color.RED)
    }

    @Test
    fun `no edits leave the photo as it is`() {
        assertTrue(PhotoEdits().applyTo(photo).sameAs(photo))
    }

    @Test
    fun `a quarter turn moves the top left corner to the top right`() {
        val turned = PhotoEdits(turns = 1).applyTo(photo)
        assertEquals(2 to 4, turned.width to turned.height)
        assertEquals(Color.RED, turned.getPixel(1, 0))
    }

    @Test
    fun `one stop doubles brightness and full desaturation removes colour`() {
        assertEquals(120, Color.green(PhotoEdits(exposure = 0.5f).applyTo(photo).getPixel(3, 1)))
        val gray = PhotoEdits(saturation = -1f).applyTo(photo).getPixel(0, 0)
        assertEquals(Color.red(gray).toFloat(), Color.blue(gray).toFloat(), 1f)
    }

    @Test
    fun `automatic brightens dark photos without clipping bright ones`() {
        fun gray(level: Int) = Color.rgb(level, level, level)
        assertTrue(PhotoEdits.automatic(IntArray(1000) { gray(20 + it % 60) }).exposure > 0.2f)
        val highContrast = PhotoEdits.automatic(IntArray(1000) { gray(if (it < 700) 40 else 250) })
        assertEquals(0f, highContrast.exposure, 0.01f)
        assertTrue(PhotoEdits.automatic(IntArray(0)).isUnchanged)
    }
}
