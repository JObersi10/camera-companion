package io.github.jobersi10.cameracompanion.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Measures how the camera turned, by how everything behind the subject moved in the picture. That does not depend on
 * what the subject does, so it shows how late the picture is and how far the gimbal really turns, without test movements.
 *
 * The picture is cut into fields. In each, the sums of the columns are compared with those of the picture before, and
 * those of the rows likewise. Most fields have to agree, because in some of them somebody may walk.
 */
class BackgroundShift {
    /** How far everything moved since the beginning, in pictures, to the right and down. */
    var x = 0f
        private set
    var y = 0f
        private set
    private var before: Profiles? = null

    private class Profiles(val width: Int, val height: Int, val across: List<FloatArray>, val down: List<FloatArray>)

    /** Returns false if nobody can tell how the picture moved. [subject] is left out. */
    fun update(picture: TrackingPicture, subject: FocusBox?): Boolean {
        val last = before
        val now = Profiles(
            picture.width, picture.height,
            fields { row, column -> sums(picture, row, column, isAcross = true) }, fields { row, column -> sums(picture, row, column, isAcross = false) },
        )
        before = now
        if (last == null || last.width != now.width || last.height != now.height) return false
        val isFree = fields { row, column -> !isCovered(row, column, subject) }
        val movedX = agreed(last.across, now.across, isFree) ?: return false
        val movedY = agreed(last.down, now.down, isFree) ?: return false
        x += movedX / now.width
        y += movedY / now.height
        return true
    }

    private fun <T> fields(make: (row: Int, column: Int) -> T) = List(FIELDS * FIELDS) { make(it / FIELDS, it % FIELDS) }

    private fun isCovered(row: Int, column: Int, subject: FocusBox?): Boolean {
        if (subject == null) return false
        val side = 1f / FIELDS
        val across = min((column + 1) * side, subject.centerX + subject.width * 0.6f) - max(column * side, subject.centerX - subject.width * 0.6f)
        val down = min((row + 1) * side, subject.centerY + subject.height * 0.6f) - max(row * side, subject.centerY - subject.height * 0.6f)
        return across > 0 && down > 0 && across * down > side * side * 0.25f
    }

    /** The differences between neighbours, so that a change of light does not count. */
    private fun sums(picture: TrackingPicture, row: Int, column: Int, isAcross: Boolean): FloatArray {
        val left = column * picture.width / FIELDS
        val top = row * picture.height / FIELDS
        val width = picture.width / FIELDS
        val height = picture.height / FIELDS
        val sums = FloatArray(if (isAcross) width else height)
        for (y in 0 until height) {
            var index = (top + y) * picture.width + left
            for (x in 0 until width) sums[if (isAcross) x else y] += picture.pixels[index++]
        }
        val count = if (isAcross) height else width
        return FloatArray(sums.size - 1) { (sums[it + 1] - sums[it]) / count }
    }

    private fun agreed(last: List<FloatArray>, now: List<FloatArray>, isFree: List<Boolean>): Float? {
        val moves = last.indices.filter { isFree[it] }.mapNotNull { moved(last[it], now[it]) }.sorted()
        if (moves.size < ENOUGH) return null
        val middle = moves[moves.size / 2]
        val alike = moves.filter { abs(it - middle) < 1.5f }
        return if (alike.size * 5 < moves.size * 3) null else alike.average().toFloat()
    }

    /** By how many pixels the line has to be moved to look like the one before. Null if it has nothing to go by. */
    private fun moved(last: FloatArray, now: FloatArray): Float? {
        val most = last.size * 2 / 5
        val errors = FloatArray(2 * most + 1)
        for (step in -most..most) {
            var sum = 0f
            val from = max(0, -step)
            val to = min(last.size, last.size - step)
            for (i in from until to) {
                val difference = last[i] - now[i + step]
                sum += difference * difference
            }
            errors[step + most] = sum / (to - from)
        }
        val best = errors.indices.minBy { errors[it] }
        if (best == 0 || best == errors.lastIndex) return null
        // A plain wall fits everywhere equally well.
        if (errors[best] > errors.average() * 0.45f) return null
        val bend = errors[best - 1] - 2 * errors[best] + errors[best + 1]
        val between = if (bend <= 0f) 0f else (errors[best - 1] - errors[best + 1]) / (2 * bend)
        return best - most + between
    }

    private companion object {
        const val FIELDS = 4
        const val ENOUGH = 3
    }
}
