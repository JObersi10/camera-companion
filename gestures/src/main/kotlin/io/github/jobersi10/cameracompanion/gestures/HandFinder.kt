package io.github.jobersi10.cameracompanion.gestures

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.gesturerecognizer.GestureRecognizer
import io.github.jobersi10.cameracompanion.core.OpenHand

/**
 * Finds open hands in a picture, on this phone and without the internet, with Google's MediaPipe. Use from
 * one thread at a time.
 */
class HandFinder(private val context: Context) : AutoCloseable {
    private var recognizer: GestureRecognizer? = null
    private var hasFailed = false

    /** Null when this phone cannot do it. */
    fun find(picture: Bitmap): List<OpenHand>? {
        if (hasFailed) return null
        return try {
            val result = (recognizer ?: create().also { recognizer = it }).recognize(BitmapImageBuilder(picture).build())
            result.gestures().zip(result.landmarks()).filter { (gestures, _) ->
                gestures.firstOrNull()?.let { it.categoryName() == "Open_Palm" && it.score() > MIN_SCORE } == true
            }.map { (_, points) -> OpenHand(points[WRIST].x(), points[WRIST].y(), points[MIDDLE_FINGER_TIP].x(), points[MIDDLE_FINGER_TIP].y()) }
        } catch (error: RuntimeException) {
            fail(error)
        } catch (error: LinkageError) {
            fail(error)
        }
    }

    private fun fail(error: Throwable): List<OpenHand>? {
        Log.w("HandFinder", "Hands cannot be recognised", error)
        hasFailed = true
        return null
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

        /** Numbers of points in MediaPipe's model of a hand. */
        const val WRIST = 0
        const val MIDDLE_FINGER_TIP = 12
    }
}
