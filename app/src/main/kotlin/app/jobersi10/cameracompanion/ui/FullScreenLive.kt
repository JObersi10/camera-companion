package app.jobersi10.cameracompanion.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import app.jobersi10.cameracompanion.core.CameraSetting
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.core.CameraStatus
import app.jobersi10.cameracompanion.core.ConnectionState
import app.jobersi10.cameracompanion.core.SettingKind

private val SHOWN_SETTINGS = listOf(
    SettingKind.ExposureMode, SettingKind.ShutterSpeed, SettingKind.Aperture, SettingKind.Iso, SettingKind.ExposureCompensation, SettingKind.WhiteBalance,
)
private val Glass = Color.Black.copy(alpha = 0.5f)

/** The live view as large as the phone allows. One button shows and hides everything else. */
@Composable
fun FullScreenLive(viewModel: CameraViewModel, state: ConnectionState.Connected, status: CameraStatus, snackbar: SnackbarHostState) {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        viewModel.isLiveViewShown = state.capabilities.canCapture
        onDispose {
            view.keepScreenOn = false
            viewModel.isLiveViewShown = false
        }
    }
    var showsButtons by rememberSaveable { mutableStateOf(true) }
    var opened by remember { mutableStateOf<SettingKind?>(null) }
    var areAccessoriesOpen by remember { mutableStateOf(false) }
    var isGimbalOpen by remember { mutableStateOf(false) }
    var isZooming by remember { mutableStateOf(false) }
    val tracking by viewModel.tracking.collectAsStateWithLifecycle()
    val isCapturing by viewModel.isCapturing.collectAsStateWithLifecycle()
    val leave = { viewModel.setFullScreen(false) }
    BackHandler(onBack = leave)
    val options by viewModel.monitor.collectAsStateWithLifecycle()
    val live = rememberLiveTouch()
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val isWide = maxWidth > maxHeight && maxWidth >= LEAST_WIDE
        // On half a screen, the picture would have no room at all beside so much else.
        val isLow = !isWide && maxHeight < 560.dp
        val picture = @Composable { LiveView(viewModel, state, status, tracking, live) }
        val notices = @Composable { LiveNotices(viewModel, status, tracking, live, Modifier.fillMaxWidth()) }
        val hide = @Composable {
            GlassButton(if (showsButtons) R.drawable.ic_buttons_hide else R.drawable.ic_buttons_show, if (showsButtons) R.string.buttons_hide else R.string.buttons_show) { showsButtons = !showsButtons }
        }
        val accessories = @Composable { GlassButton(R.drawable.ic_accessories, R.string.accessories) { areAccessoriesOpen = true } }
        val zoom = @Composable { if (status.zoom != null) GlassButton(R.drawable.ic_zoom, R.string.zoom) { isZooming = !isZooming } }
        val small = @Composable { GlassButton(R.drawable.ic_full_screen_leave, R.string.full_screen_leave, onClick = leave) }
        val follow = @Composable { FollowButtons(viewModel, tracking) { icon, title, isOn, onClick -> GlassButton(icon, title, isOn, onClick) } }
        val record = @Composable { if (state.capabilities.canRecord) RecordButton(status.isRecording) { viewModel.setRecording(!status.isRecording) } else Box(Modifier.size(56.dp)) }
        val shutter = @Composable { if (state.capabilities.canCapture) Shutter(isCapturing, viewModel, if (isLow) 64.dp else 84.dp) }
        val shown = SHOWN_SETTINGS.mapNotNull { kind -> status.settings.find { it.kind == kind } }
        val settings = @Composable { modifier: Modifier -> Row(modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { shown.forEach { Setting(it) { opened = it.kind } } } }
        val statusPill = @Composable { Box(Modifier.background(Glass, CircleShape).padding(horizontal = 14.dp, vertical = 10.dp)) { StatusText(status, gimbalBattery(viewModel), isShort = true) } }
        val rocker = @Composable { modifier: Modifier -> status.zoom?.takeIf { isZooming }?.let { ZoomRocker(it, modifier, zoomText(status), onZoom = viewModel::zoom) } ?: Unit }
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            when {
                !showsButtons -> {
                    Box(Modifier.fillMaxSize(), Alignment.Center) { picture() }
                    Box(Modifier.padding(end = 60.dp)) { notices() }
                    Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) { hide() }
                    Scopes(viewModel, Modifier.align(Alignment.BottomStart).padding(12.dp))
                }
                // Everything stands beside the picture, which has the whole height.
                isWide && options.isFitted -> Row(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxHeight().width(104.dp).verticalScroll(rememberScrollState()).padding(12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                        StatusText(status, gimbalBattery(viewModel), isUpright = true)
                        if (status.isRecording) MarkColumn(viewModel.takes)
                        shown.forEach { Setting(it, Modifier.fillMaxWidth()) { opened = it.kind } }
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        Box(Modifier.fillMaxSize(), Alignment.Center) { picture() }
                        notices()
                        Scopes(viewModel, Modifier.align(Alignment.BottomStart).padding(8.dp))
                        rocker(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).width(300.dp))
                    }
                    Column(Modifier.fillMaxHeight().width(124.dp).padding(vertical = 12.dp), Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { small(); hide() }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { accessories(); zoom() }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { follow() }
                        }
                        shutter()
                        record()
                    }
                }
                isWide -> {
                    Box(Modifier.fillMaxSize(), Alignment.Center) { picture() }
                    Column(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            statusPill()
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { follow(); accessories(); zoom(); small(); hide() }
                        }
                        Column(Modifier.padding(end = 124.dp)) {
                            if (status.isRecording) Box(Modifier.align(Alignment.CenterHorizontally).width(400.dp)) { MarkRow(viewModel.takes) }
                            notices()
                        }
                    }
                    Column(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 124.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
                        Scopes(viewModel)
                        rocker(Modifier.width(320.dp))
                        settings(Modifier)
                    }
                    Column(Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 24.dp), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) { shutter(); record() }
                }
                else -> {
                    val top = @Composable {
                        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp), Arrangement.spacedBy(8.dp, Alignment.End)) { follow(); accessories(); zoom(); small(); hide() }
                        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), Alignment.Center) { statusPill() }
                        if (status.isRecording) MarkRow(viewModel.takes)
                    }
                    val bottom = @Composable {
                        Scopes(viewModel, Modifier.padding(horizontal = 12.dp))
                        rocker(Modifier)
                        settings(Modifier.padding(horizontal = 12.dp))
                        Row(Modifier.fillMaxWidth().padding(bottom = if (isLow) 8.dp else 24.dp), Arrangement.spacedBy(40.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { record(); shutter(); Box(Modifier.size(56.dp)) }
                    }
                    if (options.isFitted) Column(Modifier.fillMaxSize()) {
                        top()
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            Box(Modifier.fillMaxSize(), Alignment.Center) { picture() }
                            notices()
                        }
                        Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(if (isLow) 8.dp else 16.dp), Alignment.CenterHorizontally) { bottom() }
                    } else {
                        Box(Modifier.fillMaxSize(), Alignment.Center) { picture() }
                        Column { top(); notices() }
                        Column(Modifier.align(Alignment.BottomCenter), Arrangement.spacedBy(if (isLow) 8.dp else 16.dp), Alignment.CenterHorizontally) { bottom() }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
    if (areAccessoriesOpen) AccessoriesSheet(viewModel, onOpenGimbal = { areAccessoriesOpen = false; isGimbalOpen = true }) { areAccessoriesOpen = false }
    if (isGimbalOpen) GimbalSheet(viewModel, tracking) { isGimbalOpen = false }
    status.settings.firstOrNull { it.kind == opened }?.let { setting -> SettingSheet(setting, onPick = { viewModel.change(setting.kind, it) }) { opened = null } }
}

@Composable
private fun GlassButton(icon: Int, title: Int, isOn: Boolean = false, onClick: () -> Unit) =
    IconButton(onClick, Modifier.size(48.dp).background(Glass, CircleShape)) { Icon(painterResource(icon), stringResource(title), tint = if (isOn) TrackingOrange else Color.White) }

@Composable
private fun Setting(setting: CameraSetting, modifier: Modifier = Modifier, onOpen: () -> Unit) = Column(
    modifier.clip(MaterialTheme.shapes.small).background(Glass).clickable(setting.options.isNotEmpty(), onClick = onOpen).padding(horizontal = 12.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
) {
    Text(stringResource(setting.kind.title), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(setting.current.label, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
