package io.github.jobersi10.cameracompanion.core

import kotlin.math.abs
import kotlin.math.hypot

/** [Other] is anything that is not clear, also an open hand that is blurred. */
enum class HandSign { Palm, Peace, Closed, Other }

/** Where the wrist and the tip of the middle finger of a hand are, from 0 to 1 across the picture. [isClear] unless the sign could also be a hand that only moves while talking. */
data class Hand(val wristX: Float, val wristY: Float, val tipX: Float, val tipY: Float, val sign: HandSign = HandSign.Palm, val isClear: Boolean = true) {
    val box: FocusBox
        get() {
            val size = hypot(tipX - wristX, tipY - wristY).coerceAtLeast(0.04f)
            return FocusBox(BoxKind.Tracking, false, (wristX + tipX) / 2, (wristY + tipY) / 2, size * 0.6f, size)
        }
}

/**
 * Whether index and middle finger are stretched and apart, and the other two are not. [points] are the 21 places that
 * MediaPipe finds in a hand, and [shape] is the width of the picture divided by its height. The network alone is unsure
 * about this sign when the hand is turned a little.
 */
fun isPeaceSign(points: List<Framing>, shape: Float, isStrict: Boolean = false): Boolean {
    if (points.size < 21) return false
    fun distance(a: Int, b: Int) = hypot((points[a].x - points[b].x) * shape, points[a].y - points[b].y)
    // How much further the tip is from the wrist than the middle joint. Of a bent finger it comes back.
    fun stretch(tip: Int) = distance(tip, 0) / distance(tip - 2, 0).coerceAtLeast(1e-4f)
    val long = if (isStrict) 1.28f else 1.15f
    val short = if (isStrict) 0.95f else 1.02f
    return stretch(8) > long && stretch(12) > long && stretch(16) < short && stretch(20) < short && distance(8, 12) > distance(5, 9) * 1.2f
}

/** Whether all four fingers are stretched, whichever way the hand is turned. See [isPeaceSign] for the parameters. */
fun isOpenHand(points: List<Framing>, shape: Float, stretch: Float = 1.12f): Boolean {
    if (points.size < 21) return false
    fun distance(a: Int, b: Int) = hypot((points[a].x - points[b].x) * shape, points[a].y - points[b].y)
    return listOf(8, 12, 16, 20).all { distance(it, 0) > distance(it - 2, 0) * stretch }
}

/**
 * Whether a hand is held up on purpose: all fingers far stretched and spread wide, and the thumb away from them. A hand
 * that holds something, or is only straight by chance, is not.
 */
fun isSpreadHand(points: List<Framing>, shape: Float): Boolean {
    if (!isOpenHand(points, shape, stretch = 1.25f)) return false
    fun distance(a: Int, b: Int) = hypot((points[a].x - points[b].x) * shape, points[a].y - points[b].y)
    val palm = distance(5, 17)
    return distance(8, 20) > palm * 1.5f && distance(4, 17) > palm * 1.4f
}

/** Whether at least three of the four fingers are bent. */
fun isClosedHand(points: List<Framing>, shape: Float): Boolean {
    if (points.size < 21) return false
    fun distance(a: Int, b: Int) = hypot((points[a].x - points[b].x) * shape, points[a].y - points[b].y)
    return listOf(8, 12, 16, 20).count { distance(it, 0) < distance(it - 2, 0) * 1.03f } >= 3
}

/**
 * Whether the inside of a hand is turned to the camera, and not its back. Seen from the inside, the first finger of a
 * right hand is on the right of the little one, and seen from the back it is on the left.
 */
fun showsPalm(points: List<Framing>, isRightHand: Boolean, shape: Float): Boolean {
    if (points.size < 21) return false
    fun x(point: Int) = (points[point].x - points[0].x) * shape
    fun y(point: Int) = points[point].y - points[0].y
    val turn = (x(5) * y(17) - y(5) * x(17)) / (hypot(x(5), y(5)) * hypot(x(17), y(17))).coerceAtLeast(1e-6f)
    // Seen from the side, it is neither.
    return (if (isRightHand) -turn else turn) > 0.12f
}

/**
 * Decides what somebody asks for with a raised hand: an open palm to steer with it, or a peace sign to be followed. All
 * places must be given the way the picture is shown, upright.
 */
class HandSigns {
    sealed interface Wish {
        data class Steer(val hand: Hand) : Wish
        
        /** [face] is null if nobody was seen, and then somebody has to be looked for. */
        data class Follow(val face: FocusBox?) : Wish
    }

    private var held: HandSign? = null
    private var sinceMillis = 0L
    private var isAnswered = false
    private var lastSeenMillis = 0L
    private var lastWish: Wish? = null
    private var sightings = 0

    /** Whether a palm is up that was not answered yet. Whoever raises it wants the gimbal to wait. */
    var isPalmUp = false
        private set

    /** Where the palm was when it was raised. Whoever wants to steer holds it still, whoever talks does not. */
    private var raised: FocusBox? = null

    /** Returns the wish once per raised hand, after it was held up for a moment. */
    fun update(hands: List<Hand>, faces: List<FocusBox>, nowMillis: Long): Wish? {
        // One missed look does not mean that the hand went down.
        if (nowMillis - lastSeenMillis > (if (isAnswered) FORGIVEN_MILLIS else if (held == HandSign.Palm) PALM_FORGIVEN_MILLIS else PEACE_FORGIVEN_MILLIS)) held = null
        isPalmUp = false
        val wish = hands.filter(::pointsUp).firstNotNullOfOrNull { wishOf(it, faces) }
        if (wish == null) {
            // A hand that is still up, but whose sign is unclear for a moment, goes on showing what it did.
            val isUnclear = held != null && sightings >= LEAST_SIGHTINGS && nowMillis - lastSeenMillis < UNCLEAR_MILLIS && hands.any { it.sign == HandSign.Other && pointsUp(it) }
            return if (isUnclear) lastWish?.let { answered(it, nowMillis) } else null
        }
        val sign = if (wish is Wish.Steer) HandSign.Palm else HandSign.Peace
        lastSeenMillis = nowMillis
        val box = (wish as? Wish.Steer)?.hand?.box
        val before = raised
        val hasMoved = box != null && before != null && !isAnswered && hypot(box.centerX - before.centerX, box.centerY - before.centerY) > before.height * STILL
        if (sign != held || hasMoved) {
            raised = box
            held = sign
            sinceMillis = nowMillis
            isAnswered = false
            sightings = 0
        }
        sightings++
        lastWish = wish
        isPalmUp = sign == HandSign.Palm && !isAnswered && nowMillis - sinceMillis >= PALM_UP_MILLIS
        return answered(wish, nowMillis)
    }

    private fun answered(wish: Wish, nowMillis: Long): Wish? {
        // Two glimpses with nothing in between are no sign.
        if (isAnswered || sightings < LEAST_SIGHTINGS || nowMillis - sinceMillis < if (wish is Wish.Steer) PALM_MILLIS else PEACE_MILLIS) return null
        isAnswered = true
        return wish
    }

    private fun wishOf(hand: Hand, faces: List<FocusBox>): Wish? = when (hand.sign) {
        // Steering needs no face. A tiny hand is probably something else.
        HandSign.Palm -> Wish.Steer(hand).takeIf { hand.isClear && isUpright(hand) && hand.box.height > LEAST_HAND }
        HandSign.Peace -> if (!hand.isClear) null else Wish.Follow(ownerOf(hand, faces) ?: faces.filter { it.kind == BoxKind.Face && belongsTo(it, hand) }.maxByOrNull { it.height })
        HandSign.Closed, HandSign.Other -> null
    }

    /** A hand is about as long as a face is high. A small face beside a large hand is on a poster, or far behind. */
    private fun belongsTo(face: FocusBox, hand: Hand) = face.height in hand.box.height * 0.4f..hand.box.height * 3.5f

    /** To begin steering, it may lean a little, but not lie. */
    private fun isUpright(hand: Hand) = hand.wristY - hand.tipY > abs(hand.tipX - hand.wristX)

    private fun pointsUp(hand: Hand): Boolean {
        val up = hand.wristY - hand.tipY
        // It may lean far to the side. Only a hand that lies or hangs down means nothing.
        return up > 0 && up > abs(hand.tipX - hand.wristX) * 0.35f
    }

    /** The nearest face that is not further away than an arm, and not above the hand's own height by much. */
    private fun ownerOf(hand: Hand, faces: List<FocusBox>): FocusBox? = faces
        .filter { it.kind == BoxKind.Face && it.height > 0 }
        .filter { hand.tipY < it.centerY + it.height * 0.5f && belongsTo(it, hand) }
        .map { it to hypot((hand.wristX - it.centerX) / it.width, (hand.wristY - it.centerY) / it.height) }
        .filter { (_, distance) -> distance < ARM_IN_FACES }.minByOrNull { it.second }?.first

    private companion object {
        /** Longer, because an open palm also happens while talking. */
        const val PALM_MILLIS = 900L
        const val PALM_UP_MILLIS = 400L
        const val PALM_FORGIVEN_MILLIS = 650L

        /** Of the size of the hand. */
        const val STILL = 0.9f
        const val PEACE_MILLIS = 600L
        const val PEACE_FORGIVEN_MILLIS = 650L
        const val LEAST_SIGHTINGS = 3
        const val UNCLEAR_MILLIS = 500L
        const val FORGIVEN_MILLIS = 900L
        const val ARM_IN_FACES = 4.5f
        const val LEAST_HAND = 0.06f
    }
}
