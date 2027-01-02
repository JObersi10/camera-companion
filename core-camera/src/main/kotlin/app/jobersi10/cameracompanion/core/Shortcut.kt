package app.jobersi10.cameracompanion.core

import app.jobersi10.cameracompanion.core.takes.MarkerKind
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What does a step. Two steps for the same one never happen at the same time. */
enum class StepDevice { Camera, Ramp, Gimbal, Focus, Zoom, Clock }

/** What a shortcut can wait for. */
enum class Cue { Tap, Somebody, Nobody }

sealed interface StepAction {
    val device: StepDevice

    /** Settings are kept by what they are called, because their numbers mean something else on the next camera. */
    data class Setting(val kind: SettingKind, val label: String) : StepAction { override val device get() = StepDevice.Camera }
    /** One step up or down from whatever it is by then. */
    data class Nudge(val kind: SettingKind, val isUp: Boolean) : StepAction { override val device get() = StepDevice.Camera }

    /** Through all values in between, so that light or colour changes little by little. */
    data class Ramp(val kind: SettingKind, val label: String, val seconds: Float) : StepAction { override val device get() = StepDevice.Ramp }
    data object Photo : StepAction { override val device get() = StepDevice.Camera }
    data class Photos(val count: Int, val everySeconds: Float) : StepAction { override val device get() = StepDevice.Camera }
    data object Autofocus : StepAction { override val device get() = StepDevice.Camera }
    data class Mark(val kind: MarkerKind) : StepAction { override val device get() = StepDevice.Camera }
    data class Record(val isOn: Boolean) : StepAction { override val device get() = StepDevice.Camera }
    data class Wait(val seconds: Float) : StepAction { override val device get() = StepDevice.Clock }
    /** Waits, and beeps every second. */
    data class Countdown(val seconds: Int) : StepAction { override val device get() = StepDevice.Clock }
    data class WaitFor(val cue: Cue) : StepAction { override val device get() = StepDevice.Clock }
    data object Beep : StepAction { override val device get() = StepDevice.Clock }

    /** The [steps] before it happen again, until they were done [times] times in all. */
    data class Repeat(val steps: Int, val times: Int) : StepAction { override val device get() = StepDevice.Clock }
    data class Turn(val angles: GimbalAngles, val seconds: Float) : StepAction { override val device get() = StepDevice.Gimbal }
    /** From wherever it points by then. */
    data class TurnBy(val pan: Float, val tilt: Float, val seconds: Float) : StepAction { override val device get() = StepDevice.Gimbal }
    data class Move(val movement: Movement, val seconds: Float, val isBackwards: Boolean = false) : StepAction { override val device get() = StepDevice.Gimbal }
    data object Center : StepAction { override val device get() = StepDevice.Gimbal }
    data class Follow(val isOn: Boolean) : StepAction { override val device get() = StepDevice.Gimbal }

    /** Whoever is followed moves to this place in the picture, or may be anywhere. */
    data class Place(val framing: Framing, val isFree: Boolean = false) : StepAction { override val device get() = StepDevice.Gimbal }

    /** How eagerly the gimbal follows, from 0 for smooth to 2 for responsive. */
    data class Response(val level: Int) : StepAction { override val device get() = StepDevice.Gimbal }
    data class Push(val isOn: Boolean) : StepAction { override val device get() = StepDevice.Gimbal }
    data class Sleep(val isOn: Boolean) : StepAction { override val device get() = StepDevice.Gimbal }

    /** To the focus point with this number, which begins at 0. */
    data class Focus(val point: Int, val seconds: Float) : StepAction { override val device get() = StepDevice.Focus }
    data class Zoom(val isIn: Boolean, val seconds: Float) : StepAction { override val device get() = StepDevice.Zoom }
}

/** With [isTogether], it does not wait for the step before it, but begins [afterSeconds] after that whole group did. */
data class ShortcutStep(val action: StepAction, val isTogether: Boolean = false, val afterSeconds: Float = 0f)

/** Things that camera and gimbal do one after the other, or at the same time, all of it [times] times, or with [ENDLESS] until it is stopped. */
data class Shortcut(val id: String, val name: String, val steps: List<ShortcutStep> = emptyList(), val times: Int = 1) {
    /** The numbers of the steps that belong together. */
    val groups: List<List<Int>>
        get() = steps.indices.fold(emptyList()) { all, index -> if (isWithBefore(index)) all.dropLast(1) + listOf(all.last() + index) else all + listOf(listOf(index)) }

    /** Repeating stands alone, because it is about whole groups. */
    fun isWithBefore(index: Int) = index > 0 && steps[index].isTogether && steps[index].action !is StepAction.Repeat && steps[index - 1].action !is StepAction.Repeat

    /**
     * Only the places it goes to, one right after the other: no recording, no photos, no changed settings and no waiting. For looking at
     * a way before it counts.
     */
    fun preview(): Shortcut = copy(times = 1, steps = steps.mapNotNull { step ->
        val action = when (val action = step.action) {
            is StepAction.Turn -> action.copy(seconds = min(action.seconds, PREVIEW_SECONDS))
            is StepAction.TurnBy -> action.copy(seconds = min(action.seconds, PREVIEW_SECONDS))
            is StepAction.Move -> action.copy(seconds = min(action.seconds, action.movement.leastSeconds))
            is StepAction.Focus -> action.copy(seconds = min(action.seconds, 0.5f))
            is StepAction.Zoom, StepAction.Center -> action
            else -> return@mapNotNull null
        }
        step.copy(action = action, afterSeconds = 0f)
    })

    companion object {
        /** The gimbal takes longer for a long way by itself. */
        private const val PREVIEW_SECONDS = 1.5f
        const val ENDLESS = 0
    }
}

enum class StepProblem { Refused, NotOffered, NotSaved, MovieMode, NoGimbal, GimbalStuck, NoFocusPoint, NothingToMark, NeedsScreen }

data class StepFailure(val index: Int, val problem: StepProblem)

/** Runs shortcuts. [perform] returns once a step is done, and says what was wrong if it could not be done. */
class ShortcutRunner(private val now: () -> Long, private val perform: suspend (StepAction) -> StepProblem?) {
    private class Failed(val failure: StepFailure) : Exception()

    /** Ends at the first step that fails, and returns it. [onProgress] is told the round, which begins at 0, and the steps that begin. */
    suspend fun run(shortcut: Shortcut, onProgress: (round: Int, steps: List<Int>) -> Unit = { _, _ -> }): StepFailure? = try {
        val groups = shortcut.groups
        var round = 0
        while (shortcut.times == Shortcut.ENDLESS || round < shortcut.times) {
            val began = now()
            runGroups(shortcut, groups, 0, groups.size) { onProgress(round, it) }
            // Steps that take no time must not keep the phone busy forever.
            if (shortcut.times == Shortcut.ENDLESS && now() - began < LEAST_ROUND_MILLIS) delay(LEAST_ROUND_MILLIS)
            round++
        }
        null
    } catch (failed: Failed) {
        failed.failure
    }

    private suspend fun runGroups(shortcut: Shortcut, groups: List<List<Int>>, from: Int, until: Int, onProgress: (List<Int>) -> Unit) {
        for (at in from until until) {
            val group = groups[at]
            val again = shortcut.steps[group.first()].action as? StepAction.Repeat
            if (again == null) {
                onProgress(group)
                runGroup(shortcut, group)
            } else {
                val first = groups.indexOfFirst { group.first() - again.steps <= it.last() }.coerceIn(from, at)
                repeat(again.times - 1) { runGroups(shortcut, groups, first, at, onProgress) }
            }
        }
    }

    private suspend fun runGroup(shortcut: Shortcut, group: List<Int>) {
        val began = now()
        coroutineScope {
            group.groupBy { shortcut.steps[it].action.device }.values.forEach { queue ->
                launch {
                    for (index in queue) {
                        val step = shortcut.steps[index]
                        if (group.size > 1) delay(max(0, began + (step.afterSeconds * 1000).toLong() - now()))
                        perform(step.action)?.let { throw Failed(StepFailure(index, it)) }
                    }
                }
            }
        }
    }

    private companion object {
        const val LEAST_ROUND_MILLIS = 200L
    }
}
