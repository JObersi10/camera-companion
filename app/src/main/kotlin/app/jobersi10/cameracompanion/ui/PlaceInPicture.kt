package app.jobersi10.cameracompanion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.core.Framing
import kotlin.math.abs
import kotlin.math.roundToInt

private val THIRDS = listOf(1f / 3, 0.5f, 2f / 3)

/**
 * The picture, with somebody in it who can be dragged to where the subject belongs. If [isFree], the subject moves inside the dashed
 * frame and the gimbal only turns at its edge. [now] is where the eyes of whoever is followed are at the moment.
 */
@Composable
internal fun PlaceInPicture(framing: Framing, isFree: Boolean, now: Framing?, modifier: Modifier = Modifier, viewModel: CameraViewModel? = null, onPlace: (Framing) -> Unit) {
    val colors = MaterialTheme.colorScheme
    // What the camera sees right now, so that one can aim at what is really there.
    val live = viewModel?.liveView?.collectAsStateWithLifecycle(null)
    val tracking = viewModel?.tracking?.collectAsStateWithLifecycle()
    val latest by rememberUpdatedState(onPlace)
    var dragged by remember { mutableStateOf<Framing?>(null) }
    val place = dragged ?: if (isFree) Framing(0.5f, 0.45f) else framing
    val description = stringResource(R.string.place_picture, (place.x * 100).roundToInt(), (place.y * 100).roundToInt())
    val names = THIRDS.indices.flatMap { row -> THIRDS.indices.map { column -> stringResource(R.string.framing_place, row + 1, column + 1) to Framing(THIRDS[column], THIRDS[row]) } }
    Canvas(
        modifier.aspectRatio(1.5f).clip(MaterialTheme.shapes.medium).background(Color.Black).semantics {
            contentDescription = description
            customActions = names.map { (name, at) -> CustomAccessibilityAction(name) { latest(at); true } }
        }.pointerInput(Unit) {
            awaitEachGesture {
                var finger = awaitFirstDown()
                // The page below scrolls otherwise.
                while (true) {
                    finger.consume()
                    dragged = Framing(snapped(finger.position.x / size.width, 0.2f..0.8f), snapped(finger.position.y / size.height, 0.25f..0.67f))
                    if (!finger.pressed) break
                    finger = awaitPointerEvent().changes.firstOrNull { it.id == finger.id } ?: break
                }
                dragged?.let(latest)
                dragged = null
            }
        },
    ) {
        val turn = tracking?.value?.turn
        live?.value?.picture?.takeIf { turn?.isSideways != true }?.let { picture ->
            // Filled, with what does not fit cut off at the top and bottom.
            val scale = maxOf(size.width / picture.width, size.height / picture.height)
            val shown = Size(picture.width * scale, picture.height * scale)
            rotate((turn?.quarters ?: 0) * 90f) {
                drawImage(picture, dstOffset = IntOffset(((size.width - shown.width) / 2).roundToInt(), ((size.height - shown.height) / 2).roundToInt()), dstSize = IntSize(shown.width.roundToInt(), shown.height.roundToInt()), alpha = 0.55f)
            }
        }
        val line = 1.dp.toPx()
        val grid = Color.White.copy(alpha = 0.28f)
        for (third in listOf(1f / 3, 2f / 3)) {
            drawLine(grid, Offset(size.width * third, 0f), Offset(size.width * third, size.height), line)
            drawLine(grid, Offset(0f, size.height * third), Offset(size.width, size.height * third), line)
        }
        if (isFree && dragged == null) {
            val edge = Size(size.width * 0.13f, size.height * 0.13f)
            for (x in listOf(0.3f, 0.7f)) somebody(Framing(x, place.y), colors.primary.copy(alpha = 0.3f))
            somebody(place, colors.primary.copy(alpha = 0.8f))
            drawRoundRect(
                colors.primary, Offset(edge.width, edge.height), Size(size.width - edge.width * 2, size.height - edge.height * 2), CornerRadius(10.dp.toPx()),
                Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx()))),
            )
        } else {
            somebody(place, colors.primary.copy(alpha = 0.8f))
            // The eyes are what is kept there.
            val eyes = Offset(place.x * size.width, place.y * size.height)
            for (way in listOf(Offset(1f, 0f), Offset(-1f, 0f), Offset(0f, 1f), Offset(0f, -1f))) drawLine(Color.White, eyes + way * 20.dp.toPx(), eyes + way * 27.dp.toPx(), 2.dp.toPx(), StrokeCap.Round)
        }
        now?.let { drawCircle(TrackingOrange, 6.dp.toPx(), Offset(it.x.coerceIn(0f, 1f) * size.width, it.y.coerceIn(0f, 1f) * size.height), style = Stroke(2.5.dp.toPx())) }
    }
}

/** Thirds and the middle are what most people want, and hard to hit with a finger. */
private fun snapped(value: Float, within: ClosedFloatingPointRange<Float>) = (THIRDS.firstOrNull { abs(it - value) < 0.04f } ?: value).coerceIn(within)

/** Head and shoulders, with the eyes at [at]. */
private fun DrawScope.somebody(at: Framing, color: Color) {
    val head = size.height * 0.11f
    val eyes = Offset(at.x * size.width, at.y * size.height)
    drawCircle(color, head, eyes + Offset(0f, head * 0.15f))
    val top = eyes.y + head * 1.4f
    val wide = head * 2.1f
    drawPath(Path().apply {
        moveTo(eyes.x - wide, size.height)
        lineTo(eyes.x - wide, top + head * 1.5f)
        quadraticTo(eyes.x - wide, top, eyes.x - wide * 0.35f, top)
        lineTo(eyes.x + wide * 0.35f, top)
        quadraticTo(eyes.x + wide, top, eyes.x + wide, top + head * 1.5f)
        lineTo(eyes.x + wide, size.height)
        close()
    }, color)
}
