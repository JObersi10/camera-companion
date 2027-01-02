package app.jobersi10.cameracompanion.wear

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.BasicSwipeToDismissBox
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.PagerState
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import app.jobersi10.cameracompanion.core.WatchAction
import app.jobersi10.cameracompanion.core.WatchSetting
import app.jobersi10.cameracompanion.core.WatchState
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** What the watch asks the phone for. */
interface Asking {
    fun ask(action: WatchAction)
    fun step(setting: WatchSetting, isUp: Boolean)
    fun run(shortcutId: String)

    /** Speeds from -1 to 1. It has to be repeated, because the phone stops the gimbal when nothing comes. */
    fun turn(pan: Float, tilt: Float)
}

private enum class Page { Settings, Setting, Gimbal, Shortcuts, Takes, Zoom }

private val Red = Color(0xffff4d43)
private val Shade = Color.Black.copy(alpha = 0.55f)

/** The picture with one button, a menu beside it, and a page of its own for everything in that menu. */
@Composable
fun WatchApp(phone: Phone, state: WatchState, picture: Bitmap?, asking: Asking) {
    var pages by remember { mutableStateOf(emptyList<Page>()) }
    var setting by remember { mutableStateOf<String?>(null) }
    var timer by rememberSaveable { mutableIntStateOf(0) }
    // Out here, so that one comes back to the menu from its pages.
    val pager = rememberPagerState { 2 }
    when {
        phone != Phone.Found -> return Message(stringResource(if (phone == Phone.Looking) R.string.looking else R.string.no_phone))
        !state.isConnected -> return Connect(state, asking)
    }
    val back = { pages = pages.dropLast(1) }
    val show = @Composable { page: Page? ->
        when (page) {
            null -> Home(pager, state, picture, asking, timer, onTimer = { timer = TIMERS[(TIMERS.indexOf(timer) + 1) % TIMERS.size] }) { pages = pages + it }
            Page.Settings -> Settings(state) { setting = it.kind; pages = pages + Page.Setting }
            Page.Setting -> state.settings.find { it.kind == setting }?.let { Adjust(it, asking) } ?: Message(stringResource(R.string.not_now))
            Page.Gimbal -> Gimbal(state, asking)
            Page.Shortcuts -> Shortcuts(state, asking)
            Page.Takes -> Takes(state, asking)
            Page.Zoom -> Zoom(asking)
        }
    }
    BackHandler(pages.isNotEmpty(), back)
    if (pages.isEmpty()) show(null)
    else BasicSwipeToDismissBox(back, backgroundKey = pages.dropLast(1).lastOrNull() ?: "home", contentKey = pages.last()) { isBackground -> show(if (isBackground) pages.dropLast(1).lastOrNull() else pages.last()) }
}

@Composable
private fun Message(text: String) = Box(Modifier.fillMaxSize().padding(28.dp), Alignment.Center) { Text(text, textAlign = TextAlign.Center) }

@Composable
private fun Connect(state: WatchState, asking: Asking) = Column(Modifier.fillMaxSize().padding(28.dp), Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    Text(state.camera ?: stringResource(R.string.not_connected), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
    if (state.isBusy) Text(stringResource(R.string.connecting))
    else if (state.camera != null) {
        Button({ asking.ask(WatchAction.Connect) }) { Text(stringResource(R.string.connect)) }
        Text(stringResource(R.string.connect_hint), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
    }
}

/** Off, or how many seconds the shutter waits. */
private val TIMERS = listOf(0, 3, 10)

@Composable
private fun Home(pager: PagerState, state: WatchState, picture: Bitmap?, asking: Asking, timer: Int, onTimer: () -> Unit, onOpen: (Page) -> Unit) {
    HorizontalPagerScaffold(pager) {
        HorizontalPager(pager) { page -> if (page == 0) Live(state, picture, asking, timer) else Menu(state, asking, timer, onTimer, onOpen) }
    }
}

/** Only what one needs without looking: the picture, one button, and the time of a recording. A tap on the picture leaves only the picture. */
@Composable
private fun Live(state: WatchState, picture: Bitmap?, asking: Asking, timer: Int) = Box(Modifier.fillMaxSize().background(Color.Black)) {
    var isBare by rememberSaveable { mutableStateOf(false) }
    var left by remember { mutableIntStateOf(0) }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(left) {
        if (left == 0) return@LaunchedEffect
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        delay(1_000)
        left--
        if (left == 0) asking.ask(WatchAction.Shutter)
    }
    val hide = stringResource(if (isBare) R.string.show_buttons else R.string.hide_buttons)
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = hide) { isBare = !isBare }) {
        picture?.let { Image(it.asImageBitmap(), stringResource(R.string.picture), Modifier.fillMaxSize(), contentScale = if (isBare) ContentScale.Fit else ContentScale.Crop) }
    }
    if (left > 0) Text(left.toString(), Modifier.align(Alignment.Center).background(Shade, CircleShape).padding(horizontal = 24.dp), style = MaterialTheme.typography.displayLarge)
    val words = when {
        state.isRecording -> stringResource(R.string.time, state.recordingSeconds / 60, state.recordingSeconds % 60)
        state.shortcut != null -> state.shortcut
        else -> null
    }
    if (words != null) Row(Modifier.align(Alignment.TopCenter).padding(top = 26.dp).clip(CircleShape).background(Shade).padding(horizontal = 10.dp, vertical = 3.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        if (state.isRecording) Box(Modifier.size(8.dp).background(Red, CircleShape))
        Text(words.orEmpty(), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (isBare) return@Box
    val place = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp)
    fun press(action: WatchAction) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        asking.ask(action)
    }
    when {
        state.waitsForTap -> Shutter(stringResource(R.string.go_on), place, { press(WatchAction.GoOn) }) { Icon(painterResource(R.drawable.ic_arrow), null, Modifier.size(32.dp).rotate(90f), tint = Color.White) }
        state.isRecording -> Shutter(stringResource(R.string.stop), place, { press(WatchAction.Record) }) { Box(Modifier.size(22.dp).background(Red, MaterialTheme.shapes.extraSmall)) }
        state.isMovie -> Shutter(stringResource(R.string.record), place, { press(WatchAction.Record) }) { Box(Modifier.size(40.dp).background(Red, CircleShape)) }
        else -> Shutter(stringResource(R.string.shutter), place, { if (left > 0) left = 0 else if (timer > 0) left = timer else press(WatchAction.Shutter) }) {
            Box(Modifier.size(44.dp).background(Color.White, CircleShape), Alignment.Center) { if (timer > 0) Text(if (left > 0) "×" else timer.toString(), color = Color.Black, style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@Composable
private fun Shutter(title: String, modifier: Modifier, onPress: () -> Unit, content: @Composable () -> Unit) = Box(
    modifier.size(60.dp).clip(CircleShape).background(Shade).border(3.dp, Color.White, CircleShape).clickable(role = Role.Button, onClick = onPress).semantics { contentDescription = title }, Alignment.Center,
) { content() }

/** A list that also moves with the bezel or the crown. */
@Composable
private fun Rows(content: ScalingLazyListScope.() -> Unit) {
    val list = rememberScalingLazyListState(initialCenterItemIndex = 0)
    ScreenScaffold(list) { ScalingLazyColumn(Modifier.fillMaxSize(), list, contentPadding = it, content = content) }
}

@Composable
private fun Entry(icon: Int, title: String, body: String? = null, onClick: () -> Unit) = Button(
    onClick, Modifier.fillMaxWidth(), colors = ButtonDefaults.filledTonalButtonColors(), icon = { Icon(painterResource(icon), null, Modifier.size(22.dp)) },
    secondaryLabel = body?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
) { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }

/** Only what works at the moment. */
@Composable
private fun Menu(state: WatchState, asking: Asking, timer: Int, onTimer: () -> Unit, onOpen: (Page) -> Unit) = Rows {
    item { ListHeader { Text(listOfNotNull(state.battery?.let { stringResource(R.string.percent, it) }, state.photosLeft?.let { stringResource(R.string.photos_left, it) }).joinToString(" · ").ifEmpty { state.camera.orEmpty() }, maxLines = 1) } }
    if (state.settings.isNotEmpty()) item { Entry(R.drawable.ic_tune, stringResource(R.string.settings), state.settings.take(3).joinToString(" · ") { it.value }) { onOpen(Page.Settings) } }
    if (state.hasGimbal) item {
        val doing = if (state.isFollowing) stringResource(if (state.isPaused) R.string.paused else R.string.following) else state.gimbalBattery?.let { stringResource(R.string.battery, it) }
        Entry(R.drawable.ic_gimbal, stringResource(R.string.gimbal), doing) { onOpen(Page.Gimbal) }
    }
    if (state.shortcuts.isNotEmpty() || state.shortcut != null) item { Entry(R.drawable.ic_shortcut, stringResource(R.string.shortcuts), state.shortcut) { onOpen(Page.Shortcuts) } }
    item { Entry(R.drawable.ic_timer, stringResource(R.string.timer), if (timer == 0) stringResource(R.string.off) else stringResource(R.string.seconds, timer), onTimer) }
    if (state.canZoom) item { Entry(R.drawable.ic_zoom, stringResource(R.string.zoom)) { onOpen(Page.Zoom) } }
    item { Entry(R.drawable.ic_focus, stringResource(R.string.focus)) { asking.ask(WatchAction.Autofocus) } }
    if (state.focusPoints > 1) item { Entry(R.drawable.ic_focus, stringResource(R.string.next_focus)) { asking.ask(WatchAction.NextFocus) } }
    item { Entry(R.drawable.ic_takes, stringResource(R.string.takes), stringResource(R.string.take, state.scene ?: "1", state.take ?: 1)) { onOpen(Page.Takes) } }
    // The button on the picture does one of the two, and this the other.
    item {
        if (state.isMovie) Entry(R.drawable.ic_camera, stringResource(R.string.shutter)) { asking.ask(WatchAction.Shutter) }
        else Entry(R.drawable.ic_video, stringResource(if (state.isRecording) R.string.stop else R.string.record)) { asking.ask(WatchAction.Record) }
    }
}

@Composable
private fun Settings(state: WatchState, onOpen: (WatchSetting) -> Unit) = Rows {
    item { ListHeader { Text(stringResource(R.string.settings)) } }
    items(state.settings) { setting ->
        Button({ onOpen(setting) }, Modifier.fillMaxWidth(), colors = ButtonDefaults.filledTonalButtonColors()) {
            Text(setting.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(setting.value, maxLines = 1)
        }
    }
}

/** One value, as large as possible. The bezel changes it too. */
@Composable
private fun Adjust(setting: WatchSetting, asking: Asking) {
    val haptics = LocalHapticFeedback.current
    val focus = remember { FocusRequester() }
    var turned by remember { mutableFloatStateOf(0f) }
    fun step(isUp: Boolean) {
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        asking.step(setting, isUp)
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Box(
        Modifier.fillMaxSize().onRotaryScrollEvent {
            turned += it.verticalScrollPixels
            if (turned > NOTCH || turned < -NOTCH) {
                step(turned > 0)
                turned = 0f
            }
            true
        }.focusRequester(focus).focusable(),
    ) {
        Text(setting.title, Modifier.align(Alignment.TopCenter).padding(top = 32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
        Big(setting.value, Modifier.align(Alignment.Center).padding(horizontal = 62.dp))
        Round(stringResource(R.string.less, setting.title), Modifier.align(Alignment.CenterStart).padding(start = 8.dp), onClick = { step(false) }) { Text("−", style = MaterialTheme.typography.titleLarge) }
        Round(stringResource(R.string.more, setting.title), Modifier.align(Alignment.CenterEnd).padding(end = 8.dp), onClick = { step(true) }) { Text("+", style = MaterialTheme.typography.titleLarge) }
    }
}

private const val NOTCH = 40f

@Composable
private fun Big(text: String, modifier: Modifier) {
    val style = MaterialTheme.typography.displayMedium.copy(color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
    BasicText(text, modifier, style = style, maxLines = 1, autoSize = TextAutoSize.StepBased(12.sp, style.fontSize, 1.sp))
}

@Composable
private fun Round(title: String, modifier: Modifier = Modifier, size: Dp = 48.dp, color: Color = MaterialTheme.colorScheme.surfaceContainer, onClick: () -> Unit, content: @Composable () -> Unit) =
    Box(modifier.size(size).clip(CircleShape).background(color).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = title }, Alignment.Center) { content() }

@Composable
private fun RoundIcon(icon: Int, title: Int, color: Color = MaterialTheme.colorScheme.surfaceContainer, size: Dp = 48.dp, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    Round(stringResource(title), size = size, color = color, onClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onClick() }) { Icon(painterResource(icon), null, Modifier.size(24.dp), tint = Color.White) }
}

/** A stick like the one on the phone, and following below it. */
@Composable
private fun Gimbal(state: WatchState, asking: Asking) {
    if (!state.hasGimbal) return Message(stringResource(R.string.no_gimbal))
    if (!state.canFollow) return Message(stringResource(R.string.open_phone))
    Column(Modifier.fillMaxSize().padding(top = 26.dp, bottom = 10.dp), Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
        Stick(asking)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.isFollowing) {
                RoundIcon(if (state.isPaused) R.drawable.ic_gimbal else R.drawable.ic_pause, if (state.isPaused) R.string.resume else R.string.pause, size = 44.dp) { asking.ask(WatchAction.Pause) }
                RoundIcon(R.drawable.ic_stop, R.string.follow_stop, Red, size = 44.dp) { asking.ask(WatchAction.Follow) }
            } else {
                RoundIcon(R.drawable.ic_person, R.string.follow, size = 44.dp) { asking.ask(WatchAction.Follow) }
                RoundIcon(R.drawable.ic_center, R.string.centre, size = 44.dp) { asking.ask(WatchAction.Center) }
            }
        }
    }
}

@Composable
private fun Stick(asking: Asking) {
    var knob by remember { mutableStateOf(Offset.Zero) }
    val latest by rememberUpdatedState(asking)
    val description = stringResource(R.string.stick)
    LaunchedEffect(knob == Offset.Zero) {
        while (knob != Offset.Zero) {
            // Small ways of the finger turn it much less, to aim calmly.
            val push = knob.getDistance()
            latest.turn(knob.x * push, -knob.y * push)
            delay(100)
        }
    }
    Box(
        Modifier.size(106.dp).background(MaterialTheme.colorScheme.surfaceContainer, CircleShape).border(2.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape).semantics { contentDescription = description }.pointerInput(Unit) {
            val radius = size.width / 2f
            awaitEachGesture {
                val down = awaitFirstDown()
                var change = down
                try {
                    // Taking every movement also keeps the page from being swiped away.
                    while (change.pressed) {
                        change.consume()
                        val away = (change.position - Offset(radius, radius)) / (radius * 0.7f)
                        val length = away.getDistance()
                        knob = if (length > 1) away / length else if (length < 0.1f) Offset.Zero else away
                        change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    }
                } finally {
                    knob = Offset.Zero
                    latest.turn(0f, 0f)
                }
            }
        },
        Alignment.Center,
    ) { Box(Modifier.offset { IntOffset((knob.x * 30.dp.toPx()).roundToInt(), (knob.y * 30.dp.toPx()).roundToInt()) }.size(42.dp).background(MaterialTheme.colorScheme.primary, CircleShape)) }
}

@Composable
private fun Shortcuts(state: WatchState, asking: Asking) = Rows {
    item { ListHeader { Text(state.shortcut ?: stringResource(R.string.shortcuts), maxLines = 1, overflow = TextOverflow.Ellipsis) } }
    if (state.waitsForTap) item { Entry(R.drawable.ic_shortcut, stringResource(R.string.go_on)) { asking.ask(WatchAction.GoOn) } }
    if (state.shortcut != null) item { Entry(R.drawable.ic_stop, stringResource(R.string.follow_stop)) { asking.ask(WatchAction.StopShortcut) } }
    else items(state.shortcuts) { (id, name) -> Entry(R.drawable.ic_shortcut, name) { asking.run(id) } }
}

@Composable
private fun Takes(state: WatchState, asking: Asking) = Column(Modifier.fillMaxSize(), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    Text(stringResource(R.string.take, state.scene ?: "1", state.take ?: 1), style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RoundIcon(R.drawable.ic_check, R.string.good, Color(0xff2e9e5b), 54.dp) { asking.ask(WatchAction.Good) }
        RoundIcon(R.drawable.ic_heart_full, R.string.favourite, Color(0xffb08a00), 54.dp) { asking.ask(WatchAction.Favourite) }
        RoundIcon(R.drawable.ic_reject, R.string.bad, Color(0xffb3362f), 54.dp) { asking.ask(WatchAction.Bad) }
    }
}

@Composable
private fun Zoom(asking: Asking) = Row(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
    Held(stringResource(R.string.zoom_out), "W", WatchAction.ZoomOut, asking)
    Held(stringResource(R.string.zoom_in), "T", WatchAction.ZoomIn, asking)
}

/** Goes on for as long as the finger stays on it. */
@Composable
private fun Held(title: String, text: String, action: WatchAction, asking: Asking) {
    val latest by rememberUpdatedState(asking)
    Box(
        Modifier.size(76.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer).semantics { contentDescription = title }.pointerInput(action) {
            awaitEachGesture {
                awaitFirstDown().consume()
                latest.ask(action)
                try {
                    waitForUpOrCancellation()
                } finally {
                    latest.ask(WatchAction.StopZoom)
                }
            }
        },
        Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.displaySmall) }
}
