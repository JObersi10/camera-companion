package io.github.jobersi10.cameracompanion.core

import kotlinx.coroutines.flow.StateFlow

enum class GimbalState {
    Off, Searching, Connecting, Ready, NotFound, Unreachable, Unsupported, PairingFailed, MissingPermission, BluetoothOff, Lost,
}

/** Where the gimbal says it points, in degrees. Right and up are positive. */
data class GimbalAngles(val pan: Float, val tilt: Float)

/** What the connected gimbal reports about itself. [isStuck] means it does not turn although it was told to. */
data class GimbalReport(val angles: GimbalAngles? = null, val isStuck: Boolean = false, val refusedCenter: Boolean = false)

/** A motorised stabiliser that can turn the camera. */
interface Gimbal {
    val state: StateFlow<GimbalState>
    val report: StateFlow<GimbalReport>
    fun connect()
    fun disconnect()

    /**
     * Turns at a speed from -1 to 1, where right and up are positive. Must be repeated: the gimbal
     * stops by itself shortly after the last call, so that a frozen app can never keep it turning.
     */
    fun move(pan: Float, tilt: Float)
    fun center()
}
