package io.github.jobersi10.cameracompanion.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.core.SettingKind

private enum class Support { Yes, Locked, No }

private data class Entry(val title: Int, val support: Support, val reason: Int? = null)

/** A checklist of what the connected camera offers at the moment. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupportScreen(connection: ConnectionState, status: CameraStatus, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val capabilities = (connection as? ConnectionState.Connected)?.capabilities
    val entries = if (capabilities == null) emptyList() else buildList {
        fun add(title: Int, isOffered: Boolean) = add(Entry(title, if (isOffered) Support.Yes else Support.No))
        add(R.string.support_capture, capabilities.canCapture)
        add(R.string.live_view, capabilities.canLiveView)
        add(R.string.support_record, capabilities.canRecord)
        add(R.string.support_touch, status.canTouchFocus)
        add(R.string.support_import, capabilities.canImport)
        add(R.string.support_delete, capabilities.canDelete)
        add(R.string.support_lut_import, status.luts?.canImport == true)
        add(R.string.support_lut_select, status.luts?.canSelect == true)
        SettingKind.entries.forEach { kind ->
            val setting = status.settings.firstOrNull { it.kind == kind }
            // On other cameras, a cross for these would only confuse.
            if (setting == null && kind.isActionCamera) return@forEach
            val support = if (setting == null) Support.No else if (setting.options.isEmpty()) Support.Locked else Support.Yes
            add(Entry(kind.title, support, if (support == Support.Locked) likelyLockReason(kind, status) else null))
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.support_title)) },
                navigationIcon = { IconButton(onClose) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) } },
            )
        },
    ) { insets ->
        LazyColumn(contentPadding = PaddingValues(top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding() + 16.dp)) {
            item {
                Text(
                    stringResource(if (capabilities == null) R.string.support_connect else R.string.support_body),
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(entries) { (title, support, reason) ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
                ) {
                    val colors = MaterialTheme.colorScheme
                    when (support) {
                        Support.Yes -> Icon(Icons.Default.Check, stringResource(R.string.support_yes), tint = colors.primary)
                        Support.Locked -> Icon(painterResource(R.drawable.ic_lock), stringResource(R.string.unavailable), tint = colors.outline)
                        Support.No -> Icon(Icons.Default.Close, stringResource(R.string.support_no), tint = colors.error)
                    }
                    Column {
                        Text(stringResource(title))
                        if (reason != null) Text(
                            stringResource(reason), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
