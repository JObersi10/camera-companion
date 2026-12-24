package io.github.jobersi10.cameracompanion.core

/**
 * Tells how much larger everything in the picture became, because the lens was zoomed. The longer the lens, the further
 * the same turn of the gimbal moves the picture, so whoever steers has to know at once.
 *
 * The background shows it best. Some cameras also say the focal length, which is exact, but comes a bit later, so what
 * they never confirm is taken back. Only for the others, a head that grows suddenly counts when the background cannot be
 * measured. It also grows when somebody comes close, and then the gimbal would hardly turn any more.
 */
class ZoomWatch {
    private var focalLength: Float? = null

    /** What was already said since the camera named that focal length. */
    private var said = 1f
    private val heads = ArrayDeque<Pair<Long, Float>>()
    private var measuredMillis = 0L
    private var confirmedMillis = 0L

    /**
     * Returns by how much everything grew since the last call. [background] is what [BackgroundShift] measured, or null if
     * it could not. [head] is how high the head is in the picture, 0 if nobody knows. [focalLength] is what the camera says.
     */
    fun next(background: Float?, head: Float, focalLength: Float?, nowMillis: Long): Float {
        val isNamed = focalLength != null && focalLength > 0f
        var factor = background ?: 1f
        if (background != null) measuredMillis = nowMillis
        if (background != null || head <= 0f || isNamed) heads.clear()
        else {
            heads.addLast(nowMillis to head)
            while (nowMillis - heads.first().first > HEAD_MILLIS) heads.removeFirst()
            val growth = head / heads.first().second
            // Too slow is harmless and learned soon, but too fast swings. So only growing counts.
            if (nowMillis - measuredMillis > UNSEEN_MILLIS && growth > SUDDEN_GROWTH) {
                factor = growth
                heads.clear()
            }
        }
        said *= factor
        val before = this.focalLength
        if (focalLength != null && focalLength > 0f && focalLength != before) {
            if (before != null) factor *= focalLength / before / said
            this.focalLength = focalLength
            said = 1f
        }
        if (!isNamed || said in 0.95f..1.05f) confirmedMillis = nowMillis
        else if (nowMillis - confirmedMillis > CONFIRM_MILLIS) {
            factor /= said
            said = 1f
        }
        return factor.coerceIn(0.1f, 10f)
    }

    /**
     * Whether the background can be believed to have grown. A face that covers most of it, or a quick turn, looks like zooming.
     * [moved] is how far the picture moved since the one before, from 0 to 1.
     */
    fun believes(head: Float, moved: Float, focalLength: Float?) = focalLength == null || focalLength <= 0f || head < LARGE_HEAD && moved < QUICK

    private companion object {
        const val LARGE_HEAD = 0.3f
        const val QUICK = 0.012f
        const val HEAD_MILLIS = 1_200L
        const val CONFIRM_MILLIS = 2_500L
        const val UNSEEN_MILLIS = 300L
        const val SUDDEN_GROWTH = 1.35f
    }
}
