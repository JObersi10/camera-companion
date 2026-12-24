package io.github.jobersi10.cameracompanion.core

import java.net.URLDecoder
import java.net.URLEncoder

/** How the phone and the watch call what they send each other. */
object WatchPaths {
    /** From the watch: what to do, as a name of [WatchAction]. */
    const val DO = "/companion/do"

    /** From the watch, every few seconds while its app is open. Without it the phone sends nothing. */
    const val HELLO = "/companion/hello"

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
}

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
) {
    /** Lines of names and values. Whoever does not know a name skips it, so that both apps need not have the same version. */
    fun toBytes(): ByteArray = listOf(
        "camera" to camera, "connected" to isConnected, "busy" to isBusy, "recording" to isRecording, "seconds" to recordingSeconds, "battery" to battery,
        "iso" to iso, "shutter" to shutter, "aperture" to aperture, "gimbalBattery" to gimbalBattery, "gimbal" to hasGimbal, "following" to isFollowing,
        "paused" to isPaused, "scene" to scene, "take" to take, "canFollow" to canFollow,
    ).filter { it.second != null }.joinToString("\n") { (name, value) -> name + "=" + URLEncoder.encode(value.toString(), "UTF-8") }.toByteArray()

    companion object {
        fun ofBytes(bytes: ByteArray): WatchState {
            val all = bytes.decodeToString().lines().filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
            fun text(name: String) = all[name]?.let { try { URLDecoder.decode(it, "UTF-8") } catch (_: IllegalArgumentException) { null } }
            fun flag(name: String) = text(name) == "true"
            fun number(name: String) = text(name)?.toIntOrNull()
            return WatchState(
                text("camera"), flag("connected"), flag("busy"), flag("recording"), number("seconds") ?: 0, number("battery"), text("iso"), text("shutter"), text("aperture"),
                number("gimbalBattery"), flag("gimbal"), flag("following"), flag("paused"), text("scene"), number("take"), flag("canFollow"),
            )
        }
    }
}
