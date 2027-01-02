package app.jobersi10.cameracompanion.core

import java.net.URLDecoder
import java.net.URLEncoder

/** How the phone and the watch call what they send each other. */
object WatchPaths {
    /** From the watch: what to do, as a name of [WatchAction]. */
    const val DO = "/companion/do"

    /** From the watch, every few seconds while its app is open. Without it the phone sends nothing. */
    const val HELLO = "/companion/hello"

    /** From the watch: the next value of a setting, made with [stepOf]. */
    const val STEP = "/companion/step"
    fun stepOf(kind: String, isUp: Boolean) = ((if (isUp) "+" else "-") + kind).toByteArray()
    fun readStep(data: ByteArray): Pair<String, Boolean>? = data.decodeToString().takeIf { it.length > 1 && it[0] in "+-" }?.let { it.drop(1) to (it[0] == '+') }

    /** From the watch: the ID of a shortcut to run. */
    const val RUN = "/companion/run"

    /** From the watch, again and again while a finger is on its stick: two speeds from -1 to 1, made with [turnOf]. */
    const val TURN = "/companion/turn"
    fun turnOf(pan: Float, tilt: Float) = "$pan,$tilt".toByteArray()
    fun readTurn(data: ByteArray): Pair<Float, Float>? {
        val (pan, tilt) = data.decodeToString().split(',').map { it.toFloatOrNull()?.takeIf(Float::isFinite) ?: return null }.takeIf { it.size == 2 } ?: return null
        return pan.coerceIn(-1f, 1f) to tilt.coerceIn(-1f, 1f)
    }

    /** From the phone: a [WatchState]. */
    const val STATE = "/companion/state"

    /** From the phone: a small JPEG of the live view. */
    const val PICTURE = "/companion/picture"

    /** By this name the watch finds the phone that has the app. */
    const val CAPABILITY = "camera_companion_phone"

    /** After this long without a hello, nobody is looking at the watch any more. */
    const val HELLO_MILLIS = 4_000L
}

/** What the buttons on the watch do. The names travel, so they must not change. */
enum class WatchAction {
    Connect, Shutter, Record, Follow, Pause, Center, Left, Right, Up, Down, StopTurning,
    IsoUp, IsoDown, ShutterFaster, ShutterSlower, ApertureOpen, ApertureClose, Good, Bad, Favourite,
    ZoomIn, ZoomOut, StopZoom, Autofocus, NextFocus, StopShortcut, GoOn,
}

/** A setting of the camera that has a value above or below. The phone sends its [title], so that the watch needs no names of its own. */
data class WatchSetting(val kind: String, val title: String, val value: String)

/** Everything the watch shows. Null means that there is nothing to show. */
data class WatchState(
    val camera: String? = null,
    val isConnected: Boolean = false,
    val isBusy: Boolean = false,
    val isRecording: Boolean = false,
    val recordingSeconds: Int = 0,
    val battery: Int? = null,
    val iso: String? = null,
    val shutter: String? = null,
    val aperture: String? = null,
    /** Null without a gimbal. */
    val gimbalBattery: Int? = null,
    val hasGimbal: Boolean = false,
    val isFollowing: Boolean = false,
    val isPaused: Boolean = false,
    val scene: String? = null,
    val take: Int? = null,
    /** False while the app is not open on the phone, which following needs. */
    val canFollow: Boolean = false,
    /** Whether the camera is set to video, so that the main button records. */
    val isMovie: Boolean = false,
    val photosLeft: Int? = null,
    val canZoom: Boolean = false,
    val focusPoints: Int = 0,
    val settings: List<WatchSetting> = emptyList(),
    /** IDs and names. */
    val shortcuts: List<Pair<String, String>> = emptyList(),
    /** What a shortcut is doing, or null when none runs. */
    val shortcut: String? = null,
    val waitsForTap: Boolean = false,
) {
    /** Lines of names and values. Whoever does not know a name skips it, so that both apps need not have the same version. */
    fun toBytes(): ByteArray = listOf(
        "camera" to camera, "connected" to isConnected, "busy" to isBusy, "recording" to isRecording, "seconds" to recordingSeconds, "battery" to battery,
        "iso" to iso, "shutter" to shutter, "aperture" to aperture, "gimbalBattery" to gimbalBattery, "gimbal" to hasGimbal, "following" to isFollowing,
        "paused" to isPaused, "scene" to scene, "take" to take, "canFollow" to canFollow,
        "movie" to isMovie, "photosLeft" to photosLeft, "zoom" to canZoom, "focusPoints" to focusPoints, "settings" to listed(settings.map { listOf(it.kind, it.title, it.value) }),
        "shortcuts" to listed(shortcuts.map { it.toList() }), "shortcut" to shortcut, "waits" to waitsForTap,
    ).filter { it.second != null }.joinToString("\n") { (name, value) -> name + "=" + URLEncoder.encode(value.toString(), "UTF-8") }.toByteArray()

    /** Tabs and line breaks separate, so they cannot be part of a text. */
    private fun listed(rows: List<List<String>>) = rows.joinToString("\n") { row -> row.joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') } }.ifEmpty { null }

    companion object {
        fun ofBytes(bytes: ByteArray): WatchState {
            val all = bytes.decodeToString().lines().filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
            fun text(name: String) = all[name]?.let { try { URLDecoder.decode(it, "UTF-8") } catch (_: IllegalArgumentException) { null } }
            fun flag(name: String) = text(name) == "true"
            fun number(name: String) = text(name)?.toIntOrNull()
            fun rows(name: String, size: Int) = text(name)?.lines().orEmpty().map { it.split('\t') }.filter { it.size == size }
            return WatchState(
                text("camera"), flag("connected"), flag("busy"), flag("recording"), number("seconds") ?: 0, number("battery"), text("iso"), text("shutter"), text("aperture"),
                number("gimbalBattery"), flag("gimbal"), flag("following"), flag("paused"), text("scene"), number("take"), flag("canFollow"),
                flag("movie"), number("photosLeft"), flag("zoom"), number("focusPoints") ?: 0, rows("settings", 3).map { (kind, title, value) -> WatchSetting(kind, title, value) },
                rows("shortcuts", 2).map { (id, name) -> id to name }, text("shortcut"), flag("waits"),
            )
        }
    }
}
