package io.github.jobersi10.cameracompanion.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jobersi10.cameracompanion.FrameGuide
import io.github.jobersi10.cameracompanion.MonitorOptions
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.CameraFailure
import io.github.jobersi10.cameracompanion.core.CameraSetting
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteScreen(viewModel: CameraViewModel, state: ConnectionState) {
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
    val window = LocalWindowInfo.current.containerSize
    // In landscape the picture needs the height, so the controls hold what the bar would show.
    val hasTopBar = window.height >= window.width || state !is ConnectionState.Connected
    Scaffold(
        topBar = {
            if (hasTopBar) TopAppBar(
                title = { Text(state.deviceName, maxLines = 1) },
                actions = {
                    if (state is ConnectionState.Connected) StatusText(status)
                    IconButton(viewModel::disconnect) {
                        Icon(Icons.Default.Close, stringResource(R.string.disconnect))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets)) {
            when (state) {
                is ConnectionState.Connected -> Controls(viewModel, state, status)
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

@Composable
private fun StatusText(status: CameraStatus) = Row(
    Modifier.padding(end = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    if (status.isCardReady == false) {
        Text(
            stringResource(R.string.no_card),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.error,
        )
    } else {
        status.photosLeft?.let {
            Text(stringResource(R.string.photos_left, it), style = MaterialTheme.typography.labelLarge)
        }
    }
    status.batteryPercent?.let {
        val description = stringResource(R.string.battery_description, it)
        Text(
            stringResource(R.string.battery, it),
            Modifier.semantics { contentDescription = description },
            style = MaterialTheme.typography.labelLarge,
        )
    }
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
    OutlinedButton(onCancel) { Text(stringResource(R.string.cancel)) }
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
        OutlinedButton({ context.startActivity(Intent(Settings.Panel.ACTION_WIFI)) }) {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Controls(viewModel: CameraViewModel, state: ConnectionState.Connected, status: CameraStatus) {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        viewModel.isLiveViewShown = state.capabilities.canCapture
        onDispose {
            view.keepScreenOn = false
            viewModel.isLiveViewShown = false
        }
    }
    var openSetting by remember { mutableStateOf<SettingKind?>(null) }
    var isMonitorOpen by remember { mutableStateOf(false) }
    var areAllSettingsOpen by remember { mutableStateOf(false) }
    val quickSettings = status.settings.filter { it.kind.isQuick }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) { LiveView(viewModel, state, status) }
                Column(
                    Modifier.width(248.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusText(status)
                        IconButton(viewModel::disconnect) {
                            Icon(Icons.Default.Close, stringResource(R.string.disconnect))
                        }
                    }
                    ShutterRow(viewModel, state, status) { isMonitorOpen = true }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        quickSettings.forEach { SettingChip(it) { openSetting = it.kind } }
                        if (status.settings.isNotEmpty()) AllSettingsChip { areAllSettingsOpen = true }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { LiveView(viewModel, state, status) }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    quickSettings.forEach { SettingChip(it) { openSetting = it.kind } }
                    if (status.settings.isNotEmpty()) AllSettingsChip { areAllSettingsOpen = true }
                }
                Box(Modifier.padding(vertical = 20.dp)) {
                    ShutterRow(viewModel, state, status) { isMonitorOpen = true }
                }
            }
        }
    }

    if (areAllSettingsOpen) {
        AllSettingsSheet(status.settings, onOpen = { openSetting = it }, onClose = { areAllSettingsOpen = false })
    }
    status.settings.firstOrNull { it.kind == openSetting }?.let { setting ->
        // The mode is only locked because the dial decides, which the user can change here.
        val modeControl = status.settings.firstOrNull { it.kind == SettingKind.ModeControl }
        val takeDial = modeControl?.options?.firstOrNull { it.value != modeControl.current.value }
            ?.takeIf { setting.kind == SettingKind.ExposureMode && setting.options.isEmpty() }
        SettingSheet(
            setting,
            onTakeDial = takeDial?.let { { viewModel.change(SettingKind.ModeControl, it) } },
            onPick = { viewModel.change(setting.kind, it) },
            onClose = { openSetting = null },
        )
    }
    if (isMonitorOpen) {
        val options by viewModel.monitor.collectAsStateWithLifecycle()
        MonitorSheet(options, viewModel::setMonitor) { isMonitorOpen = false }
    }
}

@Composable
private fun LiveView(viewModel: CameraViewModel, state: ConnectionState.Connected, status: CameraStatus) {
    val frame by viewModel.liveView.collectAsStateWithLifecycle(null)
    val options by viewModel.monitor.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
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
    Box {
        MonitorView(
            current, options, focusPoint, status.focus,
            onTap = if (!status.canTouchFocus) null else { point ->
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
        } else if (status.canTouchFocus && !hasTapped) {
            Text(
                stringResource(R.string.focus_hint),
                Modifier.align(Alignment.BottomCenter).padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape).padding(horizontal = 12.dp, vertical = 4.dp),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        if (status.isRecording) {
            Box(Modifier.align(Alignment.BottomStart).padding(12.dp).size(14.dp).background(RecordRed, CircleShape))
        }
    }
}

@Composable
private fun ShutterRow(
    viewModel: CameraViewModel,
    state: ConnectionState.Connected,
    status: CameraStatus,
    onOpenMonitor: () -> Unit,
) = Row(
    horizontalArrangement = Arrangement.spacedBy(24.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val isCapturing by viewModel.isCapturing.collectAsStateWithLifecycle()
    if (state.capabilities.canRecord) {
        RecordButton(status.isRecording) { viewModel.setRecording(!status.isRecording) }
    }
    if (state.capabilities.canCapture) Shutter(isCapturing, viewModel::capture)
    IconButton(onOpenMonitor, Modifier.size(48.dp)) {
        Icon(painterResource(R.drawable.ic_monitor), stringResource(R.string.monitor))
    }
}

private val RecordRed = Color(0xffe5342b)

@Composable
private fun RecordButton(isRecording: Boolean, onClick: () -> Unit) {
    val label = stringResource(if (isRecording) R.string.record_stop else R.string.record_start)
    Box(
        Modifier.size(48.dp).border(2.dp, MaterialTheme.colorScheme.outline, CircleShape).clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        Alignment.Center,
    ) {
        val shape = if (isRecording) RoundedCornerShape(4.dp) else CircleShape
        Box(Modifier.size(if (isRecording) 18.dp else 28.dp).background(RecordRed, shape))
    }
}

@Composable
private fun Shutter(isCapturing: Boolean, onCapture: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val label = stringResource(R.string.shutter)
    Box(
        Modifier
            .size(80.dp)
            .border(4.dp, MaterialTheme.colorScheme.primary, CircleShape)
            .padding(8.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .clickable(enabled = !isCapturing, role = Role.Button) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onCapture()
            }
            .semantics { contentDescription = label },
        Alignment.Center,
    ) {
        if (isCapturing) CircularProgressIndicator(Modifier.size(36.dp), MaterialTheme.colorScheme.onPrimary)
    }
}

@Composable
private fun SettingChip(setting: CameraSetting, onClick: () -> Unit) = AssistChip(
    onClick = onClick,
    enabled = setting.options.isNotEmpty() || setting.kind == SettingKind.ExposureMode,
    label = {
        Column(Modifier.padding(vertical = 6.dp)) {
            Text(stringResource(setting.kind.title), style = MaterialTheme.typography.labelSmall)
            Text(setting.current.label, style = MaterialTheme.typography.titleSmall)
        }
    },
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SettingSheet(
    setting: CameraSetting,
    onTakeDial: (() -> Unit)?,
    onPick: (SettingOption) -> Unit,
    onClose: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp)) {
            Text(stringResource(setting.kind.title), style = MaterialTheme.typography.titleLarge)
            if (setting.options.isEmpty()) {
                val explanation = if (onTakeDial != null) R.string.mode_dial_body else R.string.setting_locked
                Text(stringResource(explanation), Modifier.padding(vertical = 12.dp))
                if (onTakeDial != null) Button(onTakeDial) { Text(stringResource(R.string.mode_dial_take)) }
            }
            FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                setting.options.forEach { option ->
                    FilterChip(
                        selected = option.value == setting.current.value,
                        onClick = { onPick(option) },
                        label = { Text(option.label) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AllSettingsChip(onClick: () -> Unit) = AssistChip(
    onClick = onClick,
    label = { Text(stringResource(R.string.all_settings), Modifier.padding(vertical = 14.dp)) },
)

/** Everything the connected camera reports, whether or not it can be changed at the moment. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AllSettingsSheet(settings: List<CameraSetting>, onOpen: (SettingKind) -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
            settings.groupBy { it.kind.group }.toSortedMap().forEach { (group, members) ->
                item(key = "group ${group.name}") {
                    Text(
                        stringResource(group.title),
                        Modifier.padding(start = 24.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                items(members, key = { it.kind.name }) { setting ->
                    val canOpen = setting.options.isNotEmpty() || setting.kind == SettingKind.ExposureMode
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = canOpen) { onOpen(setting.kind) }
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        val color = if (canOpen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline
                        Text(stringResource(setting.kind.title), Modifier.weight(1f), color = color)
                        Text(setting.current.label, color = color, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun MonitorSheet(options: MonitorOptions, onChange: (MonitorOptions) -> Unit, onClose: () -> Unit) {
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
                toggle(options.histogram, R.string.monitor_histogram, options.copy(histogram = !options.histogram))
            }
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
