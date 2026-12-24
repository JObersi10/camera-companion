package io.github.jobersi10.cameracompanion.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HandSignsTest {
    private val signs = HandSigns()
    private val me = FocusBox(BoxKind.Face, false, 0.4f, 0.4f, 0.08f, 0.12f)
    private val friend = FocusBox(BoxKind.Face, false, 0.8f, 0.4f, 0.08f, 0.12f)
    private val hand = Hand(0.52f, 0.36f, 0.53f, 0.24f, HandSign.Peace)
    private val palm = hand.copy(sign = HandSign.Palm)
    private val wish = HandSigns.Wish.Follow(me)

    private fun hold(hands: List<Hand>, faces: List<FocusBox>, from: Long, looks: Int) =
        (0 until looks).map { signs.update(hands, faces, from + it * 250) }

    @Test
    fun `whoever holds up a hand for a moment is chosen once`() {
        assertEquals(listOf(null, null, null, wish, null, null), hold(listOf(hand), listOf(friend, me), 1_000, 6))
    }

    @Test
    fun `lowering the hand and raising it again asks again`() {
        hold(listOf(hand), listOf(me), 1_000, 5)
        hold(emptyList(), listOf(me), 2_250, 6)
        assertEquals(wish, hold(listOf(hand), listOf(me), 4_000, 5).filterNotNull().single())
    }

    @Test
    fun `a missed look in between does not start over`() {
        hold(listOf(hand), listOf(me), 1_000, 2)
        assertNull(signs.update(emptyList(), listOf(me), 1_500))
        assertEquals(wish, signs.update(listOf(hand), listOf(me), 1_750))
    }

    @Test
    fun `hands that hang down or lie sideways are ignored`() {
        val down = Hand(0.52f, 0.5f, 0.52f, 0.62f, HandSign.Peace)
        val sideways = Hand(0.5f, 0.36f, 0.62f, 0.34f, HandSign.Peace)
        listOf(down, sideways).forEachIndexed { i, other ->
            assertEquals(emptyList<HandSigns.Wish>(), hold(listOf(other), listOf(me), 10_000L * (i + 1), 6).filterNotNull())
        }
    }

    @Test
    fun `a palm steers after a second, and a peace sign right after it asks to be followed`() {
        assertEquals(listOf(null, null, null, null, HandSigns.Wish.Steer(palm), null), hold(listOf(palm), listOf(me), 1_000, 6))
        assertEquals(listOf(null, null, null, wish), hold(listOf(hand), listOf(me), 2_500, 4))
    }

    @Test
    fun `a palm steers without a face, but a tiny one or another sign does not`() {
        val large = Hand(0.5f, 0.7f, 0.5f, 0.4f)
        assertEquals(HandSigns.Wish.Steer(large), hold(listOf(large), emptyList(), 1_000, 6).filterNotNull().single())
        assertEquals(HandSigns.Wish.Steer(palm), hold(listOf(palm), emptyList(), 10_000, 8).filterNotNull().single())
        val tiny = Hand(0.5f, 0.5f, 0.5f, 0.46f)
        assertEquals(emptyList<HandSigns.Wish>(), hold(listOf(tiny), emptyList(), 15_000, 8).filterNotNull())
        assertEquals(emptyList<HandSigns.Wish>(), hold(listOf(palm.copy(sign = HandSign.Other)), listOf(me), 20_000, 8).filterNotNull())
    }

    @Test
    fun `a peace sign far from any face means the nearest one, and without a face somebody has to be looked for`() {
        val near = friend.copy(height = 0.3f)
        val far = Hand(0.05f, 0.95f, 0.05f, 0.85f, HandSign.Peace)
        assertEquals(HandSigns.Wish.Follow(near), hold(listOf(far), listOf(me, near), 1_000, 6).filterNotNull().single())
        assertEquals(HandSigns.Wish.Follow(null), hold(listOf(hand), emptyList(), 10_000, 6).filterNotNull().single())
    }

    @Test
    fun `a sign that is unclear now and then still counts, but not after a glimpse`() {
        val unclear = hand.copy(sign = HandSign.Other)
        fun show(from: Long, vararg shown: Hand) = shown.mapIndexedNotNull { i, it -> signs.update(listOf(it), listOf(me), from + i * 160) }
        assertEquals(listOf(wish), show(1_000, hand, hand, hand, unclear, unclear))
        assertEquals(emptyList<HandSigns.Wish>(), show(5_000, hand, unclear, unclear, unclear, unclear))
        // As it was in the log: two glimpses with nothing in between, and what only looks a little like it.
        assertEquals(null, signs.update(listOf(hand), listOf(me), 10_000))
        assertEquals(null, signs.update(emptyList(), listOf(me), 10_250))
        assertEquals(null, signs.update(listOf(hand), listOf(me), 10_546))
        assertEquals(emptyList<HandSigns.Wish>(), show(20_000, *Array(8) { hand.copy(isClear = false) }))
    }

    /** A hand with its wrist at the bottom. Each finger is given by how far its tip reaches, compared with its middle joint. */
    private fun points(index: Float, middle: Float, ring: Float, little: Float, spread: Float = 0.08f) = MutableList(21) { Framing(0.5f, 0.8f) }.also { all ->
        listOf(5 to index, 9 to middle, 13 to ring, 17 to little).forEachIndexed { i, (first, reach) ->
            val x = 0.44f + i * 0.04f
            all[first] = Framing(x, 0.6f)
            all[first + 1] = Framing(x, 0.5f)
            all[first + 3] = Framing(if (i == 0) x + 0.04f - spread else x, 0.8f - 0.3f * reach)
        }
    }

    @Test
    fun `two stretched fingers are a peace sign, a palm, a fist or one finger are not`() {
        assertEquals(true, isPeaceSign(points(1.5f, 1.5f, 0.8f, 0.7f), 1f))
        assertEquals(false, isPeaceSign(points(1.5f, 1.5f, 1.5f, 1.4f), 1f))
        assertEquals(false, isPeaceSign(points(0.8f, 0.8f, 0.8f, 0.7f), 1f))
        assertEquals(false, isPeaceSign(points(1.5f, 0.8f, 0.8f, 0.7f), 1f))
        assertEquals("fingers together", false, isPeaceSign(points(1.5f, 1.5f, 0.8f, 0.7f, spread = 0.02f), 1f))
        assertEquals(false, isPeaceSign(emptyList(), 1f))
    }

    @Test
    fun `a palm may lean a little to the side, and says at once that it is up`() {
        val leaning = Hand(0.5f, 0.4f, 0.62f, 0.34f)
        assertEquals("nearly lying", emptyList<HandSigns.Wish>(), hold(listOf(leaning), listOf(me), 1_000, 6).filterNotNull())
        val tilted = Hand(0.5f, 0.4f, 0.57f, 0.3f)
        assertEquals(HandSigns.Wish.Steer(tilted), hold(listOf(tilted), listOf(me), 5_000, 6).filterNotNull().single())
        val quick = HandSigns()
        assertEquals(listOf(false, false, true, true), (0..3).map { quick.update(listOf(palm), listOf(me), 1_000L + it * 250); quick.isPalmUp })
    }

    @Test
    fun `hands that move while talking, are gone in between, or are not clearly open do not steer`() {
        fun shown(from: Long, hand: (Int) -> Hand?) = (0..20).mapNotNull { signs.update(listOfNotNull(hand(it)), listOf(me), from + it * 200) }
        assertEquals(emptyList<HandSigns.Wish>(), shown(1_000) { palm.copy(wristX = 0.5f + (it % 4) * 0.04f, tipX = 0.5f + (it % 4) * 0.04f) })
        assertEquals(emptyList<HandSigns.Wish>(), shown(10_000) { palm.takeIf { _ -> it % 5 < 2 } })
        assertEquals(emptyList<HandSigns.Wish>(), shown(20_000) { palm.copy(isClear = false) })
        // Held still, a little trembling does no harm.
        assertEquals(1, shown(30_000) { palm.copy(wristX = 0.52f + (it % 2) * 0.01f) }.size)
    }

    @Test
    fun `an open hand has all fingers stretched, also when it lies on its side`() {
        val open = points(1.5f, 1.5f, 1.5f, 1.4f)
        assertEquals(true, isOpenHand(open, 1f))
        assertEquals(true, isOpenHand(open.map { Framing(1 - it.y, it.x) }, 1f))
        assertEquals(false, isOpenHand(points(1.5f, 1.5f, 0.8f, 0.7f), 1f))
        assertEquals(false, isOpenHand(points(0.8f, 0.8f, 0.8f, 0.7f), 1f))
    }

    @Test
    fun `a peace sign beside a large face means that one, although there is a small one on the wall`() {
        val close = FocusBox(BoxKind.Face, false, 0.45f, 0.4f, 0.25f, 0.45f)
        val poster = FocusBox(BoxKind.Face, false, 0.9f, 0.2f, 0.03f, 0.05f)
        val leaning = Hand(0.75f, 0.7f, 0.85f, 0.55f, HandSign.Peace)
        assertEquals(HandSigns.Wish.Follow(close), hold(listOf(leaning), listOf(poster, close), 1_000, 4).filterNotNull().single())
    }

    @Test
    fun `the inside of a hand is told from its back, for both hands and any lean`() {
        // Places of a right hand that shows its inside, from a public example picture of MediaPipe.
        val right = MutableList(21) { Framing(0.5f, 0.6f) }.also {
            it[0] = Framing(0.516f, 0.804f)
            it[5] = Framing(0.561f, 0.449f)
            it[17] = Framing(0.332f, 0.573f)
        }
        val mirrored = right.map { Framing(1 - it.x, it.y) }
        assertEquals(true, showsPalm(right, isRightHand = true, shape = 1f))
        assertEquals("the back of a left hand looks the same", false, showsPalm(right, isRightHand = false, shape = 1f))
        assertEquals(true, showsPalm(mirrored, isRightHand = false, shape = 1f))
        assertEquals(false, showsPalm(mirrored, isRightHand = true, shape = 1f))
        assertEquals("lying on its side", true, showsPalm(right.map { Framing(1 - it.y, it.x) }, isRightHand = true, shape = 1f))
        assertEquals("from the side", false, showsPalm(right.also { it[17] = Framing(0.55f, 0.5f) }, isRightHand = true, shape = 1f))
    }

    @Test
    fun `a closed hand is told from an open one, a peace sign and one that is only unclear`() {
        assertEquals(true, isClosedHand(points(0.8f, 0.8f, 0.8f, 0.7f), 1f))
        assertEquals("one finger points", true, isClosedHand(points(1.5f, 0.8f, 0.8f, 0.7f), 1f))
        assertEquals(false, isClosedHand(points(1.5f, 1.5f, 1.5f, 1.4f), 1f))
        assertEquals(false, isClosedHand(points(1.5f, 1.5f, 0.8f, 0.7f), 1f))
        assertEquals("bent a little", false, isClosedHand(points(1.1f, 1.1f, 1.1f, 1.1f), 1f))
    }

    @Test
    fun `a large hand has nothing to do with a small face on the wall`() {
        val poster = FocusBox(BoxKind.Face, false, 0.5f, 0.3f, 0.03f, 0.05f)
        val large = Hand(0.5f, 0.7f, 0.5f, 0.4f)
        assertEquals("steers all the same", HandSigns.Wish.Steer(large), hold(listOf(large), listOf(poster), 1_000, 6).filterNotNull().single())
        assertEquals("looks for the right face", HandSigns.Wish.Follow(null), hold(listOf(large.copy(sign = HandSign.Peace)), listOf(poster), 10_000, 6).filterNotNull().single())
    }

    @Test
    fun `only a hand with its fingers spread wide is held up on purpose`() {
        /** [spread] is how far the outer fingertips are apart, compared with the palm. */
        fun open(spread: Float, reach: Float = 1.6f, thumb: Float = 0.3f) = points(reach, reach, reach, reach).also {
            val middle = 0.5f
            val palm = 0.12f
            it[8] = Framing(middle - palm * spread / 2, it[8].y)
            it[20] = Framing(middle + palm * spread / 2, it[20].y)
            it[4] = Framing(thumb, 0.65f)
        }
        assertEquals(true, isSpreadHand(open(spread = 2f), 1f))
        assertEquals("straight, but the fingers are together", false, isSpreadHand(open(spread = 1f), 1f))
        assertEquals("around an object", false, isSpreadHand(open(spread = 2f, reach = 1.1f), 1f))
        assertEquals("the thumb lies on the palm", false, isSpreadHand(open(spread = 2f, thumb = 0.5f), 1f))
    }
}
