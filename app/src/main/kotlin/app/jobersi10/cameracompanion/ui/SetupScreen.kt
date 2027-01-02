package app.jobersi10.cameracompanion.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.LutFile
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.blackmagic.isBlackmagic
import app.jobersi10.cameracompanion.core.CameraDevice
import app.jobersi10.cameracompanion.core.CameraSetting
import app.jobersi10.cameracompanion.core.LutSlot
import app.jobersi10.cameracompanion.core.SettingOption
import app.jobersi10.cameracompanion.core.WifiBand
import app.jobersi10.cameracompanion.gopro.isGoPro

/** The name is only needed to tell several cameras apart. */
@Composable
fun setupTitle(camera: CameraDevice?) =
    if (camera == null) stringResource(R.string.setup_title) else stringResource(R.string.setup_title_named, camera.name)

/** Everything that is set in the camera once, and rarely again. Shows only what the chosen camera can do. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(viewModel: SetupViewModel, onSupport: () -> Unit = {}, onClose: () -> Unit) {
    var areLutsOpen by remember { mutableStateOf(false) }
    if (areLutsOpen) return LutScreen(viewModel) { areLutsOpen = false }
    val camera by viewModel.camera.collectAsStateWithLifecycle()
    val cameras by viewModel.cameras.collectAsStateWithLifecycle()
    val name = camera?.name
    BackHandler(onBack = onClose)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(setupTitle(camera.takeIf { cameras.size > 1 })) },
                navigationIcon = { IconButton(onClose) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) } },
            )
        },
    ) { insets ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(insets).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val deviceSettings by viewModel.deviceSettings.collectAsStateWithLifecycle()
            if (camera?.isBlackmagic == true) {
                Text(stringResource(R.string.setup_blackmagic), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            if (camera?.isGoPro == true) {
                val settings = deviceSettings
                Text(
                    stringResource(if (settings == null) R.string.setup_gopro_connect else R.string.setup_gopro_body, name.orEmpty()),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ClockCard(viewModel, isEnabled = settings != null)
                settings?.forEach { setting -> DeviceCard(setting) { viewModel.change(setting.kind, it) } }
                return@Column
            }
            Text(
                if (name == null) stringResource(R.string.gps_needs_camera) else stringResource(R.string.setup_body, name),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ClockCard(viewModel, isEnabled = name != null)
            BandCard(viewModel, camera?.id)
            NetworkCard(viewModel, isEnabled = name != null)
            Card(R.drawable.ic_lut, R.string.lut_title, R.string.lut_body) {
                FilledTonalButton({ areLutsOpen = true }) { Text(stringResource(R.string.lut_open)) }
            }
            SoftCard { GpsSetting(camera) }
            QuietButton(onSupport, Modifier.fillMaxWidth()) { Text(stringResource(R.string.support_title)) }
        }
    }
}

@Composable
private fun Card(icon: Int, title: Int, body: Int, content: @Composable () -> Unit) = SoftCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        }
        Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

@Composable
private fun DeviceCard(setting: CameraSetting, onPick: (SettingOption) -> Unit) = SoftCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(setting.kind.title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        OptionGrid(setting, setting.options.ifEmpty { listOf(setting.current) }, onPick)
    }
}

@Composable
private fun TaskMessage(state: TaskState) {
    if (state.isRunning) LinearProgressIndicator(Modifier.fillMaxWidth())
    val message = state.message ?: return
    Text(
        stringResource(message), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = if (state.isProblem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun ClockCard(viewModel: SetupViewModel, isEnabled: Boolean) = Card(R.drawable.ic_clock, R.string.clock_title, R.string.clock_body) {
    val state by viewModel.clock.collectAsStateWithLifecycle()
    val isAutomatic by viewModel.isClockSyncOn.collectAsStateWithLifecycle()
    Row(
        Modifier.fillMaxWidth().toggleable(isAutomatic, role = Role.Switch, onValueChange = viewModel::setClockSync),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.clock_automatic), Modifier.weight(1f).padding(end = 16.dp))
        Switch(isAutomatic, onCheckedChange = null)
    }
    FilledTonalButton(viewModel::setClock, enabled = isEnabled && !state.isRunning) { Text(stringResource(R.string.clock_now)) }
    TaskMessage(state)
}

@Composable
private fun BandCard(viewModel: SetupViewModel, cameraId: String?) = Card(R.drawable.ic_wifi, R.string.band_title, R.string.band_body) {
    val bands by viewModel.bands.collectAsStateWithLifecycle()
    val state by viewModel.band.collectAsStateWithLifecycle()
    val known = bands
    LaunchedEffect(cameraId) { if (cameraId != null) viewModel.loadBands(isAsked = false) }
    if (known == null) {
        FilledTonalButton({ viewModel.loadBands() }, enabled = cameraId != null && !state.isRunning) { Text(stringResource(R.string.band_check)) }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WifiBand.entries.forEach { band ->
                FilterChip(
                    selected = known.current == band,
                    onClick = { if (known.current != band) viewModel.setBand(band) },
                    enabled = band in known.available && !state.isRunning,
                    label = { Text(stringResource(if (band == WifiBand.Ghz24) R.string.band_24 else R.string.band_5)) },
                )
            }
        }
    }
    TaskMessage(state)
}

@Composable
private fun NetworkCard(viewModel: SetupViewModel, isEnabled: Boolean) =
    Card(R.drawable.ic_wifi, R.string.network_title, R.string.network_body) {
        val state by viewModel.network.collectAsStateWithLifecycle()
        var isAsking by remember { mutableStateOf(false) }
        if (isAsking) {
            NetworkFields(onClose = { isAsking = false }) { name, password ->
                isAsking = false
                viewModel.addNetwork(name, password)
            }
        } else {
            FilledTonalButton({ viewModel.clearNetworkMessage(); isAsking = true }, enabled = isEnabled && !state.isRunning) {
                Text(stringResource(R.string.network_add))
            }
        }
        TaskMessage(state)
    }

@Composable
private fun NetworkFields(onClose: () -> Unit, onAdd: (name: String, password: String) -> Unit) {
    val context = LocalContext.current
    // Deliberately not saved across restarts, so that the password never reaches the phone's storage.
    var name by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val isValid = name.encodeToByteArray().size in 1..32 && (password.isEmpty() || password.length in 8..63)
    TextField(
        name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.network_name)) }, singleLine = true,
    )
    var problem by remember { mutableStateOf<Int?>(null) }
    val fillIn = {
        val own = currentNetworkName(context)
        if (own != null) name = own
        problem = if (own == null) R.string.network_own_unknown else null
    }
    val askForLocation = rememberLauncherForActivityResult(RequestMultiplePermissions()) { granted ->
        if (granted[Manifest.permission.ACCESS_FINE_LOCATION] == true) fillIn() else problem = R.string.network_own_refused
    }
    QuietButton({
        val isAllowed = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (isAllowed) fillIn()
        else askForLocation.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
    }) { Text(stringResource(R.string.network_use_own)) }
    Text(
        stringResource(problem ?: R.string.network_own_hint), style = MaterialTheme.typography.bodySmall,
        color = if (problem == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
    )
    TextField(
        password, { password = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.network_password)) },
        singleLine = true, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
    Text(
        stringResource(R.string.network_password_hint),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton({ onAdd(name, password) }, enabled = isValid) { Text(stringResource(R.string.network_send)) }
        QuietButton(onClose) { Text(stringResource(R.string.cancel)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LutScreen(viewModel: SetupViewModel, onClose: () -> Unit) {
    val files by viewModel.luts.collectAsStateWithLifecycle()
    val onCamera by viewModel.cameraLuts.collectAsStateWithLifecycle()
    val isConnected by viewModel.isConnected.collectAsStateWithLifecycle()
    val state by viewModel.lut.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(OpenDocument()) { if (it != null) viewModel.addLut(it) }
    var sending by remember { mutableStateOf<LutFile?>(null) }
    val canSend = onCamera?.canImport == true
    BackHandler(onBack = onClose)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.lut_title)) },
                navigationIcon = { IconButton(onClose) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) } },
                // Android does not know .cube files, so filtering would hide them.
                actions = { QuietButton({ picker.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.lut_add)) } },
            )
        },
    ) { insets ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(insets).padding(vertical = 8.dp),
        ) {
            Column(Modifier.padding(horizontal = 16.dp)) { TaskMessage(state) }
            Heading(R.string.lut_on_phone)
            if (files.isEmpty()) Note(R.string.lut_empty)
            files.forEach { file ->
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(file.name)
                        file.gridSize?.let {
                            Text(stringResource(R.string.lut_grid, it), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    QuietButton({ sending = file }, enabled = canSend && !state.isRunning) { Text(stringResource(R.string.lut_send)) }
                    IconButton({ viewModel.deleteLut(file) }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) }
                }
            }
            Heading(R.string.lut_on_camera)
            val luts = onCamera
            when {
                !isConnected -> Note(R.string.lut_connect)
                luts == null -> Note(R.string.lut_unsupported)
                else -> luts.slots.filter { it.name != null || it.value != null }.ifEmpty { null }?.forEach { slot ->
                    val isCurrent = slot.value != null && slot.value == luts.current
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = luts.canSelect && slot.value != null) { viewModel.selectLut(slot) }
                            .padding(16.dp, 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(slot.title(), Modifier.weight(1f))
                        if (isCurrent) Icon(Icons.Default.Check, stringResource(R.string.lut_in_use), tint = MaterialTheme.colorScheme.primary)
                    }
                } ?: Note(R.string.lut_none_on_camera)
            }
        }
    }
    LaunchedEffect(canSend) { if (!canSend) sending = null }
    sending?.let { file ->
        AlertDialog(
            onDismissRequest = { sending = null },
            title = { Text(stringResource(R.string.lut_pick_slot)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.lut_replaces), style = MaterialTheme.typography.bodySmall)
                    onCamera?.slots.orEmpty().filter { it.isUser }.forEach { slot ->
                        Text(
                            slot.title(),
                            Modifier.fillMaxWidth().clickable {
                                sending = null
                                viewModel.sendLut(file, slot.index)
                            }.padding(vertical = 14.dp),
                        )
                    }
                }
            },
            confirmButton = { QuietButton({ sending = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun LutSlot.title(): String {
    val place = stringResource(if (isUser) R.string.lut_user_slot else R.string.lut_preset_slot, index)
    return if (name == null) place else "$place · $name"
}

@Composable
private fun Heading(text: Int) = Text(
    stringResource(text), Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp).semantics { heading() },
    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
)

@Composable
private fun Note(text: Int) = Text(
    stringResource(text), Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** Android tells apps the name of the current network if they may use the location, but never its password. */
@Suppress("DEPRECATION")
private fun currentNetworkName(context: Context): String? {
    if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
    val name = context.getSystemService(WifiManager::class.java)?.connectionInfo?.ssid ?: return null
    return name.removeSurrounding("\"").takeIf { it.isNotEmpty() && it != WifiManager.UNKNOWN_SSID && !it.startsWith("DIRECT-") }
}
