package app.jobersi10.cameracompanion.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.CompanionApplication
import app.jobersi10.cameracompanion.GpsState
import app.jobersi10.cameracompanion.GpsTaggingService
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.core.CameraDevice
import app.jobersi10.cameracompanion.text

/** Every camera has its own switch, because locations may be wanted for one and not for another. */
@Composable
fun GpsSetting(camera: CameraDevice?) {
    val context = LocalContext.current
    val cameras = remember { (context.applicationContext as CompanionApplication).cameras }
    val states by GpsTaggingService.states.collectAsStateWithLifecycle()
    val wanted by cameras.preferences.locationCameras.collectAsStateWithLifecycle(emptySet())
    val pausedAt by cameras.preferences.locationPaused.collectAsStateWithLifecycle(0L)
    val isOn = camera != null && camera.id in wanted
    var wasRefused by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        wasRefused = !GpsTaggingService.hasPermissions(context)
        if (!wasRefused && camera != null) cameras.setLocationTagging(camera, true)
    }

    Row(
        Modifier.fillMaxWidth()
            .toggleable(isOn, enabled = camera != null, role = Role.Switch) { turnOn ->
                if (camera == null) return@toggleable
                if (!turnOn || GpsTaggingService.hasPermissions(context)) cameras.setLocationTagging(camera, turnOn)
                else request.launch(GpsTaggingService.permissions)
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(stringResource(R.string.gps_title), style = MaterialTheme.typography.titleMedium)
            val detail = when {
                camera == null -> R.string.gps_needs_camera
                wasRefused || isOn && !GpsTaggingService.hasPermissions(context) -> R.string.gps_needs_permission
                isOn && states.isEmpty() && pausedAt != 0L -> R.string.gps_paused
                isOn -> (states[camera.id] ?: GpsState.WaitingForCamera).text
                else -> R.string.gps_body
            }
            Text(
                stringResource(detail),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(isOn, onCheckedChange = null, enabled = camera != null)
    }
}
