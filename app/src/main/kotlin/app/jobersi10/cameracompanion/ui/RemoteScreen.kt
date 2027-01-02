package app.jobersi10.cameracompanion.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.CameraButton
import app.jobersi10.cameracompanion.FrameGuide
import app.jobersi10.cameracompanion.MonitorOptions
import app.jobersi10.cameracompanion.PictureRotation
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.SQUEEZES
import app.jobersi10.cameracompanion.VolumeKeys
import app.jobersi10.cameracompanion.core.CameraFailure
import app.jobersi10.cameracompanion.core.CameraSetting
import app.jobersi10.cameracompanion.core.CameraStatus
import app.jobersi10.cameracompanion.core.ConnectionState
import app.jobersi10.cameracompanion.core.GimbalState
import app.jobersi10.cameracompanion.core.Heat
import app.jobersi10.cameracompanion.core.OptionSymbol
import app.jobersi10.cameracompanion.core.SettingKind
import app.jobersi10.cameracompanion.core.SettingOption
import app.jobersi10.cameracompanion.core.Warning
import kotlin.math.max
import kotlin.math.min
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
            val text = resources.getString(message)
            scope.launch { if (viewModel.isProblem(message)) snackbar.showSnackbar(ProblemMessage(text)) else snackbar.showSnackbar(text) }
        }
    }
    val status by viewModel.status.collectAsStateWithLifecycle()
    // The bar above the picture opens the same as the buttons below it.
    var sheets by remember { mutableStateOf<ButtonSheets?>(null) }
    var isArranging by remember { mutableStateOf(false) }
    if (isArranging) ButtonsSheet(viewModel) { isArranging = false }
    val isFullScreen by viewModel.isFullScreen.collectAsStateWithLifecycle()
    if (isFullScreen && state is ConnectionState.Connected) {
        FullScreenLive(viewModel, state, status, snackbar)
        return
    }
    val window = LocalWindowInfo.current.containerSize
    // In landscape the picture needs the height, so the controls hold what the bar would show. Half a screen may be wide, but has no room beside the picture.
    val isWide = window.width > window.height && window.width >= with(LocalDensity.current) { LEAST_WIDE.roundToPx() }
    val hasTopBar = !isWide || state !is ConnectionState.Connected
    Scaffold(
        topBar = {
            if (hasTopBar) TopAppBar(
                title = {
                    Column {
                        Text(state.deviceName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        if (state is ConnectionState.Connected) StatusText(status, gimbalBattery(viewModel), isShort = true)
                    }
                },
                actions = {
                    if (state is ConnectionState.Connected) sheets?.let { PictureButtons(viewModel, status, it) }
                },
                navigationIcon = {
                    IconButton(goBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
                },
            )
        },
        // In landscape the controls are on the right, and a message must not lie over the shutter button.
        snackbarHost = { Box(Modifier.fillMaxWidth().padding(end = if (hasTopBar) 0.dp else CONTROLS_WIDTH), Alignment.Center) { MessageHost(snackbar) } },
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets)) {
            when (state) {
                is ConnectionState.Connected -> Controls(viewModel, state, status, isWide, goBack, onSheets = { if (sheets == null) sheets = it }) { isArranging = true }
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
    Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** [isShort] leaves out words where there is no room, and [isUpright] puts everything below each other. */
@Composable
fun StatusText(status: CameraStatus, gimbalPercent: Int? = null, isShort: Boolean = false, isUpright: Boolean = false) =
    if (isUpright) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { StatusItems(status, gimbalPercent, isShort = true) }
    else Row(Modifier.padding(end = 4.dp), horizontalArrangement = Arrangement.spacedBy(if (isShort) 7.dp else 12.dp)) { StatusItems(status, gimbalPercent, isShort) }

@Composable
private fun StatusItems(status: CameraStatus, gimbalPercent: Int?, isShort: Boolean) {
    if (status.isCardReady == false) {
        StatusItem(R.drawable.ic_card, stringResource(R.string.no_card), color = MaterialTheme.colorScheme.error, isShort = isShort)
    } else if (status.isMovie && status.videoSecondsLeft != null) {
        val minutes = status.videoSecondsLeft!! / 60
        val time = stringResource(R.string.video_time, minutes / 60, minutes % 60)
        StatusItem(R.drawable.ic_video, time, stringResource(R.string.video_time_left, time), isShort = isShort)
    } else {
        status.photosLeft?.let {
            StatusItem(R.drawable.ic_card, it.toString(), stringResource(R.string.photos_left, it), isShort = isShort)
        }
    }
    status.heat?.let { heat ->
        val (color, text) = when (heat) {
            Heat.Fine -> LocalContentColor.current to R.string.heat_fine
            Heat.Warm -> HeatOrange to R.string.heat_warm
            Heat.TooHot -> MaterialTheme.colorScheme.error to R.string.heat_too_hot
        }
        // While all is well, the picture alone is enough.
        StatusItem(R.drawable.ic_heat, if (heat == Heat.Fine || isShort) "" else stringResource(text), stringResource(text), color, isShort = isShort)
    }
    status.batteryPercent?.let {
        val color = if (it <= 15) MaterialTheme.colorScheme.error else LocalContentColor.current
        StatusItem(R.drawable.ic_battery, stringResource(R.string.battery, it), stringResource(R.string.battery_description, it), color, isShort = isShort)
    }
    gimbalPercent?.let {
        val color = if (it <= 15) MaterialTheme.colorScheme.error else LocalContentColor.current
        StatusItem(R.drawable.ic_gimbal, stringResource(R.string.battery, it), stringResource(R.string.gimbal_battery_description, it), color, isShort = isShort)
    }
}

/** Null while no gimbal is connected. */
@Composable
fun gimbalBattery(viewModel: CameraViewModel): Int? {
    val state by viewModel.gimbalState.collectAsStateWithLifecycle()
    val report by viewModel.gimbalReport.collectAsStateWithLifecycle()
    return report.batteryPercent.takeIf { state == GimbalState.Ready }
}

private val Warning.text get() = when (this) {
    Warning.CameraTooHot -> R.string.warning_camera_hot
    Warning.CameraWarm -> R.string.warning_camera_warm
    Warning.CameraBatteryEmpty -> R.string.warning_camera_empty
    Warning.CameraBatteryLow -> R.string.warning_camera_low
    Warning.CardFull -> R.string.warning_card_full
    Warning.CardAlmostFull -> R.string.warning_card_almost
    Warning.NoCard -> R.string.no_card
    Warning.GimbalBatteryEmpty -> R.string.warning_gimbal_empty
    Warning.GimbalBatteryLow -> R.string.warning_gimbal_low
    Warning.PhoneBatteryLow -> R.string.warning_phone_low
    Warning.PhoneTooHot -> R.string.warning_phone_hot
}

private val HeatOrange = Color(0xffffa726)

private val CameraStatus.isMovie
    get() = settings.firstOrNull { it.kind == SettingKind.ExposureMode }?.current?.symbol in
        listOf(OptionSymbol.Movie, OptionSymbol.SlowMotion, OptionSymbol.Interval)

@Composable
private fun StatusItem(icon: Int, text: String, description: String = text, color: Color = LocalContentColor.current, isShort: Boolean = false) = Row(
    Modifier.clearAndSetSemantics { contentDescription = description },
    horizontalArrangement = Arrangement.spacedBy(if (isShort) 2.dp else 4.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(painterResource(icon), null, Modifier.size(if (isShort) 15.dp else 18.dp), tint = color)
    if (text.isNotEmpty()) Text(text, style = if (isShort) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge, color = color, maxLines = 1, softWrap = false)
}

@Composable
private fun Progress(state: ConnectionState, onCancel: () -> Unit) = BoxWithConstraints {
    val words = @Composable {
        Text(
            state.describe(LocalResources.current),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Button(onCancel) { Text(stringResource(R.string.cancel)) }
    }
    // Beside each other there is no room for the page as it will be.
    if (maxHeight < maxWidth * 1.4f) CenteredMessage {
        LinearProgressIndicator()
        words()
    } else RemoteSkeleton { Column(Modifier.padding(24.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) { words() } }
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
private fun Controls(viewModel: CameraViewModel, state: ConnectionState.Connected, status: CameraStatus, isWide: Boolean, onBack: () -> Unit, onSheets: (ButtonSheets) -> Unit, onArrange: () -> Unit) {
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
    val gimbalPull = rememberDockPull()
    val gimbalPage = rememberSaveable { mutableStateOf(GimbalPage.Main) }
    var areAccessoriesOpen by remember { mutableStateOf(false) }
    var isTimeLapseOpen by remember { mutableStateOf(false) }
    var isFocusOpen by remember { mutableStateOf(false) }
    if (isFocusOpen) FocusSheet(viewModel, status.settings.firstOrNull { it.kind == SettingKind.FocusMode }) { isFocusOpen = false }
    var areShortcutsOpen by remember { mutableStateOf(false) }
    if (areShortcutsOpen) ShortcutsSheet(viewModel, status) { areShortcutsOpen = false }
    var isPanoramaOpen by remember { mutableStateOf(false) }
    val buttons by viewModel.buttons.collectAsStateWithLifecycle()
    val sheets = ButtonSheets(
        onMonitor = { isMonitorOpen = true }, onLook = { isLookOpen = true }, onMore = { areAllSettingsOpen = true }, onShortcuts = { areShortcutsOpen = true },
        onAccessories = { areAccessoriesOpen = true }, onGimbal = { gimbalPull.go(DockPull.HALF) }, onFocus = { isFocusOpen = true },
    )
    SideEffect { onSheets(sheets) }
    val tracking by viewModel.tracking.collectAsStateWithLifecycle()
    val live = rememberLiveTouch()

    val isPictureWide by viewModel.isPictureWide.collectAsStateWithLifecycle()
    var self by remember { mutableStateOf<LayoutCoordinates?>(null) }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { self = it }) {
        // On half a screen not everything fits, but the shutter is always there.
        val isTiny = !isWide && maxHeight < TINY_HEIGHT
        val most = maxHeight * 0.62f
        // An upright picture needs the height that the controls would take. On a short screen, such as 16:9, they would cover
        // half of a wide one.
        val isCompact = isWide || !isPictureWide || maxHeight - maxWidth * 2 / 3 < CONTROLS_HEIGHT
        val options by viewModel.monitor.collectAsStateWithLifecycle()
        AroundPicture(
            // On screens such as 16:9, the controls would hide a large part of a picture that fills the height.
            isWide, options.isFitted || isWide && isPictureWide && maxHeight * 1.5f - (maxWidth - CONTROLS_WIDTH) > maxHeight * 1.5f * MOST_HIDDEN,
            picture = { Box(contentAlignment = Alignment.Center) { LiveView(viewModel, state, status, tracking, live) } },
            notices = { LiveNotices(viewModel, status, tracking, live) },
            corner = { Box { Scopes(viewModel, Modifier.padding(8.dp)) } },
        ) {
            // Over the background it cannot be told apart, and over the picture that shines through.
            Surface(if (isWide) Modifier.fillMaxHeight() else Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)) {
                val settings = @Composable { beside: (@Composable () -> Unit)? ->
                    SettingsPanel(
                        status, selected, onSelect = { selected = it }, onChange = viewModel::change,
                        onOpenTimeLapse = { isTimeLapseOpen = true }, onOpenPanorama = { isPanoramaOpen = true },
                        // Beside the picture there is less width but more height than one would think.
                        isCompact = if (isWide) this@BoxWithConstraints.maxHeight < ROOMY_HEIGHT else isCompact, viewModel::zoom, beside,
                        focusDial = { isUpright -> FocusDial(viewModel, isUpright) { isFocusOpen = true } },
                    )
                }
                val tools = @Composable {
                    ToolRow(buttons.bar, viewModel, status, sheets, isCompact, onArrange)
                }
                // In place of everything below the picture, which stays free. The page has a button for recording of its own.
                val dockHeight = (if (isPictureWide) this@BoxWithConstraints.maxHeight - this@BoxWithConstraints.maxWidth * 2 / 3 else this@BoxWithConstraints.maxHeight * 0.5f).coerceIn(this@BoxWithConstraints.maxHeight * 0.45f, this@BoxWithConstraints.maxHeight * 0.72f)
                // Where the page of the gimbal lies below the picture.
                val spot = Modifier.onGloballyPositioned { place -> self?.takeIf { it.isAttached }?.let { gimbalPull.spot = it.localBoundingBoxOf(place, clipBounds = false) } }
                val shutter = @Composable { ShutterRow(viewModel, state, status, buttons.side.firstOrNull(), sheets, isCompact) }
                if (isWide) Column(Modifier.padding(horizontal = 4.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        IconButton(onBack, Modifier.size(40.dp)) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
                        StatusText(status, gimbalBattery(viewModel), isShort = true)
                        Row { PictureButtons(viewModel, status, sheets) }
                    }
                    if (status.isRecording) MarkRow(viewModel.takes)
                    if (gimbalPull.isVisible) {
                        Box(Modifier.fillMaxWidth().weight(1f).onSizeChanged { gimbalPull.half = it.height.toFloat() }.then(spot))
                    } else settings { tools(); shutter() }
                } else {
                    gimbalPull.half = with(LocalDensity.current) { dockHeight.toPx() }
                    Box(Modifier.fillMaxWidth().then(spot).behind(gimbalPull)) { if (!gimbalPull.isCovering) Column((if (gimbalPull.isOpen) Modifier.clearAndSetSemantics { } else Modifier).fillMaxWidth().padding(bottom = if (isCompact) 8.dp else 16.dp), Arrangement.spacedBy(if (isCompact) 4.dp else 8.dp), Alignment.CenterHorizontally) {
                        Column(Modifier.fillMaxWidth().then(if (isTiny) Modifier.heightIn(max = most - 80.dp).verticalScroll(rememberScrollState()) else Modifier), Arrangement.spacedBy(if (isCompact) 4.dp else 8.dp), Alignment.CenterHorizontally) {
                        if (status.isRecording) MarkRow(viewModel.takes)
                        settings(null)
                        tools()
                        }
                        shutter()
                    } }
                }
            }
        }
        Dock(gimbalPull) { GimbalDock(viewModel, tracking, gimbalPage, gimbalPull, isLow = isWide && !gimbalPull.isFull && maxHeight < 480.dp, Modifier.fillMaxSize()) }
    }

    if (areAccessoriesOpen) {
        AccessoriesSheet(viewModel, onOpenGimbal = { areAccessoriesOpen = false; gimbalPull.go(DockPull.HALF) }) { areAccessoriesOpen = false }
    }
    if (isTimeLapseOpen) TimeLapseSheet(viewModel) { isTimeLapseOpen = false }
    if (isPanoramaOpen) PanoramaSheet(viewModel, tracking.turn.isSideways) { isPanoramaOpen = false }
    if (areAllSettingsOpen) {
        AllSettingsSheet(status.settings, onArrange = { areAllSettingsOpen = false; onArrange() }, onOpen = { listedSetting = it }, onClose = { areAllSettingsOpen = false })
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

/** What the controls take when they are not compact. */
private val CONTROLS_HEIGHT = 390.dp
private val CONTROLS_WIDTH = 352.dp

/** How much of the picture the controls beside it may cover. */
private const val MOST_HIDDEN = 0.15f

/** Below this, everything is below the picture and nothing beside it. */
internal val LEAST_WIDE = 560.dp
private val TINY_HEIGHT = 430.dp

/** From this height on, large tiles fit beside the picture. */
private val ROOMY_HEIGHT = 360.dp

/**
 * The picture gets all the room there is. The controls below it, or beside it if [isWide], lie over it only where both do
 * not fit, unless [isFitted]. The [notices] keep to what is free of them. [corner] stands next to the controls, outside the picture if that leaves room.
 */
@Composable
private fun AroundPicture(isWide: Boolean, isFitted: Boolean, picture: @Composable () -> Unit, notices: @Composable () -> Unit, corner: @Composable () -> Unit, controls: @Composable () -> Unit) =
    Layout(listOf(picture, notices, corner, controls), Modifier.fillMaxSize()) { (pictures, words, corners, panels), constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val free = Constraints(maxWidth = width, maxHeight = height)
        val panel = panels.first().measure(if (isWide) Constraints(maxWidth = min(CONTROLS_WIDTH.roundToPx(), width / 2), minHeight = height, maxHeight = height) else Constraints(minWidth = width, maxWidth = width, maxHeight = height))
        val scopes = corners.first().measure(free)
        val room = if (isWide) IntSize(width - panel.width, height) else IntSize(width, height - panel.height)
        val view = pictures.first().measure(if (isFitted) Constraints(maxWidth = room.width, maxHeight = room.height) else free)
        // If it fits below the picture, the picture makes way for it.
        val spare = room.height - view.height
        val top = if (corners.isNotEmpty() && scopes.width > 0 && spare >= scopes.height) (spare - scopes.height) / 2 else max(0, spare / 2)
        val left = max(0, (room.width - view.width) / 2)
        // They may be wider than an upright picture, but never reach the controls.
        val noticeWidth = if (view.width < LEAST_NOTICES.roundToPx()) room.width else min(view.width, room.width)
        val notice = words.map { it.measure(Constraints(minWidth = noticeWidth, maxWidth = noticeWidth, maxHeight = max(0, room.height - top))) }
        layout(width, height) {
            view.place(left, top)
            notice.forEach { it.place(if (noticeWidth == room.width) 0 else left, top) }
            scopes.place(0, max(0, room.height - scopes.height))
            panel.place(width - panel.width, height - panel.height)
        }
    }

private val LEAST_NOTICES = 300.dp

/** What the finger did on the picture. The picture and the buttons over it both need to know. */
class LiveTouch(point: MutableState<Offset?>, tapped: MutableState<Boolean>) {
    var focusPoint by point
    var hasTapped by tapped
    var hasPicture by mutableStateOf(false)
}

@Composable
fun rememberLiveTouch(): LiveTouch {
    val point = remember { mutableStateOf<Offset?>(null) }
    val tapped = rememberSaveable { mutableStateOf(false) }
    return remember { LiveTouch(point, tapped) }
}

@Composable
fun LiveView(viewModel: CameraViewModel, state: ConnectionState.Connected, status: CameraStatus, tracking: TrackingState, live: LiveTouch = rememberLiveTouch()) {
    val frame by viewModel.liveView.collectAsStateWithLifecycle(null)
    val options by viewModel.monitor.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current

    val current = frame
    SideEffect { live.hasPicture = current != null && !isImporting }
    if (current == null || isImporting) {
        val message = when {
            isImporting -> R.string.live_view_paused
            state.capabilities.canLiveView -> R.string.live_view_waiting
            else -> R.string.live_view_unsupported
        }
        Box(Modifier.aspectRatio(3f / 2f).background(Color.Black).then(if (message == R.string.live_view_waiting) Modifier.skeleton(RectangleShape) else Modifier).padding(24.dp), Alignment.Center) {
            Text(stringResource(message), color = Color.White, textAlign = TextAlign.Center)
        }
        return
    }
    val overlay by viewModel.overlay.collectAsStateWithLifecycle()
    MonitorView(
        current, options, tracking, live.focusPoint, status.focus, overlay?.let { remember(it) { it.asImageBitmap() } },
        onTap = if (!status.canTouchFocus && !tracking.isOn) null else { point ->
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            live.focusPoint = point
            live.hasTapped = true
            viewModel.focusAt(point.x, point.y)
        },
    )
}

/** Everything that is going on, over the picture. The buttons are elsewhere, so that the picture stays free. */
@Composable
fun LiveNotices(viewModel: CameraViewModel, status: CameraStatus, tracking: TrackingState, live: LiveTouch, modifier: Modifier = Modifier) {
    if (!live.hasPicture) return
    val volumeKeys by viewModel.volumeKeys.collectAsStateWithLifecycle()
    val isFullScreen by viewModel.isFullScreen.collectAsStateWithLifecycle()
    val series by viewModel.series.collectAsStateWithLifecycle()
    val shortcutRun by viewModel.shortcutRun.collectAsStateWithLifecycle()
    Column(modifier.padding(vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        if (live.focusPoint != null) IconButton({
            live.focusPoint = null
            viewModel.clearFocus()
        }, Modifier.align(Alignment.Start)) { Icon(Icons.Default.Close, stringResource(R.string.focus_clear), tint = Color.White) }
        Column(Modifier.padding(horizontal = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            val phoneSince by viewModel.recordingSince.collectAsStateWithLifecycle()
            val cameraSince by viewModel.cameraRecordingSince.collectAsStateWithLifecycle()
            phoneSince?.let { RecordingTime(stringResource(R.string.live_recording_short), secondsSince(it)) }
            if (status.isRecording) RecordingTime(null, status.recordingSeconds ?: cameraSince?.let { secondsSince(it) } ?: 0)
            GimbalNotice(viewModel, tracking, Modifier)
            val warnings by viewModel.warnings.collectAsStateWithLifecycle()
            var dismissed by rememberSaveable { mutableStateOf(emptyList<String>()) }
            // One at a time, and gone with a tap until something else comes up.
            warnings.firstOrNull { it.name !in dismissed }?.let { warning ->
                val colors = MaterialTheme.colorScheme
                Text(
                    stringResource(warning.text),
                    Modifier.clip(CircleShape).clickable(onClickLabel = stringResource(R.string.close)) { dismissed = dismissed + warning.name }
                        .background(if (warning.isUrgent) colors.errorContainer else Color.Black.copy(alpha = 0.6f)).padding(horizontal = 12.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = if (warning.isUrgent) colors.onErrorContainer else HeatOrange, style = MaterialTheme.typography.labelMedium,
                )
            }
            val keySet by viewModel.shownKeySet.collectAsStateWithLifecycle()
            keySet?.let {
                Text(
                    stringResource(R.string.keys_now, stringResource(it)), Modifier.background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(horizontal = 12.dp, vertical = 4.dp),
                    color = Color.White, style = MaterialTheme.typography.labelMedium,
                )
            }
            series?.let { SeriesNotice(it, viewModel::stopSeries) }
            val waitsForTap by viewModel.waitsForTap.collectAsStateWithLifecycle()
            shortcutRun?.let { ShortcutNotice(it, waitsForTap, viewModel::continueShortcut, viewModel::stopShortcut) }
            MotionNotices(viewModel)
            if (live.focusPoint == null && status.canTouchFocus && !live.hasTapped && !isFullScreen && !tracking.isOn) Text(
                stringResource(if (volumeKeys == VolumeKeys.Shutter) R.string.focus_hint else R.string.focus_hint_only),
                Modifier.background(Color.Black.copy(alpha = 0.5f), CircleShape).padding(horizontal = 12.dp, vertical = 4.dp),
                color = Color.White, style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

/** Starts, pauses and stops following somebody, while there is a gimbal. [button] draws one the way it has to look there. */
@Composable
fun FollowButtons(viewModel: CameraViewModel, tracking: TrackingState, button: @Composable (icon: Int, title: Int, isOn: Boolean, onClick: () -> Unit) -> Unit) {
    val gimbal by viewModel.gimbalState.collectAsStateWithLifecycle()
    if (tracking.isOn) {
        button(if (tracking.isPaused) R.drawable.ic_gimbal else R.drawable.ic_pause, if (tracking.isPaused) R.string.follow_resume else R.string.follow_pause, tracking.isPaused) { viewModel.setFollowingPaused(!tracking.isPaused) }
        button(R.drawable.ic_stop, R.string.follow_stop, true, viewModel::stopFollowing)
    } else if (gimbal == GimbalState.Ready) button(R.drawable.ic_gimbal, R.string.follow_start, false, viewModel::toggleFollowing)
}

/** What concerns the picture, beside or above it. */
@Composable
private fun PictureButtons(viewModel: CameraViewModel, status: CameraStatus, sheets: ButtonSheets) {
    val buttons by viewModel.buttons.collectAsStateWithLifecycle()
    val tracking by viewModel.tracking.collectAsStateWithLifecycle()
    val button = @Composable { icon: Int, title: Int, isOn: Boolean, onClick: () -> Unit ->
        IconButton(onClick, Modifier.size(40.dp)) { Icon(painterResource(icon), stringResource(title), tint = if (isOn) TrackingOrange else LocalContentColor.current) }
    }
    buttons.top.forEach {
        if (it == CameraButton.Follow) FollowButtons(viewModel, tracking, button)
        // While somebody is followed, there is no room for all of them, and the screen is in use anyway.
        else if (it != CameraButton.Lock || !tracking.isOn) useOf(it, viewModel, status, sheets)?.run { button(it.icon, it.description, isOn, onClick) }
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
    side: CameraButton?,
    sheets: ButtonSheets,
    isCompact: Boolean,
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
    if (state.capabilities.canCapture) Shutter(isCapturing, viewModel, if (isCompact) 72.dp else 84.dp)
    Box(Modifier.size(64.dp), Alignment.Center) {
        if (side != null) useOf(side, viewModel, status, sheets)?.run {
            FilledIconButton(onClick, Modifier.size(52.dp), colors = if (isOn) IconButtonDefaults.filledIconButtonColors() else IconButtonDefaults.filledTonalIconButtonColors()) {
                Icon(painterResource(side.icon), stringResource(side.description))
            }
        }
    }
}

private val RecordRed = Color(0xffe5342b)

@Composable
fun RecordButton(isRecording: Boolean, size: Dp = 56.dp, onClick: () -> Unit) {
    val label = stringResource(if (isRecording) R.string.record_stop else R.string.record_start)
    val side by animateDpAsState(size * if (isRecording) 0.4f else 0.72f, bouncy(), label = "record size")
    val corner by animateDpAsState(if (isRecording) size * 0.1f else size * 0.36f, label = "record shape")
    Box(
        Modifier.size(size).border(size / 19, Color.White, CircleShape).clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        Alignment.Center,
    ) { Box(Modifier.size(side).background(RecordRed, RoundedCornerShape(corner))) }
}

@Composable
fun Shutter(isCapturing: Boolean, viewModel: CameraViewModel, size: Dp = 84.dp) {
    val haptics = LocalHapticFeedback.current
    val label = stringResource(R.string.shutter)
    var isPressed by remember { mutableStateOf(false) }
    val gap by animateDpAsState(if (isPressed || isCapturing) 14.dp else 7.dp, bouncy(), label = "shutter press")
    Box(
        Modifier
            .size(size)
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

/** The buttons that somebody chose. Holding one of them arranges them anew. */
@Composable
private fun ToolRow(buttons: List<CameraButton>, viewModel: CameraViewModel, status: CameraStatus, sheets: ButtonSheets, isCompact: Boolean, onArrange: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.spacedBy(6.dp)) {
        buttons.forEach { button -> useOf(button, viewModel, status, sheets)?.let { Tool(button, it, isCompact, onArrange) } }
    }

/** All share the width, so that none is ever out of sight. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowScope.Tool(button: CameraButton, use: ButtonUse, isCompact: Boolean, onArrange: () -> Unit) {
    val label = stringResource(button.description)
    val colors = MaterialTheme.colorScheme
    val color = if (use.isOn) colors.onPrimary else colors.onSurface
    Column(
        Modifier.weight(1f).clip(MaterialTheme.shapes.medium).background(if (use.isOn) colors.primary else colors.surfaceContainer)
            .combinedClickable(role = Role.Button, onLongClickLabel = stringResource(R.string.buttons_arrange), onLongClick = onArrange, onClick = use.onClick)
            .semantics { contentDescription = label }.heightIn(min = 40.dp).padding(horizontal = 2.dp, vertical = 6.dp),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(button.icon), null, Modifier.size(20.dp), tint = color)
        if (!isCompact) Text(stringResource(button.title), color = color, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
private fun AllSettingsSheet(settings: List<CameraSetting>, onArrange: () -> Unit, onOpen: (SettingKind) -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
            item(key = "arrange") {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onArrange).padding(horizontal = 24.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_tune), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.buttons_arrange), color = MaterialTheme.colorScheme.primary)
                }
            }
            settings.groupBy { it.kind.group }.toSortedMap().forEach { (group, members) ->
                item(key = group.name) {
                    Row(Modifier.padding(start = 28.dp, top = 20.dp, bottom = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        val color = MaterialTheme.colorScheme.primary
                        Icon(painterResource(group.icon), null, Modifier.size(20.dp), tint = color)
                        Text(stringResource(group.title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = color)
                    }
                    SoftCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        members.forEachIndexed { index, setting ->
                            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            SettingRow(setting) { onOpen(setting.kind) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingRow(setting: CameraSetting, onOpen: () -> Unit) {
    val canOpen = setting.options.isNotEmpty()
    val color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (canOpen) 1f else 0.38f)
    Row(Modifier.fillMaxWidth().clickable(enabled = canOpen, onClick = onOpen).heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(stringResource(setting.kind.title), Modifier.weight(1f), color = color)
        setting.current.symbol?.let { Icon(painterResource(it.icon), null, Modifier.size(20.dp), tint = color) }
        Text(setting.current.label, color = color, fontWeight = FontWeight.Medium)
        if (!canOpen) Icon(painterResource(R.drawable.ic_lock), stringResource(R.string.unavailable), Modifier.size(16.dp), tint = color)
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
        QuietButton(viewModel::keepOnionSkin) { Text(stringResource(R.string.onion_now)) }
        if (overlay != null) QuietButton(viewModel::clearOverlay) { Text(stringResource(R.string.overlay_remove)) }
        FilterChip(options.overlayFollows, { onChange(options.copy(overlayFollows = !options.overlayFollows)) }, { Text(stringResource(R.string.onion_after)) })
        FilterChip(options.overlayEdges, { onChange(options.copy(overlayEdges = !options.overlayEdges)) }, { Text(stringResource(R.string.onion_edges)) })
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
            Chips(R.string.picture_size, listOf(false, true), options.isFitted, { onChange(options.copy(isFitted = it)) }) { stringResource(if (it) R.string.picture_fit else R.string.picture_fill) }
            Text(stringResource(if (options.isFitted) R.string.picture_fit_body else R.string.picture_fill_body), style = MaterialTheme.typography.bodySmall)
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
            val along by viewModel.recordsAlong.collectAsStateWithLifecycle()
            val withSound by viewModel.recordsSound.collectAsStateWithLifecycle()
            val context = LocalContext.current
            val askSound = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) viewModel.setRecordsSound(true) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(along, { viewModel.setRecordsAlong(!along) }, { Text(stringResource(R.string.record_along)) })
                FilterChip(withSound, {
                    if (withSound) viewModel.setRecordsSound(false)
                    else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) viewModel.setRecordsSound(true)
                    else askSound.launch(Manifest.permission.RECORD_AUDIO)
                }, { Text(stringResource(R.string.record_sound)) })
            }
            Text(stringResource(R.string.record_along_body), style = MaterialTheme.typography.bodySmall)
            val isCleanOn by viewModel.isCleanOutputOn.collectAsStateWithLifecycle()
            Text(stringResource(R.string.clean_output), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.clean_output_body), style = MaterialTheme.typography.bodySmall)
            FilterChip(isCleanOn, { viewModel.setCleanOutput(!isCleanOn) }, { Text(stringResource(if (isCleanOn) R.string.on else R.string.off)) })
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
