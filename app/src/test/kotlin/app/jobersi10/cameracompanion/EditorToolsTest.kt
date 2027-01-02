package app.jobersi10.cameracompanion

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.jobersi10.cameracompanion.edit.ChannelCurves
import app.jobersi10.cameracompanion.edit.ColorGrade
import app.jobersi10.cameracompanion.edit.CropFrame
import app.jobersi10.cameracompanion.edit.Curve
import app.jobersi10.cameracompanion.edit.EditStore
import app.jobersi10.cameracompanion.edit.EditVersion
import app.jobersi10.cameracompanion.edit.FoundKind
import app.jobersi10.cameracompanion.edit.HueChange
import app.jobersi10.cameracompanion.edit.LocalEdit
import app.jobersi10.cameracompanion.edit.MaskGrid
import app.jobersi10.cameracompanion.edit.MaskShape
import app.jobersi10.cameracompanion.edit.PhotoRecord
import app.jobersi10.cameracompanion.edit.PlaceMap
import app.jobersi10.cameracompanion.edit.Stroke
import app.jobersi10.cameracompanion.edit.Tone
import app.jobersi10.cameracompanion.edit.editsOfJson
import app.jobersi10.cameracompanion.edit.neutral
import app.jobersi10.cameracompanion.edit.refine
import app.jobersi10.cameracompanion.edit.toJson
import app.jobersi10.cameracompanion.edit.towards
import app.jobersi10.cameracompanion.ui.EditorState
import app.jobersi10.cameracompanion.ui.FrameGrip
import app.jobersi10.cameracompanion.ui.gripOf
import app.jobersi10.cameracompanion.ui.moved
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class EditorToolsTest {
    private val everything = PhotoEdits(
        exposure = 0.25f, contrast = -0.5f, warmth = 0.1f, noise = 0.3f, fringes = 0.2f, vertical = -0.4f, turns = 3, isMirrored = true, angle = 2.5f, crop = CropShape.Wide,
        frame = CropFrame(0.1f, 0.2f, 0.9f, 0.8f), curves = ChannelCurves(all = Curve(listOf(0.25f to 0.2f, 0.75f to 0.8f)), blue = Curve(listOf(0.5f to 0.6f))),
        mixer = mapOf(5 to HueChange(0.1f, -0.2f, 0.3f)), grade = ColorGrade(shadows = Tone(200f, 0.3f)), lut = "film.cube", lutStrength = 0.5f,
        locals = listOf(
            LocalEdit("a", MaskShape.Linear(0f, 0f, 0f, 1f), exposure = 0.5f, isInverted = true, blur = 0.25f),
            LocalEdit("b", MaskShape.Radial(0.5f, 0.5f, 0.2f, 0.3f, 0.4f), MaskShape.Brush(listOf(Stroke(listOf(0.1f, 0.2f), 0.05f, true)), 1.5f)),
            LocalEdit("c", MaskShape.ColorRange(10, 20, 30, 0.5f)), LocalEdit("d", MaskShape.LightRange(0.25f, 0.75f, 0.1f)),
            LocalEdit("e", MaskShape.Point(0.25f, 0.5f, 0.2f, 1, 2, 3, 1.5f)),
        ),
    )

    @Test
    fun `edits come back from a file as they were`() {
        assertEquals(everything, editsOfJson(JSONObject(everything.toJson().toString())))
        assertEquals("{}", PhotoEdits().toJson().toString())
        assertNull(editsOfJson(JSONObject("""{"frame":[0.1]}""")))
        assertNull(editsOfJson(JSONObject("""{"exposure":"bright"}""")))
    }

    @Test
    fun `a found part keeps its shape in a file`() {
        val grid = MaskGrid(4, 3, ByteArray(12) { (it * 20).toByte() })
        val edits = PhotoEdits(locals = listOf(LocalEdit("x", MaskShape.Found(FoundKind.Sky, grid), clarity = 0.5f)))
        val back = editsOfJson(JSONObject(edits.toJson().toString()))!!.locals.single()
        assertArrayEquals(grid.values, (back.shape as MaskShape.Found).grid.values)
        assertEquals(0.5f, back.clarity, 0f)
    }

    @Test
    fun `a photo that is opened again at once shows what was just saved`() = runTest {
        val store = EditStore(ApplicationProvider.getApplicationContext<CompanionApplication>())
        val photo = Uri.parse("content://photos/soon")
        repeat(200) { round ->
            val edits = PhotoEdits(exposure = 0.1f + round / 1000f)
            store.saveSoon(photo, PhotoRecord(listOf(EditVersion("", edits))))
            assertEquals("Round $round", edits, store.record(photo)?.versions?.single()?.edits)
        }
        store.save(photo, PhotoRecord(listOf(EditVersion("", PhotoEdits()))))
    }

    @Test
    fun `edits, versions and presets are remembered`() = runTest {
        val context = ApplicationProvider.getApplicationContext<CompanionApplication>()
        val photo = Uri.parse("content://photos/1")
        EditStore(context).apply {
            save(photo, PhotoRecord(listOf(EditVersion("", PhotoEdits(exposure = 0.5f)), EditVersion("Mono", PhotoEdits(saturation = -1f))), 1))
            addPreset("Mine", everything)
            setExport(ExportOptions(ExportFormat.Png, 80, 2048, keepsPlace = false))
        }
        val later = EditStore(context).apply { load() }
        assertEquals(listOf("", "Mono"), later.record(photo)!!.versions.map { it.name })
        assertEquals(1, later.record(photo)!!.current)
        assertNull(later.record(Uri.parse("content://photos/2")))
        // A preset is a look. How one photo was cropped does not belong to it.
        assertEquals(everything.lookOnly, later.presets.value.single().edits)
        assertEquals(ExportOptions(ExportFormat.Png, 80, 2048, keepsPlace = false), later.export.value)
        val file = File(context.cacheDir, "presets.json")
        assertTrue(later.exportPresets(Uri.fromFile(file)))
        later.deletePreset("Mine")
        assertEquals(1, later.importPresets(Uri.fromFile(file)))
        assertNull(later.importPresets(Uri.fromFile(file.apply { writeText("no presets") })))
        assertEquals("Mine", later.presets.value.single().name)
        later.save(photo, PhotoRecord(listOf(EditVersion("", PhotoEdits()))))
        assertNull(later.record(photo))
    }

    @Test
    fun `undo goes back a whole slider move and a new change drops what was undone`() {
        val state = EditorState(null)
        for (step in 1..10) state.change(1, PhotoEdits(exposure = step / 10f), now = 1000L + step * 50)
        state.change(2, state.edits.copy(contrast = 0.5f), now = 1600)
        assertEquals(3, state.steps.size)
        state.undo()
        assertEquals(PhotoEdits(exposure = 1f), state.edits)
        state.undo()
        assertTrue(state.edits.isUnchanged && !state.canUndo)
        state.redo()
        state.change(3, state.edits.copy(tint = 0.1f), now = 9000)
        assertFalse(state.canRedo)
        assertEquals(PhotoEdits(exposure = 1f, tint = 0.1f), state.edits)
        state.addVersion("Second")
        state.change(3, PhotoEdits(tint = 0.9f), now = 20_000)
        state.open(0)
        assertEquals(0.1f, state.edits.tint, 0f)
        state.open(1)
        state.removeVersion()
        assertEquals(1, state.versions.size)
    }

    @Test
    fun `places are found again in the turned, leaning and cropped photo`() {
        for (turns in 0..3) for (mirrored in listOf(false, true)) {
            val edits = PhotoEdits(turns = turns, isMirrored = mirrored, angle = 6f, vertical = 0.4f, horizontal = -0.3f, frame = CropFrame(0.2f, 0.1f, 0.8f, 0.7f))
            val map = PlaceMap(edits, 3000, 2000)
            for (x in listOf(0.3f, 0.5f, 0.7f)) for (y in listOf(0.4f, 0.6f)) {
                val (column, row) = map.toResult(x, y)
                val (backX, backY) = map.toOriginal(column, row)
                assertEquals("$edits", x, backX, 0.002f)
                assertEquals("$edits", y, backY, 0.002f)
            }
        }
    }

    @Test
    fun `mirroring and turning act on what is seen`() {
        val photo = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLACK)
            for (x in 0 until 10) for (y in 0 until 10) setPixel(x, y, Color.RED)
        }
        fun corner(edits: PhotoEdits) = edits.applyTo(photo).let { seen ->
            listOf(2 to 2, seen.width - 3 to 2, 2 to seen.height - 3, seen.width - 3 to seen.height - 3).indexOfFirst { (x, y) -> Color.red(seen.getPixel(x, y)) > 200 }
        }
        assertEquals(0, corner(PhotoEdits(exposure = 0.01f)))
        assertEquals(1, corner(PhotoEdits().mirrored()))
        assertEquals(2, corner(PhotoEdits().flipped()))
        assertEquals(1, corner(PhotoEdits().turned()))
        assertEquals(0, corner(PhotoEdits().turned().mirrored()))
        assertEquals(3, corner(PhotoEdits().turned().flipped()))
        // The frame turns along: the red corner stays in it.
        val framed = PhotoEdits(frame = CropFrame(0f, 0f, 0.25f, 0.5f)).turned().mirrored().turned().flipped()
        assertEquals(Color.RED, framed.applyTo(photo).getPixel(4, 4))
    }

    @Test
    fun `the crop frame keeps its shape and stays in the photo`() {
        val frame = CropFrame(0.2f, 0.2f, 0.8f, 0.8f)
        assertEquals(FrameGrip.TopLeft, gripOf(frame, 0.21f, 0.19f, 0.05f, 0.05f))
        assertEquals(FrameGrip.Inside, gripOf(frame, 0.5f, 0.5f, 0.05f, 0.05f))
        assertEquals(FrameGrip.Right, gripOf(frame, 0.79f, 0.5f, 0.05f, 0.05f))
        assertNull(gripOf(frame, 0.05f, 0.5f, 0.05f, 0.05f))
        val aside = frame.moved(FrameGrip.Inside, 0.9f, -0.9f, null)
        assertEquals(1f, aside.right, 1e-5f)
        assertEquals(0f, aside.top, 1e-5f)
        for (grip in FrameGrip.entries) for (dx in listOf(-0.5f, -0.1f, 0.3f)) for (dy in listOf(-0.4f, 0.2f, 0.6f)) for (ratio in listOf(null, 0.5f, 1f, 1.6f)) {
            val start = ratio?.let { CropFrame.centered(it, 1f) } ?: frame
            val moved = start.moved(grip, dx, dy, ratio)
            assertTrue("$grip $dx $dy $ratio $moved", moved.left >= -1e-4 && moved.top >= -1e-4 && moved.right <= 1.0001 && moved.bottom <= 1.0001 && moved.width > 0.04f)
            if (ratio != null) assertEquals("$grip $dx $dy", ratio, moved.width / moved.height, 0.01f)
        }
    }

    @Test
    fun `a rough mask snaps to the edges in the photo`() {
        // A dark circle on a bright wall, and a mask that is too large, coarse and soft.
        val photo = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888)
        Canvas(photo).apply {
            drawColor(Color.rgb(210, 205, 190))
            drawCircle(150f, 100f, 60f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(40, 60, 90) })
        }
        val rough = FloatArray(40 * 40) { index ->
            val x = (index % 40 + 0.5f) / 40 * 300 - 150
            val y = (index / 40 + 0.5f) / 40 * 200 - 100
            ((66 - kotlin.math.hypot(x, y)) / 14 + 0.5f).coerceIn(0f, 1f)
        }
        val mask = refine(photo, rough, 40, 40)
        fun at(distance: Float) = mask.at((150 + distance) / 300, 0.5f)
        assertTrue("inside ${at(55f)}", at(55f) > 0.9f)
        assertTrue("outside ${at(64f)}", at(64f) < 0.35f)
        assertTrue("middle ${at(0f)}, far ${at(90f)}", at(0f) > 0.98f && at(90f) < 0.02f)
    }

    @Test
    fun `blurring the background leaves the subject sharp and without a glow`() {
        val photo = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        for (y in 0 until 100) for (x in 0 until 200) photo.setPixel(x, y, if (x < 100) Color.RED else if (x / 4 % 2 == 0) Color.WHITE else Color.BLACK)
        val left = MaskGrid(200, 100, ByteArray(20_000) { if (it % 200 < 100) -1 else 0 })
        val result = PhotoEdits(locals = listOf(LocalEdit("a", MaskShape.Found(FoundKind.Subject, left), isInverted = true, blur = 0.5f))).applyTo(photo)
        assertEquals(Color.RED, result.getPixel(60, 50))
        val stripes = (150 until 170).map { Color.green(result.getPixel(it, 50)) }
        assertTrue("$stripes", stripes.max() - stripes.min() < 25)
        val beside = result.getPixel(106, 50)
        assertTrue("red ${Color.red(beside)} next to green ${Color.green(beside)}", Color.red(beside) - Color.green(beside) < 40)
    }

    @Test
    fun `exports keep to their size and TIFF files are complete`() {
        val photo = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(10, 20, 30)) }
        assertEquals(100 to 66, photo.limitedTo(100).let { it.width to it.height })
        assertEquals(photo, photo.limitedTo(400))
        val bytes = ByteArrayOutputStream().also { photo.writeAs(ExportFormat.Tiff, 90, it) }.toByteArray()
        assertEquals("II", String(bytes, 0, 2))
        assertArrayEquals(byteArrayOf(10, 20, 30, 10, 20, 30), bytes.copyOfRange(bytes.size - 300 * 200 * 3, bytes.size - 300 * 200 * 3 + 6))
        val png = ByteArrayOutputStream().also { photo.writeAs(ExportFormat.Png, 90, it) }.toByteArray()
        assertEquals(300, BitmapFactory.decodeByteArray(png, 0, png.size).width)
        File(System.getProperty("java.io.tmpdir"), "companion-test.tif").writeBytes(bytes)
    }

    @Test
    fun `many photos can be drawn at the same time`() {
        val photo = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        val drawn = runBlocking {
            withTimeout(20_000) { List(60) { index -> async(Dispatchers.Default) { PhotoEdits(exposure = index / 100f + 0.01f).applyTo(photo).width } }.awaitAll() }
        }
        assertEquals(60, drawn.size)
    }

    @Test
    fun `a control point reaches its own colour nearby only`() {
        val point = MaskShape.Point(0.5f, 0.5f, 0.2f, 200, 40, 40, 1.5f)
        assertTrue(point.at(0.5f, 0.5f, 200f, 40f, 40f) > 0.95f)
        assertTrue(point.at(0.55f, 0.5f, 150f, 30f, 30f) > 0.6f)
        assertTrue(point.at(0.5f, 0.5f, 40f, 60f, 200f) < 0.05f)
        assertEquals(0f, point.at(0.9f, 0.5f, 200f, 40f, 40f), 0f)
        // As far to the side as downwards, on a photo that is wider than high.
        assertEquals(point.at(0.6f, 0.5f, 200f, 40f, 40f), point.at(0.5f, 0.65f, 200f, 40f, 40f), 0.01f)
    }

    @Test
    fun `picking a white makes it neutral and keeps its brightness`() {
        for ((r, g, b) in listOf(Triple(200, 170, 130), Triple(120, 130, 160), Triple(150, 170, 150))) {
            val (warmth, tint) = neutral(r.toFloat(), g.toFloat(), b.toFloat())
            val photo = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(r, g, b)) }
            val color = PhotoEdits(warmth = warmth, tint = tint).applyTo(photo).getPixel(4, 4)
            val parts = listOf(Color.red(color), Color.green(color), Color.blue(color))
            assertTrue("$r $g $b became $parts", parts.max() - parts.min() <= 6)
            assertEquals(r * 0.2126f + g * 0.7152f + b * 0.0722f, parts[1].toFloat(), 8f)
        }
    }

    @Test
    fun `strong colours keep their hue and white stays white`() {
        fun after(color: Int, edits: PhotoEdits) = edits.applyTo(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }).getPixel(4, 4)
        val hsv = FloatArray(3)
        fun hue(color: Int) = Color.colorToHSV(color, hsv).let { hsv[0] }
        val orange = Color.rgb(230, 140, 40)
        assertEquals(hue(orange), hue(after(orange, PhotoEdits(saturation = 1f))), 4f)
        assertEquals(hue(orange), hue(after(orange, PhotoEdits(exposure = 0.4f))), 4f)
        assertEquals(Color.WHITE, after(Color.WHITE, PhotoEdits(warmth = 0.8f, tint = -0.5f)))
    }

    @Test
    fun `strength goes from nothing to everything`() {
        val start = PhotoEdits(exposure = 0.1f, turns = 1)
        val end = start.withLookOf(everything).copy(angle = 3f)
        assertEquals(end.copy(curves = ChannelCurves()), start.towards(end, 1f).copy(curves = ChannelCurves()))
        assertEquals(start.exposure, start.towards(end, 0f).exposure, 1e-5f)
        assertEquals(1, start.towards(end, 0.5f).turns)
        assertEquals((0.1f + 0.25f) / 2, start.towards(end, 0.5f).exposure, 1e-5f)
        val whole = end.curves.all.table(50)
        start.towards(end, 1f).curves.all.table(50).forEachIndexed { index, value -> assertEquals(whole[index], value, 0.02f) }
    }

    @Test
    fun `automatic leaves good photos and nights nearly alone`() {
        fun grey(level: Int) = Color.rgb(level, level, level)
        val good = PhotoEdits.automatic(IntArray(1000) { grey(5 + it * 245 / 1000) })
        assertTrue("$good", kotlin.math.abs(good.exposure) < 0.08f && good.contrast < 0.08f && good.warmth == 0f && good.tint == 0f)
        val night = PhotoEdits.automatic(IntArray(1000) { grey(if (it < 950) 5 + it % 25 else 230) })
        assertTrue("$night", night.exposure < 0.2f)
        val sunset = PhotoEdits.automatic(IntArray(1000) { val level = 60 + it % 150; Color.rgb(level, level * 85 / 100, level * 72 / 100) })
        assertTrue("$sunset", sunset.warmth in -0.35f..-0.05f)
    }

    @Test
    fun `a photo takes over the light and colours of another one`() {
        val random = kotlin.random.Random(3)
        fun picture(change: (Int) -> Int) = IntArray(20_000) { change(random.nextInt(10, 245)) }
        fun rgb(r: Int, g: Int, b: Int) = 0xff shl 24 or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
        val plain = picture { rgb(it, it, it) }
        // Warm, soft and a bit darker.
        val warm = picture { rgb(it * 80 / 100 + 30, it * 72 / 100 + 20, it * 55 / 100 + 15) }
        val edits = app.jobersi10.cameracompanion.edit.matchLook(plain, warm)
        val photo = Bitmap.createBitmap(3, 1, Bitmap.Config.ARGB_8888).apply { setPixels(intArrayOf(rgb(40, 40, 40), rgb(128, 128, 128), rgb(210, 210, 210)), 0, 3, 0, 0, 3, 1) }
        val result = edits.applyTo(photo)
        for ((x, light) in listOf(40, 128, 210).withIndex()) {
            val color = result.getPixel(x, 0)
            assertEquals("red of $light", light * 80 / 100 + 30f, (color shr 16 and 0xff).toFloat(), 14f)
            assertEquals("blue of $light", light * 55 / 100 + 15f, (color and 0xff).toFloat(), 18f)
        }
        // The same look changes hardly anything.
        val same = app.jobersi10.cameracompanion.edit.matchLook(plain, picture { rgb(it, it, it) }).applyTo(photo)
        assertEquals(128f, (same.getPixel(1, 0) shr 8 and 0xff).toFloat(), 4f)
    }
}
