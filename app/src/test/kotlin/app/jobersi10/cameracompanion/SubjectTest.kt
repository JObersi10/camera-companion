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
import app.jobersi10.cameracompanion.edit.LocalEdit
import app.jobersi10.cameracompanion.edit.MaskShape
import app.jobersi10.cameracompanion.edit.PartFinder
import app.jobersi10.cameracompanion.edit.certain
import app.jobersi10.cameracompanion.edit.connectedWith
import app.jobersi10.cameracompanion.edit.PhotoPart
import app.jobersi10.cameracompanion.edit.isSure
import app.jobersi10.cameracompanion.edit.onlyThem
import app.jobersi10.cameracompanion.gestures.ThingMask
import app.jobersi10.cameracompanion.edit.withoutSurroundings
import app.jobersi10.cameracompanion.edit.zoneAround
import app.jobersi10.cameracompanion.ui.EditorState
import app.jobersi10.cameracompanion.ui.PartTool
import app.jobersi10.cameracompanion.ui.PartTools
import app.jobersi10.cameracompanion.ui.ZoomState
import kotlin.random.Random
import kotlinx.coroutines.Job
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
    fun `a tap on a building leaves out the grass, also without a hard edge between them`() {
        // Within a tenth of the photo, grey turns into green so slowly that no step of it is an edge.
        fun mixed(from: Int, to: Int, share: Float) = (from + (to - from) * share).toInt()
        val place = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply {
            for (y in 0 until height) for (x in 0 until width) {
                val grass = ((y - 100) / 30f).coerceIn(0f, 1f)
                setPixel(x, y, android.graphics.Color.rgb(mixed(150, 90, grass), mixed(145, 130, grass), mixed(135, 50, grass)))
            }
        }
        val found = zoneAround(place, 0.5f, 0.45f)
        assertTrue(found.at(0.5f, 0.45f) > 0.9f && found.at(0.5f, 0.35f) > 0.9f && found.at(0.58f, 0.45f) > 0.9f)
        assertTrue("no grass: ${found.at(0.5f, 0.65f)}", found.at(0.5f, 0.65f) < 0.1f)
    }

    @Test
    fun `things elsewhere that look alike are left out`() {
        val answer = FloatArray(80) { if (it % 8 in listOf(0, 1, 6, 7)) 0.9f else 0.05f }
        val kept = connectedWith(answer, 8, 0.1f, 0.5f)
        assertTrue(kept.withIndex().all { (at, value) -> (value > 0) == (at % 8 < 2) })
    }

    @Test
    fun `a tap leaves out what is only half certain beside the thing`() {
        // A house, a hedge that might belong to it, and more that is surely part of nothing.
        val kept = connectedWith(certain(floatArrayOf(0.95f, 0.9f, 0.7f, 0.45f, 0.35f, 0.1f)), 6, 0f, 0f)
        assertTrue(kept[0] == 1f && kept[1] == 1f && kept[2] > 0.5f)
        assertTrue(kept.drop(3).all { it == 0f })
    }

    @Test
    fun `grass that came along with a hedge is left out, but the patches of a cow stay`() {
        val (grass, hedge, white, black) = listOf(0xff6a8a3c, 0xff28301f, 0xfff0ece4, 0xff1c1a1c).map(Long::toInt)
        fun photo(color: (Int, Int) -> Int) = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).apply { for (y in 0 until 200) for (x in 0 until 200) setPixel(x, y, color(x, y)) }
        // The network was certain about a strip of grass above the hedge as well.
        val garden = photo { _, y -> if (y in 100..139) hedge else grass }
        val kept = withoutSurroundings(garden, FloatArray(40_000) { if (it / 200 in 80..139) 1f else 0f }, 200, 0.5f, 0.6f)
        assertEquals(1f, kept[120 * 200 + 100])
        assertEquals(1f, kept[120 * 200 + 10])
        assertEquals(0f, kept[88 * 200 + 100])
        val cow = photo { x, y -> if (x in 50..149 && y in 70..139) (if (x / 25 % 2 == 0) white else black) else grass }
        val answer = FloatArray(40_000) { if (it % 200 in 50..149 && it / 200 in 70..139) 1f else 0f }
        val whole = withoutSurroundings(cow, answer, 200, 0.3f, 0.5f)
        assertTrue((75..135).all { y -> (55..144).all { x -> whole[y * 200 + x] == 1f } })
    }

    @Test
    fun `one person is selected without the trousers of somebody behind them`() {
        // Ten columns: them, somebody else, and a wall that looks alike. The network for things takes all of it.
        val mine = ThingMask(10, 1, floatArrayOf(0.95f, 0.95f, 0.9f, 0.5f, 0.2f, 0.1f, 0f, 0f, 0f, 0f))
        val other = ThingMask(10, 1, floatArrayOf(0f, 0f, 0.1f, 0.6f, 0.9f, 0.9f, 0.3f, 0f, 0f, 0f))
        val thing = ThingMask(10, 1, FloatArray(10) { 1f })
        assertEquals(listOf(1f, 1f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f), onlyThem(mine, listOf(other), thing).map { if (it < 0.1f) 0f else it })
        assertTrue("the exact edge decides where it is half certain", onlyThem(mine, emptyList(), thing)[3] > 0.9f)
        assertEquals("their own face is theirs, whatever the other network says", 1f, onlyThem(mine, emptyList(), ThingMask(10, 1, FloatArray(10)))[0])
    }

    @Test
    fun `a closer look lands at the right place of the photo, and knows when it cuts somebody off`() {
        val part = PhotoPart.around(0.9f, 0.5f, 0.5f)
        assertEquals(0.8f, part.inside(0.9f, 0.5f).first, 0.001f)
        val photo = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        assertEquals(100 to 50, part.of(photo).run { width to height })
        val answer = FloatArray(100) { if (it % 10 == 0) 1f else 0f }
        val whole = part.spread(answer, 10, 20, 20)
        assertTrue((0 until 20).all { row -> (whole[row * 20 + 10] == 1f) == (row in 5..14) && whole[row * 20 + 9] == 0f })
        assertTrue("goes on to the left", part.cutsOff(ThingMask(10, 10, answer)))
        assertFalse("the photo itself ends to the right", part.cutsOff(ThingMask(10, 10, FloatArray(100) { if (it % 10 == 9 && it / 10 in 2..7) 1f else 0f })))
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
    fun `a swipe selects everything it crosses, and only the brush paints`() = runBlocking {
        val photo = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888)
        val state = EditorState(null)
        val tools = PartTools().apply { reach = 20f }
        val zoom = ZoomState().apply { measure(Size(80f, 80f), Size(80f, 80f)) }
        val finder = Columns()
        suspend fun swipe(isComplete: Boolean = true, vararg places: Float) {
            var sweeping: Job? = null
            val handler = tools.dragHandler(state, zoom, photo) { sweeping = launch { tools.sweep(context, state, zoom, photo, finder) } }!!
            assertTrue(handler.onStart(Offset(places.first(), 40f)))
            places.forEach { handler.onMove(Offset(it, 40f)) }
            handler.onEnd(isComplete)
            sweeping?.join()
        }
        fun columns() = (state.edits.locals.single().shape as MaskShape.Found).grid.values.take(8).map { it.toInt() != 0 }
        swipe(isComplete = false, 5f, 35f)
        assertTrue("two fingers zoom", state.edits.locals.isEmpty())
        swipe(places = floatArrayOf(5f, 16f, 27f))
        assertEquals(listOf(true, true, true, false, false, false, false, false), columns())
        swipe(places = floatArrayOf(65f, 75f))
        assertEquals("more of it", listOf(true, true, true, false, false, false, true, false), columns())
        assertNull("no brush", state.local!!.touchUp)
        tools.use(PartTool.Remove)
        swipe(places = floatArrayOf(5f, 16f))
        assertEquals("taken away again", listOf(false, false, true, false, false, false, true, false), columns())
        tools.use(PartTool.Add)
        swipe(places = floatArrayOf(40f, 52f))
        assertNull("still no brush", state.local!!.touchUp)
        tools.use(PartTool.Paint)
        swipe(places = floatArrayOf(40f, 60f))
        assertEquals(1, state.local!!.touchUp!!.strokes.size)
    }

    @Test
    fun `once nothing is selected any more, a touch selects again instead of removing from nothing`() = runBlocking {
        val photo = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888)
        val zoom = ZoomState().apply { measure(Size(80f, 80f), Size(80f, 80f)) }
        for (way in listOf("removed", "undone", "deleted")) for (isSwipe in listOf(true, false)) {
            val state = EditorState(null)
            val tools = PartTools().apply { reach = 20f }
            val finder = Columns()
            suspend fun touch(x: Float) {
                if (!isSwipe) return tools.tap(context, Offset(x, 40f), state, zoom, photo, finder)
                var sweeping: Job? = null
                val handler = tools.dragHandler(state, zoom, photo) { sweeping = launch { tools.sweep(context, state, zoom, photo, finder) } }!!
                handler.onMove(Offset(x, 40f))
                handler.onEnd(true)
                sweeping?.join()
            }
            touch(5f)
            assertEquals(way, 1, state.edits.locals.size)
            tools.use(PartTool.Remove)
            when (way) {
                "removed" -> touch(5f)
                "undone" -> state.undo()
                else -> { state.change(1, state.edits.copy(locals = emptyList())); state.selected = null }
            }
            assertTrue(way, state.edits.locals.isEmpty())
            touch(65f)
            assertEquals("$way, by ${if (isSwipe) "swiping" else "tapping"}", 1, state.edits.locals.size)
            assertEquals(PartTool.None, tools.tool)
        }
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

    @Test
    fun `parts change places until there is none left to go to`() {
        val state = EditorState(null)
        for (id in listOf("a", "b", "c")) state.addLocal(R.string.part_light, LocalEdit(id, MaskShape.LightRange(0f, 1f)))
        assertTrue(state.moveLocal("a", 1) && state.moveLocal("a", 1))
        assertFalse(state.moveLocal("a", 1))
        assertEquals(listOf("b", "c", "a"), state.edits.locals.map { it.id })
    }
}
