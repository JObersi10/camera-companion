package app.jobersi10.cameracompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.core.GimbalAxis

/** What can stand beside the stick. Four of them do at a time. */
enum class GimbalTile(val title: Int, val icon: Int) {
    Phone(R.string.gimbal_phone_tile, R.drawable.ic_phone_steer), Center(R.string.gimbal_center, R.drawable.ic_center),
    Push(R.string.gimbal_push, R.drawable.ic_tap), Sleep(R.string.gimbal_sleep, R.drawable.ic_pause),
    Follow(R.string.gimbal_tab_follow, R.drawable.ic_person), Record(R.string.gimbal_record_tile, R.drawable.ic_movement);

    companion object {
        val STANDARD = listOf(Phone, Center, Push, Sleep)

        /** Whatever this version does not know, or is there twice, gives way to the usual ones. */
        fun of(names: String?): List<GimbalTile> {
            val known = names.orEmpty().split(' ').mapNotNull { name -> entries.find { it.name == name } }.distinct()
            return (known + STANDARD.filter { it !in known }).take(STANDARD.size)
        }
    }
}

/** Opened by holding a finger on a button beside the stick: how it works, and what could be there instead. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TileSheet(viewModel: CameraViewModel, tile: GimbalTile, onClose: () -> Unit) = Sheet(tile.title, onClose) {
    when (tile) {
        GimbalTile.Phone -> {
            val strength by viewModel.phoneStrength.collectAsStateWithLifecycle()
            val leans by viewModel.phoneLeans.collectAsStateWithLifecycle()
            Group(R.string.tile_phone_strength) {
                Segments(STRENGTHS.map { if (it == 0.5f) "½×" else "${it.toInt()}×" }, STRENGTHS.indexOf(strength)) { viewModel.setPhoneStrength(STRENGTHS[it]) }
            }
            Toggle(R.string.phone_steer_lean, R.string.tile_phone_lean_body, leans, viewModel::setPhoneLeans)
        }
        GimbalTile.Center -> Group(R.string.tile_center_one) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((axis, name) in listOf(GimbalAxis.Pan to R.string.gimbal_pan, GimbalAxis.Tilt to R.string.gimbal_tilt, GimbalAxis.Roll to R.string.gimbal_lean))
                    QuietButton({ viewModel.centerAxis(axis); onClose() }, Modifier.weight(1f)) { Text(stringResource(name)) }
            }
        }
        else -> Unit
    }
    Group(R.string.tile_replace) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GimbalTile.entries.filter { it != tile }.forEach {
                FilterChip(false, { viewModel.replaceTile(tile, it); onClose() }, { Text(stringResource(it.title)) }, leadingIcon = { Icon(painterResource(it.icon), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary) })
            }
        }
    }
}
