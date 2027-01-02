package app.jobersi10.cameracompanion.edit

import android.graphics.Bitmap
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * What lies in focus. The network for subjects looks for what stands out, which can be a bright wall behind a flower, but
 * photographers focus on what they mean. [sharpness] compares each edge with the same edge after blurring the photo: one that was
 * sharp loses a lot, one that was soft hardly anything, however strong it is. It is 0 where there is no edge.
 */
internal class Focus(val width: Int, val height: Int, private val sharpness: FloatArray) {
    /** How sharp the edges are that [belongs] accepts: [part] of them are softer. Null if there are too few to tell. */
    private fun sharpnessOf(part: Float, belongs: (Int) -> Boolean): Float? {
        val found = sharpness.indices.filter { sharpness[it] > 0 && belongs(it) }.map { sharpness[it] }.sorted()
        return if (found.size < sharpness.size * FEWEST) null else found[(found.size * part).toInt()]
    }

    /**
     * The place in focus, if most of the photo is blurred, and [subject] was not found or is blurred as well. Null if the subject is
     * right, or nobody can tell. In a landscape everything is sharp, so it stays as it was.
     */
    fun insteadOf(subject: MaskGrid?): FloatArray? {
        val usual = sharpnessOf(0.5f) { true } ?: return null
        if (usual > MOSTLY_BLURRED) return null
        if (subject != null) {
            val parts = FloatArray(sharpness.size) { subject.at((it % width + 0.5f) / width, (it / width + 0.5f) / height) }
            val inside = sharpnessOf(0.9f) { parts[it] > 0.7f } ?: return null
            val outside = sharpnessOf(0.9f) { parts[it] < 0.2f } ?: return null
            if (inside > outside * BLURRED) return null
        }
        // Single sharp dots are noise. What is meant has many of them side by side.
        val dots = FloatArray(sharpness.size) { if (sharpness[it] > usual * 1.6f) 1f else 0f }
        val share = dots.averaged(width, height, REACH).averaged(width, height, REACH)
        val most = share.max()
        if (most < 0.1f) return null
        return FloatArray(share.size) { ((share[it] / most - 0.2f) / 0.3f).coerceIn(0f, 1f) }
    }

    companion object {
        fun of(photo: Bitmap): Focus {
            val scale = min(1f, SIZE / max(photo.width, photo.height))
            val width = max(8, (photo.width * scale).roundToInt())
            val height = max(8, (photo.height * scale).roundToInt())
            val colors = photo.pixels(width, height)
            val light = FloatArray(colors.size) { ((colors[it] shr 16 and 0xff) * 0.3f + (colors[it] shr 8 and 0xff) * 0.59f + (colors[it] and 0xff) * 0.11f) / 255f }
            val fine = light.slopes(width, height)
            val soft = light.averaged(width, height, 2).averaged(width, height, 2).slopes(width, height)
            return Focus(width, height, FloatArray(light.size) { if (soft[it] > WEAKEST_EDGE) min(fine[it] / soft[it], 10f) else 0f })
        }

        private const val SIZE = 768f
        private const val WEAKEST_EDGE = 0.012f
        private const val FEWEST = 0.004f
        private const val MOSTLY_BLURRED = 1.35f
        private const val BLURRED = 0.6f
        private const val REACH = 9
    }
}

/** How steeply the brightness changes at each place. */
private fun FloatArray.slopes(width: Int, height: Int) = FloatArray(size) { index ->
    val x = index % width
    val y = index / width
    if (x == 0 || y == 0 || x == width - 1 || y == height - 1) 0f else hypot(this[index + 1] - this[index - 1], this[index + width] - this[index - width]) / 2
}
