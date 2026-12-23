package io.github.jobersi10.cameracompanion.core

enum class BoxKind { FocusPoint, Face, Tracking }

/** Where the camera is looking. The centre and size run from 0 to 1 across the picture. */
data class FocusBox(
    val kind: BoxKind,
    val isFocused: Boolean,
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float,
    /** The camera's own number for how it is doing there, only for the log. */
    val state: Int = 0,
)

/** The camera's own tilt reading in degrees. */
data class CameraTilt(val x: Int, val y: Int, val z: Int)
