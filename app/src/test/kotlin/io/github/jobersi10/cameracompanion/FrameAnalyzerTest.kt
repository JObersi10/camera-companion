package io.github.jobersi10.cameracompanion

import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.CameraShot
import io.github.jobersi10.cameracompanion.core.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameAnalyzerTest {
    private val black = 0xff000000.toInt()
    private val white = -1

    /** Left half black, right half white. */
    private val split = IntArray(32 * 16) { if (it % 32 < 16) black else white }

    @Test
    fun `zebra marks only blown highlights`() {
        val marks = analyzeFrame(split, 32, 16, MonitorOptions(zebra = true)).marks!!
        val columns = marks.indices.filter { marks[it] != 0 }.map { it % 32 }
        assertTrue(columns.isNotEmpty() && columns.all { it >= 16 })
    }

    @Test
    fun `peaking marks the sharp edge and nothing else`() {
        val marks = analyzeFrame(split, 32, 16, MonitorOptions(peaking = true)).marks!!
        assertEquals(setOf(15, 16), marks.indices.filter { marks[it] != 0 }.map { it % 32 }.toSet())
    }

    @Test
    fun `histogram has equal peaks at both ends`() {
        val result = analyzeFrame(split, 32, 16, MonitorOptions(histogram = true))
        assertEquals(1f, result.histogram!!.first())
        assertEquals(1f, result.histogram.last())
        assertNull(result.marks)
    }

    @Test
    fun `import choice falls back to what the shot has`() {
        val raw = CameraFile(1, "A.ARW", MediaKind.Raw, 1)
        val heif = CameraFile(2, "A.HIF", MediaKind.Heif, 1)
        assertEquals(listOf(heif), ImportChoice.Photos.filesOf(CameraShot(1, 0, listOf(raw, heif))))
        assertEquals(listOf(raw), ImportChoice.Raw.filesOf(CameraShot(1, 0, listOf(raw, heif))))
        assertEquals(listOf(heif), ImportChoice.Raw.filesOf(CameraShot(1, 0, listOf(heif))))
    }

    @Test
    fun `waveform puts dark left and bright right, and false colour marks both`() {
        val result = analyzeFrame(split, 32, 16, MonitorOptions(waveform = true, falseColor = true))
        val wave = result.waveform!!
        assertTrue(wave[(WAVE_HEIGHT - 1) * WAVE_WIDTH] != 0 && wave[0] == 0)
        // The test picture is narrower than the waveform, so its last column lands a little earlier.
        val last = 31 * WAVE_WIDTH / 32
        assertTrue(wave[last] != 0 && wave[(WAVE_HEIGHT - 1) * WAVE_WIDTH + last] == 0)
        assertTrue(result.recolored!!.first() != black && result.recolored.last() != white)
    }

    private fun cube(size: Int, change: (Float, Float, Float) -> Triple<Float, Float, Float>) = sequence {
        yield("TITLE \"test\"")
        yield("LUT_3D_SIZE $size")
        for (b in 0 until size) for (g in 0 until size) for (r in 0 until size) {
            val (x, y, z) = change(r / (size - 1f), g / (size - 1f), b / (size - 1f))
            yield("$x $y $z")
        }
    }

    @Test
    fun `LUT preview keeps colours with a neutral table and swaps them with another`() {
        val neutral = ColorTable.parse(cube(5) { r, g, b -> Triple(r, g, b) })!!
        assertEquals(white, neutral.look(white))
        assertEquals(0xff820000.toInt(), neutral.look(0xff800000.toInt()))
        val swapped = ColorTable.parse(cube(3) { r, g, b -> Triple(b, g, r) })!!
        assertEquals(0xff0000ff.toInt(), swapped.look(0xffff0000.toInt()))
        assertNull(ColorTable.parse(sequenceOf("LUT_3D_SIZE 3", "0 0 0")))
    }

    @Test
    fun `previews need only one file per shot`() {
        val raw = CameraFile(1, "A.ARW", MediaKind.Raw, 1)
        val heif = CameraFile(2, "A.HIF", MediaKind.Heif, 1)
        val shot = CameraShot(1, 0, listOf(raw, heif))
        assertEquals(listOf(heif), ImportSize.Preview.filesOf(shot, ImportChoice.All))
        assertEquals(listOf(raw, heif), ImportSize.Full.filesOf(shot, ImportChoice.All))
        assertEquals("A-preview.JPG", previewName("A.HIF"))
    }

    @Test
    fun `vectorscope puts grey in the middle and red up`() {
        fun brightest(color: Int) = analyzeFrame(IntArray(90) { color }, 10, 9, MonitorOptions(vectorscope = true)).vectorscope!!
            .let { scope -> scope.indices.maxBy { scope[it] ushr 24 } }
        val middle = VECTOR_SIZE / 2
        assertEquals(middle * VECTOR_SIZE + middle, brightest(0xff808080.toInt()))
        assertTrue(brightest(0xffd02020.toInt()) / VECTOR_SIZE < middle)
        assertTrue(brightest(0xff2020d0.toInt()) % VECTOR_SIZE > middle)
    }

    @Test
    fun `green becomes see-through, but not skin, grass-like shadows or white`() {
        val colors = intArrayOf(0xff20c040.toInt(), 0xffd8a080.toInt(), 0xff102010.toInt(), 0xffffffff.toInt())
        val shown = analyzeFrame(colors, 4, 1, MonitorOptions(greenScreen = true)).recolored!!
        assertEquals(listOf(0, 255, 255, 255), shown.map { it ushr 24 })
    }
}
