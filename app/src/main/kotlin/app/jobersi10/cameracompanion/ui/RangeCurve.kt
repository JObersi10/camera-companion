package app.jobersi10.cameracompanion.ui

import android.graphics.Bitmap
import android.graphics.Color as Rgb
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.edit.MaskShape
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val STEPS = 72

/**
 * How strongly everything from left to right is selected, as a curve over a strip of what is selected. The [handles] on it, from 0 to 1, can be
 * grabbed. [heights] shows how much of the photo lies where.
 */
@Composable
private fun RangeCurve(description: String, strengthAt: (Float) -> Float, colorAt: (Float) -> Color, handles: List<Float>, heights: FloatArray?, onDrag: (index: Int, to: Float) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val latest by rememberUpdatedState(handles)
    val latestDrag by rememberUpdatedState(onDrag)
    val strip = remember(colorAt) { Brush.horizontalGradient(List(25) { colorAt(it / 24f) }) }
    Canvas(
        Modifier.padding(vertical = 8.dp).fillMaxWidth().height(132.dp).clip(MaterialTheme.shapes.medium).background(colors.surfaceContainerHighest).semantics { contentDescription = description }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val index = latest.indices.minBy { abs(latest[it] * size.width - down.position.x) }
                    // It keeps its distance to the finger, so that it neither jumps nor hides below it.
                    val apart = latest[index] * size.width - down.position.x
                    var finger = down
                    while (finger.pressed) {
                        finger = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        finger.consume()
                        if (finger.position != finger.previousPosition) latestDrag(index, ((finger.position.x + apart) / size.width).coerceIn(0f, 1f))
                    }
                }
            },
    ) {
        val band = 14.dp.toPx()
        val room = size.height - band
        val top = 12.dp.toPx()
        fun at(x: Float) = Offset(x * size.width, room - strengthAt(x) * (room - top))
        heights?.forEachIndexed { index, value -> drawRect(colors.onSurface.copy(alpha = 0.14f), Offset(index * size.width / heights.size, room * (1 - value * 0.8f)), Size(size.width / heights.size + 0.5f, room * value * 0.8f)) }
        drawRect(strip, Offset(0f, room), Size(size.width, band))
        val line = Path().apply { for (step in 0..STEPS) at(step / STEPS.toFloat()).let { if (step == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
        val below = Path().apply {
            addPath(line)
            lineTo(size.width, room)
            lineTo(0f, room)
            close()
        }
        drawPath(below, colors.primary.copy(alpha = 0.22f))
        drawPath(line, colors.primary, style = Stroke(3.dp.toPx()))
        handles.forEach { x ->
            drawCircle(Color.White, 11.dp.toPx(), at(x))
            drawCircle(colors.primary, 8.dp.toPx(), at(x))
        }
    }
}

/** From black to white. The two upper handles say what is selected completely, and the lower ones how softly it ends. */
@Composable
internal fun LightCurve(photo: Bitmap, shape: MaskShape.LightRange, onChange: (MaskShape) -> Unit) {
    val heights by produceState<FloatArray?>(null, photo) { value = withContext(Dispatchers.Default) { spread(photo, 0) } }
    val grey = remember { { x: Float -> Color(x, x, x) } }
    RangeCurve(
        stringResource(R.string.part_light), { shape.at(0f, 0f, it * 255, it * 255, it * 255) }, grey,
        listOf((shape.from - shape.fade).coerceAtLeast(0f), shape.from, shape.until, (shape.until + shape.fade).coerceAtMost(1f)), heights,
    ) { index, to ->
        onChange(when (index) {
            0 -> shape.copy(fade = (shape.from - to).coerceIn(LEAST_FADE, 0.5f))
            1 -> shape.copy(from = to.coerceAtMost(shape.until - 0.02f).coerceAtLeast(0f))
            2 -> shape.copy(until = to.coerceAtLeast(shape.from + 0.02f).coerceAtMost(1f))
            else -> shape.copy(fade = (to - shape.until).coerceIn(LEAST_FADE, 0.5f))
        })
    }
}

/** Through all hues. The middle handle chooses the colour, and those beside it how far the selection reaches to both sides. */
@Composable
internal fun ColorCurve(shape: MaskShape.ColorRange, onChange: (MaskShape) -> Unit) {
    val look = remember(shape.red, shape.green, shape.blue) { FloatArray(3).also { Rgb.RGBToHSV(shape.red, shape.green, shape.blue, it) } }
    // Grey has no hue, so the strip shows full colours then.
    val saturation = look[1].coerceAtLeast(0.35f)
    val brightness = look[2].coerceAtLeast(0.35f)
    fun rgb(x: Float) = Rgb.HSVToColor(floatArrayOf((x.mod(1f)) * 360, saturation, brightness))
    fun strength(shape: MaskShape.ColorRange, x: Float) = rgb(x).let { shape.at(0f, 0f, Rgb.red(it).toFloat(), Rgb.green(it).toFloat(), Rgb.blue(it).toFloat()) }
    val strip = remember(saturation, brightness) { { x: Float -> Color(rgb(x)) } }
    val middle = look[0] / 360f
    val half = remember(shape) { (1..50).firstOrNull { strength(shape, middle + it / 100f) < 0.5f }?.let { it / 100f } ?: 0.5f }
    RangeCurve(stringResource(R.string.part_color), { strength(shape, it) }, strip, listOf((middle - half).mod(1f), middle, (middle + half).mod(1f)), null) { index, to ->
        if (index == 1) rgb(to).let { onChange(shape.copy(red = Rgb.red(it), green = Rgb.green(it), blue = Rgb.blue(it))) }
        else {
            val away = abs(to - middle).let { minOf(it, 1 - it) }
            // The reach is measured in colours and not in hues, so the one that fits is looked for.
            var low = 0.05f
            var high = 1f
            repeat(12) { ((low + high) / 2).let { reach -> if (strength(shape.copy(reach = reach), middle + if (index == 0) -away else away) < 0.5f) low = reach else high = reach } }
            onChange(shape.copy(reach = high))
        }
    }
}

private const val LEAST_FADE = 0.01f
