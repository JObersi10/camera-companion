package io.github.jobersi10.cameracompanion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.jobersi10.cameracompanion.FrameGuide
import io.github.jobersi10.cameracompanion.MonitorOptions
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.FocusState

/** The live picture with its overlays. [focusPoint] and the tap position run from 0 to 1. */
@Composable
fun MonitorView(
    frame: MonitorFrame,
    options: MonitorOptions,
    focusPoint: Offset?,
    focus: FocusState,
    onTap: ((Offset) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.live_view)
    val currentOnTap by rememberUpdatedState(onTap)
    val picture = frame.picture
    Box(modifier.aspectRatio(picture.width.toFloat() / picture.height)) {
        Canvas(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = description }
                .pointerInput(Unit) {
                    detectTapGestures { position ->
                        currentOnTap?.invoke(Offset(position.x / size.width, position.y / size.height))
                    }
                },
        ) {
            val target = IntSize(size.width.toInt(), size.height.toInt())
            drawImage(picture, dstSize = target)
            frame.marks?.let { drawImage(it, dstSize = target) }
            if (options.grid) drawGrid()
            options.guide?.let { drawGuide(it) }
            focusPoint?.let { drawFocusPoint(it, focus) }
        }
        frame.histogram?.let { Histogram(it, Modifier.align(Alignment.TopEnd).padding(8.dp)) }
    }
}

private fun DrawScope.drawGrid() {
    val color = Color.White.copy(alpha = 0.45f)
    for (part in 1..2) {
        val x = size.width * part / 3
        val y = size.height * part / 3
        drawLine(color, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
        drawLine(color, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
    }
}

/** Darkens what a crop to [guide] would remove. */
private fun DrawScope.drawGuide(guide: FrameGuide) {
    val shade = Color.Black.copy(alpha = 0.6f)
    if (size.width / size.height > guide.ratio) {
        val side = (size.width - size.height * guide.ratio) / 2
        drawRect(shade, size = Size(side, size.height))
        drawRect(shade, Offset(size.width - side, 0f), Size(side, size.height))
    } else {
        val side = (size.height - size.width / guide.ratio) / 2
        drawRect(shade, size = Size(size.width, side))
        drawRect(shade, Offset(0f, size.height - side), Size(size.width, side))
    }
}

private fun DrawScope.drawFocusPoint(point: Offset, focus: FocusState) {
    val color = when (focus) {
        FocusState.Focused -> Color(0xff4cd964)
        FocusState.Failed -> Color(0xffff3b30)
        FocusState.Idle, FocusState.Searching -> Color.White
    }
    val side = 56.dp.toPx()
    drawRoundRect(
        color,
        topLeft = Offset(point.x * size.width - side / 2, point.y * size.height - side / 2),
        size = Size(side, side),
        cornerRadius = CornerRadius(8.dp.toPx()),
        style = Stroke(2.dp.toPx()),
    )
}

@Composable
private fun Histogram(bars: FloatArray, modifier: Modifier) {
    Canvas(modifier.size(112.dp, 56.dp).background(Color.Black.copy(alpha = 0.5f)).padding(4.dp)) {
        val width = size.width / bars.size
        bars.forEachIndexed { index, value ->
            val height = size.height * value
            drawRect(Color.White, Offset(index * width, size.height - height), Size(width, height))
        }
    }
}
