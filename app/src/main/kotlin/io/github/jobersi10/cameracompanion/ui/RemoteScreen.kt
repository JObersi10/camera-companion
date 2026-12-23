package io.github.jobersi10.cameracompanion.ui

import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jobersi10.cameracompanion.FrameGuide
import io.github.jobersi10.cameracompanion.MonitorOptions
import io.github.jobersi10.cameracompanion.PictureRotation
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.SQUEEZES
import io.github.jobersi10.cameracompanion.VolumeKeys
import io.github.jobersi10.cameracompanion.core.CameraFailure
import io.github.jobersi10.cameracompanion.core.CameraSetting
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.core.Heat
import io.github.jobersi10.cameracompanion.core.OptionSymbol
import io.github.jobersi10.cameracompanion.core.SettingGroup
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteScreen(viewModel: CameraViewModel, state: ConnectionState, onOpenList: () -> Unit) {
    // Going back leaves a connected camera connected, but gives up an attempt that is still under way.
    val goBack = if (state is ConnectionState.Connected) onOpenList else viewModel::disconnect
    BackHandler(onBack = goBack)
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            snackbar.currentSnackbarData?.dismiss()
            // Shown separately, so that a newer message can replace this one straight away.
            scope.launch { snackbar.showSnackbar(resources.getString(message)) }
        }
    }
    val status by viewModel.status.collectAsStateWithLifecycle()
    val isFullScreen by viewModel.isFullScreen.collectAsStateWithLifecycle()
    if (isFullScreen && state is ConnectionState.Connected) {
        FullScreenLive(viewModel, state, status, snackbar)
        return
    }
    val window = LocalWindowInfo.current.containerSize
    // In landscape the picture needs the height, so the controls hold what the bar would show.
    val hasTopBar = window.height >= window.width || state !is ConnectionState.Connected
    Scaffold(
        topBar = {
            if (hasTopBar) TopAppBar(
                title = {
                    Column {
                        Text(state.deviceName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (state is ConnectionState.Connected) StatusLine(stringResource(R.string.connected), isGood = true)
                    }
                },
                actions = {
                    if (state is ConnectionState.Connected) StatusText(status)
                },
                navigationIcon = {
                    IconButton(goBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets)) {
            when (state) {
                is ConnectionState.Connected -> Controls(viewModel, state, status, goBack)
                is ConnectionState.Failed -> Failure(state, viewModel)
                else -> Progress(state, viewModel::disconnect)
            }
        }
    }
}

private val ConnectionState.deviceName
    get() = when (this) {
        ConnectionState.Disconnected -> ""
        is ConnectionState.Connecting -> device.name
        is ConnectionState.Connected -> device.name
        is ConnectionState.Reconnecting -> device.name
        is ConnectionState.Failed -> device.name
    }

/** A coloured dot and a word, so that the state never depends on colour alone. */
@Composable
fun StatusLine(text: String, isGood: Boolean) = Row(
    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Box(Modifier.size(8.dp).background(if (isGood) Color(0xff34a853) else MaterialTheme.colorScheme.outline, CircleShape))
    Text(text, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun StatusText(status: CameraStatus) = Row(
    Modifier.padding(end = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    if (status.isCardReady == false) {
        StatusItem(R.drawable.ic_card, stringResource(R.string.no_card), color = MaterialTheme.colorScheme.error)
    } else if (status.isMovie && status.videoSecondsLeft != null) {
        val minutes = status.videoSecondsLeft!! / 60
        val time = stringResource(R.string.video_time, minutes / 60, minutes % 60)
        StatusItem(R.drawable.ic_video, time, stringResource(R.string.video_time_left, time))
    } else {
        status.photosLeft?.let {
            StatusItem(R.drawable.ic_card, it.toString(), stringResource(R.string.photos_left, it))
        }
    }
    status.heat?.let { heat ->
        val (color, text) = when (heat) {
            Heat.Fine -> LocalContentColor.current to R.string.heat_fine
            Heat.Warm -> HeatOrange to R.string.heat_warm
            Heat.TooHot -> MaterialTheme.colorScheme.error to R.string.heat_too_hot
        }
        // While all is well, the picture alone is enough.
        StatusItem(R.drawable.ic_heat, if (heat == Heat.Fine) "" else stringResource(text), stringResource(text), color)
    }
    status.batteryPercent?.let {
        val color = if (it <= 15) MaterialTheme.colorScheme.error else LocalContentColor.current
        StatusItem(R.drawable.ic_battery, stringResource(R.string.battery, it), stringResource(R.string.battery_description, it), color)
    }
}

private val HeatOrange = Color(0xffffa726)

private val CameraStatus.isMovie
    get() = settings.firstOrNull { it.kind == SettingKind.ExposureMode }?.current?.symbol in
        listOf(OptionSymbol.Movie, OptionSymbol.SlowMotion, OptionSymbol.Interval)

@Composable
private fun StatusItem(icon: Int, text: String, description: String = text, color: Color = LocalContentColor.current) = Row(
    Modifier.clearAndSetSemantics { contentDescription = description },
    horizontalArrangement = Arrangement.spacedBy(4.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(painterResource(icon), null, Modifier.size(18.dp), tint = color)
    if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.labelLarge, color = color)
}

@Composable
private fun Progress(state: ConnectionState, onCancel: () -> Unit) = CenteredMessage {
    LinearProgressIndicator()
    Text(
        state.describe(LocalResources.current),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
    )
    QuietButton(onCancel) { Text(stringResource(R.string.cancel)) }
}

@Composable
private fun Failure(state: ConnectionState.Failed, viewModel: CameraViewModel) = CenteredMessage {
    val context = LocalContext.current
    Text(stringResource(R.string.failed_title), style = MaterialTheme.typography.headlineSmall)
    Text(
        stringResource(state.failure.text),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
    )
    if (state.failure == CameraFailure.WifiOff) {
        QuietButton({ context.startActivity(Intent(Settings.Panel.ACTION_WIFI)) }) {
            Text(stringResource(R.string.wifi_turn_on))
        }
    }
    Button({ viewModel.connect(state.device) }) { Text(stringResource(R.string.try_again)) }
}

@Composable
fun CenteredMessage(content: @Composable () -> Unit) = Column(
    Modifier.fillMaxSize().padding(32.dp),
    verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) { content() }

@Composable
private fun Controls(viewModel: CameraViewModel, state: ConnectionState.Connected, status: CameraStatus, onBack: () -> Unit) {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        viewModel.isLiveViewShown = state.capabilities.canCapture
        onDispose {
            view.keepScreenOn = false
            viewModel.isLiveViewShown = false
        }
    }
    var selected by rememberSaveable { mutableStateOf(SettingKind.ShutterSpeed) }
    var listedSetting by remember { mutableStateOf<SettingKind?>(null) }
    var isMonitorOpen by remember { mutableStateOf(false) }
    var isLookOpen by remember { mutableStateOf(false) }
    var areAllSettingsOpen by remember { mutableStateOf(false) }
    var isGimbalOpen by remember { mutableStateOf(false) }
    var areAccessoriesOpen by remember { mutableStateOf(false) }
    var isTimeLapseOpen by remember { mutableStateOf(false) }
    var isPanoramaOpen by remember { mutableStateOf(false) }
    val tracking by viewModel.tracking.collectAsStateWithLifecycle()

    val panel = @Composable {
        if (status.isRecording) MarkRow(viewModel.takes)
        status.zoom?.let { ZoomRocker(it, Modifier.padding(vertical = 4.dp), viewModel::zoom) }
        SettingsPanel(
            status, selected, onSelect = { selected = it }, onChange = viewModel::change,
            onOpenTimeLapse = { isTimeLapseOpen = true }, onOpenPanorama = { isPanoramaOpen = true },
        )
        ToolRow(
            onOpenMonitor = { isMonitorOpen = true },
            onOpenLook = { isLookOpen = true }.takeIf { status.settings.any { it.kind.group == SettingGroup.Look } },
            onOpenAll = { areAllSettingsOpen = true },
            onOpenTakes = { viewModel.setTakesOpen(true) },
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) { LiveView(viewModel, state, status, tracking) }
                Column(
                    Modifier.width(320.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
                        StatusText(status)
                    }
                    panel()
                    ShutterRow(viewModel, state, status, tracking.isOn) { areAccessoriesOpen = true }
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { LiveView(viewModel, state, status, tracking) }
                panel()
                Box(Modifier.padding(vertical = 16.dp)) { ShutterRow(viewModel, state, status, tracking.isOn) { areAccessoriesOpen = true } }
            }
        }
    }

    if (areAccessoriesOpen) {
        AccessoriesSheet(viewModel, onOpenGimbal = { areAccessoriesOpen = false; isGimbalOpen = true }) { areAccessoriesOpen = false }
    }
    if (isTimeLapseOpen) TimeLapseSheet(viewModel) { isTimeLapseOpen = false }
    if (isPanoramaOpen) PanoramaSheet(viewModel, tracking.turn.isSideways) { isPanoramaOpen = false }
    if (isGimbalOpen) GimbalSheet(viewModel, tracking) { isGimbalOpen = false }
    if (areAllSettingsOpen) {
        AllSettingsSheet(status.settings, onOpen = { listedSetting = it }, onClose = { areAllSettingsOpen = false })
    }
    status.settings.firstOrNull { it.kind == listedSetting }?.let { setting ->
        SettingSheet(setting, onPick = { viewModel.change(setting.kind, it) }, onClose = { listedSetting = null })
    }
    if (isLookOpen) LookSheet(status, viewModel::change) { isLookOpen = false }
    if (isMonitorOpen) {
        val options by viewModel.monitor.collectAsStateWithLifecycle()
        val luts by viewModel.luts.collectAsStateWithLifecycle()
        MonitorSheet(viewModel, options, luts.map { it.name }, viewModel::setMonitor) { isMonitorOpen = false }
    }
}

@Composable
fun LiveView(
    viewModel: CameraViewModel,
    state: ConnectionState.Connected,
    status: CameraStatus,
    tracking: TrackingState,
    /** Without them the picture belongs to another page. */
    hasButtons: Boolean = true,
) {
    val frame by viewModel.liveView.collectAsStateWithLifecycle(null)
    val options by viewModel.monitor.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
    val isFullScreen by viewModel.isFullScreen.collectAsStateWithLifecycle()
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var hasTapped by rememberSaveable { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current

    val current = frame
    if (current == null || isImporting) {
        val message = when {
            isImporting -> R.string.live_view_paused
            state.capabilities.canLiveView -> R.string.live_view_waiting
            else -> R.string.live_view_unsupported
        }
        Box(Modifier.aspectRatio(3f / 2f).background(Color.Black).padding(24.dp), Alignment.Center) {
            Text(stringResource(message), color = Color.White, textAlign = TextAlign.Center)
        }
        return
    }
    val volumeKeys by viewModel.volumeKeys.collectAsStateWithLifecycle()
    val overlay by viewModel.overlay.collectAsStateWithLifecycle()
    val series by viewModel.series.collectAsStateWithLifecycle()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.weight(1f, fill = false), contentAlignment = Alignment.Center) {
        MonitorView(
            current, options, tracking, focusPoint, status.focus, overlay?.let { remember(it) { it.asImageBitmap() } },
            onTap = if (!status.canTouchFocus && !tracking.isOn) null else { point ->
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                focusPoint = point
                hasTapped = true
                viewModel.focusAt(point.x, point.y)
            },
        )
        if (focusPoint != null) {
            IconButton(
                onClick = {
                    focusPoint = null
                    viewModel.clearFocus()
                },
                modifier = Modifier.align(Alignment.TopStart),
            ) { Icon(Icons.Default.Close, stringResource(R.string.focus_clear), tint = Color.White) }
        } else if (status.canTouchFocus && !hasTapped && !isFullScreen) {
            Text(
                stringResource(if (volumeKeys == VolumeKeys.Shutter) R.string.focus_hint else R.string.focus_hint_only),
                // Above the buttons in the corner.
                Modifier.align(Alignment.BottomCenter).padding(bottom = if (hasButtons) 52.dp else 8.dp)
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape).padding(horizontal = 12.dp, vertical = 4.dp),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        Column(Modifier.align(Alignment.TopCenter).padding(8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            GimbalNotice(viewModel, tracking, Modifier)
            series?.let { SeriesNotice(it, viewModel::stopSeries) }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(8.dp), Arrangement.spacedBy(4.dp)) {
            val phoneSince by viewModel.recordingSince.collectAsStateWithLifecycle()
            val cameraSince by viewModel.cameraRecordingSince.collectAsStateWithLifecycle()
            phoneSince?.let { RecordingTime(stringResource(R.string.live_recording_short), secondsSince(it)) }
            if (status.isRecording) RecordingTime(null, status.recordingSeconds ?: cameraSince?.let { secondsSince(it) } ?: 0)
        }
        if (!isFullScreen && hasButtons) Row(Modifier.align(Alignment.BottomEnd)) {
            IconButton({ viewModel.setLocked(true) }) { Icon(painterResource(R.drawable.ic_lock), stringResource(R.string.lock_screen), tint = Color.White) }
            IconButton({ viewModel.setFullScreen(true) }) { Icon(painterResource(R.drawable.ic_full_screen), stringResource(R.string.full_screen), tint = Color.White) }
        }
    }
    // Below the picture, so that nothing of it is hidden.
    if (!isFullScreen && hasButtons) Scopes(current)
    }
}

/** Counts on by itself. */
@Composable
internal fun secondsSince(start: Long): Int {
    val seconds by produceState(0, start) {
        while (true) {
            value = ((SystemClock.elapsedRealtime() - start) / 1000).toInt()
            delay(250)
        }
    }
    return seconds
}

@Composable
internal fun RecordingTime(title: String?, seconds: Int) = Row(
    Modifier.background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
    Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
) {
    Box(Modifier.size(10.dp).background(RecordRed, CircleShape))
    Text(listOfNotNull(title, clock(seconds)).joinToString("  "), color = Color.White, style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun ShutterRow(
    viewModel: CameraViewModel,
    state: ConnectionState.Connected,
    status: CameraStatus,
    isTracking: Boolean,
    onOpenGimbal: () -> Unit,
) = Row(
    Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceEvenly,
    verticalAlignment = Alignment.CenterVertically,
) {
    val isCapturing by viewModel.isCapturing.collectAsStateWithLifecycle()
    // Two equal sides keep the shutter in the middle, where the thumb expects it.
    Box(Modifier.size(64.dp), Alignment.Center) {
        if (state.capabilities.canRecord) {
            RecordButton(status.isRecording) { viewModel.setRecording(!status.isRecording) }
        }
    }
    if (state.capabilities.canCapture) Shutter(isCapturing, viewModel)
    Box(Modifier.size(64.dp), Alignment.Center) {
        val colors = if (isTracking) IconButtonDefaults.filledIconButtonColors() else IconButtonDefaults.filledTonalIconButtonColors()
        FilledIconButton(onOpenGimbal, Modifier.size(52.dp), colors = colors) {
            Icon(painterResource(R.drawable.ic_accessories), stringResource(R.string.accessories))
        }
    }
}

private val RecordRed = Color(0xffe5342b)

@Composable
fun RecordButton(isRecording: Boolean, onClick: () -> Unit) {
    val label = stringResource(if (isRecording) R.string.record_stop else R.string.record_start)
    val side by animateDpAsState(if (isRecording) 22.dp else 40.dp, bouncy(), label = "record size")
    val corner by animateDpAsState(if (isRecording) 6.dp else 20.dp, label = "record shape")
    Box(
        Modifier.size(56.dp).border(3.dp, Color.White, CircleShape).clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        Alignment.Center,
    ) { Box(Modifier.size(side).background(RecordRed, RoundedCornerShape(corner))) }
}

@Composable
fun Shutter(isCapturing: Boolean, viewModel: CameraViewModel) {
    val haptics = LocalHapticFeedback.current
    val label = stringResource(R.string.shutter)
    var isPressed by remember { mutableStateOf(false) }
    val gap by animateDpAsState(if (isPressed || isCapturing) 14.dp else 7.dp, bouncy(), label = "shutter press")
    Box(
        Modifier
            .size(84.dp)
            .border(4.dp, Color.White, CircleShape)
            .clip(CircleShape)
            .pointerInput(viewModel) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    isPressed = true
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    viewModel.pressShutter()
                    try {
                        // Null when the finger slides off or the system takes the touch away.
                        val lifted = waitForUpOrCancellation()
                        viewModel.releaseShutter(goesOn = lifted != null)
                    } finally {
                        isPressed = false
                        viewModel.releaseShutter(goesOn = false)
                    }
                }
            }
            .padding(gap)
            .background(Color.White, CircleShape)
            .semantics {
                contentDescription = label
                role = Role.Button
                onClick { viewModel.capture(); true }
            },
        Alignment.Center,
    ) {
        if (isCapturing) CircularProgressIndicator(Modifier.size(32.dp), Color.Black)
    }
}

@Composable
private fun ToolRow(onOpenMonitor: () -> Unit, onOpenLook: (() -> Unit)?, onOpenAll: () -> Unit, onOpenTakes: () -> Unit) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        Tool(R.drawable.ic_monitor, R.string.monitor, onOpenMonitor)
        if (onOpenLook != null) Tool(R.drawable.ic_look, R.string.group_look, onOpenLook)
        Tool(R.drawable.ic_takes, R.string.takes, onOpenTakes)
        // Short, so that three fit next to each other. The full name is for screen readers.
        Tool(R.drawable.ic_more, R.string.more, onOpenAll, description = R.string.all_settings)
    }

@Composable
private fun Tool(icon: Int, title: Int, onClick: () -> Unit, description: Int = title) {
    val label = stringResource(description)
    QuietButton(onClick, Modifier.semantics { contentDescription = label }) {
        Icon(painterResource(icon), null, Modifier.padding(end = 8.dp).size(20.dp))
        Text(stringResource(title))
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingSheet(setting: CameraSetting, onPick: (SettingOption) -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp)) {
            Text(stringResource(setting.kind.title), Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.titleLarge)
            if (setting.options.size > 4) Wheel(setting, onPick)
            OptionGrid(setting, onPick = onPick)
        }
    }
}

/** Everything the connected camera reports, whether or not it can be changed at the moment. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AllSettingsSheet(settings: List<CameraSetting>, onOpen: (SettingKind) -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
            settings.groupBy { it.kind.group }.toSortedMap().forEach { (group, members) ->
                item(key = "group ${group.name}") {
                    Row(
                        Modifier.padding(start = 24.dp, top = 20.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val color = MaterialTheme.colorScheme.primary
                        Icon(painterResource(group.icon), null, Modifier.size(20.dp), tint = color)
                        Text(
                            stringResource(group.title), Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleSmall, color = color,
                        )
                    }
                }
                items(members, key = { it.kind.name }) { setting ->
                    val canOpen = setting.options.isNotEmpty()
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = canOpen) { onOpen(setting.kind) }
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (canOpen) 1f else 0.38f)
                        Text(stringResource(setting.kind.title), Modifier.weight(1f), color = color)
                        setting.current.symbol?.let { Icon(painterResource(it.icon), null, Modifier.size(20.dp), tint = color) }
                        Text(setting.current.label, color = color, fontWeight = FontWeight.Medium)
                        if (!canOpen) Icon(painterResource(R.drawable.ic_lock), stringResource(R.string.unavailable), Modifier.size(16.dp), tint = color)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RotationPicker(options: MonitorOptions, onChange: (MonitorOptions) -> Unit) {
    Text(stringResource(R.string.picture_rotation), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PictureRotation.entries.forEach { rotation ->
            val quarters = rotation.quarters
            FilterChip(
                options.rotation == rotation, { onChange(options.copy(rotation = rotation)) },
                { Text(if (quarters == null) stringResource(R.string.rotation_auto) else stringResource(R.string.rotation_degrees, quarters * 90)) },
                leadingIcon = if (quarters != null) null else { { Icon(painterResource(R.drawable.ic_rotate), null, Modifier.size(18.dp)) } },
            )
        }
        if (options.rotation == PictureRotation.Auto) {
            FilterChip(
                options.isRotationFlipped, { onChange(options.copy(isRotationFlipped = !options.isRotationFlipped)) },
                { Text(stringResource(R.string.rotation_flip)) },
            )
        }
    }
}

/** A picture over the live view, for matching an earlier photo or placing somebody in front of it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverlayPicker(viewModel: CameraViewModel, options: MonitorOptions, onChange: (MonitorOptions) -> Unit) {
    val overlay by viewModel.overlay.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { if (it != null) viewModel.setOverlay(it) }
    val title = stringResource(R.string.overlay)
    Text(title, style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.overlay_body), style = MaterialTheme.typography.bodySmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuietButton({ picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }) { Text(stringResource(R.string.overlay_choose)) }
        if (overlay != null) QuietButton(viewModel::clearOverlay) { Text(stringResource(R.string.overlay_remove)) }
    }
    if (overlay == null) return
    Slider(options.overlay, { onChange(options.copy(overlay = it)) }, Modifier.semantics { contentDescription = title })
    FilterChip(options.greenScreen, { onChange(options.copy(greenScreen = !options.greenScreen)) }, { Text(stringResource(R.string.green_screen)) })
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun MonitorSheet(viewModel: CameraViewModel, options: MonitorOptions, luts: List<String>, onChange: (MonitorOptions) -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.monitor), style = MaterialTheme.typography.titleLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val toggle = @Composable { selected: Boolean, title: Int, changed: MonitorOptions ->
                    FilterChip(selected, { onChange(changed) }, { Text(stringResource(title)) })
                }
                toggle(options.grid, R.string.monitor_grid, options.copy(grid = !options.grid))
                toggle(options.peaking, R.string.monitor_peaking, options.copy(peaking = !options.peaking))
                toggle(options.zebra, R.string.monitor_zebra, options.copy(zebra = !options.zebra))
                toggle(options.boxes, R.string.monitor_boxes, options.copy(boxes = !options.boxes))
                toggle(options.histogram, R.string.monitor_histogram, options.copy(histogram = !options.histogram))
                toggle(options.waveform, R.string.monitor_waveform, options.copy(waveform = !options.waveform))
                toggle(options.vectorscope, R.string.monitor_vectorscope, options.copy(vectorscope = !options.vectorscope))
                toggle(options.falseColor, R.string.monitor_false_color, options.copy(falseColor = !options.falseColor))
                toggle(options.mirror, R.string.monitor_mirror, options.copy(mirror = !options.mirror))
                toggle(options.flip, R.string.monitor_flip, options.copy(flip = !options.flip))
            }
            val phoneSince by viewModel.recordingSince.collectAsStateWithLifecycle()
            Text(stringResource(R.string.live_recording), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.live_recording_body), style = MaterialTheme.typography.bodySmall)
            FilledTonalButton({ viewModel.setLiveRecording(phoneSince == null) }) {
                Text(stringResource(if (phoneSince == null) R.string.live_recording_start else R.string.live_recording_stop))
            }
            OverlayPicker(viewModel, options, onChange)
            Text(stringResource(R.string.monitor_smoothness), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!options.isSaving, { onChange(options.copy(isSaving = false)) }, { Text(stringResource(R.string.smoothness_full)) })
                FilterChip(options.isSaving, { onChange(options.copy(isSaving = true)) }, { Text(stringResource(R.string.smoothness_saving)) })
            }
            Text(stringResource(R.string.monitor_lut), style = MaterialTheme.typography.titleMedium)
            if (luts.isEmpty()) Text(stringResource(R.string.monitor_lut_empty), style = MaterialTheme.typography.bodySmall)
            else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(options.lut == null, { onChange(options.copy(lut = null)) }, { Text(stringResource(R.string.guide_none)) })
                luts.forEach { name ->
                    FilterChip(options.lut == name, { onChange(options.copy(lut = name)) }, { Text(name.removeSuffix(".cube")) })
                }
            }
            Text(stringResource(R.string.monitor_desqueeze), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SQUEEZES.forEach { squeeze ->
                    val label = if (squeeze == 1f) stringResource(R.string.guide_none) else "$squeeze×"
                    FilterChip(options.squeeze == squeeze, { onChange(options.copy(squeeze = squeeze)) }, { Text(label) })
                }
            }
            RotationPicker(options, onChange)
            Text(stringResource(R.string.monitor_guide), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    options.guide == null, { onChange(options.copy(guide = null)) },
                    { Text(stringResource(R.string.guide_none)) },
                )
                FrameGuide.entries.forEach { guide ->
                    FilterChip(options.guide == guide, { onChange(options.copy(guide = guide)) }, { Text(guide.label) })
                }
            }
        }
    }
}
