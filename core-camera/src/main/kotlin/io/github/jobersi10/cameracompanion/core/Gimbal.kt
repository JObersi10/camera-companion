package io.github.jobersi10.cameracompanion.core

import kotlinx.coroutines.flow.StateFlow

enum class GimbalState { Off, Searching, Connecting, Ready, NotFound, PairingFailed, BluetoothOff, Lost }

/** A motorised stabiliser that can turn the camera. */
interface Gimbal {
    val state: StateFlow<GimbalState>
    fun connect()
    fun disconnect()

    /**
     * Turns at a speed from -1 to 1, where right and up are positive. Must be repeated: the gimbal
     * stops by itself shortly after the last call, so that a frozen app can never keep it turning.
     */
    fun move(pan: Float, tilt: Float)
    fun center()
}
