package app.jobersi10.cameracompanion.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.GpsState
import app.jobersi10.cameracompanion.GpsTaggingService
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.UpdateState
import app.jobersi10.cameracompanion.blackmagic.isBlackmagic
import app.jobersi10.cameracompanion.core.CameraDevice
import app.jobersi10.cameracompanion.core.CameraFailure
import app.jobersi10.cameracompanion.core.ConnectionState
import app.jobersi10.cameracompanion.core.GimbalState
import app.jobersi10.cameracompanion.gopro.isGoPro
import app.jobersi10.cameracompanion.internet
import app.jobersi10.cameracompanion.link.bluetoothPermissions
import app.jobersi10.cameracompanion.link.hasBluetoothPermissions
import app.jobersi10.cameracompanion.media.PhotoDecoder
import app.jobersi10.cameracompanion.modelPicture
import app.jobersi10.cameracompanion.ownPicture
import app.jobersi10.cameracompanion.sony.isUsb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CamerasScreen(viewModel: CameraViewModel, connection: ConnectionState, onSetup: (CameraDevice) -> Unit, onOpen: () -> Unit) {
    val context = LocalContext.current
    var isAllowed by remember { mutableStateOf(context.hasBluetoothPermissions()) }
    // The user may change the permission in system settings and come back.
    LifecycleResumeEffect(Unit) {
        isAllowed = context.hasBluetoothPermissions()
        onPauseOrDispose { }
    }

    var isAddOpen by rememberSaveable { mutableStateOf(false) }
    if (isAddOpen) return Box(Modifier.arriving("add")) { AddCameraScreen { isAddOpen = false } }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(title = { Text(stringResource(R.string.cameras_title)) }, actions = {
                IconButton({ viewModel.setTakesOpen(true) }) { Icon(painterResource(R.drawable.ic_takes), stringResource(R.string.takes)) }
            }, scrollBehavior = scrollBehavior)
        },
    ) { insets ->
        if (isAllowed) {
            CameraList(viewModel, connection, onOpen, onSetup, { isAddOpen = true }, insets)
        } else {
            CenteredList(insets) {
                item { PermissionCard(onChanged = { isAllowed = context.hasBluetoothPermissions() }) }
            }
        }
    }
}

/** Brands that are not as well tested as Sony say so. */
private val CameraDevice.note
    get() = when {
        isUsb -> R.string.usb_note
        isGoPro -> R.string.gopro_beta
        isBlackmagic -> R.string.blackmagic_beta
        else -> null
    }

/** What the user needs to know about a camera. The words never contradict each other. */
private enum class CameraPresence(val text: Int) {
    Connected(R.string.connected), Reconnecting(R.string.status_reconnecting),
    Nearby(R.string.status_nearby), Offline(R.string.status_offline)
}

@Composable
private fun CameraList(viewModel: CameraViewModel, connection: ConnectionState, onOpen: () -> Unit, onSetup: (CameraDevice) -> Unit, onAdd: () -> Unit, insets: PaddingValues) {
    val last by viewModel.lastCamera.collectAsStateWithLifecycle()
    val search by viewModel.search.collectAsStateWithLifecycle()
    val sending by viewModel.sendingCamera.collectAsStateWithLifecycle()
    val active = when (connection) {
        is ConnectionState.Connected -> connection.device
        is ConnectionState.Reconnecting -> connection.device
        else -> null
    }
    val models by viewModel.models.collectAsStateWithLifecycle()
    val main = active ?: last
    val nearby = search.cameras.filter { it.id != main?.id }

    val update by viewModel.update.collectAsStateWithLifecycle()
    val links = LocalUriHandler.current
    CenteredList(insets) {
        if (update is UpdateState.Available || update is UpdateState.Beta) {
            item {
                val (title, page) = update.news ?: return@item
                Card(cardModifier, shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        if (update.hasOtherKey) Text(stringResource(R.string.update_other_key), style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button({ links.openUri(page) }) { Text(stringResource(R.string.update_open)) }
                            QuietButton(viewModel::dismissUpdate) { Text(stringResource(R.string.update_later)) }
                        }
                    }
                }
            }
        }
        main?.let { device ->
            val presence = when {
                connection is ConnectionState.Connected -> CameraPresence.Connected
                active != null -> CameraPresence.Reconnecting
                search.cameras.any { it.id == device.id } -> CameraPresence.Nearby
                else -> CameraPresence.Offline
            }
            item { SectionTitle(stringResource(if (active == null) R.string.last_camera else R.string.your_camera)) }
            item(key = device.id) {
                CameraMenu(device, onSetup, viewModel::forget) {
                    MainCamera(
                        device, presence, models[device.id] ?: device.name, wantsToSend = active == null && sending?.id == device.id,
                        onConnect = { viewModel.connect(device) }, onDisconnect = viewModel::disconnect, onOpen = onOpen,
                    )
                }
            }
        }
        item { SectionTitle(stringResource(if (main == null) R.string.nearby else R.string.other_cameras)) }
        // One camera at a time, so the others wait until this one is disconnected.
        items(nearby, key = { it.id }) { device ->
            val card = @Composable {
                CameraCard(device, canConnect = active == null && (device.isPaired || device.isReadyToPair)) { viewModel.connect(device) }
            }
            if (device.isPaired) CameraMenu(device, onSetup, viewModel::forget, card) else card()
        }
        item {
            val failure = search.failure
            if (failure == null) SearchingRow() else SearchFailure(failure, viewModel::searchAgain)
        }
        item { FilledTonalButton(onAdd, cardModifier) { Text(stringResource(R.string.camera_add)) } }
        item { SectionTitle(stringResource(R.string.accessories)) }
        item { GimbalCard(viewModel) }
    }
}

/** A gimbal can be paired before the camera, and stays connected when a camera comes or goes. */
@Composable
private fun GimbalCard(viewModel: CameraViewModel) {
    val state by viewModel.gimbalState.collectAsStateWithLifecycle()
    val tracking by viewModel.tracking.collectAsStateWithLifecycle()
    var isOpen by remember { mutableStateOf(false) }
    Card({ isOpen = true }, cardModifier, shape = RoundedCornerShape(24.dp)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_gimbal), null)
            Column {
                Text(stringResource(R.string.gimbal), style = MaterialTheme.typography.titleMedium)
                val isReady = state == GimbalState.Ready
                if (isReady) StatusLine(stringResource(R.string.connected), isGood = true)
                else Text(stringResource(R.string.gimbal_pair_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (isOpen) GimbalSheet(viewModel, tracking) { isOpen = false }
}

/** Holding a finger on a camera shows what can be done with it. */
@Composable
private fun CameraMenu(device: CameraDevice, onSetup: (CameraDevice) -> Unit, onForget: (CameraDevice) -> Unit, content: @Composable () -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    var asksToForget by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val label = stringResource(R.string.camera_menu)
    Box(
        cardModifier.combinedClickable(
            interactionSource = null, indication = null, onLongClickLabel = label,
            onLongClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                isOpen = true
            },
        ) { },
    ) {
        content()
        DropdownMenu(isOpen, { isOpen = false }) {
            if (!device.isBlackmagic && !device.isUsb) DropdownMenuItem({ Text(setupTitle(null)) }, { isOpen = false; onSetup(device) })
            DropdownMenuItem({ Text(stringResource(R.string.camera_forget)) }, { isOpen = false; asksToForget = true })
        }
    }
    if (asksToForget) AlertDialog(
        onDismissRequest = { asksToForget = false },
        title = { Text(stringResource(R.string.camera_forget_title, device.name)) },
        text = { Text(stringResource(R.string.camera_forget_body)) },
        confirmButton = { Button({ asksToForget = false; onForget(device) }) { Text(stringResource(R.string.camera_forget)) } },
        dismissButton = { QuietButton({ asksToForget = false }) { Text(stringResource(R.string.cancel)) } },
    )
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
private fun MainCamera(
    device: CameraDevice, presence: CameraPresence, model: String, wantsToSend: Boolean, onConnect: () -> Unit, onDisconnect: () -> Unit, onOpen: () -> Unit,
) {
    val isActive = presence == CameraPresence.Connected || presence == CameraPresence.Reconnecting
    Card(
        cardModifier, shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                CameraPicture(device, model)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(device.name, style = MaterialTheme.typography.headlineSmall)
                    StatusLine(stringResource(presence.text), isGood = presence == CameraPresence.Connected || presence == CameraPresence.Nearby)
                    device.note?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) } ?: LocationLine(device.id)
                    BatteryLine(device.id)
                    // Always here, also when the question does not pop up any more.
                    if (wantsToSend) Text(stringResource(R.string.sending_connect), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (isActive) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onOpen, Modifier.weight(1f)) { Text(stringResource(R.string.open_camera)) }
                    FilledTonalButton(onDisconnect, Modifier.weight(1f)) { Text(stringResource(R.string.disconnect)) }
                }
            } else {
                Button(onConnect, Modifier.fillMaxWidth()) { Text(stringResource(R.string.connect)) }
            }
        }
    }
}

/** Known without the camera's Wi-Fi, as long as the location is sent over Bluetooth. */
@Composable
private fun BatteryLine(cameraId: String) {
    val batteries by GpsTaggingService.batteries.collectAsStateWithLifecycle()
    val percent = batteries[cameraId] ?: return
    val color = if (percent <= 15) MaterialTheme.colorScheme.error else LocalContentColor.current
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_battery), null, Modifier.size(16.dp), tint = color)
        Text(stringResource(R.string.battery_camera, percent), color = color, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Says whether photos get a place, which works without being connected here. */
@Composable
private fun LocationLine(cameraId: String) {
    val states by GpsTaggingService.states.collectAsStateWithLifecycle()
    val text = when (states[cameraId] ?: GpsState.Off) {
        GpsState.Off -> R.string.location_off
        GpsState.WaitingForCamera -> R.string.location_waiting
        GpsState.WaitingForPosition -> R.string.gps_searching
        GpsState.Sending -> R.string.location_working
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_location), null, Modifier.size(16.dp))
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
    }
}

/** A photo that the user picked, else the picture of this model, else a drawing of a camera. */
@Composable
private fun CameraPicture(device: CameraDevice, model: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val file = remember(device.id) { ownPicture(context, device) }
    var changes by remember { mutableIntStateOf(0) }
    var isMenuOpen by remember { mutableStateOf(false) }
    // Asked again whenever the internet comes back, for example after leaving the camera's Wi-Fi.
    val hasInternet by remember { internet(context) }.collectAsStateWithLifecycle(false)
    val photo by produceState<Bitmap?>(null, file, model, changes, hasInternet) {
        val shown = file.takeIf { it.exists() } ?: modelPicture(context, model)
        value = shown?.let { withContext(Dispatchers.IO) { BitmapFactory.decodeFile(it.path) } }
    }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val picked = PhotoDecoder.decode(context, uri, PICTURE_SIZE)
            if (picked == null) Toast.makeText(context, R.string.photo_unreadable, Toast.LENGTH_LONG).show()
            else withContext(Dispatchers.IO) { file.outputStream().use { picked.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            changes++
        }
    }
    val picture = remember { wavyShape() }
    val pick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
    Box {
        Box(
            Modifier.size(104.dp)
                // A cut-out picture stands on its own, everything else gets the shape.
                .then(if (photo?.isCutOut == true || (photo == null && device.isGoPro)) Modifier else Modifier.clip(picture).background(MaterialTheme.colorScheme.primary))
                .clickable(onClickLabel = stringResource(R.string.camera_picture_change), role = Role.Button) {
                    if (file.exists()) isMenuOpen = true else pick()
                },
            Alignment.Center,
        ) {
            val own = photo
            if (own != null) {
                Image(own.asImageBitmap(), stringResource(R.string.camera_picture), Modifier.fillMaxSize(), contentScale = if (own.isCutOut) ContentScale.Fit else ContentScale.Crop)
            } else if (device.isGoPro) {
                // GoPro has no open catalogue of pictures like Sony does.
                Image(painterResource(R.drawable.action_camera), stringResource(R.string.camera_picture), Modifier.fillMaxSize())
            } else {
                Icon(
                    painterResource(R.drawable.ic_camera_drawing), stringResource(R.string.camera_picture),
                    Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
        DropdownMenu(isMenuOpen, { isMenuOpen = false }) {
            DropdownMenuItem({ Text(stringResource(R.string.camera_picture_change)) }, { isMenuOpen = false; pick() })
            DropdownMenuItem({ Text(stringResource(R.string.camera_picture_own_remove)) }, {
                isMenuOpen = false
                file.delete()
                changes++
            })
        }
    }
}

/** Pictures of products often come without a background. Then the corners are see-through. */
private val Bitmap.isCutOut
    get() = hasAlpha() && listOf(0, width - 1).all { x -> listOf(0, height - 1).all { y -> android.graphics.Color.alpha(getPixel(x, y)) < 32 } }

private const val PICTURE_SIZE = 512

@Composable
private fun CameraCard(device: CameraDevice, canConnect: Boolean, onConnect: () -> Unit) {
    Card(cardModifier, shape = RoundedCornerShape(24.dp)) {
        Row(
            Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_camera), contentDescription = null)
            Column(Modifier.weight(1f)) {
                Text(device.name, style = MaterialTheme.typography.titleMedium)
                val status = when {
                    device.isPaired -> R.string.status_nearby
                    device.isReadyToPair -> R.string.ready_to_pair
                    else -> R.string.not_ready_to_pair
                }
                if (device.isPaired) StatusLine(stringResource(status), isGood = true)
                else Text(stringResource(status), style = MaterialTheme.typography.bodyMedium)
                device.note?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }
            }
            FilledTonalButton(onConnect, enabled = canConnect) { Text(stringResource(R.string.connect)) }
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
        body = stringResource(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) R.string.permission_body else R.string.permission_body_location),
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
    SoftCard(cardModifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium)
            FilledTonalButton(onAction, Modifier.align(Alignment.End)) { Text(action) }
        }
    }
}
