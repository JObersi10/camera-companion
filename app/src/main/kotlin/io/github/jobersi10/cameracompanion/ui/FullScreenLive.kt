package io.github.jobersi10.cameracompanion.ui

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
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.core.SettingKind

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
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val isWide = maxWidth > maxHeight
        Box(Modifier.fillMaxSize(), Alignment.Center) { LiveView(viewModel, state, status, tracking) }
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Row(Modifier.align(Alignment.TopEnd).padding(12.dp), Arrangement.spacedBy(8.dp)) {
                if (showsButtons) GlassButton(R.drawable.ic_accessories, R.string.accessories) { areAccessoriesOpen = true }
                if (showsButtons && status.zoom != null) GlassButton(R.drawable.ic_zoom, R.string.zoom) { isZooming = !isZooming }
                if (showsButtons) GlassButton(R.drawable.ic_full_screen_leave, R.string.full_screen_leave, leave)
                GlassButton(
                    if (showsButtons) R.drawable.ic_buttons_hide else R.drawable.ic_buttons_show, if (showsButtons) R.string.buttons_hide else R.string.buttons_show,
                ) { showsButtons = !showsButtons }
            }
            if (showsButtons) {
                if (status.isRecording) Box(Modifier.align(Alignment.TopCenter).padding(top = 72.dp).width(400.dp)) { MarkRow(viewModel.takes) }
                Row(Modifier.align(Alignment.TopStart).padding(12.dp).background(Glass, CircleShape).padding(horizontal = 14.dp, vertical = 10.dp)) { StatusText(status, gimbalBattery(viewModel)) }
                val record = @Composable { if (state.capabilities.canRecord) RecordButton(status.isRecording) { viewModel.setRecording(!status.isRecording) } else Box(Modifier.size(56.dp)) }
                val shutter = @Composable { if (state.capabilities.canCapture) Shutter(isCapturing, viewModel) }
                val settings = @Composable { modifier: Modifier ->
                    Row(modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                        SHOWN_SETTINGS.mapNotNull { kind -> status.settings.find { it.kind == kind } }.forEach { setting ->
                            Column(
                                Modifier.clip(MaterialTheme.shapes.small).background(Glass).clickable(setting.options.isNotEmpty()) { opened = setting.kind }.padding(horizontal = 14.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(stringResource(setting.kind.title), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
                                Text(setting.current.label, color = Color.White, style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
                if (isWide) {
                    status.zoom?.takeIf { isZooming }?.let { ZoomRocker(it, Modifier.align(Alignment.BottomStart).padding(bottom = 84.dp).width(320.dp), zoomText(status), onZoom = viewModel::zoom) }
                    Column(Modifier.align(Alignment.CenterEnd).padding(end = 20.dp), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) { shutter(); record() }
                    settings(Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 120.dp, bottom = 12.dp))
                } else Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                    status.zoom?.takeIf { isZooming }?.let { ZoomRocker(it, text = zoomText(status), onZoom = viewModel::zoom) }
                    settings(Modifier.padding(horizontal = 12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(40.dp), verticalAlignment = Alignment.CenterVertically) { record(); shutter(); Box(Modifier.size(56.dp)) }
                }
            }
        }
        Scopes(viewModel, Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 64.dp))
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
    if (areAccessoriesOpen) AccessoriesSheet(viewModel, onOpenGimbal = { areAccessoriesOpen = false; isGimbalOpen = true }) { areAccessoriesOpen = false }
    if (isGimbalOpen) GimbalSheet(viewModel, tracking) { isGimbalOpen = false }
    status.settings.firstOrNull { it.kind == opened }?.let { setting -> SettingSheet(setting, onPick = { viewModel.change(setting.kind, it) }) { opened = null } }
}

@Composable
private fun GlassButton(icon: Int, title: Int, onClick: () -> Unit) =
    IconButton(onClick, Modifier.size(48.dp).background(Glass, CircleShape)) { Icon(painterResource(icon), stringResource(title), tint = Color.White) }
