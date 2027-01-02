package app.jobersi10.cameracompanion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.core.CameraSetting
import app.jobersi10.cameracompanion.core.SettingKind
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** The ring of the lens, on the screen. It has no end, because nobody knows where the lens has its own. */
@Composable
fun FocusRing(isUpright: Boolean, isFine: Boolean, modifier: Modifier = Modifier, onTurn: (steps: Int) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val stepSize = with(LocalDensity.current) { 11.dp.toPx() }
    var turned by remember { mutableFloatStateOf(0f) }
    val colors = MaterialTheme.colorScheme
    val description = stringResource(R.string.focus_ring)
    val drag = rememberDraggableState { distance ->
        val before = (turned / stepSize).toInt()
        turned += distance
        val steps = (turned / stepSize).toInt() - before
        if (steps != 0) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            // Up is further away when it stands, like on the zoom next to it.
            onTurn(if (isUpright) -steps else steps)
        }
    }
    Canvas(modifier.clip(MaterialTheme.shapes.medium).draggable(drag, if (isUpright) Orientation.Vertical else Orientation.Horizontal).semantics { contentDescription = description }) {
        val shades = listOf(Color.Black.copy(alpha = 0.5f), colors.surfaceContainerHighest, Color.Black.copy(alpha = 0.5f))
        drawRect(if (isUpright) Brush.verticalGradient(shades) else Brush.horizontalGradient(shades))
        val across = if (isUpright) size.width else size.height
        val radius = (if (isUpright) size.height else size.width) / 2
        val ribs = if (isFine) 44 else 26
        for (rib in 0 until ribs * 2) {
            val angle = ((rib + turned / stepSize) / ribs).mod(2f) * PI.toFloat() - PI.toFloat() / 2
            if (angle > PI.toFloat() / 2) continue
            val along = radius + radius * sin(angle)
            fun place(depth: Float) = if (isUpright) Offset(across * depth, along) else Offset(along, across * depth)
            drawLine((if (isFine) colors.primary else colors.onSurfaceVariant).copy(alpha = 0.8f * cos(angle).coerceIn(0f, 1f)), place(0.14f), place(0.86f), 2.dp.toPx(), StrokeCap.Round)
        }
    }
}

/** What stands where the wheel is while the lens is focused by hand. */
@Composable
fun FocusDial(viewModel: CameraViewModel, isUpright: Boolean, onOpen: () -> Unit) {
    var isFine by remember { mutableStateOf(false) }
    val turn = { steps: Int -> viewModel.turnFocus(steps, isFine) }
    val fine = @Composable { FilterChip(isFine, { isFine = !isFine }, { Text(stringResource(R.string.focus_fine)) }) }
    val more = @Composable { IconButton(onOpen) { Icon(painterResource(R.drawable.ic_more), stringResource(R.string.focus_pull)) } }
    if (isUpright) Column(Modifier.fillMaxHeight().padding(vertical = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        Text(stringResource(R.string.focus_far), style = MaterialTheme.typography.labelSmall)
        FocusRing(true, isFine, Modifier.weight(1f).width(52.dp), turn)
        Text(stringResource(R.string.focus_near), style = MaterialTheme.typography.labelSmall)
        fine()
        more()
    } else Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        // The points are right below the picture, because they are made by tapping something in it.
        val marks by viewModel.focusMarks.collectAsStateWithLifecycle()
        val target by viewModel.pullingTo.collectAsStateWithLifecycle()
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            fine()
            FocusStations(viewModel, target, Modifier.weight(1f), 36.dp, viewModel::pullTo)
            if (target != null) IconButton(viewModel::stopPulling) { Icon(painterResource(R.drawable.ic_stop), stringResource(R.string.stop)) }
            else if (marks.size > 1) IconButton(viewModel::playFocus) { Icon(Icons.Default.PlayArrow, stringResource(R.string.focus_play), tint = MaterialTheme.colorScheme.primary) }
            more()
        }
        LabelledRing(isFine, Modifier.fillMaxWidth().weight(1f), turn)
    }
}

/** The ring, with what its two ends mean. */
@Composable
private fun LabelledRing(isFine: Boolean, modifier: Modifier, onTurn: (Int) -> Unit) = Box(modifier) {
    FocusRing(false, isFine, Modifier.fillMaxSize(), onTurn)
    @Composable
    fun Label(text: Int, place: Alignment) = Text(
        stringResource(text), Modifier.align(place).padding(horizontal = 8.dp).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelMedium,
    )
    Label(R.string.focus_near, Alignment.CenterStart)
    Label(R.string.focus_far, Alignment.CenterEnd)
}

@Composable
private fun FocusStations(viewModel: CameraViewModel, chosen: Int?, modifier: Modifier, size: Dp, onChoose: (Int) -> Unit) {
    val marks by viewModel.focusMarks.collectAsStateWithLifecycle()
    val place by viewModel.focusPlace.collectAsStateWithLifecycle()
    val spot by viewModel.focusSpot.collectAsStateWithLifecycle()
    Stations(
        marks.size, chosen, marks.indexOfFirst { it.place == place && it.spot == spot }.takeIf { it >= 0 }, modifier, size,
        way = { index -> marks[index].takeIf { it.isTimed }?.moveSeconds }, nameOf = { stringResource(R.string.focus_mark, it + 1) }, onChoose, stringResource(R.string.focus_mark_add), onAdd = viewModel::addFocusMark,
    )
}

/** Marks for the focus, and how it gets from one to the next. */
@Composable
fun FocusSheet(viewModel: CameraViewModel, mode: CameraSetting?, onClose: () -> Unit) {
    val marks by viewModel.focusMarks.collectAsStateWithLifecycle()
    val place by viewModel.focusPlace.collectAsStateWithLifecycle()
    val spot by viewModel.focusSpot.collectAsStateWithLifecycle()
    val target by viewModel.pullingTo.collectAsStateWithLifecycle()
    var isFine by remember { mutableStateOf(false) }
    var chosen by remember { mutableIntStateOf(0) }
    // What was just marked is what one wants to set up.
    LaunchedEffect(marks.size) { chosen = max(0, marks.lastIndex) }
    Sheet(R.string.focus_pull, onClose) {
        FocusStations(viewModel, target ?: chosen.takeIf { marks.isNotEmpty() }, Modifier.fillMaxWidth(), 44.dp) { chosen = it }
        val mark = marks.getOrNull(chosen)
        if (mark == null) Quiet(stringResource(R.string.focus_pull_body))
        else SoftCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
                val isHere = mark.place == place && mark.spot == spot
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(if (isHere) R.string.focus_mark_here else R.string.focus_mark, chosen + 1), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    QuietButton({ viewModel.pullTo(chosen) }) { Text(stringResource(R.string.focus_go)) }
                    IconButton({ viewModel.removeFocusMark(chosen) }) { Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.delete), Modifier.size(20.dp)) }
                }
                if (mark.isTimed && chosen > 0) TimeStepper(stringResource(R.string.focus_move), mark.moveSeconds, 0.5f..15f, 0.5f) { value -> viewModel.changeFocusMark(chosen) { it.copy(moveSeconds = value) } }
                TimeStepper(stringResource(R.string.focus_stay), mark.staySeconds, 0f..15f, 0.5f) { value -> viewModel.changeFocusMark(chosen) { it.copy(staySeconds = value) } }
            }
        }
        if (target != null) Button(viewModel::stopPulling, Modifier.fillMaxWidth()) { Text(stringResource(R.string.stop)) }
        else if (marks.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(viewModel::playFocus, Modifier.weight(1.4f)) { Text(stringResource(R.string.focus_play)) }
            QuietButton(viewModel::previewFocus, Modifier.weight(1f)) { Text(stringResource(R.string.preview_places)) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LabelledRing(isFine, Modifier.weight(1f).height(56.dp)) { viewModel.turnFocus(it, isFine) }
            FilterChip(isFine, { isFine = !isFine }, { Text(stringResource(R.string.focus_fine)) })
        }
        // The dial has taken the place of the wheel with these.
        if (mode != null) OptionGrid(mode) { viewModel.change(SettingKind.FocusMode, it) }
    }
}

@Composable
internal fun Seconds(title: Int, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    val name = stringResource(title)
    Text(name, Modifier.width(80.dp), style = MaterialTheme.typography.bodyMedium)
    Slider(value, { onChange((it * 10).toInt() / 10f) }, Modifier.weight(1f).semantics { contentDescription = name }, valueRange = range)
    Text(stringResource(R.string.focus_seconds, String.format(Locale.getDefault(), "%.1f", value)), Modifier.width(52.dp), style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.End)
}
