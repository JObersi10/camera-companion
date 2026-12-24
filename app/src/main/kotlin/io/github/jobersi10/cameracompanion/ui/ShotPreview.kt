package io.github.jobersi10.cameracompanion.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.CameraShot

/** Looks at photos that are still on the camera. Swipe for the next one. */
@Composable
fun ShotPreview(
    shots: List<CameraShot>,
    startIndex: Int,
    viewModel: ImportViewModel,
    isBusy: Boolean,
    onImport: (CameraShot) -> Unit,
    onClose: () -> Unit,
    selection: Set<Long> = emptySet(),
    stars: List<Long> = emptyList(),
    onSwipe: () -> Unit = { },
) {
    val pager = rememberPagerState(startIndex) { shots.size }
    val zoom = remember { ZoomState() }
    var playing by remember { mutableStateOf<Long?>(null) }
    // The sharpest one is found a moment after the stack was opened.
    LaunchedEffect(startIndex) { if (pager.currentPage != startIndex) pager.scrollToPage(startIndex) }
    LaunchedEffect(pager) { pager.interactionSource.interactions.collect { onSwipe() } }
    LaunchedEffect(pager.settledPage) {
        zoom.reset()
        playing = null
    }
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { } }) {
        HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoom.isZoomed, key = { shots[it].id }) { page ->
            PhotoPage(
                shots[page].id, load = { viewModel.preview(shots[page]) }, isCurrent = page == pager.currentPage,
                zoom = if (page == pager.currentPage) zoom else remember { ZoomState() },
                unreadable = R.string.preview_missing, onTap = { },
            )
        }
        val shot = shots.getOrNull(pager.currentPage) ?: return@Box
        val video = remember(shot.id) { viewModel.video(shot) }
        if (video != null && playing == shot.id) CameraVideoPlayer(video, isOriginal = shot.preview == null)
        else if (video != null) FilledIconButton({ playing = shot.id }, Modifier.align(Alignment.Center).size(72.dp), enabled = !isBusy) {
            Icon(Icons.Default.PlayArrow, stringResource(R.string.play), Modifier.size(40.dp))
        }
        Row(
            Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.5f)).statusBarsPadding().padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClose) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back), tint = Color.White) }
            Text(shot.files.joinToString("  ") { it.name }, Modifier.weight(1f), color = Color.White, maxLines = 1)
            if (shot.id in stars) Icon(painterResource(R.drawable.ic_star), stringResource(R.string.sharpest), tint = StarYellow)
            if (selection.isNotEmpty()) Text(stringResource(R.string.import_selected, selection.size), color = Color.White)
            SelectCircle(shot.id in selection, shot.files.first().name, Modifier) { viewModel.toggle(shot) }
        }
        Button(
            onClick = {
                // The camera cannot send two things at once.
                playing = null
                onImport(shot)
            },
            modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp),
            enabled = !isBusy && !viewModel.isImported(shot),
        ) {
            Text(stringResource(if (viewModel.isImported(shot)) R.string.imported else if (video != null) R.string.preview_import_video else R.string.preview_import))
        }
    }
}
