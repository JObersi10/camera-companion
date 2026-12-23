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
}
