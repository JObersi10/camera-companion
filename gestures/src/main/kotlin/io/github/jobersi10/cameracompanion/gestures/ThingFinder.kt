package io.github.jobersi10.cameracompanion.gestures

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.tasks.components.containers.NormalizedKeypoint
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.interactivesegmenter.InteractiveSegmenter
import com.google.mediapipe.tasks.vision.interactivesegmenter.InteractiveSegmenter.RegionOfInterest
import java.nio.ByteOrder

/** How much each place belongs to the thing, from 0 to 1, row by row. */
class ThingMask(val width: Int, val height: Int, val values: FloatArray)

/** Finds the whole thing that a point in a picture lies on. Runs on this phone. Use from one thread at a time. */
class ThingFinder(private val context: Context) : AutoCloseable {
    private var segmenter: InteractiveSegmenter? = null
    private var hasFailed = false

    /** [x] and [y] run from 0 to 1. Null when this phone cannot do it. */
    fun at(picture: Bitmap, x: Float, y: Float): ThingMask? {
        if (hasFailed) return null
        return try {
            val result = (segmenter ?: create().also { segmenter = it })
                .segment(BitmapImageBuilder(picture).build(), RegionOfInterest.create(NormalizedKeypoint.create(x, y)))
            val mask = result.confidenceMasks().get().last()
            val numbers = ByteBufferExtractor.extract(mask).order(ByteOrder.nativeOrder()).asFloatBuffer()
            ThingMask(mask.width, mask.height, FloatArray(mask.width * mask.height) { numbers.get(it) })
        } catch (error: RuntimeException) {
            fail(error)
        } catch (error: LinkageError) {
            fail(error)
        }
    }

    private fun fail(error: Throwable): ThingMask? {
        Log.w("ThingFinder", "Things cannot be selected", error)
        hasFailed = true
        return null
    }

    private fun create() = InteractiveSegmenter.createFromOptions(
        context,
        InteractiveSegmenter.InteractiveSegmenterOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("magic_touch.tflite").build())
            .setOutputConfidenceMasks(true).setOutputCategoryMask(false).build(),
    )

    override fun close() {
        segmenter?.close()
        segmenter = null
    }
}
