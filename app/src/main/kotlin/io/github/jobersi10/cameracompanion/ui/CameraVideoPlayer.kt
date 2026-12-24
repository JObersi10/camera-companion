package io.github.jobersi10.cameracompanion.ui

import android.net.Uri
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.video.CameraVideo
import io.github.jobersi10.cameracompanion.video.CameraVideoSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Plays a video straight from the card, without importing it. [isOriginal] when the camera has no small version of it. */
@OptIn(UnstableApi::class)
@Composable
fun CameraVideoPlayer(video: CameraVideo, isOriginal: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val view = LocalView.current
    val player = remember(video) {
        ExoPlayer.Builder(context).build().apply {
            setMediaSource(ProgressiveMediaSource.Factory { CameraVideoSource(video) }.createMediaSource(MediaItem.fromUri(Uri.EMPTY)))
            playWhenReady = true
            prepare()
        }
    }
    var ratio by remember(video) { mutableFloatStateOf(16f / 9) }
    var isPlaying by remember(video) { mutableStateOf(false) }
    var isWaiting by remember(video) { mutableStateOf(true) }
    var hasFailed by remember(video) { mutableStateOf(false) }
    var position by remember(video) { mutableLongStateOf(0L) }
    var duration by remember(video) { mutableLongStateOf(0L) }
    var dragged by remember(video) { mutableStateOf<Float?>(null) }
    DisposableEffect(player) {
        player.addListener(object : Player.Listener {
            override fun onEvents(source: Player, events: Player.Events) {
                isPlaying = source.playWhenReady && source.playbackState != Player.STATE_ENDED
                isWaiting = source.playbackState == Player.STATE_BUFFERING
                duration = source.duration.coerceAtLeast(0)
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) ratio = size.width * size.pixelWidthHeightRatio / size.height
            }

            override fun onPlayerError(error: PlaybackException) {
                hasFailed = true
            }
        })
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            player.release()
        }
    }
    // The camera would go on sending while nobody looks.
    LifecycleStartEffect(player) { onStopOrDispose { player.playWhenReady = false } }
    LaunchedEffect(player) {
        while (isActive) {
            position = player.currentPosition
            delay(100)
        }
    }
    Box(modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
        AndroidView({ TextureView(it).apply { isOpaque = false } }, Modifier.aspectRatio(ratio), update = { player.setVideoTextureView(it) })
        if (hasFailed) Text(stringResource(R.string.camera_video_failed), Modifier.padding(32.dp), color = Color.White, textAlign = TextAlign.Center)
        else if (isWaiting) CircularProgressIndicator(color = Color.White)
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.5f)).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp)) {
            if (isOriginal) Text(stringResource(R.string.camera_video_original), color = Color.White, style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledIconButton({
                    if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                    player.playWhenReady = !isPlaying
                }, Modifier.size(48.dp), enabled = !hasFailed) {
                    if (isPlaying) Icon(painterResource(R.drawable.ic_pause), stringResource(R.string.pause)) else Icon(Icons.Default.PlayArrow, stringResource(R.string.play))
                }
                val label = stringResource(R.string.video_timeline)
                Slider(
                    dragged ?: if (duration > 0) (position / duration.toFloat()).coerceIn(0f, 1f) else 0f, { dragged = it },
                    Modifier.weight(1f).semantics { contentDescription = label }, enabled = duration > 0 && !hasFailed,
                    // Only once the finger is lifted, because the camera has to send another part of the file.
                    onValueChangeFinished = {
                        dragged?.let { player.seekTo((it * duration).toLong()) }
                        dragged = null
                    },
                )
                Text(clock(((duration - position).coerceAtLeast(0) / 1000).toInt()), color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
