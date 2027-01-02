package app.jobersi10.cameracompanion.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.core.GimbalAngles
import app.jobersi10.cameracompanion.core.GimbalAxis
import app.jobersi10.cameracompanion.core.turnBetween
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** How far the curve for rotating reaches to both sides of its middle, in degrees around the pad. */
private const val CURVE = 48f

/** The gimbal rotates this far at most. */
private const val MOST_ROLL = 30f

private const val REPORT_MILLIS = 1_100

/** How thick the edge around the pad is, as a part of half its size. */
private const val EDGE = 0.24f

/**
 * One round pad for the whole gimbal. A finger in the middle turns it, and one on the curve below rotates the picture. Behind it, the
 * horizon moves like it would for somebody who looks through the camera, and a mark on its rim shows how far it turned.
 */
@Composable
internal fun GimbalPad(angles: GimbalAngles?, isEnabled: Boolean, onMove: (pan: Float, tilt: Float) -> Unit, onLean: (Float) -> Unit, onLevel: () -> Unit, onCenter: ((GimbalAxis) -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    var knob by remember { mutableStateOf(Offset.Zero) }
    var lean by remember { mutableFloatStateOf(0f) }
    val latestMove by rememberUpdatedState(onMove)
    val latestLean by rememberUpdatedState(onLean)
    val latestLevel by rememberUpdatedState(onLevel)
    LaunchedEffect(knob) {
        // Small ways of the finger turn it a little less, to aim calmly. More than that feels sluggish.
        val push = knob.getDistance().pow(0.3f)
        latestMove(knob.x * push, -knob.y * push)
    }
    LaunchedEffect(lean) { latestLean(lean * abs(lean)) }
    // Whoever leaves this page lets go of it.
    DisposableEffect(Unit) { onDispose { latestMove(0f, 0f); latestLean(0f) } }
    // It says only once a second where it points.
    // The news comes a little irregularly, so each way takes a little longer than a second. Then it never stands still in between.
    var unwound by remember { mutableFloatStateOf(angles?.pan ?: 0f) }
    LaunchedEffect(angles?.pan) { angles?.let { unwound += turnBetween(unwound, it.pan) } }
    val pan by animateFloatAsState(unwound, tween(REPORT_MILLIS, easing = LinearEasing), label = "pan")
    val tilt by animateFloatAsState(angles?.tilt ?: 0f, tween(REPORT_MILLIS, easing = LinearEasing), label = "tilt")
    val roll by animateFloatAsState(angles?.roll ?: 0f, tween(REPORT_MILLIS, easing = LinearEasing), label = "roll")
    val description = stringResource(R.string.gimbal_manual)
    val leanDescription = stringResource(R.string.gimbal_lean)
    val gauge = angles?.let { stringResource(R.string.gimbal_gauge, it.pan.roundToInt(), it.tilt.roundToInt()) }.orEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(272.dp).pointerInput(isEnabled) {
                if (!isEnabled) return@pointerInput
                val middle = Offset(size.width / 2f, size.height / 2f)
                val inner = middle.x * (1 - EDGE)
                var lastTapMillis = 0L
                awaitEachGesture {
                    // Also a finger that goes down and stays, and at once, not only after some way.
                    val down = awaitFirstDown()
                    val begin = down.position - middle
                    val isOnCurve = begin.getDistance() > inner && begin.y > abs(begin.x) * 0.5f
                    var change = down
                    var farthest = 0f
                    try {
                        while (change.pressed) {
                            change.consume()
                            val away = change.position - middle
                            farthest = maxOf(farthest, (change.position - down.position).getDistance())
                            if (isOnCurve) {
                                val turned = 90f - atan2(away.y, away.x) * 180f / PI.toFloat()
                                // Beyond its end, over the top, it stays at that end.
                                val share = ((if (away.y < 0) (if (away.x > 0) CURVE else -CURVE) else turned) / CURVE).coerceIn(-1f, 1f)
                                lean = if (abs(share) < 0.08f) 0f else share
                            } else {
                                val share = away / (inner * 0.62f)
                                val length = share.getDistance()
                                knob = straightened(if (length > 1) share / length else if (length < 0.08f) Offset.Zero else share)
                            }
                            change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        }
                        // Two short taps make it level and look straight ahead.
                        val isTap = farthest < 10.dp.toPx() && change.uptimeMillis - down.uptimeMillis < 250
                        if (isTap && down.uptimeMillis - lastTapMillis < 400) { latestLevel(); lastTapMillis = 0L } else lastTapMillis = if (isTap) change.uptimeMillis else 0L
                    } finally {
                        if (isOnCurve) { lean = 0f; latestLean(0f) } else { knob = Offset.Zero; latestMove(0f, 0f) }
                    }
                }
            },
            Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = description; stateDescription = gauge }) {
                val inner = size.minDimension / 2 * (1 - EDGE)
                val ring = size.minDimension / 2 * (1 - EDGE / 2)
                val line = 1.5.dp.toPx()
                fun on(degrees: Float, reach: Float) = center + Offset(cos(degrees * PI.toFloat() / 180), sin(degrees * PI.toFloat() / 180)) * reach
                drawPad(colors.surfaceContainerHighest, colors.primary, inner, if (angles == null) null else tilt to roll)
                // A dial all the way round, seen from above: the middle is at the top, and behind it at the bottom.
                for (mark in 0 until 360 step 15) {
                    val isLarge = mark % 90 == 0
                    drawLine(colors.onSurfaceVariant.copy(alpha = if (isLarge) 0.9f else 0.35f), on(mark.toFloat(), inner - (if (isLarge) 11 else 7).dp.toPx()), on(mark.toFloat(), inner - 3.dp.toPx()), line, StrokeCap.Round)
                }
                if (angles != null) {
                    // From the middle to where it points, the way it turned.
                    val rim = Rect(center, inner - 5.dp.toPx())
                    val turned = turnBetween(0f, pan)
                    drawArc(TrackingOrange.copy(alpha = 0.6f), 270f, turned, false, rim.topLeft, rim.size, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                    drawCircle(TrackingOrange, 6.dp.toPx(), on(270f + turned, inner - 5.dp.toPx()))
                }
                for (side in 0..3) chevron(on(side * 90f, inner * 0.8f), side * 90f, colors.onSurfaceVariant)
                // The curve below rotates the picture.
                val frame = Rect(center, ring)
                drawArc(colors.surfaceContainerHighest, 90f - CURVE, CURVE * 2, false, frame.topLeft, frame.size, style = Stroke(28.dp.toPx(), cap = StrokeCap.Round))
                if (angles != null) drawCircle(TrackingOrange, 5.dp.toPx(), on(90f - (roll / MOST_ROLL).coerceIn(-1f, 1f) * CURVE, size.minDimension / 2 - 5.dp.toPx()))
                val active = if (isEnabled) colors.primary else colors.outline
                val grip = on(90f - lean * CURVE, ring)
                drawCircle(active, 13.dp.toPx(), grip)
                // A short bent arrow to both sides.
                drawArc(colors.onPrimary, 200f, 140f, false, grip - Offset(6.dp.toPx(), 4.dp.toPx()), Size(12.dp.toPx(), 12.dp.toPx()), style = Stroke(line * 1.3f, cap = StrokeCap.Round))
                drawCircle(active, 30.dp.toPx(), center + knob * (inner * 0.62f))
            }
            // For people who cannot see the curve.
            Box(Modifier.align(Alignment.BottomCenter).size(160.dp, 40.dp).semantics { contentDescription = leanDescription; stateDescription = "${(angles?.roll ?: 0f).roundToInt()}°" })
        }
        if (angles != null && onCenter != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Reading(R.string.gimbal_pan, angles.pan) { onCenter(GimbalAxis.Pan) }
            Reading(R.string.gimbal_tilt, angles.tilt) { onCenter(GimbalAxis.Tilt) }
            Reading(R.string.gimbal_lean, angles.roll) { onCenter(GimbalAxis.Roll) }
        }
    }
}

/** A finger that goes almost straight to a side means exactly that side. Otherwise a turn to the left always rises or sinks a little. */
internal fun straightened(knob: Offset): Offset = when {
    abs(knob.y) < abs(knob.x) * STRAIGHT -> Offset(knob.x, 0f)
    abs(knob.x) < abs(knob.y) * STRAIGHT -> Offset(0f, knob.y)
    else -> knob
}

/** About 12 degrees. */
private const val STRAIGHT = 0.21f

/** What one would see through the camera: the sky above, the ground below, and the horizon between them. */
private fun DrawScope.drawPad(pad: androidx.compose.ui.graphics.Color, line: androidx.compose.ui.graphics.Color, radius: Float, view: Pair<Float, Float>?) {
    drawCircle(pad, radius)
    val (tilt, roll) = view ?: return
    clipPath(Path().apply { addOval(Rect(center, radius)) }) {
        rotate(-roll) {
            // Looking up, the horizon sinks.
            val height = center.y + tilt.coerceIn(-80f, 80f) / 90f * radius
            drawRect(line.copy(alpha = 0.12f), Offset(center.x - radius * 2, height), Size(radius * 4, radius * 4))
            drawLine(line.copy(alpha = 0.55f), Offset(center.x - radius * 2, height), Offset(center.x + radius * 2, height), 1.5.dp.toPx())
        }
    }
}

private fun DrawScope.chevron(at: Offset, degrees: Float, color: androidx.compose.ui.graphics.Color) = rotate(degrees, at) {
    val arm = 5.dp.toPx()
    drawPath(Path().apply { moveTo(at.x - arm / 2, at.y - arm); lineTo(at.x + arm / 2, at.y); lineTo(at.x - arm / 2, at.y + arm) }, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** How far one direction is from its middle. A tap brings it back there. */
@Composable
private fun Reading(title: Int, degrees: Float, onCenter: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val name = stringResource(title)
    val description = stringResource(R.string.center_axis, name)
    Column(
        Modifier.width(96.dp).clip(MaterialTheme.shapes.medium).background(colors.surfaceContainerHighest).clickable(role = Role.Button, onClick = onCenter)
            .semantics { contentDescription = description }.padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            // In the middle there is nothing to bring back.
            if (abs(degrees) >= 1f) Icon(painterResource(R.drawable.ic_center), null, Modifier.size(14.dp), tint = colors.primary)
            Text("${degrees.roundToInt()}°", style = MaterialTheme.typography.titleMedium)
        }
        Text(name, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    }
}
