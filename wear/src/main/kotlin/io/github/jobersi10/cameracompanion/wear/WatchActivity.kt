package io.github.jobersi10.cameracompanion.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import io.github.jobersi10.cameracompanion.core.WatchAction
import io.github.jobersi10.cameracompanion.core.WatchState
import kotlinx.coroutines.launch

class WatchActivity : ComponentActivity() {
    private val link by viewModels<PhoneLink>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { link.run() } }
        setContent { MaterialTheme { AppScaffold { Watch(link) } } }
    }
}

@Composable
private fun Watch(link: PhoneLink) {
    val phone by link.phone.collectAsStateWithLifecycle()
    val state by link.state.collectAsStateWithLifecycle()
    when {
        phone != Phone.Found -> Message(stringResource(if (phone == Phone.Looking) R.string.looking else R.string.no_phone))
        !state.isConnected -> Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Text(state.camera ?: stringResource(R.string.not_connected), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            if (state.isBusy) Text(stringResource(R.string.connecting))
            else if (state.camera != null) {
                Button({ link.ask(WatchAction.Connect) }) { Text(stringResource(R.string.connect)) }
                Text(stringResource(R.string.connect_hint), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
            }
        }
        else -> {
            val pager = androidx.wear.compose.foundation.pager.rememberPagerState { 4 }
            HorizontalPagerScaffold(pager) {
                HorizontalPager(pager) { page ->
                    when (page) {
                        0 -> RemotePage(link, state)
                        1 -> TakePage(link, state)
                        2 -> GimbalPage(link, state)
                        else -> SettingsPage(link, state)
                    }
                }
            }
        }
    }
}

@Composable
private fun Message(text: String) = Box(Modifier.fillMaxSize().padding(28.dp), Alignment.Center) { Text(text, textAlign = TextAlign.Center) }

private val Red = Color(0xffff4d43)
private val Shade = Color.Black.copy(alpha = 0.55f)

/** The picture lies behind the two buttons that matter most. */
@Composable
private fun RemotePage(link: PhoneLink, state: WatchState) = Box(Modifier.fillMaxSize().background(Color.Black)) {
    val picture by link.picture.collectAsStateWithLifecycle()
    picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    val haptics = LocalHapticFeedback.current
    Row(Modifier.align(Alignment.TopCenter).padding(top = 28.dp).clip(CircleShape).background(Shade).padding(horizontal = 10.dp, vertical = 3.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        if (state.isRecording) {
            Box(Modifier.size(8.dp).background(Red, CircleShape))
            Text(stringResource(R.string.time, state.recordingSeconds / 60, state.recordingSeconds % 60), style = MaterialTheme.typography.labelMedium)
        }
        state.battery?.let { Text(stringResource(R.string.percent, it), style = MaterialTheme.typography.labelMedium) }
    }
    Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        val shutter = stringResource(R.string.shutter)
        Box(
            Modifier.size(56.dp).clip(CircleShape).background(Shade).border(3.dp, Color.White, CircleShape).padding(7.dp).background(Color.White, CircleShape)
                .clickable(role = Role.Button) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); link.ask(WatchAction.Shutter) }.semantics { contentDescription = shutter },
        )
        val record = stringResource(if (state.isRecording) R.string.stop else R.string.record)
        Box(
            Modifier.size(56.dp).clip(CircleShape).background(Shade).border(3.dp, Color.White, CircleShape)
                .clickable(role = Role.Button) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); link.ask(WatchAction.Record) }.semantics { contentDescription = record },
            Alignment.Center,
        ) { Box(if (state.isRecording) Modifier.size(20.dp).background(Red, MaterialTheme.shapes.extraSmall) else Modifier.size(34.dp).background(Red, CircleShape)) }
    }
}

@Composable
private fun TakePage(link: PhoneLink, state: WatchState) = Column(Modifier.fillMaxSize().padding(16.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    Text(stringResource(R.string.take, state.scene ?: "1", state.take ?: 1), style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Round(link, R.drawable.ic_check, R.string.good, WatchAction.Good, Color(0xff2e9e5b))
        Round(link, R.drawable.ic_heart_full, R.string.favourite, WatchAction.Favourite, Color(0xffb08a00))
        Round(link, R.drawable.ic_reject, R.string.bad, WatchAction.Bad, Color(0xffb3362f))
    }
}

@Composable
private fun Round(link: PhoneLink, icon: Int, title: Int, action: WatchAction, color: Color = MaterialTheme.colorScheme.surfaceContainer) {
    val haptics = LocalHapticFeedback.current
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(color).clickable(role = Role.Button) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); link.ask(action) }, Alignment.Center,
    ) { Icon(painterResource(icon), stringResource(title), Modifier.size(24.dp), tint = Color.White) }
}

@Composable
private fun GimbalPage(link: PhoneLink, state: WatchState) {
    if (!state.hasGimbal) return Message(stringResource(R.string.no_gimbal))
    if (!state.canFollow) return Message(stringResource(R.string.open_phone))
    Box(Modifier.fillMaxSize()) {
        Turn(link, R.string.up, WatchAction.Up, 0f, Modifier.align(Alignment.TopCenter).padding(top = 22.dp))
        Turn(link, R.string.down, WatchAction.Down, 180f, Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp))
        Turn(link, R.string.left, WatchAction.Left, 270f, Modifier.align(Alignment.CenterStart).padding(start = 8.dp))
        Turn(link, R.string.right, WatchAction.Right, 90f, Modifier.align(Alignment.CenterEnd).padding(end = 8.dp))
        Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(6.dp)) {
            val on = MaterialTheme.colorScheme.primary
            val off = MaterialTheme.colorScheme.surfaceContainer
            if (state.isFollowing) {
                Round(link, R.drawable.ic_stop, R.string.follow_stop, WatchAction.Follow, Red)
                Round(link, R.drawable.ic_pause, if (state.isPaused) R.string.resume else R.string.pause, WatchAction.Pause, if (state.isPaused) on else off)
            } else Round(link, R.drawable.ic_gimbal, R.string.follow, WatchAction.Follow, off)
        }
        state.gimbalBattery?.let { Text(stringResource(R.string.percent, it), Modifier.align(Alignment.Center).padding(top = 72.dp), style = MaterialTheme.typography.labelSmall) }
    }
}

/** Turns for as long as the finger stays on it. */
@Composable
private fun Turn(link: PhoneLink, title: Int, action: WatchAction, degrees: Float, modifier: Modifier) {
    val latest by rememberUpdatedState(link)
    Box(
        modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer).pointerInput(action) {
            awaitEachGesture {
                awaitFirstDown().consume()
                latest.ask(action)
                waitForUpOrCancellation()
                latest.ask(WatchAction.StopTurning)
            }
        },
        Alignment.Center,
    ) { Icon(painterResource(R.drawable.ic_arrow), stringResource(title), Modifier.size(28.dp).rotate(degrees), tint = Color.White) }
}

@Composable
private fun SettingsPage(link: PhoneLink, state: WatchState) = Column(Modifier.fillMaxSize().padding(horizontal = 18.dp), Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    Stepper(link, R.string.iso, state.iso, WatchAction.IsoDown, WatchAction.IsoUp)
    Stepper(link, R.string.shutter_speed, state.shutter, WatchAction.ShutterSlower, WatchAction.ShutterFaster)
    Stepper(link, R.string.aperture, state.aperture, WatchAction.ApertureOpen, WatchAction.ApertureClose)
}

@Composable
private fun Stepper(link: PhoneLink, title: Int, value: String?, less: WatchAction, more: WatchAction) = Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    val name = stringResource(title)
    @Composable
    fun step(sign: String, description: Int, action: WatchAction) {
        val text = name + ", " + stringResource(description)
        Box(Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer).clickable(value != null, role = Role.Button) { link.ask(action) }.semantics { contentDescription = text }, Alignment.Center) {
            Text(sign, style = MaterialTheme.typography.titleLarge)
        }
    }
    step("−", R.string.less, less)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value ?: "–", style = MaterialTheme.typography.titleMedium, maxLines = 1)
    }
    step("+", R.string.more, more)
}
