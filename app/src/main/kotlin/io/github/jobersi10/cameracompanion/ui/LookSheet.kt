package io.github.jobersi10.cameracompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.CameraSetting
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import io.github.jobersi10.cameracompanion.core.lookNumbers
import kotlin.math.roundToInt

/** How the camera renders colours: picture profiles for video, and creative looks with their fine tuning. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LookSheet(status: CameraStatus, onChange: (SettingKind, SettingOption) -> Unit, onClose: () -> Unit) =
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val settings = status.settings.associateBy { it.kind }
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.group_look), style = MaterialTheme.typography.titleLarge)
            listOf(SettingKind.PictureProfile, SettingKind.CreativeLook).mapNotNull(settings::get).forEach { setting ->
                Text(stringResource(setting.kind.title), style = MaterialTheme.typography.titleMedium)
                OptionGrid(setting, setting.options.ifEmpty { listOf(setting.current) }) { onChange(setting.kind, it) }
                if (setting.options.isEmpty()) Hint(likelyLockReason(setting.kind, status))
            }
            val numbers = lookNumbers.mapNotNull(settings::get).filter { it.options.size > 1 }
            if (numbers.isNotEmpty()) Hint(R.string.look_pick_first)
            numbers.forEach { setting -> LookSlider(setting) { onChange(setting.kind, it) } }
        }
    }

@Composable
private fun Hint(text: Int) =
    Text(stringResource(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Sends the value once the finger lifts, so that the camera is not flooded on the way there. */
@Composable
private fun LookSlider(setting: CameraSetting, onPick: (SettingOption) -> Unit) {
    val options = setting.options
    val current = options.indexOfFirst { it.value == setting.current.value }.coerceAtLeast(0)
    var place by remember(setting.current.value) { mutableFloatStateOf(current.toFloat()) }
    // Read anew each time, because the finger may lift before the page is drawn again.
    fun chosen() = options[place.roundToInt().coerceIn(options.indices)]
    val shown = chosen()
    val title = stringResource(setting.kind.title)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.width(112.dp), style = MaterialTheme.typography.bodyMedium)
        Slider(
            place, { place = it },
            Modifier.weight(1f).semantics {
                contentDescription = title
                stateDescription = shown.label
            },
            valueRange = 0f..options.lastIndex.toFloat(), steps = (options.size - 2).coerceAtLeast(0),
            onValueChangeFinished = { chosen().let { if (it.value != setting.current.value) onPick(it) } },
        )
        Text(shown.label, Modifier.width(40.dp), textAlign = TextAlign.End, fontWeight = FontWeight.SemiBold)
    }
}
