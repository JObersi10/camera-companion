package io.github.jobersi10.cameracompanion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.CameraStatus
import kotlin.math.abs
import kotlin.math.roundToInt

/** Which way a rocker that is pushed this far zooms. Around the middle it rests. */
fun zoomDirection(push: Float): Int = if (abs(push) < 0.18f) 0 else if (push > 0) 1 else -1

/** Pushed to a side, it zooms until it is let go. The line behind it shows how far the zoom is. */
@Composable
fun ZoomRocker(place: Float, modifier: Modifier = Modifier, text: String? = null, isUpright: Boolean = false, onZoom: (Int) -> Unit) {
    var push by remember { mutableFloatStateOf(0f) }
    val latest by rememberUpdatedState(onZoom)
    // The rocker can disappear while it is held, for example when the connection drops.
    DisposableEffect(Unit) { onDispose { latest(0) } }
    val label = stringResource(R.string.zoom_rocker)
    val nearer = stringResource(R.string.zoom_in)
    val wider = stringResource(R.string.zoom_out)
    val accent = MaterialTheme.colorScheme.primary
    Column(modifier.padding(horizontal = if (isUpright) 0.dp else 16.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        text?.let { Text(it, color = Color.White, style = MaterialTheme.typography.labelLarge) }
        val far = @Composable { Text("W", color = Color.White, style = MaterialTheme.typography.titleSmall) }
        val near = @Composable { Text("T", color = Color.White, style = MaterialTheme.typography.titleSmall) }
        val rocker = @Composable { room: Modifier ->
            Canvas(
                room.clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).semantics {
                    contentDescription = label
                    customActions = listOf(
                        CustomAccessibilityAction(nearer) { latest(1); latest(0); true }, CustomAccessibilityAction(wider) { latest(-1); latest(0); true },
                    )
                }.pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        // Upwards is nearer.
                        fun set(finger: Offset) {
                            push = (if (isUpright) 1 - finger.y / size.height * 2 else finger.x / size.width * 2 - 1).coerceIn(-1f, 1f)
                            latest(zoomDirection(push))
                        }
                        try {
                            set(down.position)
                            do {
                                val finger = awaitPointerEvent().changes.first()
                                if (finger.pressed) set(finger.position)
                                finger.consume()
                            } while (finger.pressed)
                        } finally {
                            push = 0f
                            latest(0)
                        }
                    }
                },
            ) {
                val inset = 18.dp.toPx()
                if (isUpright) {
                    val wide = 4.dp.toPx()
                    val left = (size.width - wide) / 2
                    val length = size.height - 2 * inset
                    drawRoundRect(Color.White.copy(alpha = 0.25f), Offset(left, inset), Size(wide, length), CornerRadius(wide))
                    drawRoundRect(accent, Offset(left, inset + length * (1 - place)), Size(wide, length * place), CornerRadius(wide))
                    drawCircle(Color.White, 15.dp.toPx(), Offset(size.width / 2, size.height / 2 - push * (size.height / 2 - inset)))
                    return@Canvas
                }
                val high = 4.dp.toPx()
                val top = (size.height - high) / 2
                val room = size.width - 2 * inset
                drawRoundRect(Color.White.copy(alpha = 0.25f), Offset(inset, top), Size(room, high), CornerRadius(high))
                drawRoundRect(accent, Offset(inset, top), Size(room * place, high), CornerRadius(high))
                drawCircle(Color.White, 15.dp.toPx(), Offset(size.width / 2 + push * (size.width / 2 - inset), size.height / 2))
            }
        }
        if (isUpright) {
            near()
            rocker(Modifier.weight(1f).width(44.dp))
            far()
        } else Row(Modifier, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            far()
            rocker(Modifier.weight(1f).height(44.dp))
            near()
        }
    }
}

/** Such as 70 mm. Null when the camera does not say. */
@Composable
fun lensText(status: CameraStatus): String? = status.focalLength?.let { stringResource(R.string.zoom_millimetres, it.roundToInt()) }

/** Such as 70 mm, and how much the camera adds to it by itself. Null when the camera says neither. */
@Composable
fun zoomText(status: CameraStatus): String? {
    val lens = lensText(status)
    val added = status.zoomScale?.takeIf { it >= 1.05f }?.let { stringResource(R.string.zoom_times, it) }
    return listOfNotNull(lens, added).joinToString(" · ").ifEmpty { null }
}
