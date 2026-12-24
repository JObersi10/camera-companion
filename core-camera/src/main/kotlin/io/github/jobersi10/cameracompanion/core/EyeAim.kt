package io.github.jobersi10.cameracompanion.core

import kotlin.math.abs

/**
 * Finds the point of a followed person that belongs in the picture's chosen place: the eyes, else the middle of what is
 * followed. Faces are only seen now and then, so it remembers where the eyes are, measured from the followed box.
 */
class EyeAim {
    private var x = 0f
    private var y = 0f
    private var isKnown = false
    private var seenMillis = 0L

    /** How large the face is in the picture, from 0 to 1. 0 if none was seen. */
    var faceWidth = 0f
        private set
    var faceHeight = 0f
        private set

    fun forget() {
        x = 0f
        y = 0f
        isKnown = false
        faceWidth = 0f
        faceHeight = 0f
    }

    /** The lens was zoomed. */
    fun zoomed(factor: Float) {
        x *= factor
        y *= factor
        faceWidth *= factor
        faceHeight *= factor
    }

    /** [isExact] says that [faces] and [subject] come from the same picture. Otherwise [faces] may be a bit older than [subject]. The tap may have hit a shirt, so the face can also lie above the box. */
    fun onFaces(faces: List<FocusBox>, subject: FocusBox, nowMillis: Long, isExact: Boolean = false) {
        // Somebody on a poster behind them is much smaller.
        val isFresh = isKnown && nowMillis - seenMillis < SIZE_MILLIS
        val face = faces.filter { !isFresh || it.height in faceHeight * 0.5f..faceHeight * 2f }.filter {
            abs(it.centerX - subject.centerX) < subject.width * 0.8f && it.centerY - subject.centerY in -subject.height * 1.6f..subject.height * 0.6f
        }.minByOrNull { abs(it.centerX - subject.centerX) + abs(it.centerY - subject.centerY) } ?: return
        val newX = face.centerX - subject.centerX
        val newY = face.centerY - face.height * EYES_ABOVE - subject.centerY
        val share = if (!isKnown) 1f else if (isExact) 0.7f else 0.3f
        x += (newX - x) * share
        y += (newY - y) * share
        faceWidth += (face.width - faceWidth) * share
        faceHeight += (face.height - faceHeight) * share
        isKnown = true
        seenMillis = nowMillis
    }

    /** Returns to the middle slowly when no face was seen for a while, so that the gimbal does not jerk. */
    fun of(subject: FocusBox, nowMillis: Long): Framing {
        if (isKnown && nowMillis - seenMillis > MEMORY_MILLIS) {
            x *= 0.96f
            y *= 0.96f
            if (abs(x) + abs(y) < 0.005f) forget()
        }
        return Framing((subject.centerX + x).coerceIn(0f, 1f), (subject.centerY + y).coerceIn(0f, 1f))
    }

    private companion object {
        /** Part of the height of a face from its middle up to the eyes. */
        const val EYES_ABOVE = 0.125f
        const val SIZE_MILLIS = 2_000L
        const val MEMORY_MILLIS = 4_000L
    }
}
