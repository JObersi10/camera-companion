package app.jobersi10.cameracompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.ButtonLayout
import app.jobersi10.cameracompanion.ButtonPlace
import app.jobersi10.cameracompanion.CameraButton
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.core.CameraStatus
import app.jobersi10.cameracompanion.core.GimbalState
import app.jobersi10.cameracompanion.core.SettingGroup

val CameraButton.icon
    get() = when (this) {
        CameraButton.Follow -> R.drawable.ic_person
        CameraButton.Lock -> R.drawable.ic_lock
        CameraButton.FullScreen -> R.drawable.ic_full_screen
        CameraButton.Monitor -> R.drawable.ic_monitor
        CameraButton.Look -> R.drawable.ic_look
        CameraButton.Takes -> R.drawable.ic_takes
        CameraButton.Shortcuts -> R.drawable.ic_shortcut
        CameraButton.More -> R.drawable.ic_more
        CameraButton.Accessories -> R.drawable.ic_accessories
        CameraButton.Gimbal -> R.drawable.ic_gimbal
        CameraButton.Center -> R.drawable.ic_center
        CameraButton.Phone -> R.drawable.ic_phone_steer
        CameraButton.RecordMove -> R.drawable.ic_movement
        CameraButton.Focus -> R.drawable.ic_focus
        CameraButton.Fit -> R.drawable.ic_scene
    }

/** Short enough to stand below the picture of a button. */
val CameraButton.title
    get() = when (this) {
        CameraButton.Follow -> R.string.gimbal_follow_tile
        CameraButton.Lock -> R.string.button_lock
        CameraButton.FullScreen -> R.string.full_screen
        CameraButton.Monitor -> R.string.monitor
        CameraButton.Look -> R.string.group_look
        CameraButton.Takes -> R.string.takes
        CameraButton.Shortcuts -> R.string.shortcuts
        CameraButton.More -> R.string.more
        CameraButton.Accessories -> R.string.accessories
        CameraButton.Gimbal -> R.string.gimbal_short
        CameraButton.Center -> R.string.gimbal_center
        CameraButton.Phone -> R.string.gimbal_phone_tile
        CameraButton.RecordMove -> R.string.gimbal_record_tile
        CameraButton.Focus -> R.string.group_focus
        CameraButton.Fit -> R.string.picture_fit
    }

/** For screen readers, which have time for the whole name. */
val CameraButton.description
    get() = when (this) {
        CameraButton.Follow -> R.string.follow_start
        CameraButton.Lock -> R.string.lock_screen
        CameraButton.More -> R.string.all_settings
        CameraButton.Center -> R.string.button_center
        else -> title
    }

/** What a button does right now. */
class ButtonUse(val isOn: Boolean = false, val onClick: () -> Unit)

/** What opens over the live view. */
class ButtonSheets(
    val onMonitor: () -> Unit, val onLook: () -> Unit, val onMore: () -> Unit, val onShortcuts: () -> Unit, val onAccessories: () -> Unit, val onGimbal: () -> Unit, val onFocus: () -> Unit,
)

/** Null for a button that has nothing to do at the moment, such as those for a gimbal that is not there. */
@Composable
fun useOf(button: CameraButton, viewModel: CameraViewModel, status: CameraStatus, sheets: ButtonSheets): ButtonUse? {
    val gimbal by viewModel.gimbalState.collectAsStateWithLifecycle()
    val tracking by viewModel.tracking.collectAsStateWithLifecycle()
    val steering by viewModel.phoneSteering.collectAsStateWithLifecycle()
    val since by viewModel.recordsMovementSince.collectAsStateWithLifecycle()
    val movements by viewModel.movements.collectAsStateWithLifecycle()
    val options by viewModel.monitor.collectAsStateWithLifecycle()
    val nextName = stringResource(R.string.movement_name, movements.size + 1)
    val hasGimbal = gimbal == GimbalState.Ready
    return when (button) {
        CameraButton.Follow -> if (hasGimbal || tracking.isOn) ButtonUse(tracking.isOn, viewModel::toggleFollowing) else null
        CameraButton.Lock -> ButtonUse { viewModel.setLocked(true) }
        CameraButton.FullScreen -> ButtonUse { viewModel.setFullScreen(true) }
        CameraButton.Monitor -> ButtonUse(onClick = sheets.onMonitor)
        CameraButton.Look -> if (status.settings.any { it.kind.group == SettingGroup.Look }) ButtonUse(onClick = sheets.onLook) else null
        CameraButton.Takes -> ButtonUse { viewModel.setTakesOpen(true) }
        CameraButton.Shortcuts -> ButtonUse(onClick = sheets.onShortcuts)
        CameraButton.More -> ButtonUse(onClick = sheets.onMore)
        CameraButton.Accessories -> ButtonUse(tracking.isOn, sheets.onAccessories)
        CameraButton.Gimbal -> ButtonUse(onClick = sheets.onGimbal)
        CameraButton.Center -> if (hasGimbal) ButtonUse(onClick = viewModel::centerGimbal) else null
        CameraButton.Phone -> if (hasGimbal) ButtonUse(steering != null) { if (steering != null) viewModel.stopPhoneSteering() else viewModel.steerByPhone() } else null
        CameraButton.RecordMove -> if (hasGimbal) ButtonUse(since != null) { if (since != null) viewModel.stopRecordingMovement() else viewModel.recordMovement(nextName) } else null
        CameraButton.Focus -> ButtonUse(onClick = sheets.onFocus)
        CameraButton.Fit -> ButtonUse(options.isFitted) { viewModel.setMonitor(options.copy(isFitted = !options.isFitted)) }
    }
}

private val ButtonPlace.title
    get() = when (this) {
        ButtonPlace.Top -> R.string.buttons_top
        ButtonPlace.Bar -> R.string.buttons_bar
        ButtonPlace.Side -> R.string.buttons_side
    }

/** Moves, removes and adds the buttons beside the live view. Every change is kept at once. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ButtonsSheet(viewModel: CameraViewModel, onClose: () -> Unit) = Sheet(R.string.buttons_arrange, onClose) {
    val layout by viewModel.buttons.collectAsStateWithLifecycle()
    Quiet(stringResource(R.string.buttons_body))
    ButtonPlace.entries.forEach { place ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(place.title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            val buttons = layout.of(place)
            if (buttons.isEmpty()) Quiet(stringResource(R.string.buttons_none))
            else SoftCard(Modifier.fillMaxWidth()) {
                buttons.forEach { button ->
                    val name = stringResource(button.title)
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Icon(painterResource(button.icon), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Row {
                            IconButton({ viewModel.setButtons(layout.move(button, isLater = false)) }, Modifier.size(44.dp), enabled = layout.canMove(button, isLater = false)) { Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.button_earlier, name)) }
                            IconButton({ viewModel.setButtons(layout.move(button, isLater = true)) }, Modifier.size(44.dp), enabled = layout.canMove(button, isLater = true)) { Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.button_later, name)) }
                            IconButton({ viewModel.setButtons(layout.remove(button)) }, Modifier.size(44.dp), enabled = !button.isNeeded) { Icon(Icons.Default.Close, stringResource(R.string.button_remove, name)) }
                        }
                    }
                }
            }
        }
    }
    if (layout.unused.isNotEmpty()) {
        Text(stringResource(R.string.buttons_add), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        if (!layout.hasRoom) Quiet(stringResource(R.string.buttons_full))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            layout.unused.forEach { button ->
                FilterChip(false, { viewModel.setButtons(layout.add(button)) }, { Text(stringResource(button.title)) }, enabled = layout.hasRoom, leadingIcon = { Icon(painterResource(button.icon), null, Modifier.size(20.dp)) })
            }
        }
    }
    if (layout != ButtonLayout.Standard) QuietButton({ viewModel.setButtons(ButtonLayout.Standard) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.buttons_reset)) }
}
