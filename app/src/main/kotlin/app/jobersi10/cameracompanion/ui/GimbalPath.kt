package app.jobersi10.cameracompanion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.core.GimbalAngles
import app.jobersi10.cameracompanion.core.Waypoint
import app.jobersi10.cameracompanion.core.durationOf
import app.jobersi10.cameracompanion.core.realSeconds
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** Places for the gimbal on a map, with the way between them. A tapped place can be adjusted below. */
@Composable
fun GimbalPath(viewModel: CameraViewModel, expansion: () -> Float = { 0f }) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val points by viewModel.waypoints.collectAsStateWithLifecycle()
    val isOnRoute by viewModel.isOnRoute.collectAsStateWithLifecycle()
    val report by viewModel.gimbalReport.collectAsStateWithLifecycle()
    var chosen by remember { mutableIntStateOf(0) }
    val index = chosen.coerceIn(0, max(0, points.lastIndex))
    PathMap(points, index, report.angles, 140.dp + 120.dp * growth(expansion)) { chosen = it }
    Stations(
        points.size, index.takeIf { points.isNotEmpty() }, points.indexOfFirst { point -> report.angles?.let { abs(it.pan - point.angles.pan) < 2 && abs(it.tilt - point.angles.tilt) < 2 } == true }.takeIf { it >= 0 },
        way = { realSeconds(points[it - 1].angles, points[it]).toFloat() }, nameOf = { stringResource(R.string.gimbal_path_place, it + 1) }, onChoose = { chosen = it },
        addName = stringResource(R.string.gimbal_path_add), isAddable = !isOnRoute,
    ) { viewModel.addWaypoint()?.let { chosen = it } }
    val point = points.getOrNull(index)
    if (point == null) {
        Text(stringResource(R.string.gimbal_path_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return@Column
    }
    SoftCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.gimbal_path_place, index + 1), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                QuietButton({ viewModel.goTo(point) }, enabled = !isOnRoute) { Text(stringResource(R.string.focus_go)) }
                IconButton({ viewModel.removeWaypoint(index) }, enabled = !isOnRoute) { Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.gimbal_path_delete, index + 1), Modifier.size(20.dp)) }
            }
            TimeStepper(stringResource(R.string.gimbal_path_stay), point.staySeconds.toFloat(), 0f..30f, 1f) { value -> viewModel.changeWaypoint(index) { it.copy(staySeconds = value.roundToInt()) } }
            // The way on from here. At the last place there is only the way that led to it.
            val until = if (index < points.lastIndex) index + 1 else index
            if (until > 0) {
                val from = points[until - 1].angles
                val title = if (until == index) stringResource(R.string.gimbal_path_move_from, index) else stringResource(R.string.gimbal_path_move_to, until + 1)
                val least = realSeconds(from, points[until].copy(moveSeconds = 1)).toFloat()
                TimeStepper(title, realSeconds(from, points[until]).toFloat(), least..60f, 1f) { value -> viewModel.changeWaypoint(until) { it.copy(moveSeconds = value.roundToInt()) } }
            }
            QuietButton({ viewModel.setWaypointHere(index) }, enabled = !isOnRoute) { Text(stringResource(R.string.gimbal_path_here)) }
        }
    }
    if (points.size > 1) {
        if (isOnRoute) Button(viewModel::stopRoute, Modifier.fillMaxWidth()) { Text(stringResource(R.string.gimbal_stop)) }
        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ viewModel.startRoute() }, Modifier.weight(1.4f)) { Text(stringResource(R.string.gimbal_path_start, durationOf(points))) }
            QuietButton({ viewModel.startRoute(isPreview = true) }, Modifier.weight(1f)) { Text(stringResource(R.string.preview_places)) }
        }
    }
}

/** How many degrees the map shows from its middle to its edges. It grows with the places on it. */
internal fun mapReach(places: List<GimbalAngles>): GimbalAngles {
    fun reach(farthest: Float, least: Float, most: Float) = (ceil(farthest * 1.25f / 15) * 15).coerceIn(least, most)
    return GimbalAngles(reach(places.maxOfOrNull { abs(it.pan) } ?: 0f, 45f, 180f), reach(places.maxOfOrNull { abs(it.tilt) } ?: 0f, 30f, 120f))
}

@Composable
private fun PathMap(points: List<Waypoint>, chosen: Int, here: GimbalAngles?, height: Dp, onChoose: (Int) -> Unit) {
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
        Modifier.fillMaxWidth().height(height).clip(MaterialTheme.shapes.medium).background(colors.surfaceContainerHighest).semantics { contentDescription = description }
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
