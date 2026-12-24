package io.github.jobersi10.cameracompanion

import io.github.jobersi10.cameracompanion.core.CameraClient
import io.github.jobersi10.cameracompanion.core.CaptureResult
import io.github.jobersi10.cameracompanion.core.Gimbal
import io.github.jobersi10.cameracompanion.core.GimbalAngles
import io.github.jobersi10.cameracompanion.core.GimbalState
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.Shortcut
import io.github.jobersi10.cameracompanion.core.ShortcutStep
import io.github.jobersi10.cameracompanion.core.StepAction
import io.github.jobersi10.cameracompanion.core.StepDevice
import io.github.jobersi10.cameracompanion.core.StepProblem
import io.github.jobersi10.cameracompanion.core.Waypoint
import io.github.jobersi10.cameracompanion.core.secondsFor
import kotlin.math.ceil
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Does the steps of a shortcut. What the screen has a hand in, such as following, is left to it. */
class ShortcutSteps(
    private val client: CameraClient,
    private val gimbal: Gimbal,
    private val shoot: suspend () -> CaptureResult,
    private val pull: suspend (point: Int, seconds: Float) -> StepProblem?,
    private val follow: (Boolean) -> Unit,
) {
    private val canTurn get() = gimbal.state.value == GimbalState.Ready && !gimbal.report.value.isAsleep

    /** The first step that cannot work, so that nothing begins that could not be finished. */
    fun obstacle(shortcut: Shortcut, focusPoints: Int): Pair<Int, StepProblem>? = shortcut.steps.withIndex().firstNotNullOfOrNull { (index, step) ->
        val action = step.action
        when {
            action.device == StepDevice.Gimbal && action != StepAction.Follow(false) && !canTurn -> index to StepProblem.NoGimbal
            action is StepAction.Focus && action.point >= focusPoints -> index to StepProblem.NoFocusPoint
            else -> null
        }
    }

    suspend fun perform(action: StepAction): StepProblem? = when (action) {
        is StepAction.Setting -> set(action)
        StepAction.Photo -> when (shoot()) {
            CaptureResult.Captured -> null
            CaptureResult.NotSaved -> StepProblem.NotSaved
            else -> StepProblem.Refused
        }
        is StepAction.Record -> record(action.isOn)
        is StepAction.Wait -> null.also { delay(millis(action.seconds)) }
        is StepAction.Turn -> turn(action)
        StepAction.Center -> onGimbal {
            follow(false)
            gimbal.center()
            delay(CENTER_MILLIS)
            StepProblem.Refused.takeIf { gimbal.report.value.refusedCenter }
        }
        is StepAction.Follow -> if (action.isOn) onGimbal { follow(true); null } else null.also { follow(false) }
        is StepAction.Focus -> pull(action.point, action.seconds)
        is StepAction.Zoom -> zoom(action)
    }

    private suspend fun onGimbal(block: suspend () -> StepProblem?) = if (canTurn) block() else StepProblem.NoGimbal

    /** What a camera offers depends on what was set just before, and it takes a moment to say so. */
    private suspend fun set(action: StepAction.Setting): StepProblem? {
        fun now() = client.status.value.settings.firstOrNull { it.kind == action.kind }?.current?.label
        if (now() == action.label) return null
        val option = withTimeoutOrNull(OFFER_MILLIS) {
            client.status.mapNotNull { status -> status.settings.firstOrNull { it.kind == action.kind }?.options?.firstOrNull { it.label == action.label } }.first()
        } ?: return StepProblem.NotOffered
        if (!client.change(action.kind, option)) return StepProblem.Refused
        withTimeoutOrNull(CHANGE_MILLIS) { client.status.first { now() == action.label } }
        return null
    }

    /** Accepting the command is not enough. A shortcut that goes on without recording would waste the take. */
    private suspend fun record(isOn: Boolean): StepProblem? {
        if (client.status.value.isRecording == isOn) return null
        if (!client.setRecording(isOn)) return StepProblem.Refused
        return if (withTimeoutOrNull(RECORD_MILLIS) { client.status.first { it.isRecording == isOn } } == null) StepProblem.Refused else null
    }

    private suspend fun turn(action: StepAction.Turn): StepProblem? = onGimbal {
        follow(false)
        val seconds = maxOf(action.seconds, secondsFor(gimbal.report.value.angles, Waypoint(action.angles, moveSeconds = 1)))
        var isDone = false
        try {
            gimbal.goTo(action.angles, seconds)
            delay(millis(seconds))
            isDone = true
        } finally {
            // Asking for the present place ends a turn that is under way.
            if (!isDone) gimbal.report.value.angles?.let { gimbal.goTo(it, 1f) }
        }
        StepProblem.GimbalStuck.takeIf { gimbal.report.value.isStuck }
    }

    private suspend fun zoom(action: StepAction.Zoom): StepProblem? = try {
        if (client.zoom(if (action.isIn) 1 else -1)) null.also { delay(millis(action.seconds)) } else StepProblem.Refused
    } finally {
        // Whatever happens, the lens must not go on by itself.
        withContext(NonCancellable) { client.zoom(0) }
    }

    private fun millis(seconds: Float) = ceil(seconds * 1000).toLong()

    private companion object {
        const val OFFER_MILLIS = 3_000L
        const val CHANGE_MILLIS = 2_000L
        const val RECORD_MILLIS = 5_000L
        const val CENTER_MILLIS = 2_500L
    }
}

fun List<Shortcut>.toJson(): String = JSONArray(
    map { shortcut -> JSONObject().put("id", shortcut.id).put("name", shortcut.name).put("times", shortcut.times).put("steps", JSONArray(shortcut.steps.map { it.toJson() })) },
).toString()

private fun ShortcutStep.toJson() = JSONObject().apply {
    if (isTogether) put("together", true).put("after", afterSeconds.toDouble())
    fun seconds(value: Float) = put("seconds", value.toDouble())
    when (val action = action) {
        is StepAction.Setting -> put("do", "set").put("kind", action.kind.name).put("label", action.label)
        StepAction.Photo -> put("do", "photo")
        is StepAction.Record -> put("do", "record").put("on", action.isOn)
        is StepAction.Wait -> put("do", "wait").also { seconds(action.seconds) }
        is StepAction.Turn -> put("do", "turn").put("pan", action.angles.pan.toDouble()).put("tilt", action.angles.tilt.toDouble()).also { seconds(action.seconds) }
        StepAction.Center -> put("do", "center")
        is StepAction.Follow -> put("do", "follow").put("on", action.isOn)
        is StepAction.Focus -> put("do", "focus").put("point", action.point).also { seconds(action.seconds) }
        is StepAction.Zoom -> put("do", "zoom").put("in", action.isIn).also { seconds(action.seconds) }
    }
}

/** A shortcut with a step that this version does not know is left out, because without it, it would do something else. */
fun shortcutsOf(text: String): List<Shortcut> = try {
    JSONArray(text).let { all -> List(all.length()) { all.getJSONObject(it) } }.mapNotNull { json ->
        val steps = json.getJSONArray("steps").let { list -> List(list.length()) { stepOf(list.getJSONObject(it)) } }
        if (steps.any { it == null }) null else Shortcut(json.getString("id"), json.optString("name"), steps.filterNotNull(), json.optInt("times", 1).coerceAtLeast(1))
    }
} catch (_: JSONException) {
    emptyList()
}

private fun stepOf(json: JSONObject): ShortcutStep? {
    val seconds = json.optDouble("seconds", 1.0).toFloat()
    val action = when (json.optString("do")) {
        "set" -> SettingKind.entries.find { it.name == json.optString("kind") }?.let { StepAction.Setting(it, json.getString("label")) }
        "photo" -> StepAction.Photo
        "record" -> StepAction.Record(json.getBoolean("on"))
        "wait" -> StepAction.Wait(seconds)
        "turn" -> StepAction.Turn(GimbalAngles(json.getDouble("pan").toFloat(), json.getDouble("tilt").toFloat()), seconds)
        "center" -> StepAction.Center
        "follow" -> StepAction.Follow(json.getBoolean("on"))
        "focus" -> StepAction.Focus(json.getInt("point"), seconds)
        "zoom" -> StepAction.Zoom(json.getBoolean("in"), seconds)
        else -> null
    }
    return action?.let { ShortcutStep(it, json.optBoolean("together"), json.optDouble("after", 0.0).toFloat()) }
}
