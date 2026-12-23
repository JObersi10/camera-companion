package io.github.jobersi10.cameracompanion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jobersi10.cameracompanion.R

/** The live view in a small window over other apps. Android keeps touches there for itself, so its buttons belong to [WindowButtons]. */
@Composable
fun SmallWindow(viewModel: CameraViewModel) {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        viewModel.isLiveViewShown = true
        onDispose {
            view.keepScreenOn = false
            viewModel.isLiveViewShown = false
        }
    }
    val frame by viewModel.liveView.collectAsStateWithLifecycle(null)
    val options by viewModel.monitor.collectAsStateWithLifecycle()
    val tracking by viewModel.tracking.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val since by viewModel.cameraRecordingSince.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
        val current = frame
        if (current == null) Text(stringResource(R.string.live_view_waiting), Modifier.padding(8.dp), Color.White, textAlign = TextAlign.Center)
        else MonitorView(current, options, tracking, focusPoint = null, status.focus, overlay = null, onTap = null)
        if (status.isRecording) Box(Modifier.align(Alignment.BottomStart).padding(6.dp)) { RecordingTime(null, status.recordingSeconds ?: since?.let { secondsSince(it) } ?: 0) }
    }
}
