package app.jobersi10.cameracompanion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.test.core.app.ApplicationProvider
import app.jobersi10.cameracompanion.edit.Focus
import app.jobersi10.cameracompanion.edit.MaskGrid
import app.jobersi10.cameracompanion.edit.MaskShape
import app.jobersi10.cameracompanion.edit.PartFinder
import app.jobersi10.cameracompanion.edit.connectedWith
import app.jobersi10.cameracompanion.edit.isSure
import app.jobersi10.cameracompanion.edit.zoneAround
import app.jobersi10.cameracompanion.ui.EditorState
import app.jobersi10.cameracompanion.ui.PartTool
import app.jobersi10.cameracompanion.ui.PartTools
import app.jobersi10.cameracompanion.ui.ZoomState
import kotlin.random.Random
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
class SubjectTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun mask(columns: IntRange) = MaskGrid(8, 8, ByteArray(64) { if (it % 8 in columns) -1 else 0 })

    /** Leaves of a tree, or something like it: soft blots on the left, and sharp ones from [sharpFrom] on. */
    private fun photo(sharpFrom: Float): Bitmap {
        val width = 600
        val height = 400
        val random = Random(1)
        fun noise(cell: Int): Bitmap {
            val small = Bitmap.createBitmap(width / cell, height / cell, Bitmap.Config.ARGB_8888)
            for (y in 0 until small.height) for (x in 0 until small.width) small.setPixel(x, y, random.nextInt(40, 216).let { 0xff shl 24 or (it shl 16) or (it shl 8) or it })
            return Bitmap.createScaledBitmap(small, width, height, cell > 10)
        }
        val soft = noise(20)
        val sharp = noise(4)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            for (y in 0 until height) for (x in 0 until width) setPixel(x, y, (if (x >= width * sharpFrom) sharp else soft).getPixel(x, y))
        }
    }

    @Test
    fun `a blurred wall is no subject when something else is in focus`() {
        val focus = Focus.of(photo(sharpFrom = 0.75f))
        for (found in listOf(null, mask(0..3))) {
            val instead = requireNotNull(focus.insteadOf(found))
            fun at(x: Float) = instead[focus.height / 2 * focus.width + (x * focus.width).toInt()]
            assertTrue(at(0.9f) > 0.9f)
            assertTrue(at(0.3f) < 0.1f)
        }
        assertNull("what is in focus stays the subject", focus.insteadOf(mask(6..7)))
        assertNull("a landscape is sharp everywhere", Focus.of(photo(sharpFrom = 0f)).insteadOf(null))
    }

    @Test
    fun `a tap on a plain wall selects a zone around it, which stops at an edge`() {
        val wall = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply {
            for (y in 0 until height) for (x in 0 until width) setPixel(x, y, if (x < 90) 0xff8a6a50.toInt() else 0xff203050.toInt())
        }
        val found = zoneAround(wall, 0.2f, 0.5f)
        assertTrue(found.at(0.2f, 0.5f) > 0.9f && found.at(0.27f, 0.5f) > 0.9f && found.at(0.13f, 0.5f) > 0.9f)
        assertTrue("not beyond the edge", found.at(0.34f, 0.5f) < 0.1f)
        assertTrue("the same wall far away was not meant", found.at(0.2f, 0.02f) < 0.1f)
    }

    @Test
    fun `things elsewhere that look alike are left out`() {
        val answer = FloatArray(80) { if (it % 8 in listOf(0, 1, 6, 7)) 0.9f else 0.05f }
        val kept = connectedWith(answer, 8, 0.1f, 0.5f)
        assertTrue(kept.withIndex().all { (at, value) -> (value > 0) == (at % 8 < 2) })
    }

    @Test
    fun `half certain guesses are no subject`() {
        assertTrue(isSure(FloatArray(100) { if (it < 30) 1f else if (it < 50) 0.5f else 0f }))
        assertFalse(isSure(FloatArray(100) { if (it < 2) 1f else if (it < 50) 0.5f else 0f }))
        assertFalse(isSure(FloatArray(100)))
    }

    /** Things are as wide as a column. The first answer takes longest. */
    private class Columns : PartFinder {
        var asked = 0
        override suspend fun subject(photo: Bitmap): MaskGrid? = null
        override suspend fun sky(photo: Bitmap): MaskGrid? = null
        override suspend fun thing(photo: Bitmap, x: Float, y: Float): MaskGrid {
            repeat(if (asked++ == 0) 50 else 1) { yield() }
            return MaskGrid(8, 8, ByteArray(64) { if (it % 8 == (x * 8).toInt()) -1 else 0 })
        }
        override fun close() = Unit
    }

    @Test
    fun `several quick taps select several things together, and only the button for removing takes one away`() = runBlocking {
        val photo = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888)
        val state = EditorState(null)
        val tools = PartTools()
        val zoom = ZoomState().apply { measure(Size(80f, 80f), Size(80f, 80f)) }
        val finder = Columns()
        fun tap(x: Float) = launch { tools.tap(context, Offset(x, 40f), state, zoom, photo, finder) }
        fun columns() = (state.edits.locals.single().shape as MaskShape.Found).grid.values.take(8).map { it.toInt() != 0 }
        // All of them before the first is answered.
        listOf(tap(5f), tap(35f), tap(65f)).forEach { it.join() }
        assertEquals(listOf(true, false, false, true, false, false, true, false), columns())
        assertNotNull(state.local)
        tap(35f).join()
        assertEquals("a second tap changes nothing", listOf(true, false, false, true, false, false, true, false), columns())
        tools.use(PartTool.Remove)
        tap(35f).join()
        assertEquals(listOf(true, false, false, false, false, false, true, false), columns())
        tap(5f).join()
        tap(65f).join()
        assertTrue("nothing is left of it", state.edits.locals.isEmpty() && state.local == null)
        tools.use(PartTool.None)
        // After "Done", a tap begins a part of its own.
        tap(5f).join()
        state.selected = null
        tap(35f).join()
        assertEquals(2, state.edits.locals.size)
    }

    @Test
    fun `the frame for cropping hears that a turned photo has another shape`() {
        val zoom = ZoomState().apply { measure(Size(900f, 900f), Size(300f, 200f)) }
        // What is drawn over the photo is only drawn again when something that it has read has changed.
        val corner = derivedStateOf { zoom.placeOnScreen(Offset(1f, 1f)) }
        assertEquals(Offset(900f, 750f), corner.value)
        zoom.measure(Size(900f, 900f), Size(200f, 300f))
        assertEquals(Offset(750f, 900f), corner.value)
    }

    @Test
    fun `the page says when there is no subject`() = runBlocking {
        val tools = PartTools()
        assertFalse(tools.hasNoSubject)
        tools.look(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888), Columns())
        assertTrue(tools.hasNoSubject)
    }
}
