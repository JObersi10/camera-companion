package io.github.jobersi10.cameracompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PointF
import android.media.FaceDetector
import android.util.Log
import io.github.jobersi10.cameracompanion.core.BoxKind
import io.github.jobersi10.cameracompanion.core.FocusBox
import io.github.jobersi10.cameracompanion.core.OpenHand
import io.github.jobersi10.cameracompanion.gestures.ThingMask
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Finds faces that look at the camera, with what Android brings along. For cameras that do not say where faces are. */
class FaceFinder {
    private var hasFailed = false

    fun find(upright: Bitmap): List<FocusBox> {
        if (hasFailed) return emptyList()
        // Android wants this kind of picture, with an even width.
        val width = SIZE
        val height = max(2, (SIZE.toFloat() * upright.height / upright.width).roundToInt())
        return try {
            val small = Bitmap.createScaledBitmap(upright, width, height, true).copy(Bitmap.Config.RGB_565, false)
            val faces = arrayOfNulls<FaceDetector.Face>(MAX_FACES)
            val count = FaceDetector(width, height, MAX_FACES).findFaces(small, faces)
            faces.take(count).filterNotNull().filter { it.confidence() > FaceDetector.Face.CONFIDENCE_THRESHOLD }.map { face ->
                val middle = PointF().also(face::getMidPoint)
                val side = face.eyesDistance() * FACE_IN_EYES
                // The middle between the eyes lies above the middle of the face.
                FocusBox(BoxKind.Face, false, middle.x / width, (middle.y + side * 0.15f) / height, side / width, side * 1.2f / height)
            }
        } catch (error: RuntimeException) {
            fail(error)
        } catch (error: LinkageError) {
            fail(error)
        }
    }

    private fun fail(error: Throwable): List<FocusBox> {
        Log.w("FaceFinder", "Faces cannot be found on this phone", error)
        hasFailed = true
        return emptyList()
    }

    private companion object {
        const val SIZE = 640
        const val MAX_FACES = 4
        const val FACE_IN_EYES = 2.4f
    }
}

/**
 * Looks for open hands around each of the [faces] only, enlarged. In the whole picture, the hand of somebody who
 * stands a few steps away is too small to be found. Null when this phone cannot find hands at all.
 */
internal fun handsNear(faces: List<FocusBox>, upright: Bitmap, find: (Bitmap) -> List<OpenHand>?): List<OpenHand>? {
    val all = mutableListOf<OpenHand>()
    faces.sortedByDescending { it.height }.take(2).forEach { face ->
        // As far as an arm reaches to either side, and more above the face than below it.
        val left = ((face.centerX - face.width * REACH) * upright.width).toInt().coerceIn(0, upright.width - 1)
        val right = ((face.centerX + face.width * REACH) * upright.width).toInt().coerceIn(left + 1, upright.width)
        val top = ((face.centerY - face.height * 3.5f) * upright.height).toInt().coerceIn(0, upright.height - 1)
        val bottom = ((face.centerY + face.height * 3f) * upright.height).toInt().coerceIn(top + 1, upright.height)
        val width = right - left
        val height = bottom - top
        if (width * height > upright.width * upright.height * 0.7f) return find(upright)
        val found = find(Bitmap.createBitmap(upright, left, top, width, height)) ?: return null
        fun x(value: Float) = (left + value * width) / upright.width
        fun y(value: Float) = (top + value * height) / upright.height
        found.mapTo(all) { OpenHand(x(it.wristX), y(it.wristY), x(it.tipX), y(it.tipY)) }
    }
    return all
}

private const val REACH = 4.5f

/**
 * Log pictures are so flat and pale that faces and hands are not recognised in them, and that everything seems to have
 * the same colour. This gives them normal contrast and colours, and leaves pictures alone that have them already.
 * It changes slowly, so that a subject does not look different from one picture to the next. Use from one thread.
 */
class Contrast {
    private var dark = -1f
    private var bright = -1f

    fun of(picture: Bitmap): Bitmap {
        val small = Bitmap.createScaledBitmap(picture, 64, 48, true)
        val pixels = IntArray(64 * 48).also { small.getPixels(it, 0, 64, 0, 0, 64, 48) }
        val light = IntArray(pixels.size) { (Color.red(pixels[it]) * 54 + Color.green(pixels[it]) * 183 + Color.blue(pixels[it]) * 19) shr 8 }.apply { sort() }
        val darkNow = light[light.size / 50].toFloat()
        val brightNow = light[light.size - 1 - light.size / 50].toFloat()
        dark = if (dark < 0) darkNow else dark + (darkNow - dark) * SHARE
        bright = if (bright < 0) brightNow else bright + (brightNow - bright) * SHARE
        if (bright - dark > ENOUGH) return picture
        val gain = min(4f, 235f / max(1f, bright - dark))
        val shift = 10 - dark * gain
        val matrix = ColorMatrix(floatArrayOf(gain, 0f, 0f, 0f, shift, 0f, gain, 0f, 0f, shift, 0f, 0f, gain, 0f, shift, 0f, 0f, 0f, 1f, 0f))
        // Log holds back the colours even more than the light.
        matrix.preConcat(ColorMatrix().apply { setSaturation(1.5f) })
        return Bitmap.createBitmap(picture.width, picture.height, Bitmap.Config.ARGB_8888).also { result ->
            Canvas(result).drawBitmap(picture, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) })
        }
    }

    private companion object {
        const val ENOUGH = 170f
        const val SHARE = 0.05f
    }
}

/**
 * The box around the thing at [x] and [y] in a [mask] of how much each place belongs to it. Null if it is too small
 * or fills the picture, which mostly means that the background was hit.
 */
internal fun boxOf(mask: ThingMask, x: Float, y: Float): FocusBox? {
    val start = (y * mask.height).toInt().coerceIn(0, mask.height - 1) * mask.width + (x * mask.width).toInt().coerceIn(0, mask.width - 1)
    if (mask.values[start] < 0.5f) return null
    val seen = BooleanArray(mask.values.size)
    val open = IntArray(mask.values.size)
    var count = 1
    open[0] = start
    seen[start] = true
    var left = mask.width
    var right = 0
    var top = mask.height
    var bottom = 0
    while (count > 0) {
        val at = open[--count]
        val column = at % mask.width
        val row = at / mask.width
        left = min(left, column)
        right = max(right, column)
        top = min(top, row)
        bottom = max(bottom, row)
        fun visit(next: Int, isInside: Boolean) {
            if (!isInside || seen[next] || mask.values[next] < 0.5f) return
            seen[next] = true
            open[count++] = next
        }
        visit(at - 1, column > 0)
        visit(at + 1, column < mask.width - 1)
        visit(at - mask.width, row > 0)
        visit(at + mask.width, row < mask.height - 1)
    }
    val width = (right - left + 1f) / mask.width
    val height = (bottom - top + 1f) / mask.height
    if (height < 0.05f || width < 0.03f || height > 0.9f && width > 0.6f) return null
    return FocusBox(BoxKind.Tracking, false, (left + right + 1f) / 2 / mask.width, (top + bottom + 1f) / 2 / mask.height, width, height)
}
