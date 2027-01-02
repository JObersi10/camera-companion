package app.jobersi10.cameracompanion.core

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Somebody in a picture, seen from any side. [head] lies like a face does, and [chest] holds the head and the shoulders. Without a
 * [hasFace], it may be somebody from behind, but also things on a table that look a little like a person.
 */
class Body(val head: FocusBox, val chest: FocusBox, val hasFace: Boolean = true) {
    /** Whether this place is on them, down to the hips. */
    fun isAt(x: Float, y: Float) = abs(x - chest.centerX) < chest.width * 0.6f && y - chest.centerY in -chest.height * 0.6f..chest.height * 1.5f

    /** Whether this place is on their head, with the hair and a finger's width around it. */
    fun isAtHead(x: Float, y: Float) = abs(x - head.centerX) < head.width * 0.65f + FINGER && y - head.centerY in -(head.height * 0.8f + FINGER)..head.height * 0.55f + FINGER

    /**
     * Whether somebody who taps this place means them, and not a thing beside them. Close to the camera, a box around them is half the picture,
     * and holds everything to both sides of their head. Somebody who [isFollowed] already is only tapped at the head: elsewhere on them, it is
     * what they hold.
     */
    fun isMeantBy(x: Float, y: Float, isFollowed: Boolean = false): Boolean = when {
        isAtHead(x, y) -> true
        isFollowed && head.height > CLOSE -> false
        head.height <= CLOSE -> isAt(x, y)
        else -> y > head.centerY + head.height * 0.5f && abs(x - chest.centerX) < chest.width * 0.5f && y < chest.centerY + chest.height * 1.5f
    }

    companion object {
        /** Heads of this height and more, as a part of the picture, leave room for things beside them. */
        private const val CLOSE = 0.15f
        private const val FINGER = 0.02f

        /** Very close, the shoulders are outside, and only the [face] is found. It is given the size that [of] gives a head. */
        fun ofFace(face: FocusBox): Body {
            val height = face.height * 1.28f
            val head = face.copy(centerY = face.centerY + (height - face.height) * 0.125f, width = face.width * 1.28f, height = height)
            return Body(head, FocusBox(BoxKind.Tracking, false, head.centerX, head.centerY + height * 0.6f, head.width * 2.7f, height * 2.4f))
        }

        /** Made of the places of the eyes and the shoulders, from 0 to 1. [shape] is the width of the picture divided by its height. */
        fun of(eyes: Framing, nose: Framing, left: Framing, right: Framing, shape: Float): Body? {
            val middle = Framing((left.x + right.x) / 2, (left.y + right.y) / 2)
            // From the side, the shoulders are close together, but the neck is as long as ever.
            val neck = hypot((nose.x - middle.x) * shape, nose.y - middle.y)
            val shoulders = hypot((left.x - right.x) * shape, left.y - right.y)
            val size = maxOf(neck * 2.4f, shoulders * 1.2f)
            if (size !in 0.04f..1.5f) return null
            val face = maxOf(neck, shoulders * 0.5f)
            return Body(
                FocusBox(BoxKind.Face, false, eyes.x, eyes.y + face * 0.125f, face * 0.8f / shape, face),
                FocusBox(BoxKind.Tracking, false, (nose.x + middle.x) / 2, (nose.y + middle.y) / 2 + neck * 0.15f, size * 0.9f / shape, size),
            )
        }
    }
}

/** The [heads] of everybody in the picture, and which of them showed a face. [isNew] is false when they were already used for the picture before. */
class People(val heads: List<FocusBox>, val isNew: Boolean, private val withFace: Set<FocusBox> = heads.toSet()) {
    fun hasFace(head: FocusBox) = head in withFace

    fun filter(isMeant: (FocusBox) -> Boolean) = People(heads.filter(isMeant), isNew, withFace)
}
