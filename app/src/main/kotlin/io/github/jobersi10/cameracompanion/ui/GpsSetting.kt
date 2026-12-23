package io.github.jobersi10.cameracompanion.ui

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
import io.github.jobersi10.cameracompanion.CompanionApplication
import io.github.jobersi10.cameracompanion.GpsState
import io.github.jobersi10.cameracompanion.GpsTaggingService
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.text

@Composable
fun GpsSetting() {
    val context = LocalContext.current
    val state by GpsTaggingService.state.collectAsStateWithLifecycle()
    val cameras = remember { (context.applicationContext as CompanionApplication).cameras }
    val lastCamera by cameras.lastCamera.collectAsStateWithLifecycle(null)
    val isWanted by cameras.preferences.isLocationOn.collectAsStateWithLifecycle(false)
    var wasRefused by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        wasRefused = !GpsTaggingService.hasPermissions(context)
        if (!wasRefused) cameras.setLocationTagging(true)
    }
    val isOn = state != GpsState.Off

    Row(
        Modifier.fillMaxWidth()
            .toggleable(isOn, enabled = isOn || lastCamera != null, role = Role.Switch) { turnOn ->
                when {
                    !turnOn -> cameras.setLocationTagging(false)
                    GpsTaggingService.hasPermissions(context) -> cameras.setLocationTagging(true)
                    else -> request.launch(GpsTaggingService.permissions)
                }
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(stringResource(R.string.gps_title), style = MaterialTheme.typography.bodyLarge)
            val detail = when {
                isOn -> state.text
                lastCamera == null -> R.string.gps_needs_camera
                wasRefused || isWanted && !GpsTaggingService.hasPermissions(context) -> R.string.gps_needs_permission
                else -> R.string.gps_body
            }
            Text(
                stringResource(detail),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(isOn, onCheckedChange = null, enabled = isOn || lastCamera != null)
    }
}
