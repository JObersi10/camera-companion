package io.github.jobersi10.cameracompanion.core

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MomentsTest {
    private class Shot(val name: String, val second: Int, val look: LookPrint?)

    /** A sky of one colour above a ground of another, with some noise and moved a little, as when it is taken again. */
    private fun scene(sky: Int, ground: Int, seed: Int, horizon: Int = 24): LookPrint {
        val random = Random(seed)
        val line = horizon + random.nextInt(-2, 3)
        return LookPrint.of(IntArray(64 * 48) { index ->
            val color = if (index / 64 < line) sky else ground
            listOf(16, 8, 0).fold(0) { all, shift -> all or (((color shr shift and 0xff) + random.nextInt(-9, 10)).coerceIn(0, 255) shl shift) }
        }, 64, 48)
    }

    private fun beach(seed: Int) = scene(0x5aa0e0, 0xd8c090, seed)
    private fun forest(seed: Int) = scene(0x20502a, 0x3a2a18, seed)
    private fun street(seed: Int) = scene(0xb0b0b8, 0x404048, seed, horizon = 12)

    private fun groups(vararg stacks: List<Shot>) = groupMoments(stacks.toList(), { it.second * 1000L }, { it.look }).map { group -> group.joinToString("") { it.name } }

    @Test
    fun `single photos and bursts of the same thing belong together`() {
        assertEquals(
            listOf("abcd", "e"),
            groups(listOf(Shot("a", 0, beach(1))), listOf(Shot("b", 20, beach(2)), Shot("c", 21, beach(3))), listOf(Shot("d", 55, beach(4))), listOf(Shot("e", 70, forest(5)))),
        )
    }

    @Test
    fun `coming back to a place after others is a new visit, and so is coming back late`() {
        assertEquals(listOf("a", "b", "c"), groups(listOf(Shot("a", 0, beach(1))), listOf(Shot("b", 60, forest(2))), listOf(Shot("c", 120, beach(3)))))
        assertEquals(listOf("a", "b"), groups(listOf(Shot("a", 0, beach(1))), listOf(Shot("b", 600, beach(2)))))
        // Newest first, as cameras list them, gives the same.
        assertEquals(listOf("dc", "b", "a"), groups(listOf(Shot("d", 90, beach(6))), listOf(Shot("c", 75, beach(7))), listOf(Shot("b", 60, street(2))), listOf(Shot("a", 40, beach(3)))))
    }

    @Test
    fun `without a look at them, only what was taken at once belongs together`() {
        assertEquals(listOf("ab", "c"), groups(listOf(Shot("a", 0, null)), listOf(Shot("b", 5, null)), listOf(Shot("c", 40, null))))
    }

    /** Stripes on the left that are the same in every picture, and somebody on the right who is blurred by [blur] pixels. */
    private fun picture(blur: Int, seed: Int): FloatArray {
        val width = 240
        val height = 160
        val random = Random(seed)
        val stripes = Random(7).let { fixed -> IntArray(width) { fixed.nextInt(40, 220) } }
        fun sharp(x: Int, y: Int) = if ((x / 5 + y / 5) % 2 == 0) 60 else 190
        return detailOf(IntArray(width * height) { index ->
            val x = index % width
            val y = index / width
            val value = if (x < 120) stripes[x / 4 * 4] else (-blur..blur).sumOf { sharp(x + it, y) } / (2 * blur + 1)
            (value + random.nextInt(-4, 5)).coerceIn(0, 255)
        }, width, height)
    }

    @Test
    fun `the sharpest of a burst is the one in which the subject is sharp, whatever the background does`() {
        val scores = rankSharpness(listOf(picture(4, 1), picture(0, 2), null, picture(2, 3), picture(6, 4), picture(5, 5)))
        assertEquals(1f, scores[1], 0.001f)
        assertEquals(0f, scores[2], 0.001f)
        assertTrue("$scores", scores[3] < 0.94f && scores[4] < scores[3])
        assertEquals(listOf(1), sharpest(scores))
        // Several may be equally good, but stars for all of them would help nobody.
        assertEquals(2, sharpest(rankSharpness((1..6).map { picture(0, it) })).size)
        assertEquals(emptyList<Float>(), rankSharpness(emptyList()))
    }
}
