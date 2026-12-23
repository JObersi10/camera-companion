package io.github.jobersi10.cameracompanion.tracking

import java.io.File
import kotlin.math.hypot
import org.junit.Assert.assertTrue
import org.junit.Test

class SubjectCutterTest {
    @Test
    fun `the real network finds a figure in front of a wall`() {
        val side = CutKind.Subject.side
        fun isFigure(x: Int, y: Int) = hypot(x - 160f, y - 110f) < 34 || x in 120..200 && y in 150..290
        val picture = IntArray(side * side) { index ->
            val x = index % side
            val y = index / side
            if (isFigure(x, y)) (200 shl 16) or (60 shl 8) or 50 else (170 + y / 8).let { (it shl 16) or (it shl 8) or it }
        }
        SubjectCutter(File("src/main/assets/u2netp.onnx").readBytes(), CutKind.Subject).use { cutter ->
            val mask = cutter.cut(picture)
            fun average(wanted: Boolean) = mask.indices.filter { isFigure(it % side, it / side) == wanted }.map { mask[it] }.average()
            assertTrue("figure ${average(true)}, wall ${average(false)}", average(true) > 0.8 && average(false) < 0.1)
        }
    }

    @Test
    fun `the real network finds the sky above hills`() {
        val side = CutKind.Sky.side
        fun hills(x: Int) = 220 + (25 * kotlin.math.sin(x / 40.0)).toInt()
        val picture = IntArray(side * side) { index ->
            val x = index % side
            val y = index / side
            if (y > hills(x)) (50 + x * 7 % 13 shl 16) or (75 + y * 5 % 17 shl 8) or 35 else (90 + y / 3 shl 16) or (140 + y / 4 shl 8) or 215
        }
        SubjectCutter(File("src/main/assets/skyseg.onnx").readBytes(), CutKind.Sky).use { cutter ->
            val mask = cutter.cut(picture)
            fun average(rows: IntRange) = mask.indices.filter { it / side in rows }.map { mask[it] }.average()
            assertTrue("sky ${average(0..180)}, ground ${average(260..383)}", average(0..180) > 0.8 && average(260..383) < 0.2)
        }
    }
}
