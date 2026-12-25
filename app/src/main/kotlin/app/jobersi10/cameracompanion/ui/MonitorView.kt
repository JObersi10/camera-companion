package app.jobersi10.cameracompanion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.FrameGuide
import app.jobersi10.cameracompanion.MonitorOptions
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.core.BoxKind
import app.jobersi10.cameracompanion.core.FocusBox
import app.jobersi10.cameracompanion.core.FocusState
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** Quarter turns clockwise. Converts between the picture as the camera sends it and as it is shown. */
@JvmInline
value class Turn(val quarters: Int) {
    val isSideways get() = quarters % 2 != 0
    fun next() = Turn((quarters + 1) % 4)

    fun toShown(x: Float, y: Float): Offset = when (quarters) {
        1 -> Offset(1 - y, x)
        2 -> Offset(1 - x, 1 - y)
        3 -> Offset(y, 1 - x)
        else -> Offset(x, y)
    }

    fun toShown(box: FocusBox): FocusBox {
        val center = toShown(box.centerX, box.centerY)
        return box.copy(
            centerX = center.x, centerY = center.y,
            width = if (isSideways) box.height else box.width,
            height = if (isSideways) box.width else box.height,
        )
    }

    fun toPicture(shown: Offset): Offset = when (quarters) {
        1 -> Offset(shown.y, 1 - shown.x)
        2 -> Offset(1 - shown.x, 1 - shown.y)
        3 -> Offset(1 - shown.y, shown.x)
        else -> shown
    }
}

/**
 * Turns the picture upright from the camera's [roll] in degrees: near 0 when level, near -90 or 90 when
 * held upright. Only changes well past the halfway point, so that a slanted camera does not flicker.
 */
fun Turn.following(roll: Int?): Turn {
    if (roll == null || roll !in -180..180) return this
    val away = (roll - quarters * 90 + 180).mod(360) - 180
    return if (abs(away) <= 60) this else Turn((roll / 90f).roundToInt().mod(4))
}

/** The live picture with its overlays. [focusPoint] and the tap position run from 0 to 1 in the camera's picture. */
@Composable
fun MonitorView(
    frame: MonitorFrame,
    options: MonitorOptions,
    tracking: TrackingState,
    focusPoint: Offset?,
    focus: FocusState,
    overlay: ImageBitmap?,
    onTap: ((Offset) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.live_view)
    val currentOnTap by rememberUpdatedState(onTap)
    val turn = tracking.turn
    val currentTurn by rememberUpdatedState(turn)
    val picture = frame.picture
    val ratio = picture.width.toFloat() / picture.height * options.squeeze
    val mirrorX by rememberUpdatedState(if (options.mirror) -1f else 1f)
    val mirrorY by rememberUpdatedState(if (options.flip) -1f else 1f)
    Box(modifier.aspectRatio(if (turn.isSideways) 1 / ratio else ratio)) {
        Canvas(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = description }
                .pointerInput(Unit) {
                    detectTapGestures { position ->
                        val x = position.x / size.width
                        val y = position.y / size.height
                        val shown = Offset(if (mirrorX < 0) 1 - x else x, if (mirrorY < 0) 1 - y else y)
                        currentOnTap?.invoke(currentTurn.toPicture(shown))
                    }
                },
        ) {
            // The background of a green screen lies behind the picture, which is see-through there.
            if (overlay != null && options.greenScreen) drawOverlay(overlay, 1f)
            scale(mirrorX, mirrorY) {
                val area = if (turn.isSideways) Size(size.height, size.width) else size
                withTransform({
                    translate(center.x - area.width / 2, center.y - area.height / 2)
                    rotate(turn.quarters * 90f, Offset(area.width / 2, area.height / 2))
                }) {
                    val target = IntSize(area.width.toInt(), area.height.toInt())
                    drawImage(picture, dstSize = target)
                    frame.marks?.let { drawImage(it, dstSize = target) }
                    if (options.boxes) frame.boxes.forEach { drawBox(it, area) }
                    // The camera draws its own box once it has reacted to the tap.
                    if (focusPoint != null && (frame.boxes.isEmpty() || !options.boxes)) drawFocusPoint(focusPoint, focus, area)
                }
                if (tracking.isOn) drawTracking(tracking)
            }
            if (overlay != null && !options.greenScreen) drawOverlay(overlay, options.overlay)
            if (options.grid) drawGrid()
            options.guide?.let { drawGuide(it) }
        }
    }
}

/** Fills the frame and cuts off what sticks out, like the camera would. */
private fun DrawScope.drawOverlay(picture: ImageBitmap, strength: Float) {
    if (strength <= 0f) return
    val scale = max(size.width / picture.width, size.height / picture.height)
    val part = Size(size.width / scale, size.height / scale)
    drawImage(
        picture,
        IntOffset(((picture.width - part.width) / 2).toInt(), ((picture.height - part.height) / 2).toInt()),
        IntSize(part.width.toInt(), part.height.toInt()),
        dstSize = IntSize(size.width.toInt(), size.height.toInt()), alpha = strength,
    )
}

/** Whichever measuring tools are on, small enough for a corner. */
@Composable
fun Scopes(viewModel: CameraViewModel, modifier: Modifier = Modifier) {
    val frame = viewModel.liveView.collectAsStateWithLifecycle(null).value ?: return
    if (frame.histogram == null && frame.waveform == null && frame.vectorscope == null) return
    Row(modifier.height(48.dp), Arrangement.spacedBy(4.dp)) {
        val panel = Modifier.fillMaxHeight().clip(MaterialTheme.shapes.extraSmall).background(Color(0xb0101010))
        frame.histogram?.let { Histogram(it, frame.colorHistogram, panel.width(88.dp)) }
        frame.waveform?.let { Image(it, stringResource(R.string.monitor_waveform), panel.width(88.dp), contentScale = ContentScale.FillBounds) }
        frame.vectorscope?.let { Vectorscope(it, panel.aspectRatio(1f)) }
    }
}

/** The line is where skin of any tone lies when the white balance is right. */
@Composable
private fun Vectorscope(picture: ImageBitmap, modifier: Modifier) {
    val description = stringResource(R.string.monitor_vectorscope)
    Canvas(modifier.semantics { contentDescription = description }) {
        val radius = size.minDimension / 2
        val quiet = Color.White.copy(alpha = 0.35f)
        drawCircle(quiet, radius * 0.95f, style = Stroke(1.dp.toPx()))
        drawLine(quiet, Offset(center.x, 0f), Offset(center.x, size.height))
        drawLine(quiet, Offset(0f, center.y), Offset(size.width, center.y))
        val skin = Math.toRadians(123.0)
        drawLine(Color.White.copy(alpha = 0.7f), center, center + Offset(cos(skin).toFloat(), -sin(skin).toFloat()) * radius * 0.95f, 1.dp.toPx())
        drawImage(picture, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
    }
}

private val FocusedGreen = Color(0xff4cd964)
private val TrackingYellow = Color(0xffffcc00)

private fun DrawScope.drawBox(box: FocusBox, area: Size) {
    val color = when {
        box.isFocused -> FocusedGreen
        box.kind == BoxKind.Tracking -> TrackingYellow
        else -> Color.White.copy(alpha = 0.8f)
    }
    val boxSize = Size(box.width * area.width, box.height * area.height)
    drawRoundRect(
        color,
        topLeft = Offset(box.centerX * area.width - boxSize.width / 2, box.centerY * area.height - boxSize.height / 2),
        size = boxSize,
        cornerRadius = CornerRadius(3.dp.toPx()),
        style = Stroke((if (box.kind == BoxKind.FocusPoint) 1.5.dp else 2.5.dp).toPx()),
    )
}

/** Shows who is followed and where the gimbal will put them. */
private fun DrawScope.drawTracking(tracking: TrackingState) {
    val target = Offset(tracking.framing.x * size.width, tracking.framing.y * size.height)
    val arm = 14.dp.toPx()
    val stroke = 2.dp.toPx()
    // Paused, the place is only chosen once it goes on.
    if (!tracking.isPaused) {
        drawLine(TrackingOrange, target - Offset(arm, 0f), target + Offset(arm, 0f), stroke)
        drawLine(TrackingOrange, target - Offset(0f, arm), target + Offset(0f, arm), stroke)
    }
    val subject = tracking.subject ?: return
    // Of somebody, only the face is shown, because that is what is centred and focused on. The shoulders only help to hold on to them.
    val eyes = tracking.eyes
    val box = if (eyes == null) Size(subject.width * size.width, subject.height * size.height) else (subject.width * size.width * 0.42f).let { Size(it, it * 1.25f) }
    val center = if (eyes == null) Offset(subject.centerX * size.width, subject.centerY * size.height) else Offset(eyes.x * size.width, eyes.y * size.height + box.height * 0.08f)
    drawRoundRect(
        TrackingOrange, center - Offset(box.width / 2, box.height / 2), box,
        CornerRadius(6.dp.toPx()), Stroke(4.dp.toPx()),
    )
}

internal val TrackingOrange = Color(0xffff8a1f)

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

private fun DrawScope.drawFocusPoint(point: Offset, focus: FocusState, area: Size) {
    val color = when (focus) {
        FocusState.Focused -> FocusedGreen
        FocusState.Failed -> Color(0xffff3b30)
        FocusState.Idle, FocusState.Searching -> Color.White
    }
    val side = 56.dp.toPx()
    drawRoundRect(
        color,
        topLeft = Offset(point.x * area.width - side / 2, point.y * area.height - side / 2),
        size = Size(side, side),
        cornerRadius = CornerRadius(8.dp.toPx()),
        style = Stroke(2.dp.toPx()),
    )
}

/** White for brightness, with the three colours behind it. */
@Composable
fun Histogram(bars: FloatArray, colors: List<FloatArray>?, modifier: Modifier) {
    val description = stringResource(R.string.monitor_histogram)
    Canvas(modifier.semantics { contentDescription = description }.padding(4.dp)) {
        val width = size.width / bars.size
        fun draw(values: FloatArray, color: Color) = values.forEachIndexed { index, value ->
            val height = size.height * value
            drawRect(color, Offset(index * width, size.height - height), Size(width, height), blendMode = BlendMode.Screen)
        }
        colors?.zip(listOf(Color(0xffd32f2f), Color(0xff388e3c), Color(0xff1976d2)))?.forEach { (values, color) -> draw(values, color) }
        val line = Path().apply {
            bars.forEachIndexed { index, value ->
                val point = Offset((index + 0.5f) * width, size.height * (1 - value))
                if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
            }
        }
        drawPath(line, Color.White, style = Stroke(1.5.dp.toPx()))
    }
}
