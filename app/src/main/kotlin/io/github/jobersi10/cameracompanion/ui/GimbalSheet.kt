package io.github.jobersi10.cameracompanion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.Framing
import io.github.jobersi10.cameracompanion.core.GimbalState
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val GimbalState.text
    get() = when (this) {
        GimbalState.Off -> R.string.gimbal_off
        GimbalState.Searching -> R.string.gimbal_searching
        GimbalState.Connecting -> R.string.gimbal_connecting
        GimbalState.Ready -> R.string.gimbal_ready
        GimbalState.NotFound -> R.string.gimbal_not_found
        GimbalState.Unreachable -> R.string.gimbal_unreachable
        GimbalState.Unsupported -> R.string.gimbal_unsupported
        GimbalState.MissingPermission -> R.string.failure_permission
        GimbalState.PairingFailed -> R.string.gimbal_pairing_failed
        GimbalState.BluetoothOff -> R.string.failure_bluetooth_off
        GimbalState.Lost -> R.string.gimbal_lost
    }

private val GimbalState.isProblem
    get() = when (this) {
        GimbalState.Off, GimbalState.Searching, GimbalState.Connecting, GimbalState.Ready -> false
        else -> true
    }

/** Tells over the picture why the gimbal does not follow, because the gimbal's own sheet is closed by then. */
@Composable
fun GimbalNotice(viewModel: CameraViewModel, tracking: TrackingState, modifier: Modifier) {
    val state by viewModel.gimbalState.collectAsStateWithLifecycle()
    val report by viewModel.gimbalReport.collectAsStateWithLifecycle()
    val (text, isProblem) = when {
        state == GimbalState.Lost -> R.string.gimbal_lost_short to true
        state != GimbalState.Ready -> return
        report.isAsleep -> R.string.gimbal_asleep to false
        report.isStuck -> R.string.gimbal_stuck_short to true
        !tracking.isOn -> return
        tracking.subject == null -> R.string.gimbal_no_subject to false
        else -> R.string.gimbal_following to false
    }
    val colors = MaterialTheme.colorScheme
    Text(
        stringResource(text),
        modifier.background(if (isProblem) colors.errorContainer else Color.Black.copy(alpha = 0.6f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = if (isProblem) colors.onErrorContainer else Color.White,
        style = MaterialTheme.typography.labelMedium,
    )
}

@Composable
private fun Problem(text: Int) = Text(
    stringResource(text),
    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer, MaterialTheme.shapes.medium).padding(12.dp),
    color = MaterialTheme.colorScheme.onErrorContainer,
    style = MaterialTheme.typography.bodyMedium,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GimbalSheet(viewModel: CameraViewModel, tracking: TrackingState, onClose: () -> Unit) {
    val state by viewModel.gimbalState.collectAsStateWithLifecycle()
    val report by viewModel.gimbalReport.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.gimbal), style = MaterialTheme.typography.titleLarge)
            when {
                state.isProblem -> Problem(state.text)
                state == GimbalState.Ready -> StatusLine(
                    listOfNotNull(
                        stringResource(if (report.isAsleep) R.string.gimbal_asleep else state.text),
                        report.angles?.let { stringResource(R.string.gimbal_angles, it.pan.roundToInt(), it.tilt.roundToInt()) },
                        report.batteryPercent?.let { stringResource(R.string.gimbal_battery, it) },
                    ).joinToString(" · "),
                    isGood = true,
                )
                else -> Text(stringResource(state.text), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (state == GimbalState.Ready && report.isStuck) Problem(R.string.gimbal_stuck)
            if (state == GimbalState.Ready && report.refusedCenter) Problem(R.string.gimbal_center_refused)
            when (state) {
                GimbalState.Ready -> {
                    // Always in the same place, so that waking it up is as easy to find as putting it to sleep.
                    if (report.isAsleep) {
                        Button({ viewModel.setGimbalAsleep(false) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.gimbal_wake)) }
                        Text(stringResource(R.string.gimbal_asleep_body), style = MaterialTheme.typography.bodyMedium)
                        QuietButton(viewModel::disconnectGimbal) { Text(stringResource(R.string.disconnect)) }
                    } else if (report.calibrationPercent != null) {
                        val percent = report.calibrationPercent!!
                        Text(stringResource(R.string.gimbal_calibrating, percent), style = MaterialTheme.typography.titleMedium)
                        LinearProgressIndicator({ percent / 100f }, Modifier.fillMaxWidth())
                        Text(stringResource(R.string.gimbal_calibrating_body), style = MaterialTheme.typography.bodyMedium)
                    } else {
                        FilledTonalButton({ viewModel.setGimbalAsleep(true) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.gimbal_sleep)) }
                        ReadyControls(viewModel, tracking)
                    }
                }
                GimbalState.Connecting -> LinearProgressIndicator(Modifier.fillMaxWidth())
                else -> GimbalPicker(viewModel, isSearching = state == GimbalState.Searching)
            }
        }
    }
}

@Composable
private fun GimbalPicker(viewModel: CameraViewModel, isSearching: Boolean) {
    val found by viewModel.foundGimbals.collectAsStateWithLifecycle()
    found.forEach { device ->
        OutlinedCard({ viewModel.connectGimbal(device) }, Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(device.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(if (device.isKnownToWork) R.string.gimbal_tap_connect else R.string.gimbal_untested),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
    if (isSearching) LinearProgressIndicator(Modifier.fillMaxWidth())
    else Button(viewModel::searchGimbals) { Text(stringResource(R.string.gimbal_search)) }
}

/** Everything that can be used together with the camera. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccessoriesSheet(
    viewModel: CameraViewModel, onOpenGimbal: () -> Unit, onOpenTimeLapse: () -> Unit, onOpenPanorama: () -> Unit, onClose: () -> Unit,
) {
    val state by viewModel.gimbalState.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.padding(bottom = 32.dp)) {
            Text(stringResource(R.string.accessories), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
            Entry(R.drawable.ic_gimbal, R.string.gimbal, onOpenGimbal) {
                val isReady = state == GimbalState.Ready
                StatusLine(stringResource(if (isReady) R.string.connected else R.string.failed_title), isReady)
            }
            Entry(R.drawable.ic_interval, R.string.time_lapse, onOpenTimeLapse) {
                Text(stringResource(R.string.time_lapse_summary), style = MaterialTheme.typography.bodyMedium)
            }
            Entry(R.drawable.ic_panorama, R.string.panorama, onOpenPanorama) {
                Text(stringResource(R.string.panorama_summary), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun Entry(icon: Int, title: Int, onClick: () -> Unit, summary: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 24.dp, vertical = 16.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Icon(painterResource(icon), null)
    Column {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        summary()
    }
}

@Composable
private fun ReadyControls(viewModel: CameraViewModel, tracking: TrackingState) {
    Row(
        Modifier.fillMaxWidth().toggleable(tracking.isOn, role = Role.Switch, onValueChange = viewModel::setTracking),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(stringResource(R.string.gimbal_track), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.gimbal_track_body), style = MaterialTheme.typography.bodySmall)
        }
        Switch(tracking.isOn, onCheckedChange = null)
    }
    val isRaisedHandOn by viewModel.isRaisedHandOn.collectAsStateWithLifecycle()
    Row(
        Modifier.fillMaxWidth().toggleable(isRaisedHandOn, role = Role.Switch, onValueChange = viewModel::setRaisedHand),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(stringResource(R.string.hand_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.hand_body), style = MaterialTheme.typography.bodySmall)
        }
        Switch(isRaisedHandOn, onCheckedChange = null)
    }
    Column {
        Text(stringResource(R.string.tracking_source), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TrackingSource.entries.forEach { source ->
                val title = if (source == TrackingSource.Phone) R.string.tracking_phone else R.string.tracking_camera
                FilterChip(tracking.source == source, { viewModel.setTrackingSource(source) }, { Text(stringResource(title)) })
            }
        }
        val body = if (tracking.source == TrackingSource.Phone) R.string.tracking_phone_body else R.string.tracking_camera_body
        Text(stringResource(body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.gimbal_framing), style = MaterialTheme.typography.titleSmall)
            FramingPicker(tracking.framing, viewModel::setFraming)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.gimbal_manual), style = MaterialTheme.typography.titleSmall)
            // The two would fight over the motors.
            Joystick(isEnabled = !tracking.isOn, viewModel::moveGimbal)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TrackingSpeed.entries.forEach { speed ->
            val title = when (speed) {
                TrackingSpeed.Slow -> R.string.speed_slow
                TrackingSpeed.Normal -> R.string.speed_normal
                TrackingSpeed.Fast -> R.string.speed_fast
            }
            FilterChip(tracking.speed == speed, { viewModel.setTrackingSpeed(speed) }, { Text(stringResource(title)) })
        }
    }
    val isPushModeOn by viewModel.isPushModeOn.collectAsStateWithLifecycle()
    Row(
        Modifier.fillMaxWidth().toggleable(isPushModeOn, role = Role.Switch, onValueChange = viewModel::setPushMode),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(stringResource(R.string.gimbal_push), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.gimbal_push_body), style = MaterialTheme.typography.bodySmall)
        }
        Switch(isPushModeOn, onCheckedChange = null)
    }
    Positions(viewModel, isEnabled = !tracking.isOn)
    Calibration(viewModel::calibrateGimbal)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuietButton(viewModel::centerGimbal, enabled = !tracking.isOn) { Text(stringResource(R.string.gimbal_center)) }
        QuietButton(viewModel::disconnectGimbal) { Text(stringResource(R.string.disconnect)) }
    }
}

/** Asks first, because the camera is shaken and has to be balanced and free. */
@Composable
private fun Calibration(onStart: () -> Unit) {
    var isAsking by remember { mutableStateOf(false) }
    Text(stringResource(R.string.gimbal_calibration), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.gimbal_calibration_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    QuietButton({ isAsking = true }) { Text(stringResource(R.string.gimbal_calibrate)) }
    if (isAsking) AlertDialog(
        onDismissRequest = { isAsking = false },
        title = { Text(stringResource(R.string.gimbal_calibration)) },
        text = { Text(stringResource(R.string.gimbal_calibration_ask)) },
        confirmButton = { Button({ isAsking = false; onStart() }) { Text(stringResource(R.string.gimbal_calibration_start)) } },
        dismissButton = { QuietButton({ isAsking = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

private val PLACES = listOf(1f / 3, 0.5f, 2f / 3)

/** A small picture with nine places. The filled one is where the subject will sit. */
@Composable
private fun FramingPicker(framing: Framing, onPick: (Framing) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.border(1.dp, colors.outline, MaterialTheme.shapes.small).padding(4.dp)) {
        PLACES.forEachIndexed { row, y ->
            Row {
                PLACES.forEachIndexed { column, x ->
                    val place = Framing(x, y)
                    val description = stringResource(R.string.framing_place, row + 1, column + 1)
                    Box(
                        Modifier.size(48.dp, 40.dp).clickable(role = Role.RadioButton) { onPick(place) }
                            .semantics {
                                contentDescription = description
                                selected = place == framing
                            },
                        Alignment.Center,
                    ) {
                        val isPicked = place == framing
                        Box(Modifier.size(if (isPicked) 18.dp else 8.dp).background(if (isPicked) colors.primary else colors.outline, CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
private fun Joystick(isEnabled: Boolean, onMove: (pan: Float, tilt: Float) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var knob by remember { mutableStateOf(Offset.Zero) }
    // The gimbal stops unless the speed is repeated, so a held finger has to keep sending it.
    LaunchedEffect(knob, isEnabled) {
        if (!isEnabled || knob == Offset.Zero) return@LaunchedEffect
        while (true) {
            onMove(knob.x, -knob.y)
            delay(100)
        }
    }
    val description = stringResource(R.string.gimbal_manual)
    Box(
        Modifier.size(128.dp).background(colors.surfaceContainerHighest, CircleShape)
            .semantics { contentDescription = description }
            .pointerInput(isEnabled) {
                if (!isEnabled) return@pointerInput
                val radius = size.width / 2f
                val release = {
                    knob = Offset.Zero
                    onMove(0f, 0f)
                }
                detectDragGestures(onDragEnd = release, onDragCancel = release) { change, _ ->
                    change.consume()
                    val away = (change.position - Offset(radius, radius)) / radius
                    val length = away.getDistance()
                    knob = if (length > 1) away / length else away
                }
            },
        Alignment.Center,
    ) {
        Box(
            Modifier.offset { IntOffset((knob.x * 40.dp.toPx()).roundToInt(), (knob.y * 40.dp.toPx()).roundToInt()) }
                .size(48.dp).background(if (isEnabled) colors.primary else colors.outline, CircleShape),
        )
    }
}

private val MOVE_SECONDS = listOf(2f, 5f, 10f, 20f)

/** Saves where the gimbal points, returns there, or visits all places in order. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Positions(viewModel: CameraViewModel, isEnabled: Boolean) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val positions by viewModel.positions.collectAsStateWithLifecycle()
    val isOnRoute by viewModel.isOnRoute.collectAsStateWithLifecycle()
    var seconds by remember { mutableStateOf(MOVE_SECONDS[1]) }
    Text(stringResource(R.string.gimbal_positions), style = MaterialTheme.typography.titleMedium)
    positions.forEachIndexed { index, position ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            QuietButton({ viewModel.goTo(position, seconds) }, Modifier.weight(1f), enabled = isEnabled && !isOnRoute) {
                val angles = stringResource(R.string.gimbal_angles, position.pan.roundToInt(), position.tilt.roundToInt())
                Text("${index + 1}.  $angles", Modifier.fillMaxWidth())
            }
            IconButton({ viewModel.removePosition(position) }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuietButton({ viewModel.savePosition() }) { Text(stringResource(R.string.gimbal_save_position)) }
        if (positions.size > 1) {
            if (isOnRoute) Button(viewModel::stopRoute) { Text(stringResource(R.string.gimbal_stop)) }
            else Button({ viewModel.startRoute(seconds) }, enabled = isEnabled) { Text(stringResource(R.string.gimbal_visit_all)) }
        }
    }
    if (positions.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MOVE_SECONDS.forEach { FilterChip(seconds == it, { seconds = it }, { Text(stringResource(R.string.gimbal_seconds, it.toInt())) }) }
    }
}
