package io.github.jobersi10.cameracompanion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.GimbalAngles
import io.github.jobersi10.cameracompanion.core.Waypoint
import io.github.jobersi10.cameracompanion.core.durationOf
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** Places for the gimbal on a map, with the way between them. A tapped place can be adjusted below. */
@Composable
fun GimbalPath(viewModel: CameraViewModel, isEnabled: Boolean) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val points by viewModel.waypoints.collectAsStateWithLifecycle()
    val isOnRoute by viewModel.isOnRoute.collectAsStateWithLifecycle()
    val report by viewModel.gimbalReport.collectAsStateWithLifecycle()
    var chosen by remember { mutableIntStateOf(0) }
    val index = chosen.coerceIn(0, max(0, points.lastIndex))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.gimbal_path), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        if (points.isNotEmpty()) IconButton({ viewModel.removeWaypoint(index) }, enabled = !isOnRoute) { Icon(Icons.Default.Delete, stringResource(R.string.gimbal_path_delete, index + 1)) }
        IconButton({ viewModel.addWaypoint()?.let { chosen = it } }, enabled = !isOnRoute) { Icon(Icons.Default.Add, stringResource(R.string.gimbal_path_add)) }
    }
    PathMap(points, index, report.angles) { chosen = it }
    val point = points.getOrNull(index)
    if (point == null) {
        Text(stringResource(R.string.gimbal_path_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return@Column
    }
    // Nothing turns towards the first place as part of the way.
    if (index > 0) Seconds(R.string.gimbal_path_move, point.moveSeconds, 1..60) { value -> viewModel.changeWaypoint(index) { it.copy(moveSeconds = value) } }
    Seconds(R.string.gimbal_path_stay, point.staySeconds, 0..30) { value -> viewModel.changeWaypoint(index) { it.copy(staySeconds = value) } }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuietButton({ viewModel.goTo(point) }, Modifier.weight(1f), enabled = isEnabled && !isOnRoute) { Text(stringResource(R.string.gimbal_path_go, index + 1)) }
        QuietButton({ viewModel.setWaypointHere(index) }, Modifier.weight(1f), enabled = !isOnRoute) { Text(stringResource(R.string.gimbal_path_here)) }
    }
    if (points.size > 1) {
        if (isOnRoute) Button(viewModel::stopRoute, Modifier.fillMaxWidth()) { Text(stringResource(R.string.gimbal_stop)) }
        else Button(viewModel::startRoute, Modifier.fillMaxWidth(), enabled = isEnabled) { Text(stringResource(R.string.gimbal_path_start, durationOf(points))) }
    }
}

@Composable
private fun Seconds(title: Int, value: Int, range: IntRange, onChange: (Int) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    val name = stringResource(title)
    Text(name, Modifier.weight(0.8f), style = MaterialTheme.typography.bodyMedium)
    Slider(value.toFloat(), { onChange(it.roundToInt()) }, Modifier.weight(1.4f).semantics { contentDescription = name }, valueRange = range.first.toFloat()..range.last.toFloat())
    Text(stringResource(R.string.gimbal_seconds, value), Modifier.weight(0.4f).padding(start = 12.dp), style = MaterialTheme.typography.titleSmall)
}

/** How many degrees the map shows from its middle to its edges. It grows with the places on it. */
internal fun mapReach(places: List<GimbalAngles>): GimbalAngles {
    fun reach(farthest: Float, least: Float, most: Float) = (ceil(farthest * 1.25f / 15) * 15).coerceIn(least, most)
    return GimbalAngles(reach(places.maxOfOrNull { abs(it.pan) } ?: 0f, 45f, 180f), reach(places.maxOfOrNull { abs(it.tilt) } ?: 0f, 30f, 120f))
}

@Composable
private fun PathMap(points: List<Waypoint>, chosen: Int, here: GimbalAngles?, onChoose: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val texts = rememberTextMeasurer()
    val small = MaterialTheme.typography.labelSmall
    val bold = MaterialTheme.typography.labelLarge
    val reach = mapReach(points.map { it.angles } + listOfNotNull(here))
    fun place(angles: GimbalAngles, size: Size) = Offset((angles.pan / reach.pan + 1) / 2 * size.width, (1 - angles.tilt / reach.tilt) / 2 * size.height)
    val latest by rememberUpdatedState { tap: Offset, size: Size, near: Float ->
        points.indices.minByOrNull { (place(points[it].angles, size) - tap).getDistance() }?.takeIf { (place(points[it].angles, size) - tap).getDistance() < near }?.let(onChoose)
    }
    val description = stringResource(R.string.gimbal_path_map, points.size)
    Canvas(
        Modifier.fillMaxWidth().height(150.dp).clip(MaterialTheme.shapes.medium).background(colors.surfaceContainerHighest).semantics { contentDescription = description }
            .pointerInput(Unit) { detectTapGestures { latest(it, Size(size.width.toFloat(), size.height.toFloat()), 32.dp.toPx()) } },
    ) {
        val line = 1.dp.toPx()
        drawLine(colors.outlineVariant, Offset(0f, center.y), Offset(size.width, center.y), line)
        drawLine(colors.outlineVariant, Offset(center.x, 0f), Offset(center.x, size.height), line)
        fun degree(value: Float, at: (Size) -> Offset) = texts.measure("${value.roundToInt()}°", small).let { drawText(it, colors.onSurfaceVariant, at(Size(it.size.width.toFloat(), it.size.height.toFloat()))) }
        val gap = 4.dp.toPx()
        degree(-reach.pan) { Offset(gap, center.y - it.height) }
        degree(reach.pan) { Offset(size.width - it.width - gap, center.y - it.height) }
        degree(reach.tilt) { Offset(center.x + gap, gap) }
        degree(-reach.tilt) { Offset(center.x + gap, size.height - it.height - gap) }
        points.zipWithNext().forEachIndexed { at, (from, to) ->
            // The way to the chosen place is the one that its sliders change.
            drawLine(if (at + 1 == chosen) colors.primary else colors.outline, place(from.angles, size), place(to.angles, size), if (at + 1 == chosen) 3.dp.toPx() else 1.5.dp.toPx())
        }
        here?.let { angles ->
            val at = place(angles, size)
            drawCircle(TrackingOrange, 16.dp.toPx(), at, style = androidx.compose.ui.graphics.drawscope.Stroke(2.5.dp.toPx()))
        }
        // The chosen one last, so that it is never covered.
        points.indices.sortedBy { it == chosen }.forEach { at ->
            val middle = place(points[at].angles, size)
            drawCircle(if (at == chosen) colors.primary else colors.secondaryContainer, 12.dp.toPx(), middle)
            texts.measure("${at + 1}", bold).let { drawText(it, if (at == chosen) colors.onPrimary else colors.onSecondaryContainer, middle - Offset(it.size.width / 2f, it.size.height / 2f)) }
        }
    }
}
