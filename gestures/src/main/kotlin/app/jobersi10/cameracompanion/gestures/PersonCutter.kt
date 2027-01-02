package app.jobersi10.cameracompanion.gestures

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import java.nio.ByteOrder

/** Says for everybody in a picture which places belong to them, and not to somebody beside them. Runs on this phone. Use from one thread at a time. */
class PersonCutter(private val context: Context) : AutoCloseable {
    private var landmarker: PoseLandmarker? = null
    private var hasFailed = false

    /** One for each person. Null when this phone cannot do it. */
    fun masks(picture: Bitmap): List<ThingMask>? {
        if (hasFailed) return null
        return try {
            val result = (landmarker ?: create().also { landmarker = it }).detect(BitmapImageBuilder(picture).build())
            result.segmentationMasks().orElse(emptyList()).map { mask ->
                val numbers = ByteBufferExtractor.extract(mask).order(ByteOrder.nativeOrder()).asFloatBuffer()
                ThingMask(mask.width, mask.height, FloatArray(mask.width * mask.height) { numbers.get(it) })
            }
        } catch (error: RuntimeException) {
            fail(error)
        } catch (error: LinkageError) {
            fail(error)
        }
    }

    private fun fail(error: Throwable): List<ThingMask>? {
        Log.w("PersonCutter", "People cannot be cut out", error)
        hasFailed = true
        return null
    }

    private fun create() = PoseLandmarker.createFromOptions(
        context,
        PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("pose_landmarker_lite.task").build())
            .setRunningMode(RunningMode.IMAGE).setNumPoses(MOST_PEOPLE).setMinPoseDetectionConfidence(0.4f).setOutputSegmentationMasks(true).build(),
    )

    override fun close() {
        landmarker?.close()
        landmarker = null
    }

    private companion object {
        const val MOST_PEOPLE = 4
    }
}
