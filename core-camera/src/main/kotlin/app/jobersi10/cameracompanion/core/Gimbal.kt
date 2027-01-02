package app.jobersi10.cameracompanion.core

import kotlinx.coroutines.flow.StateFlow

enum class GimbalState {
    Off, Searching, Connecting, Ready, NotFound, Unreachable, Unsupported, PairingFailed, MissingPermission, BluetoothOff, Lost,
}

/** Where the gimbal says it points, in degrees. Right and up are positive. With [roll], the picture leans to the right. */
data class GimbalAngles(val pan: Float, val tilt: Float, val roll: Float = 0f)

/** What the connected gimbal reports about itself. [isStuck] means it does not turn although it was told to. */
data class GimbalReport(val angles: GimbalAngles? = null, val isStuck: Boolean = false, val refusedCenter: Boolean = false, val isAsleep: Boolean = false, val batteryPercent: Int? = null,
    /** How far it is with adapting its motors to the camera, or null when it is not doing that. */
    val calibrationPercent: Int? = null,
)

/**
 * [isKnownToWork] is false for models that nobody has tried with this app. [isNearby] is false for one that the phone
 * only remembers, because it was paired once.
 */
data class GimbalDevice(val id: String, val name: String, val isKnownToWork: Boolean, val isNearby: Boolean = true)

/**
 * Adds [seen], or brings an entry up to date, because a gimbal can get a new name. What the phone only remembers is
 * shown as long as nothing is nearby, because some gimbals no longer announce themselves once they are paired.
 */
fun List<GimbalDevice>.with(seen: GimbalDevice): List<GimbalDevice> {
    val known = find { it.id == seen.id }
    // What the phone remembers says less than what the gimbal just announced.
    if (known != null && known.isNearby && !seen.isNearby) return this
    val all = if (known == null) this + seen else map { if (it.id == seen.id) seen else it }
    return if (all.any { it.isNearby }) all.filter { it.isNearby } else all
}

enum class GimbalAxis { Pan, Tilt, Roll }

/** A motorised stabiliser that can turn the camera. */
interface Gimbal {
    val state: StateFlow<GimbalState>
    val report: StateFlow<GimbalReport>
    /** Gimbals seen during the current search. */
    val found: StateFlow<List<GimbalDevice>>

    /** Looks for gimbals until one is chosen or the time is up. */
    fun search()
    fun connect(device: GimbalDevice)

    /** Returns once this gimbal announces itself nearby. Until then nothing shows that it is waited for. */
    suspend fun waitFor(device: GimbalDevice)
    fun disconnect()

    /**
     * Turns at a speed from -1 to 1, where right and up are positive. Must be repeated: the gimbal
     * stops by itself shortly after the last call, so that a frozen app can never keep it turning.
     */
    fun move(pan: Float, tilt: Float)

    /** Leans the picture at a speed from -1 to 1, where right is positive. Must be repeated like [move], and goes on beside it. */
    fun lean(speed: Float) = Unit
    fun center()

    /** Lets the axes be turned by hand, and keeps them where they are left. */
    fun setPushMode(isOn: Boolean)

    /** Adapts the motors to the weight of the camera, which shakes it for about half a minute. */
    fun calibrate()

    /** Asleep, the motors are off and the camera hangs loose, but the connection stays. */
    fun setAsleep(isAsleep: Boolean)

    /** Turns to exact angles within [seconds]. Moving by speed takes over at once. */
    fun goTo(angles: GimbalAngles, seconds: Float)
}
