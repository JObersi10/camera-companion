package app.jobersi10.cameracompanion.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sign
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Where the focus is, counted in steps from where it began. Cameras do not say where their lens focuses, and not how far a
 * step goes either. Large and small steps are counted apart, so that the way back is exactly the way there.
 */
data class FocusPlace(val large: Int = 0, val small: Int = 0)

/**
 * A place to pull the focus to. It takes [moveSeconds] to get there, and stays for [staySeconds]. If the camera focused by itself on a
 * [spot] of the picture before, nobody knows where the lens went, so [place] is counted from there, and the way back leads over that spot.
 */
data class FocusMark(val place: FocusPlace, val moveSeconds: Float = 2f, val staySeconds: Float = 1f, val spot: Framing? = null) {
    /** The camera decides how fast it focuses on a spot. */
    val isTimed get() = spot == null || place != FocusPlace()
}

/** Moves the focus of a lens by hand and between marks. [step] moves it by one step: 1 or 2 further away, small or large, and the same below zero nearer. */
class FocusPuller(private val step: suspend (Int) -> Boolean, private val now: () -> Long) {
    private val mutablePlace = MutableStateFlow(FocusPlace())
    val place = mutablePlace.asStateFlow()
    private val moving = Mutex()

    /** After somebody else moved the lens, such as the autofocus, all marks have lost their meaning. */
    fun forget() {
        mutablePlace.value = FocusPlace()
    }

    /** Returns false if the camera refused. */
    suspend fun turn(direction: Int, isSmall: Boolean): Boolean = moving.withLock { move(direction.sign, isSmall) }

    private suspend fun move(direction: Int, isSmall: Boolean): Boolean {
        if (direction == 0) return true
        if (!step(direction * if (isSmall) SMALL else LARGE)) return false
        mutablePlace.value = mutablePlace.value.run { if (isSmall) copy(small = small + direction) else copy(large = large + direction) }
        return true
    }

    /** Goes to [target] within [seconds], beginning and ending softly. If the camera is slower than that, it takes longer, but arrives at the same place. */
    suspend fun pull(target: FocusPlace, seconds: Float): Boolean = moving.withLock {
        val from = mutablePlace.value
        val large = target.large - from.large
        val small = target.small - from.small
        val count = abs(large) + abs(small)
        val began = now()
        for (index in 0 until count) {
            // Small ones come last, like a hand that settles.
            val isSmall = index >= abs(large)
            val due = began + (timeOf((index + 1f) / count) * seconds * 1000).toLong()
            delay(max(0, due - now()))
            if (!move(if (isSmall) small.sign else large.sign, isSmall)) return@withLock false
        }
        true
    }

    companion object {
        const val SMALL = 1
        const val LARGE = 2

        /** When a part of the way is done, both from 0 to 1. It is the other way round of an ease in and out. */
        internal fun timeOf(way: Float): Float {
            var low = 0f
            var high = 1f
            repeat(14) {
                val middle = (low + high) / 2
                if (middle * middle * (3 - 2 * middle) < way) low = middle else high = middle
            }
            return high
        }
    }
}
