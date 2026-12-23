package io.github.jobersi10.cameracompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import io.github.jobersi10.cameracompanion.media.DeepPhoto
import java.nio.ByteBuffer
import java.nio.ByteOrder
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

    /** The same photo twice: as a normal picture, and with 16 bits per colour. */
    private fun deep(width: Int, height: Int, value: (x: Int, y: Int, color: Int) -> Int): DeepPhoto {
        val memory = ByteBuffer.allocateDirect(width * height * 6).order(ByteOrder.nativeOrder())
        for (y in 0 until height) for (x in 0 until width) for (color in 0..2) memory.putShort(value(x, y, color).toShort())
        memory.rewind()
        return DeepPhoto(width, height, memory)
    }

    @Test
    fun `RAW files are turned, cropped and developed like normal pictures`() {
        val level = { x: Int, y: Int, color: Int -> (20 + x * 5 + y * 3 + color * 10) }
        val normal = Bitmap.createBitmap(30, 20, Bitmap.Config.ARGB_8888)
        for (y in 0 until 20) for (x in 0 until 30) normal.setPixel(x, y, Color.rgb(level(x, y, 0), level(x, y, 1), level(x, y, 2)))
        val raw = deep(30, 20) { x, y, color -> level(x, y, color) * 257 }
        val edits = listOf(PhotoEdits(), PhotoEdits(exposure = 0.3f, sharpness = 0.5f)) +
            (0..3).flatMap { listOf(PhotoEdits(turns = it, crop = CropShape.Square, warmth = 0.2f), PhotoEdits(turns = it, angle = 4f, shadows = 0.4f)) }
        edits.forEach { edit ->
            val expected = edit.applyTo(normal)
            val actual = edit.applyTo(raw)
            assertEquals(edit.toString(), expected.width to expected.height, actual.width to actual.height)
            // At the very edge, Android mixes in the empty space around a turned picture.
            for (y in 2 until expected.height - 2) for (x in 2 until expected.width - 2) {
                assertEquals("$edit at $x, $y", Color.green(expected.getPixel(x, y)).toFloat(), Color.green(actual.getPixel(x, y)).toFloat(), 3f)
            }
        }
    }

    @Test
    fun `brightened shadows keep shades that a normal picture has lost`() {
        // All of these are the same dark grey in a normal picture.
        val raw = deep(16, 1) { x, _, _ -> 10 * 257 + x * 15 }
        val shades = PhotoEdits(exposure = 1f, shadows = 1f).applyTo(raw).let { picture -> (0 until 16).map { picture.getPixel(it, 0) }.distinct() }
        assertTrue("${shades.size} shades", shades.size >= 4)
    }
}
