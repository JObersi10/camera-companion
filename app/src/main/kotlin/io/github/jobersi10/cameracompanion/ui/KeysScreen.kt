package io.github.jobersi10.cameracompanion.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jobersi10.cameracompanion.MainActivity
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.RemoteAction
import io.github.jobersi10.cameracompanion.RemoteKeys
import io.github.jobersi10.cameracompanion.keyName

/** Where the buttons of controllers and pedals get their meaning. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeysScreen(viewModel: CameraViewModel, onClose: () -> Unit) {
    val keys by viewModel.remoteKeys.collectAsStateWithLifecycle()
    var chosen by remember { mutableStateOf<Int?>(null) }
    val activity = LocalActivity.current as? MainActivity
    DisposableEffect(activity) {
        activity?.keyListener = { key -> chosen = key; true }
        onDispose { activity?.keyListener = null }
    }
    BackHandler(onBack = onClose)
    Scaffold(
        topBar = {
            TopAppBar(
                { Text(stringResource(R.string.settings_keys)) },
                navigationIcon = { IconButton(onClose) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) } },
            )
        },
    ) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            SecondaryTabRow(keys.current) {
                RemoteKeys.titles.forEachIndexed { index, title -> Tab(index == keys.current, { viewModel.setRemoteKeys(keys.copy(current = index)) }, text = { Text(stringResource(title)) }) }
            }
            LazyColumn {
                item { Text(stringResource(R.string.keys_hint), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium) }
                if (keys.keys.isEmpty()) item { Text(stringResource(R.string.keys_none), Modifier.fillMaxWidth().padding(32.dp), textAlign = TextAlign.Center) }
                items(keys.keys.entries.sortedBy { it.value.ordinal }, key = { it.key }) { (key, action) ->
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { chosen = key }.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(keyName(key), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(action.title), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
                item { QuietButton({ viewModel.setRemoteKeys(RemoteKeys.usual.copy(current = keys.current)) }, Modifier.padding(16.dp)) { Text(stringResource(R.string.keys_reset)) } }
            }
        }
    }
    chosen?.let { key ->
        fun assign(action: RemoteAction?) {
            viewModel.setRemoteKeys(keys.with(key, action))
            chosen = null
        }
        AlertDialog(
            { chosen = null }, { QuietButton({ chosen = null }) { Text(stringResource(R.string.cancel)) } },
            dismissButton = { if (key in keys.keys) QuietButton({ assign(null) }) { Text(stringResource(R.string.keys_remove)) } },
            title = { Text(stringResource(R.string.keys_choose, keyName(key))) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    RemoteAction.entries.forEach { action ->
                        Text(
                            stringResource(action.title), Modifier.fillMaxWidth().clickable(role = Role.Button) { assign(action) }.padding(vertical = 12.dp),
                            color = if (keys.keys[key] == action) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            },
        )
    }
}
