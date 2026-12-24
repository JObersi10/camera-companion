package io.github.jobersi10.cameracompanion.gestures

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.gesturerecognizer.GestureRecognizer
import io.github.jobersi10.cameracompanion.core.Framing
import io.github.jobersi10.cameracompanion.core.Hand
import io.github.jobersi10.cameracompanion.core.HandSign
import io.github.jobersi10.cameracompanion.core.isClosedHand
import io.github.jobersi10.cameracompanion.core.isOpenHand
import io.github.jobersi10.cameracompanion.core.isPeaceSign
import io.github.jobersi10.cameracompanion.core.isSpreadHand
import io.github.jobersi10.cameracompanion.core.showsPalm

/**
 * Finds hands in a picture and what they show, on this phone and without the internet, with Google's MediaPipe. Use from
 * one thread at a time.
 */
class HandFinder(private val context: Context) : AutoCloseable {
    private var recognizer: GestureRecognizer? = null
    private var hasFailed = false
    private var failures = 0

    /** Null when this phone cannot do it. */
    fun find(picture: Bitmap): List<Hand>? {
        if (hasFailed) return null
        return try {
            val result = (recognizer ?: create().also { recognizer = it }).recognize(BitmapImageBuilder(picture).build())
            failures = 0
            val shape = picture.width / picture.height.toFloat()
            result.gestures().zip(result.landmarks()).mapIndexed { i, (gestures, points) ->
                val isRight = result.handedness().getOrNull(i)?.firstOrNull()?.categoryName() == "Right"
                val best = gestures.firstOrNull()
                val places = points.map { Framing(it.x(), it.y()) }
                // The network wants to see a hand straight from the front. The fingers alone tell enough.
                val sign = when {
                    best?.categoryName() == "Victory" && best.score() > MIN_SCORE || isPeaceSign(places, shape) -> HandSign.Peace
                    // The back of a hand, such as one that holds the phone, asks for nothing.
                    (best?.categoryName() == "Open_Palm" && best.score() > MIN_SCORE || isOpenHand(places, shape)) && showsPalm(places, isRight, shape) -> HandSign.Palm
                    best?.categoryName() == "Closed_Fist" && best.score() > MIN_SCORE || isClosedHand(places, shape) -> HandSign.Closed
                    else -> HandSign.Other
                }
                // Turned well towards the camera, or else with all fingers far stretched.
                val isClear = when (sign) {
                    HandSign.Palm -> isSpreadHand(places, shape)
                    HandSign.Peace -> best?.categoryName() == "Victory" && best.score() > CLEAR_SCORE || isPeaceSign(places, shape, isStrict = true)
                    else -> true
                }
                Hand(points[WRIST].x(), points[WRIST].y(), points[MIDDLE_FINGER_TIP].x(), points[MIDDLE_FINGER_TIP].y(), sign, isClear)
            }
        } catch (error: RuntimeException) {
            fail(error)
        } catch (error: LinkageError) {
            fail(error)
        }
    }

    /** One picture that it cannot cope with says nothing about the next one. So it begins afresh, and only gives up after several. */
    private fun fail(error: Throwable): List<Hand>? {
        Log.w("HandFinder", "Hands cannot be recognised", error)
        try {
            close()
        } catch (again: RuntimeException) {
            Log.w("HandFinder", "Not closed", again)
            recognizer = null
        }
        hasFailed = error is LinkageError || ++failures >= MOST_FAILURES
        return if (hasFailed) null else emptyList()
    }

    private fun create() = GestureRecognizer.createFromOptions(
        context,
        GestureRecognizer.GestureRecognizerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("gesture_recognizer.task").build())
            .setRunningMode(RunningMode.IMAGE).setNumHands(2).setMinHandDetectionConfidence(0.4f).build(),
    )

    override fun close() {
        recognizer?.close()
        recognizer = null
    }

    private companion object {
        const val MIN_SCORE = 0.5f
        const val CLEAR_SCORE = 0.5f
        const val MOST_FAILURES = 3

        /** Numbers of points in MediaPipe's model of a hand. */
        const val WRIST = 0
        const val MIDDLE_FINGER_TIP = 12
    }
}
