package io.github.jobersi10.cameracompanion.core

import kotlin.math.max
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What does a step. Two steps for the same one never happen at the same time. */
enum class StepDevice { Camera, Gimbal, Focus, Zoom, Clock }

sealed interface StepAction {
    val device: StepDevice

    /** Settings are kept by what they are called, because their numbers mean something else on the next camera. */
    data class Setting(val kind: SettingKind, val label: String) : StepAction { override val device get() = StepDevice.Camera }
    data object Photo : StepAction { override val device get() = StepDevice.Camera }
    data class Record(val isOn: Boolean) : StepAction { override val device get() = StepDevice.Camera }
    data class Wait(val seconds: Float) : StepAction { override val device get() = StepDevice.Clock }
    data class Turn(val angles: GimbalAngles, val seconds: Float) : StepAction { override val device get() = StepDevice.Gimbal }
    data object Center : StepAction { override val device get() = StepDevice.Gimbal }
    data class Follow(val isOn: Boolean) : StepAction { override val device get() = StepDevice.Gimbal }

    /** To the focus point with this number, which begins at 0. */
    data class Focus(val point: Int, val seconds: Float) : StepAction { override val device get() = StepDevice.Focus }
    data class Zoom(val isIn: Boolean, val seconds: Float) : StepAction { override val device get() = StepDevice.Zoom }
}

/** With [isTogether], it does not wait for the step before it, but begins [afterSeconds] after that whole group did. */
data class ShortcutStep(val action: StepAction, val isTogether: Boolean = false, val afterSeconds: Float = 0f)

/** Things that camera and gimbal do one after the other, or at the same time, all of it [times] times. */
data class Shortcut(val id: String, val name: String, val steps: List<ShortcutStep> = emptyList(), val times: Int = 1) {
    /** The numbers of the steps that belong together. */
    val groups: List<List<Int>>
        get() = steps.indices.fold(emptyList()) { all, index -> if (index > 0 && steps[index].isTogether) all.dropLast(1) + listOf(all.last() + index) else all + listOf(listOf(index)) }
}

enum class StepProblem { Refused, NotOffered, NotSaved, NoGimbal, GimbalStuck, NoFocusPoint }

data class StepFailure(val index: Int, val problem: StepProblem)

/** Runs shortcuts. [perform] returns once a step is done, and says what was wrong if it could not be done. */
class ShortcutRunner(private val now: () -> Long, private val perform: suspend (StepAction) -> StepProblem?) {
    private class Failed(val failure: StepFailure) : Exception()

    /** Ends at the first step that fails, and returns it. [onProgress] is told the round, which begins at 0, and the steps that begin. */
    suspend fun run(shortcut: Shortcut, onProgress: (round: Int, steps: List<Int>) -> Unit = { _, _ -> }): StepFailure? = try {
        repeat(shortcut.times) { round ->
            for (group in shortcut.groups) {
                onProgress(round, group)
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
        }
        null
    } catch (failed: Failed) {
        failed.failure
    }
}
