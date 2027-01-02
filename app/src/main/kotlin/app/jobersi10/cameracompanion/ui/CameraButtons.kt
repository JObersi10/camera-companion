package app.jobersi10.cameracompanion.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.core.CameraStatus
import app.jobersi10.cameracompanion.core.GimbalState
import app.jobersi10.cameracompanion.core.SettingGroup

/** The buttons beside the live view, except for the camera's settings and the shutter. */
enum class CameraButton {
    Follow, Lock, FullScreen, Monitor, Look, Takes, Shortcuts, More, Accessories;

    companion object {
        val AbovePicture = listOf(Follow, Lock, FullScreen)
        val BelowSettings = listOf(Monitor, Look, Takes, Shortcuts, More)
    }
}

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
    }

/** For screen readers, which have time for the whole name. */
val CameraButton.description
    get() = when (this) {
        CameraButton.Follow -> R.string.follow_start
        CameraButton.Lock -> R.string.lock_screen
        CameraButton.More -> R.string.all_settings
        else -> title
    }

/** What a button does right now. */
class ButtonUse(val isOn: Boolean = false, val onClick: () -> Unit)

/** What opens over the live view. */
class ButtonSheets(
    val onMonitor: () -> Unit, val onLook: () -> Unit, val onMore: () -> Unit, val onShortcuts: () -> Unit, val onAccessories: () -> Unit,
)

/** Null for a button that has nothing to do at the moment, such as those for a gimbal that is not there. */
@Composable
fun useOf(button: CameraButton, viewModel: CameraViewModel, status: CameraStatus, sheets: ButtonSheets): ButtonUse? {
    val gimbal by viewModel.gimbalState.collectAsStateWithLifecycle()
    val tracking by viewModel.tracking.collectAsStateWithLifecycle()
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
    }
}
