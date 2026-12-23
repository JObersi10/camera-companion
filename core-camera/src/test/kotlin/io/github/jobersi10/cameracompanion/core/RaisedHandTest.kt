package io.github.jobersi10.cameracompanion.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RaisedHandTest {
    private val raised = RaisedHand()
    private val me = FocusBox(BoxKind.Face, false, 0.4f, 0.4f, 0.08f, 0.12f)
    private val friend = FocusBox(BoxKind.Face, false, 0.8f, 0.4f, 0.08f, 0.12f)
    private val hand = OpenHand(0.52f, 0.36f, 0.53f, 0.24f)

    private fun hold(hands: List<OpenHand>, faces: List<FocusBox>, from: Long, looks: Int) =
        (0 until looks).map { raised.update(hands, faces, from + it * 250) }

    @Test
    fun `whoever holds up a hand for a moment is chosen once`() {
        assertEquals(listOf(null, null, null, me, null, null), hold(listOf(hand), listOf(friend, me), 1_000, 6))
    }

    @Test
    fun `lowering the hand and raising it again asks again`() {
        hold(listOf(hand), listOf(me), 1_000, 5)
        hold(emptyList(), listOf(me), 2_250, 6)
        assertEquals(me, hold(listOf(hand), listOf(me), 4_000, 5).filterNotNull().single())
    }

    @Test
    fun `a missed look in between does not start over`() {
        hold(listOf(hand), listOf(me), 1_000, 2)
        assertNull(raised.update(emptyList(), listOf(me), 1_500))
        assertEquals(me, raised.update(listOf(hand), listOf(me), 1_750))
    }

    @Test
    fun `hands that hang down, lie sideways or belong to nobody are ignored`() {
        val down = OpenHand(0.52f, 0.5f, 0.52f, 0.62f)
        val sideways = OpenHand(0.5f, 0.36f, 0.62f, 0.34f)
        val far = OpenHand(0.05f, 0.9f, 0.05f, 0.8f)
        listOf(down, sideways, far).forEachIndexed { i, other ->
            assertEquals(emptyList<FocusBox>(), hold(listOf(other), listOf(me), 10_000L * (i + 1), 6).filterNotNull())
        }
        assertEquals(emptyList<FocusBox>(), hold(listOf(hand), emptyList(), 90_000, 6).filterNotNull())
    }
}
