package io.github.jobersi10.cameracompanion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.FieldOfView
import io.github.jobersi10.cameracompanion.core.GimbalState
import io.github.jobersi10.cameracompanion.core.panorama
import kotlin.math.roundToInt

private val INTERVALS = listOf(1f, 2f, 3f, 5f, 10f, 20f, 30f, 60f)
private val COUNTS = listOf(30, 60, 120, 240, 480, 960)
private val WIDTHS = listOf(60, 90, 120, 180, 360)

/** Hours, minutes and seconds, as short as possible. */
fun clock(seconds: Int): String =
    if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60) else "%d:%02d".format(seconds / 60, seconds % 60)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(title: Int, onClose: () -> Unit, content: @Composable () -> Unit) =
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
            content()
        }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Chips(title: Int, options: List<T>, chosen: T, onChoose: (T) -> Unit, label: @Composable (T) -> String) {
    Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { FilterChip(it == chosen, { onChoose(it) }, { Text(label(it)) }) }
    }
}

@Composable
fun Quiet(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun TimeLapseSheet(viewModel: CameraViewModel, onClose: () -> Unit) = Sheet(R.string.time_lapse, onClose) {
    val gimbal by viewModel.gimbalState.collectAsStateWithLifecycle()
    val positions by viewModel.waypoints.collectAsStateWithLifecycle()
    var seconds by rememberSaveable { mutableFloatStateOf(5f) }
    var count by rememberSaveable { mutableIntStateOf(120) }
    var turns by rememberSaveable { mutableStateOf(false) }
    Chips(R.string.time_lapse_interval, INTERVALS, seconds, { seconds = it }) { stringResource(R.string.seconds_short, it.roundToInt()) }
    Chips(R.string.time_lapse_photos, COUNTS, count, { count = it }) { it.toString() }
    Quiet(stringResource(R.string.time_lapse_length, clock(((count - 1) * seconds).roundToInt()), clock((count + 12) / 25)))
    if (gimbal == GimbalState.Ready) {
        val canTurn = positions.size > 1
        Row(
            Modifier.fillMaxWidth().toggleable(turns && canTurn, enabled = canTurn, role = Role.Switch) { turns = it },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 16.dp)) {
                Text(stringResource(R.string.time_lapse_turn), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(if (canTurn) R.string.time_lapse_turn_body else R.string.time_lapse_turn_needs),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(turns && canTurn, onCheckedChange = null, enabled = canTurn)
        }
    }
    Quiet(stringResource(R.string.time_lapse_tip))
    Button({
        viewModel.startTimeLapse(count, seconds, turns)
        onClose()
    }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.series_start)) }
}

@Composable
fun PanoramaSheet(viewModel: CameraViewModel, isUpright: Boolean, onClose: () -> Unit) = Sheet(R.string.panorama, onClose) {
    val gimbal by viewModel.gimbalState.collectAsStateWithLifecycle()
    val report by viewModel.gimbalReport.collectAsStateWithLifecycle()
    var focalLength by rememberSaveable { mutableFloatStateOf(35f) }
    var isFullFrame by rememberSaveable { mutableStateOf(false) }
    var width by rememberSaveable { mutableIntStateOf(180) }
    var rows by rememberSaveable { mutableIntStateOf(1) }
    var overlap by rememberSaveable { mutableIntStateOf(30) }
    val center = report.angles
    if (gimbal != GimbalState.Ready || center == null) {
        Quiet(stringResource(R.string.panorama_needs_gimbal))
        return@Sheet
    }
    val view = FieldOfView.of(focalLength, isFullFrame, isUpright)
    Quiet(stringResource(R.string.panorama_body))
    Chips(R.string.panorama_width, WIDTHS, width, { width = it }) { "$it°" }
    Chips(R.string.panorama_rows, listOf(1, 2, 3), rows, { rows = it }) { it.toString() }
    Chips(R.string.panorama_overlap, listOf(20, 30, 40, 50, 60), overlap, { overlap = it }) { "$it %" }
    val label = stringResource(R.string.panorama_focal, focalLength.roundToInt())
    Text(label, style = MaterialTheme.typography.titleMedium)
    Slider(focalLength, { focalLength = it.roundToInt().toFloat() }, Modifier.semantics { contentDescription = label }, valueRange = 10f..200f)
    Chips(R.string.panorama_sensor, listOf(false, true), isFullFrame, { isFullFrame = it }) {
        stringResource(if (it) R.string.sensor_full_frame else R.string.sensor_aps_c)
    }
    val photos = panorama(center, view, width.toFloat(), rows, overlap / 100f).places.size
    Quiet(stringResource(R.string.panorama_photos, photos))
    Quiet(stringResource(R.string.panorama_tip))
    Button({
        viewModel.startPanorama(view, width.toFloat(), rows, overlap / 100f)
        onClose()
    }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.series_start)) }
}

/** Shows over the picture how far a time lapse or panorama is. */
@Composable
fun SeriesNotice(state: SeriesState, onStop: () -> Unit) = Row(
    Modifier.background(Color.Black.copy(alpha = 0.7f), CircleShape).padding(start = 16.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val progress = state.progress
    val text = if (progress == null) stringResource(R.string.series_preparing) else {
        val left = ((progress.total - progress.taken - progress.missed) * state.secondsPerPhoto).roundToInt()
        listOfNotNull(
            stringResource(R.string.series_progress, progress.taken, progress.total),
            stringResource(R.string.series_left, clock(left)),
            progress.missed.takeIf { it > 0 }?.let { stringResource(R.string.series_missed, it) },
        ).joinToString(" · ")
    }
    Text(text, color = Color.White, style = MaterialTheme.typography.labelLarge)
    QuietButton(onStop) { Text(stringResource(R.string.gimbal_stop)) }
}
