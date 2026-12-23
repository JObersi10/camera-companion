package io.github.jobersi10.cameracompanion.tracking

import ai.onnxruntime.OrtException
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.util.Log
import io.github.jobersi10.cameracompanion.core.BoxKind
import io.github.jobersi10.cameracompanion.core.FocusBox
import java.io.IOException

/** What the network took for the subject. [certainty] runs from 0 to 1. */
data class SeenSubject(val box: FocusBox, val certainty: Float)

/** Follows a subject in the live view with [VitTracker]. On phones that cannot run it, it sees nothing. */
class SubjectFinder(private val context: Context) {
    private var tracker: VitTracker? = null
    private var hasFailed = false

    fun start(picture: Bitmap, subject: FocusBox) = guarded { start(BitmapSource(picture), subject.toBox(picture)) }

    fun find(picture: Bitmap): SeenSubject? = guarded { find(BitmapSource(picture)) }?.let { (box, certainty) ->
        SeenSubject(
            FocusBox(
                BoxKind.Tracking, true, box.centerX / picture.width, box.centerY / picture.height,
                box.width / picture.width, box.height / picture.height,
            ),
            certainty,
        )
    }

    fun moveTo(picture: Bitmap, subject: FocusBox) = guarded { moveTo(subject.toBox(picture)) }

    private fun FocusBox.toBox(picture: Bitmap) = Box(
        (centerX - width / 2) * picture.width, (centerY - height / 2) * picture.height, width * picture.width, height * picture.height,
    )

    private fun <T> guarded(block: VitTracker.() -> T): T? {
        if (hasFailed) return null
        return try {
            (tracker ?: create().also { tracker = it }).block()
        } catch (error: OrtException) {
            fail(error)
        } catch (error: IOException) {
            fail(error)
        } catch (error: RuntimeException) {
            // What the library throws when its part in C++ is missing.
            fail(error)
        } catch (error: LinkageError) {
            fail(error)
        }
    }

    private fun create() = VitTracker(context.assets.open("vittrack.onnx").use { it.readBytes() })

    private fun <T> fail(error: Throwable): T? {
        Log.w("SubjectFinder", "The network does not run, so following uses shapes and colours only", error)
        hasFailed = true
        return null
    }

    private class BitmapSource(private val picture: Bitmap) : PictureSource {
        override val width = picture.width
        override val height = picture.height

        override fun square(left: Int, top: Int, size: Int, side: Int): IntArray {
            val part = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            Canvas(part).apply {
                drawColor(Color.BLACK)
                scale(side / size.toFloat(), side / size.toFloat())
                translate(-left.toFloat(), -top.toFloat())
                drawBitmap(picture, null, Rect(0, 0, picture.width, picture.height), Paint(Paint.FILTER_BITMAP_FLAG))
            }
            return IntArray(side * side).also { part.getPixels(it, 0, side, 0, 0, side, side) }
        }
    }
}
