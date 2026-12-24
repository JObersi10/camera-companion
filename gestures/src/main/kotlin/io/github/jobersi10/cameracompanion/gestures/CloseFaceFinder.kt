package io.github.jobersi10.cameracompanion.gestures

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facedetector.FaceDetector
import io.github.jobersi10.cameracompanion.core.BoxKind
import io.github.jobersi10.cameracompanion.core.FocusBox

/**
 * Finds faces up to about two metres away, also ones that fill the picture, on this phone and without the internet,
 * with Google's MediaPipe. It takes only a few milliseconds. Use from one thread at a time.
 */
class CloseFaceFinder(private val context: Context) : AutoCloseable {
    private var detector: FaceDetector? = null
    private var hasFailed = false
    private var failures = 0

    /** Nobody when this phone cannot do it, because there are other ways to find people. */
    fun find(picture: Bitmap): List<FocusBox> {
        if (hasFailed) return emptyList()
        return try {
            val result = (detector ?: create().also { detector = it }).detect(BitmapImageBuilder(picture).build())
            failures = 0
            result.detections().map { found ->
                val box = found.boundingBox()
                val height = box.height() / picture.height
                // The first two points are the eyes, which say better than the box where the face is.
                val eyes = found.keypoints().orElse(emptyList()).take(2)
                val x = if (eyes.size == 2) (eyes[0].x() + eyes[1].x()) / 2 else box.centerX() / picture.width
                val y = if (eyes.size == 2) (eyes[0].y() + eyes[1].y()) / 2 + height * EYES_ABOVE else box.centerY() / picture.height
                FocusBox(BoxKind.Face, false, x, y, box.width() / picture.width * WIDTH_OF_FACE, height)
            }
        } catch (error: RuntimeException) {
            fail(error)
        } catch (error: LinkageError) {
            fail(error)
        }
    }

    private fun fail(error: Throwable): List<FocusBox> {
        Log.w("CloseFaceFinder", "Faces cannot be found", error)
        try {
            close()
        } catch (again: RuntimeException) {
            Log.w("CloseFaceFinder", "Not closed", again)
            detector = null
        }
        hasFailed = error is LinkageError || ++failures >= MOST_FAILURES
        return emptyList()
    }

    private fun create() = FaceDetector.createFromOptions(
        context,
        FaceDetector.FaceDetectorOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("blaze_face_short_range.tflite").build())
            .setRunningMode(RunningMode.IMAGE).setMinDetectionConfidence(0.5f).build(),
    )

    override fun close() {
        detector?.close()
        detector = null
    }

    private companion object {
        const val MOST_FAILURES = 3
        const val EYES_ABOVE = 0.125f

        /** Its boxes are square, but faces are higher than wide. */
        const val WIDTH_OF_FACE = 0.8f
    }
}
