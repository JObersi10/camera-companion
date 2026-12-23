package io.github.jobersi10.cameracompanion.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.CameraDevice
import io.github.jobersi10.cameracompanion.core.CameraFailure

private val bluetoothPermissions = listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)

private fun Context.hasBluetoothPermissions() =
    bluetoothPermissions.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CamerasScreen(viewModel: CameraViewModel) {
    val context = LocalContext.current
    var isAllowed by remember { mutableStateOf(context.hasBluetoothPermissions()) }
    // The user may change the permission in system settings and come back.
    LifecycleResumeEffect(Unit) {
        isAllowed = context.hasBluetoothPermissions()
        onPauseOrDispose { }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(title = { Text(stringResource(R.string.cameras_title)) }, scrollBehavior = scrollBehavior)
        },
    ) { insets ->
        if (isAllowed) {
            CameraList(viewModel, insets)
        } else {
            CenteredList(insets) {
                item { PermissionCard(onChanged = { isAllowed = context.hasBluetoothPermissions() }) }
            }
        }
    }
}

@Composable
private fun CameraList(viewModel: CameraViewModel, insets: PaddingValues) {
    val last by viewModel.lastCamera.collectAsStateWithLifecycle()
    val search by viewModel.search.collectAsStateWithLifecycle()
    val nearby = search.cameras.filter { it.id != last?.id }

    CenteredList(insets) {
        last?.let { device ->
            item { SectionTitle(stringResource(R.string.last_camera)) }
            item(key = device.id) { CameraCard(device, isProminent = true, isNearby = search.cameras.any { it.id == device.id }) { viewModel.connect(device) } }
        }
        item { SectionTitle(stringResource(R.string.nearby)) }
        items(nearby, key = { it.id }) { device ->
            CameraCard(device, isProminent = false, isNearby = true) { viewModel.connect(device) }
        }
        item {
            val failure = search.failure
            if (failure == null) SearchingRow() else SearchFailure(failure, viewModel::searchAgain)
        }
    }
}

@Composable
private fun CenteredList(
    insets: PaddingValues,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = insets.calculateTopPadding() + 8.dp, bottom = insets.calculateBottomPadding() + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

private val cardModifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()

@Composable
private fun SectionTitle(text: String) = Text(
    text,
    modifier = cardModifier.padding(top = 8.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium,
    color = MaterialTheme.colorScheme.primary,
)

@Composable
private fun CameraCard(device: CameraDevice, isProminent: Boolean, isNearby: Boolean, onConnect: () -> Unit) {
    val canConnect = device.isPaired || device.isReadyToPair
    val colors = if (isProminent) {
        CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    } else {
        CardDefaults.cardColors()
    }
    Card(modifier = cardModifier, colors = colors) {
        Row(
            Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_camera), contentDescription = null)
            Column(Modifier.weight(1f)) {
                Text(device.name, style = MaterialTheme.typography.titleMedium)
                val status = if (device.isReadyToPair) R.string.ready_to_pair else R.string.not_ready_to_pair
                if (device.isPaired) {
                    StatusLine(stringResource(if (isNearby) R.string.status_nearby else R.string.status_not_seen), isNearby)
                } else {
                    Text(stringResource(status), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (isProminent) {
                Button(onConnect) { Text(stringResource(R.string.connect)) }
            } else {
                FilledTonalButton(onConnect, enabled = canConnect) { Text(stringResource(R.string.connect)) }
            }
        }
    }
}

@Composable
private fun SearchingRow() = Row(
    cardModifier.padding(vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
    Column {
        Text(stringResource(R.string.searching), style = MaterialTheme.typography.bodyLarge)
        Text(
            stringResource(R.string.search_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SearchFailure(failure: CameraFailure, onRetry: () -> Unit) {
    val enableBluetooth = rememberLauncherForActivityResult(StartActivityForResult()) { onRetry() }
    val isBluetoothOff = failure == CameraFailure.BluetoothOff
    MessageCard(
        title = null,
        body = stringResource(failure.text),
        action = stringResource(if (isBluetoothOff) R.string.bluetooth_turn_on else R.string.try_again),
        onAction = {
            if (isBluetoothOff) enableBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) else onRetry()
        },
    )
}

@Composable
private fun PermissionCard(onChanged: () -> Unit) {
    val activity = LocalActivity.current
    var isBlocked by rememberSaveable { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(RequestMultiplePermissions()) { granted ->
        // After a permanent refusal Android stops showing the dialog, so offer settings instead.
        isBlocked = bluetoothPermissions.any { granted[it] == false } &&
            bluetoothPermissions.none { activity?.shouldShowRequestPermissionRationale(it) == true }
        onChanged()
    }
    MessageCard(
        title = stringResource(R.string.permission_title),
        body = stringResource(R.string.permission_body),
        action = stringResource(if (isBlocked) R.string.open_settings else R.string.permission_allow),
        onAction = {
            if (isBlocked) {
                activity?.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${activity.packageName}".toUri()),
                )
            } else {
                val notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    listOf(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    emptyList()
                }
                request.launch((bluetoothPermissions + notifications).toTypedArray())
            }
        },
    )
}

@Composable
private fun MessageCard(title: String?, body: String, action: String, onAction: () -> Unit) {
    OutlinedCard(cardModifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium)
            FilledTonalButton(onAction, Modifier.align(Alignment.End)) { Text(action) }
        }
    }
}
