package io.github.jobersi10.cameracompanion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.Framing
import io.github.jobersi10.cameracompanion.core.GimbalState
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val GimbalState.text
    get() = when (this) {
        GimbalState.Off -> R.string.gimbal_off
        GimbalState.Searching -> R.string.gimbal_searching
        GimbalState.Connecting -> R.string.gimbal_connecting
        GimbalState.Ready -> R.string.gimbal_ready
        GimbalState.NotFound -> R.string.gimbal_not_found
        GimbalState.PairingFailed -> R.string.gimbal_pairing_failed
        GimbalState.BluetoothOff -> R.string.failure_bluetooth_off
        GimbalState.Lost -> R.string.gimbal_lost
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GimbalSheet(viewModel: CameraViewModel, tracking: TrackingState, onClose: () -> Unit) {
    val state by viewModel.gimbalState.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.gimbal), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(state.text), color = MaterialTheme.colorScheme.onSurfaceVariant)
            when (state) {
                GimbalState.Ready -> ReadyControls(viewModel, tracking)
                GimbalState.Searching, GimbalState.Connecting -> LinearProgressIndicator(Modifier.fillMaxWidth())
                else -> Button(viewModel::connectGimbal) { Text(stringResource(R.string.connect)) }
            }
        }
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
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(viewModel::centerGimbal, enabled = !tracking.isOn) { Text(stringResource(R.string.gimbal_center)) }
        OutlinedButton(viewModel::disconnectGimbal) { Text(stringResource(R.string.disconnect)) }
    }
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
