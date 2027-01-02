package app.jobersi10.cameracompanion

import app.jobersi10.cameracompanion.core.CameraClient
import app.jobersi10.cameracompanion.core.CaptureResult
import app.jobersi10.cameracompanion.core.Framing
import app.jobersi10.cameracompanion.core.Gimbal
import app.jobersi10.cameracompanion.core.GimbalAngles
import app.jobersi10.cameracompanion.core.GimbalState
import app.jobersi10.cameracompanion.core.Cue
import app.jobersi10.cameracompanion.core.Movement
import app.jobersi10.cameracompanion.core.MovementPoint
import app.jobersi10.cameracompanion.core.play
import app.jobersi10.cameracompanion.core.takes.MarkerKind
import android.os.SystemClock
import app.jobersi10.cameracompanion.core.SettingKind
import app.jobersi10.cameracompanion.core.Shortcut
import app.jobersi10.cameracompanion.core.ShortcutStep
import app.jobersi10.cameracompanion.core.StepAction
import app.jobersi10.cameracompanion.core.StepDevice
import app.jobersi10.cameracompanion.core.StepProblem
import app.jobersi10.cameracompanion.core.Waypoint
import app.jobersi10.cameracompanion.core.secondsFor
import app.jobersi10.cameracompanion.core.turnBetween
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

/** What steps need that neither camera nor gimbal can do. Most of it only an open app can. */
interface StepHost {
    suspend fun shoot(): CaptureResult
    fun mark(kind: MarkerKind): Boolean
    fun beep() = Unit
    fun follow(isOn: Boolean) = Unit

    /** Returns once whoever is followed is there, or after some seconds. */
    suspend fun place(framing: Framing, isFree: Boolean): StepProblem? = StepProblem.NeedsScreen
    fun respond(level: Int): StepProblem? = StepProblem.NeedsScreen

    /** Null if there is no open app that shows it. */
    fun push(isOn: Boolean): Unit? = null
    suspend fun pull(point: Int, seconds: Float): StepProblem? = StepProblem.NoFocusPoint

    /** Returns once it happened. */
    suspend fun await(cue: Cue): StepProblem? = StepProblem.NeedsScreen
}

/** Does the steps of a shortcut. */
class ShortcutSteps(private val client: CameraClient, private val gimbal: Gimbal, private val host: StepHost) {
    private val canTurn get() = gimbal.state.value == GimbalState.Ready && !gimbal.report.value.isAsleep

    /** The first step that cannot work, so that nothing begins that could not be finished. */
    fun obstacle(shortcut: Shortcut, focusPoints: Int): Pair<Int, StepProblem>? = shortcut.steps.withIndex().firstNotNullOfOrNull { (index, step) ->
        val action = step.action
        when {
            action.device == StepDevice.Gimbal && action != StepAction.Follow(false) && !canTurn && !(gimbal.state.value == GimbalState.Ready && shortcut.steps.take(index + 1).any { it.action == StepAction.Sleep(false) }) -> index to StepProblem.NoGimbal
            action is StepAction.Focus && action.point >= focusPoints -> index to StepProblem.NoFocusPoint
            else -> null
        }
    }

    suspend fun perform(action: StepAction): StepProblem? = when (action) {
        is StepAction.Setting -> set(action)
        is StepAction.Nudge -> nudge(action)
        is StepAction.Ramp -> ramp(action)
        StepAction.Photo -> photo()
        is StepAction.Photos -> photos(action)
        StepAction.Autofocus -> StepProblem.Refused.takeIf { !client.focusAt(0.5f, 0.5f) }.also { delay(FOCUS_MILLIS) }
        is StepAction.Mark -> StepProblem.NothingToMark.takeIf { !host.mark(action.kind) }
        StepAction.Beep -> null.also { host.beep() }
        is StepAction.Countdown -> null.also { repeat(action.seconds) { host.beep(); delay(1_000) } }
        is StepAction.WaitFor -> host.await(action.cue)
        // The runner does this one.
        is StepAction.Repeat -> null
        is StepAction.Record -> record(action.isOn)
        is StepAction.Wait -> null.also { delay(millis(action.seconds)) }
        is StepAction.Turn -> turn(action.angles, action.seconds)
        is StepAction.TurnBy -> gimbal.report.value.angles?.let { turn(GimbalAngles(turnBetween(0f, it.pan + action.pan), it.tilt + action.tilt), action.seconds) } ?: StepProblem.NoGimbal
        is StepAction.Move -> onGimbal {
            host.follow(false)
            gimbal.play(if (action.isBackwards) action.movement.backwards() else action.movement, action.seconds, SystemClock::elapsedRealtime)
        }
        StepAction.Center -> onGimbal {
            host.follow(false)
            gimbal.center()
            delay(CENTER_MILLIS)
            StepProblem.Refused.takeIf { gimbal.report.value.refusedCenter }
        }
        is StepAction.Follow -> if (action.isOn) onGimbal { host.follow(true); null } else null.also { host.follow(false) }
        is StepAction.Place -> onGimbal { host.place(action.framing, action.isFree) }
        is StepAction.Response -> onGimbal { host.respond(action.level) }
        is StepAction.Push -> onGimbal { host.push(action.isOn) ?: gimbal.setPushMode(action.isOn); null }
        is StepAction.Sleep -> if (gimbal.state.value != GimbalState.Ready) StepProblem.NoGimbal else null.also {
            host.follow(false)
            gimbal.setAsleep(action.isOn)
            // It takes a moment to lift the camera, and says so only once a second.
            withTimeoutOrNull(WAKE_MILLIS) { gimbal.report.first { it.isAsleep == action.isOn } }
        }
        is StepAction.Focus -> host.pull(action.point, action.seconds)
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

    private suspend fun photo(): StepProblem? = when (host.shoot()) {
        CaptureResult.Captured -> null
        CaptureResult.NotSaved -> StepProblem.NotSaved
        CaptureResult.MovieMode -> StepProblem.MovieMode
        else -> StepProblem.Refused
    }

    /** The time counts from one photo to the next, however long the camera takes for one. */
    private suspend fun photos(action: StepAction.Photos): StepProblem? {
        val began = SystemClock.elapsedRealtime()
        repeat(action.count) { index ->
            delay((began + millis(action.everySeconds * index) - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            photo()?.let { return it }
        }
        return null
    }

    private suspend fun nudge(action: StepAction.Nudge): StepProblem? {
        val setting = client.status.value.settings.firstOrNull { it.kind == action.kind } ?: return StepProblem.NotOffered
        val option = setting.stepped(action.isUp)
        // At the end of what the camera offers, one step more does no harm.
        if (option == null) return StepProblem.NotOffered.takeIf { setting.stepped(!action.isUp) == null }
        if (!client.change(action.kind, option)) return StepProblem.Refused
        withTimeoutOrNull(CHANGE_MILLIS) { client.status.first { status -> status.settings.firstOrNull { it.kind == action.kind }?.current?.value == option.value } }
        return null
    }

    private suspend fun ramp(action: StepAction.Ramp): StepProblem? {
        val setting = client.status.value.settings.firstOrNull { it.kind == action.kind } ?: return StepProblem.NotOffered
        val from = setting.options.indexOfFirst { it.value == setting.current.value }
        val to = setting.options.indexOfFirst { it.label == action.label }
        if (from < 0 || to < 0) return StepProblem.NotOffered
        val way = if (to > from) from + 1..to else from - 1 downTo to
        val pause = millis(action.seconds) / way.count().coerceAtLeast(1)
        for (index in way) {
            delay(pause)
            if (!client.change(action.kind, setting.options[index])) return StepProblem.Refused
        }
        return null
    }

    private suspend fun turn(angles: GimbalAngles, wanted: Float): StepProblem? = onGimbal {
        host.follow(false)
        val seconds = maxOf(wanted, secondsFor(gimbal.report.value.angles, Waypoint(angles, moveSeconds = 1)))
        var isDone = false
        try {
            gimbal.goTo(angles, seconds)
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
        const val FOCUS_MILLIS = 800L
        const val CENTER_MILLIS = 2_500L
        const val WAKE_MILLIS = 5_000L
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
        is StepAction.Nudge -> put("do", "nudge").put("kind", action.kind.name).put("up", action.isUp)
        is StepAction.Ramp -> put("do", "ramp").put("kind", action.kind.name).put("label", action.label).also { seconds(action.seconds) }
        StepAction.Photo -> put("do", "photo")
        is StepAction.Photos -> put("do", "photos").put("count", action.count).also { seconds(action.everySeconds) }
        StepAction.Autofocus -> put("do", "autofocus")
        is StepAction.Mark -> put("do", "mark").put("as", action.kind.name)
        StepAction.Beep -> put("do", "beep")
        is StepAction.Countdown -> put("do", "countdown").put("count", action.seconds)
        is StepAction.WaitFor -> put("do", "await").put("for", action.cue.name)
        is StepAction.Repeat -> put("do", "repeat").put("steps", action.steps).put("times", action.times)
        is StepAction.TurnBy -> put("do", "turnBy").put("pan", action.pan.toDouble()).put("tilt", action.tilt.toDouble()).also { seconds(action.seconds) }
        is StepAction.Move -> put("do", "move").put("movement", action.movement.toJson()).put("back", action.isBackwards).also { seconds(action.seconds) }
        is StepAction.Record -> put("do", "record").put("on", action.isOn)
        is StepAction.Wait -> put("do", "wait").also { seconds(action.seconds) }
        is StepAction.Turn -> put("do", "turn").put("pan", action.angles.pan.toDouble()).put("tilt", action.angles.tilt.toDouble()).also { seconds(action.seconds) }
        StepAction.Center -> put("do", "center")
        is StepAction.Follow -> put("do", "follow").put("on", action.isOn)
        is StepAction.Place -> put("do", "place").put("x", action.framing.x.toDouble()).put("y", action.framing.y.toDouble()).put("free", action.isFree)
        is StepAction.Response -> put("do", "response").put("level", action.level)
        is StepAction.Push -> put("do", "push").put("on", action.isOn)
        is StepAction.Sleep -> put("do", "sleep").put("on", action.isOn)
        is StepAction.Focus -> put("do", "focus").put("point", action.point).also { seconds(action.seconds) }
        is StepAction.Zoom -> put("do", "zoom").put("in", action.isIn).also { seconds(action.seconds) }
    }
}

/** A shortcut with a step that this version does not know is left out, because without it, it would do something else. */
fun shortcutsOf(text: String): List<Shortcut> = try {
    JSONArray(text).let { all -> List(all.length()) { all.getJSONObject(it) } }.mapNotNull { json ->
        val steps = json.getJSONArray("steps").let { list -> List(list.length()) { stepOf(list.getJSONObject(it)) } }
        if (steps.any { it == null }) null else Shortcut(json.getString("id"), json.optString("name"), steps.filterNotNull(), json.optInt("times", 1).coerceAtLeast(Shortcut.ENDLESS))
    }
} catch (_: JSONException) {
    emptyList()
}

private fun kindOf(json: JSONObject) = SettingKind.entries.find { it.name == json.optString("kind") }

/** Points as time, pan and tilt after each other, which is much shorter than naming them every time. */
private fun Movement.toJson(): JSONObject = JSONObject().put("id", id).put("name", name)
    .put("points", JSONArray(points.flatMap { listOf(it.atMillis, Math.round(it.angles.pan * 10), Math.round(it.angles.tilt * 10)) }))
    .apply { if (points.any { it.angles.roll != 0f }) put("rolls", JSONArray(points.map { Math.round(it.angles.roll * 10) })) }

private fun movementOf(json: JSONObject): Movement? {
    val numbers = json.getJSONArray("points").let { all -> List(all.length()) { all.getLong(it) } }
    // Missing in movements without it.
    val rolls = json.optJSONArray("rolls")
    val points = numbers.chunked(3).filter { it.size == 3 }.mapIndexed { index, (at, pan, tilt) -> MovementPoint(at, GimbalAngles(pan / 10f, tilt / 10f, (rolls?.optInt(index) ?: 0) / 10f)) }
    return Movement(json.getString("id"), json.optString("name"), points).takeIf { points.size > 1 && points.zipWithNext().all { (from, to) -> to.atMillis > from.atMillis } }
}

@JvmName("movementsToJson")
fun List<Movement>.toJson(): String = JSONArray(map { it.toJson() }).toString()

fun movementsOf(text: String): List<Movement> = try {
    JSONArray(text).let { all -> List(all.length()) { all.getJSONObject(it) } }.mapNotNull(::movementOf)
} catch (_: JSONException) {
    emptyList()
}

private fun stepOf(json: JSONObject): ShortcutStep? {
    val seconds = json.optDouble("seconds", 1.0).toFloat()
    val action = when (json.optString("do")) {
        "set" -> kindOf(json)?.let { StepAction.Setting(it, json.getString("label")) }
        "nudge" -> kindOf(json)?.let { StepAction.Nudge(it, json.getBoolean("up")) }
        "ramp" -> kindOf(json)?.let { StepAction.Ramp(it, json.getString("label"), seconds) }
        "photo" -> StepAction.Photo
        "photos" -> StepAction.Photos(json.getInt("count"), seconds)
        "autofocus" -> StepAction.Autofocus
        "mark" -> MarkerKind.entries.find { it.name == json.optString("as") }?.let { StepAction.Mark(it) }
        "beep" -> StepAction.Beep
        "countdown" -> StepAction.Countdown(json.getInt("count"))
        "await" -> Cue.entries.find { it.name == json.optString("for") }?.let { StepAction.WaitFor(it) }
        "repeat" -> StepAction.Repeat(json.getInt("steps"), json.getInt("times"))
        "turnBy" -> StepAction.TurnBy(json.getDouble("pan").toFloat(), json.getDouble("tilt").toFloat(), seconds)
        "move" -> movementOf(json.getJSONObject("movement"))?.let { StepAction.Move(it, seconds, json.optBoolean("back")) }
        "record" -> StepAction.Record(json.getBoolean("on"))
        "wait" -> StepAction.Wait(seconds)
        "turn" -> StepAction.Turn(GimbalAngles(json.getDouble("pan").toFloat(), json.getDouble("tilt").toFloat()), seconds)
        "center" -> StepAction.Center
        "follow" -> StepAction.Follow(json.getBoolean("on"))
        "place" -> StepAction.Place(Framing(json.getDouble("x").toFloat(), json.getDouble("y").toFloat()), json.optBoolean("free"))
        "response" -> StepAction.Response(json.getInt("level").coerceIn(0, 2))
        "push" -> StepAction.Push(json.getBoolean("on"))
        "sleep" -> StepAction.Sleep(json.getBoolean("on"))
        "focus" -> StepAction.Focus(json.getInt("point"), seconds)
        "zoom" -> StepAction.Zoom(json.getBoolean("in"), seconds)
        else -> null
    }
    return action?.let { ShortcutStep(it, json.optBoolean("together"), json.optDouble("after", 0.0).toFloat()) }
}
