package io.github.jobersi10.cameracompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
        assertEquals(120f, Color.green(PhotoEdits(exposure = 0.5f).applyTo(photo).getPixel(3, 1)).toFloat(), 1f)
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

    @Test
    fun `light sliders act where they should and never fold the tones over`() {
        val all = listOf(-1f, -0.5f, 0.5f, 1f).flatMap {
            listOf(PhotoEdits(exposure = it), PhotoEdits(contrast = it), PhotoEdits(blacks = it), PhotoEdits(whites = it),
                PhotoEdits(highlights = it * 0.8f), PhotoEdits(shadows = it * 0.8f))
        }
        for (edits in all) {
            val tones = List(256) { edits.tone(it / 255f) }
            assertTrue("$edits", tones.zipWithNext().all { (a, b) -> b >= a - 0.002f })
        }
        assertTrue(PhotoEdits(shadows = 1f).tone(0.2f) > 0.28f)
        assertEquals(0.9f, PhotoEdits(shadows = 1f).tone(0.9f), 0.01f)
        assertTrue(PhotoEdits(highlights = -1f).tone(0.8f) < 0.72f)
        assertTrue(PhotoEdits(exposure = 0.5f).tone(1f) > 0.99f && PhotoEdits(exposure = 0.5f).tone(0.6f) < 0.99f)
    }

    @Test
    fun `automatic removes part of a colour cast`() {
        val bluish = IntArray(1000) { val level = 80 + it % 80; Color.rgb(level - 8, level, level + 12) }
        assertTrue(PhotoEdits.automatic(bluish).warmth > 0.1f)
        val neutral = IntArray(1000) { val level = 80 + it % 80; Color.rgb(level, level, level) }
        assertEquals(0f, PhotoEdits.automatic(neutral).warmth, 0.01f)
    }

    @Test
    fun `cropping and straightening leave no empty corners`() {
        val white = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        for (crop in CropShape.entries + null) for (angle in listOf(-15f, 4f, 15f)) {
            val result = PhotoEdits(angle = angle, crop = crop).applyTo(white)
            crop?.let { assertEquals(it.ratio, result.width.toFloat() / result.height, 0.02f) }
            for (x in listOf(1, result.width - 2)) for (y in listOf(1, result.height - 2)) {
                assertEquals("$crop $angle", Color.WHITE, result.getPixel(x, y))
            }
        }
    }

    /** A horizon and a tower, both turned by [degrees] clockwise. */
    private fun scene(degrees: Float): FloatArray {
        val bitmap = Bitmap.createBitmap(480, 320, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        Canvas(bitmap).apply {
            drawColor(Color.rgb(200, 200, 200))
            rotate(degrees, 240f, 160f)
            drawRect(-200f, 190f, 700f, 600f, paint.apply { color = Color.rgb(60, 60, 60) })
            drawRect(300f, 60f, 340f, 190f, paint.apply { color = Color.rgb(100, 100, 100) })
        }
        val pixels = IntArray(480 * 320).also { bitmap.getPixels(it, 0, 480, 0, 0, 480, 320) }
        return FloatArray(pixels.size) { Color.green(pixels[it]).toFloat() }
    }

    @Test
    fun `a slanted horizon is levelled and a picture without lines is left alone`() {
        for (slant in listOf(-7f, -2.5f, 0f, 1.2f, 6f)) {
            assertEquals(-slant, levelAngle(scene(slant), 480, 320)!!, 0.3f)
        }
        val random = java.util.Random(4)
        assertEquals(null, levelAngle(FloatArray(480 * 320) { random.nextInt(256).toFloat() }, 480, 320))
        assertEquals(null, levelAngle(FloatArray(480 * 320) { 100f }, 480, 320))
    }
}
