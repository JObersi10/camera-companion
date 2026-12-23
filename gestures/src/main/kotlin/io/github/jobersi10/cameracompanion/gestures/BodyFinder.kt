package io.github.jobersi10.cameracompanion.gestures

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import io.github.jobersi10.cameracompanion.core.Body
import io.github.jobersi10.cameracompanion.core.Framing

/**
 * Finds people in a picture, also from the side and from behind, on this phone and without the internet, with Google's
 * MediaPipe. It does not know who they are. Use from one thread at a time.
 */
class BodyFinder(private val context: Context) : AutoCloseable {
    private var landmarker: PoseLandmarker? = null
    private var hasFailed = false
    private var failures = 0

    /** Null when this phone cannot do it. */
    fun find(picture: Bitmap): List<Body>? {
        if (hasFailed) return null
        return try {
            val result = (landmarker ?: create().also { landmarker = it }).detect(BitmapImageBuilder(picture).build())
            failures = 0
            val shape = picture.width / picture.height.toFloat()
            result.landmarks().mapNotNull { points ->
                Body.of(
                    eyes = Framing((points[LEFT_EYE].x() + points[RIGHT_EYE].x()) / 2, (points[LEFT_EYE].y() + points[RIGHT_EYE].y()) / 2),
                    nose = points[NOSE].place(), left = points[LEFT_SHOULDER].place(), right = points[RIGHT_SHOULDER].place(), shape = shape,
                )
            }
        } catch (error: RuntimeException) {
            fail(error)
        } catch (error: LinkageError) {
            fail(error)
        }
    }

    private fun NormalizedLandmark.place() = Framing(x(), y())

    /** One picture that it cannot cope with says nothing about the next one. So it begins afresh, and only gives up after several. */
    private fun fail(error: Throwable): List<Body>? {
        Log.w("BodyFinder", "People cannot be found", error)
        try {
            close()
        } catch (again: RuntimeException) {
            Log.w("BodyFinder", "Not closed", again)
            landmarker = null
        }
        hasFailed = error is LinkageError || ++failures >= MOST_FAILURES
        return if (hasFailed) null else emptyList()
    }

    private fun create() = PoseLandmarker.createFromOptions(
        context,
        PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("pose_landmarker_lite.task").build())
            .setRunningMode(RunningMode.IMAGE).setNumPoses(3).setMinPoseDetectionConfidence(0.4f).build(),
    )

    override fun close() {
        landmarker?.close()
        landmarker = null
    }

    private companion object {
        const val MOST_FAILURES = 3

        /** Numbers of points in MediaPipe's model of a body. */
        const val NOSE = 0
        const val LEFT_EYE = 2
        const val RIGHT_EYE = 5
        const val LEFT_SHOULDER = 11
        const val RIGHT_SHOULDER = 12
    }
}
