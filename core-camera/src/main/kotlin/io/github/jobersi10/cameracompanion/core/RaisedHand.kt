package io.github.jobersi10.cameracompanion.core

import kotlin.math.abs
import kotlin.math.hypot

/** Where the wrist and the tip of the middle finger of an open hand are, from 0 to 1 across the picture. */
data class OpenHand(val wristX: Float, val wristY: Float, val tipX: Float, val tipY: Float)

/**
 * Decides when somebody asks to be followed by raising an open hand. All places must be given the way the
 * picture is shown, upright.
 */
class RaisedHand {
    private var sinceMillis: Long? = null
    private var isAnswered = false
    private var lastSeenMillis = 0L

    /** Returns the face to follow, once per raised hand. */
    fun update(hands: List<OpenHand>, faces: List<FocusBox>, nowMillis: Long): FocusBox? {
        val face = hands.filter(::pointsUp).firstNotNullOfOrNull { hand -> ownerOf(hand, faces) }
        if (face == null) {
            // One missed look does not mean that the hand went down.
            if (nowMillis - lastSeenMillis > FORGIVEN_MILLIS) {
                sinceMillis = null
                isAnswered = false
            }
            return null
        }
        lastSeenMillis = nowMillis
        val since = sinceMillis ?: nowMillis.also { sinceMillis = it }
        if (isAnswered || nowMillis - since < HOLD_MILLIS) return null
        isAnswered = true
        return face
    }

    private fun pointsUp(hand: OpenHand): Boolean {
        val up = hand.wristY - hand.tipY
        return up > 0 && up > abs(hand.tipX - hand.wristX)
    }

    /** The nearest face that is not further away than an arm, and not above the hand's own height by much. */
    private fun ownerOf(hand: OpenHand, faces: List<FocusBox>): FocusBox? = faces
        .filter { it.kind == BoxKind.Face && it.height > 0 }
        .filter { hand.tipY < it.centerY + it.height * 0.5f }
        .map { it to hypot((hand.wristX - it.centerX) / it.width, (hand.wristY - it.centerY) / it.height) }
        .filter { (_, distance) -> distance < ARM_IN_FACES }.minByOrNull { it.second }?.first

    private companion object {
        const val HOLD_MILLIS = 700L
        const val FORGIVEN_MILLIS = 900L
        const val ARM_IN_FACES = 4.5f
    }
}
