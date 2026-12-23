package io.github.jobersi10.cameracompanion.edit

import android.content.Context
import android.graphics.Bitmap
import io.github.jobersi10.cameracompanion.gestures.ThingFinder
import io.github.jobersi10.cameracompanion.tracking.CutKind
import io.github.jobersi10.cameracompanion.tracking.SubjectMasker
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Finds parts of a photo by itself. Everything runs on this phone, and nothing leaves it. */
interface PartFinder : AutoCloseable {
    /** All of these are null when nothing was found or this phone cannot do it. */
    suspend fun subject(photo: Bitmap): MaskGrid?
    suspend fun sky(photo: Bitmap): MaskGrid?

    /** [x] and [y] are parts of the photo, from 0 to 1. */
    suspend fun thing(photo: Bitmap, x: Float, y: Float): MaskGrid?
}

class MaskFinder(context: Context) : PartFinder {
    private val things = ThingFinder(context)
    private val subjects = SubjectMasker(context, CutKind.Subject)
    private val skies = SubjectMasker(context, CutKind.Sky)
    private val oneAtATime = Mutex()

    override suspend fun subject(photo: Bitmap): MaskGrid? = find(photo, CutKind.Subject, subjects)
    override suspend fun sky(photo: Bitmap): MaskGrid? = find(photo, CutKind.Sky, skies)

    private suspend fun find(photo: Bitmap, kind: CutKind, masker: SubjectMasker) = work {
        masker.cut(photo.pixels(kind.side, kind.side))?.let { refine(photo, it, kind.side, kind.side) }?.takeIf { it.coverage > LEAST }
    }

    override suspend fun thing(photo: Bitmap, x: Float, y: Float): MaskGrid? = work {
        things.at(photo.forNetwork(), x, y)?.let { refine(photo, it.values, it.width, it.height) }?.takeIf { it.coverage > LEAST / 20 }
    }

    @Volatile
    private var isClosed = false

    private suspend fun <T> work(block: () -> T?): T? = withContext(Dispatchers.Default) { oneAtATime.withLock { if (isClosed) null else block() } }

    /** A network that is still at work cannot be interrupted. Taking it away from under itself would crash the app, so this waits for it. */
    override fun close() {
        isClosed = true
        CoroutineScope(Dispatchers.Default).launch {
            oneAtATime.withLock {
                things.close()
                subjects.close()
                skies.close()
            }
        }
    }

    private companion object {
        /** Less than this part of a photo is no subject and no sky. */
        const val LEAST = 0.004f
    }
}

private fun Bitmap.pixels(width: Int, height: Int): IntArray {
    val small = Bitmap.createScaledBitmap(this, width, height, true)
    return IntArray(width * height).also { small.getPixels(it, 0, width, 0, 0, width, height) }
}

private fun Bitmap.forNetwork(): Bitmap {
    val scale = 1024f / max(width, height)
    val small = if (scale >= 1) this else Bitmap.createScaledBitmap(this, (width * scale).roundToInt(), (height * scale).roundToInt(), true)
    return if (small.config == Bitmap.Config.ARGB_8888) small else small.copy(Bitmap.Config.ARGB_8888, false)
}

/**
 * Networks answer in coarse steps. This fits the edges of their [answer] to those in the photo, with a guided
 * filter: inside a small window, the mask may only change where the brightness of the photo does.
 */
internal fun refine(photo: Bitmap, answer: FloatArray, answerWidth: Int, answerHeight: Int): MaskGrid {
    val scale = min(1f, MASK_SIZE / max(photo.width, photo.height).toFloat())
    val width = max(2, (photo.width * scale).roundToInt())
    val height = max(2, (photo.height * scale).roundToInt())
    val colors = photo.pixels(width, height)
    val coarse = MaskGrid(answerWidth, answerHeight, ByteArray(answer.size) { (answer[it].coerceIn(0f, 1f) * 255).roundToInt().toByte() })
    var mask = FloatArray(width * height) { coarse.at((it % width + 0.5f) / width, (it / width + 0.5f) / height) }
    val planes = List(3) { plane -> FloatArray(colors.size) { (colors[it] shr (16 - 8 * plane) and 0xff) / 255f } }
    // Each round comes closer to the edges, because the next one starts from a better mask.
    repeat(ROUNDS) { mask = fitted(mask, planes, width, height) }
    return MaskGrid(width, height, ByteArray(mask.size) { (mask[it] * 255).roundToInt().toByte() })
}

private fun fitted(mask: FloatArray, planes: List<FloatArray>, width: Int, height: Int): FloatArray {
    // Each colour finds edges that the others miss. Where one of them explains the mask better, it counts more.
    val sum = FloatArray(mask.size)
    val weights = FloatArray(mask.size)
    val meanMask = mask.averaged(width, height)
    for (guide in planes) {
        val meanGuide = guide.averaged(width, height)
        val both = FloatArray(mask.size) { guide[it] * mask[it] }.averaged(width, height)
        val square = FloatArray(mask.size) { guide[it] * guide[it] }.averaged(width, height)
        val slope = FloatArray(mask.size)
        val base = FloatArray(mask.size)
        for (index in mask.indices) {
            slope[index] = (both[index] - meanGuide[index] * meanMask[index]) / (square[index] - meanGuide[index] * meanGuide[index] + SMOOTHNESS)
            base[index] = meanMask[index] - slope[index] * meanGuide[index]
        }
        val slopes = slope.averaged(width, height)
        val bases = base.averaged(width, height)
        for (index in mask.indices) {
            val weight = 0.05f + abs(slopes[index])
            sum[index] += (slopes[index] * guide[index] + bases[index]) * weight
            weights[index] += weight
        }
    }
    // Half certain places are decided a little more clearly, so that the edge does not glow.
    return FloatArray(mask.size) { soft((sum[it] / weights[it] - 0.5f) * 1.2f + 0.5f) }
}

private const val ROUNDS = 3
private const val MASK_SIZE = 768f
private const val SMOOTHNESS = 0.0008f
private const val WINDOW = 6

/** The average of the square around each place, in the same time for any size of it. */
private fun FloatArray.averaged(width: Int, height: Int): FloatArray {
    val across = FloatArray(size)
    val result = FloatArray(size)
    fun run(from: FloatArray, into: FloatArray, start: Int, step: Int, count: Int) {
        var sum = 0f
        for (index in -WINDOW..WINDOW) sum += from[start + index.coerceIn(0, count - 1) * step]
        for (index in 0 until count) {
            into[start + index * step] = sum / (2 * WINDOW + 1)
            sum += from[start + min(index + WINDOW + 1, count - 1) * step] - from[start + max(index - WINDOW, 0) * step]
        }
    }
    for (row in 0 until height) run(this, across, row * width, 1, width)
    for (column in 0 until width) run(across, result, column, width, height)
    return result
}

/** Everything that is in one of them. */
fun MaskGrid.joined(other: MaskGrid): MaskGrid = MaskGrid(width, height, ByteArray(values.size) { index ->
    max(values[index].toInt() and 0xff, (other.at((index % width + 0.5f) / width, (index / width + 0.5f) / height) * 255).roundToInt()).toByte()
})

/** What is in the first one but not in [other]. */
fun MaskGrid.without(other: MaskGrid): MaskGrid = MaskGrid(width, height, ByteArray(values.size) { index ->
    ((values[index].toInt() and 0xff) * (1 - other.at((index % width + 0.5f) / width, (index / width + 0.5f) / height))).roundToInt().toByte()
})
