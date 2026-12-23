package io.github.jobersi10.cameracompanion.sony.protocol

import io.github.jobersi10.cameracompanion.core.BoxKind
import io.github.jobersi10.cameracompanion.core.CameraTilt
import io.github.jobersi10.cameracompanion.core.FocusBox
import java.io.IOException
import java.nio.ByteBuffer

internal class FocusInfo(val boxes: List<FocusBox>, val tilt: CameraTilt?)

/** Reads what the camera drew on its own screen. Never fails, because the picture matters more. */
internal fun parseFocusInfo(data: ByteArray): FocusInfo? = try {
    parse(data) {
        skip(8 + 8)
        val isLevelOn = getInt() == LEVEL_ON
        skip(4)
        val tilt = CameraTilt(getInt(), getInt(), getInt())
        skip(4)
        skipFocusRange()
        val boxes = boxes(BoxKind.FocusPoint) + boxes(BoxKind.Face) + boxes(BoxKind.Tracking)
        FocusInfo(boxes, tilt.takeIf { isLevelOn })
    }
} catch (_: IOException) {
    null
}

private fun ByteBuffer.skipFocusRange() {
    skip(8)
    val count = uint16()
    skip(6 + count * (8 + COORDINATE_BYTES))
}

private fun ByteBuffer.boxes(kind: BoxKind): List<FocusBox> {
    val columns = getInt().toFloat()
    val rows = getInt().toFloat()
    val count = uint16()
    skip(6)
    return List(count) {
        skip(2)
        val status = uint16()
        skip(4)
        val x = getInt()
        val y = getInt()
        val height = getInt()
        val width = getInt()
        FocusBox(kind, status == FOCUSED, x / columns, y / rows, width / columns, height / rows, status)
    }.filter { it.width in 0.001f..1f && it.height in 0.001f..1f && it.centerX in 0f..1f && it.centerY in 0f..1f }
}

private const val LEVEL_ON = 2
private const val FOCUSED = 2
private const val COORDINATE_BYTES = 16
