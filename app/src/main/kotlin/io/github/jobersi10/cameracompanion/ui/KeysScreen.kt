package io.github.jobersi10.cameracompanion.ui

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jobersi10.cameracompanion.MainActivity
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.RemoteAction
import io.github.jobersi10.cameracompanion.RemoteKeys
import io.github.jobersi10.cameracompanion.core.Shortcut
import io.github.jobersi10.cameracompanion.keyName

/** A button of the drawn controller. [x] and [y] run from 0 to 1 across the drawing. */
private class PadButton(val key: Int, val label: String, val x: Float, val y: Float)

private val PAD = listOf(
    PadButton(KeyEvent.KEYCODE_BUTTON_L2, "L2", 0.12f, 0.08f), PadButton(KeyEvent.KEYCODE_BUTTON_L1, "L1", 0.27f, 0.08f),
    PadButton(KeyEvent.KEYCODE_BUTTON_R1, "R1", 0.73f, 0.08f), PadButton(KeyEvent.KEYCODE_BUTTON_R2, "R2", 0.88f, 0.08f),
    PadButton(KeyEvent.KEYCODE_DPAD_UP, "↑", 0.2f, 0.31f), PadButton(KeyEvent.KEYCODE_DPAD_DOWN, "↓", 0.2f, 0.59f),
    PadButton(KeyEvent.KEYCODE_DPAD_LEFT, "←", 0.1f, 0.45f), PadButton(KeyEvent.KEYCODE_DPAD_RIGHT, "→", 0.3f, 0.45f),
    PadButton(KeyEvent.KEYCODE_BUTTON_Y, "Y", 0.8f, 0.31f), PadButton(KeyEvent.KEYCODE_BUTTON_A, "A", 0.8f, 0.59f),
    PadButton(KeyEvent.KEYCODE_BUTTON_X, "X", 0.7f, 0.45f), PadButton(KeyEvent.KEYCODE_BUTTON_B, "B", 0.9f, 0.45f),
    PadButton(KeyEvent.KEYCODE_BUTTON_SELECT, "Select", 0.42f, 0.36f), PadButton(KeyEvent.KEYCODE_BUTTON_START, "Start", 0.58f, 0.36f),
    PadButton(KeyEvent.KEYCODE_BUTTON_THUMBL, "L3", 0.37f, 0.72f), PadButton(KeyEvent.KEYCODE_BUTTON_THUMBR, "R3", 0.63f, 0.72f),
)

private enum class ActionGroup(val title: Int, val actions: List<RemoteAction>) {
    Camera(R.string.keys_group_camera, listOf(RemoteAction.Shutter, RemoteAction.Record)),
    Gimbal(R.string.keys_preset_gimbal, listOf(RemoteAction.Follow, RemoteAction.Pause, RemoteAction.Center, RemoteAction.Left, RemoteAction.Right, RemoteAction.Up, RemoteAction.Down)),
    Focus(R.string.keys_group_focus, listOf(RemoteAction.FocusNear, RemoteAction.FocusFar, RemoteAction.NextFocus, RemoteAction.ZoomIn, RemoteAction.ZoomOut)),
    Exposure(
        R.string.keys_group_exposure,
        listOf(
            RemoteAction.IsoUp, RemoteAction.IsoDown, RemoteAction.ShutterFaster, RemoteAction.ShutterSlower, RemoteAction.ApertureOpen, RemoteAction.ApertureClose,
            RemoteAction.Brighter, RemoteAction.Darker,
        ),
    ),
    Takes(R.string.takes, listOf(RemoteAction.Good, RemoteAction.Bad, RemoteAction.Favourite)),
    Screen(R.string.monitor, listOf(RemoteAction.OnionSkin, RemoteAction.Peaking, RemoteAction.Grid, RemoteAction.NextSet)),
}

/** A picture, or a sign where one says more. */
private fun faceOf(action: RemoteAction): Pair<Int?, String> = when (action) {
    RemoteAction.Shutter -> R.drawable.ic_camera to ""
    RemoteAction.Record -> R.drawable.ic_video to ""
    RemoteAction.Follow -> R.drawable.ic_gimbal to ""
    RemoteAction.Pause -> R.drawable.ic_pause to ""
    RemoteAction.Center -> R.drawable.ic_focus to ""
    RemoteAction.Left -> null to "←"
    RemoteAction.Right -> null to "→"
    RemoteAction.Up -> null to "↑"
    RemoteAction.Down -> null to "↓"
    RemoteAction.IsoUp -> R.drawable.ic_iso to "+"
    RemoteAction.IsoDown -> R.drawable.ic_iso to "−"
    RemoteAction.ShutterFaster -> R.drawable.ic_shutter_speed to "+"
    RemoteAction.ShutterSlower -> R.drawable.ic_shutter_speed to "−"
    RemoteAction.ApertureOpen -> R.drawable.ic_aperture to "+"
    RemoteAction.ApertureClose -> R.drawable.ic_aperture to "−"
    RemoteAction.Brighter -> R.drawable.ic_exposure to "+"
    RemoteAction.Darker -> R.drawable.ic_exposure to "−"
    RemoteAction.ZoomIn -> R.drawable.ic_zoom to "+"
    RemoteAction.ZoomOut -> R.drawable.ic_zoom to "−"
    RemoteAction.FocusNear -> R.drawable.ic_scene to "−"
    RemoteAction.FocusFar -> R.drawable.ic_scene to "+"
    RemoteAction.NextFocus -> R.drawable.ic_frame_forward to ""
    RemoteAction.Good -> R.drawable.ic_star to ""
    RemoteAction.Bad -> R.drawable.ic_reject to ""
    RemoteAction.Favourite -> R.drawable.ic_heart_full to ""
    RemoteAction.OnionSkin -> R.drawable.ic_burst to ""
    RemoteAction.Peaking -> R.drawable.ic_inspect to ""
    RemoteAction.Grid -> R.drawable.ic_monitor to ""
    RemoteAction.NextSet -> R.drawable.ic_accessories to ""
}

@Composable
private fun Face(face: Pair<Int?, String>, color: Color, size: Int = 18) = Row(verticalAlignment = Alignment.CenterVertically) {
    val (icon, sign) = face
    icon?.let { Icon(painterResource(it), null, Modifier.size(size.dp), tint = color) }
    if (sign.isNotEmpty()) Text(sign, color = color, style = if (icon == null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelSmall)
}

private val SHORTCUT_FACE: Pair<Int?, String> = R.drawable.ic_shortcut to ""
private fun faceOf(action: RemoteAction?, shortcut: Shortcut?) = if (shortcut != null) SHORTCUT_FACE else action?.let(::faceOf)

private fun nameOf(key: Int) = PAD.find { it.key == key }?.label ?: keyName(key)

/** Where the buttons of controllers and pedals get their meaning. Pressing one chooses it, like tapping it in the drawing. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun KeysScreen(viewModel: CameraViewModel, onClose: () -> Unit) {
    val keys by viewModel.remoteKeys.collectAsStateWithLifecycle()
    val shortcuts by viewModel.shortcuts.collectAsStateWithLifecycle()
    val started = keys.shortcuts[keys.current].mapNotNull { (key, id) -> shortcuts.find { it.id == id }?.let { key to it } }.toMap()
    var chosen by rememberSaveable { mutableIntStateOf(KeyEvent.KEYCODE_BUTTON_A) }
    var isAdding by remember { mutableStateOf(false) }
    val activity = LocalActivity.current as? MainActivity
    val onKey by rememberUpdatedState { key: Int ->
        chosen = key
        isAdding = false
    }
    DisposableEffect(activity) {
        activity?.keyListener = { key -> onKey(key); true }
        onDispose { activity?.keyListener = null }
    }
    BackHandler(onBack = onClose)
    Scaffold(
        topBar = {
            TopAppBar(
                { Text(stringResource(R.string.settings_keys)) },
                navigationIcon = { IconButton(onClose) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) } },
            )
        },
    ) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            SecondaryTabRow(keys.current) {
                RemoteKeys.titles.forEachIndexed { index, title -> Tab(index == keys.current, { viewModel.setRemoteKeys(keys.copy(current = index)) }, text = { Text(stringResource(title)) }) }
            }
            // The drawing stays in sight while one looks for an action.
            Controller(keys.keys, started, chosen) { chosen = it }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
                // One that was just added has no action yet, and is shown all the same.
                val others = (keys.keys.keys + started.keys + chosen).filter { key -> PAD.none { it.key == key } }.distinct().sorted()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    others.forEach { key ->
                        FilterChip(key == chosen, { chosen = key }, { Text(nameOf(key)) }, leadingIcon = faceOf(keys.keys[key], started[key])?.let { face -> { Face(face, if (key == chosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) } })
                    }
                    FilledTonalButton({ isAdding = true }) { Text(stringResource(R.string.keys_add)) }
                }
                val action = keys.keys[chosen]
                val shortcut = started[chosen]
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(nameOf(chosen), style = MaterialTheme.typography.titleLarge)
                        Text(shortcut?.let { nameOf(it) } ?: stringResource(action?.title ?: R.string.keys_nothing), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (action != null || shortcut != null) QuietButton({ viewModel.setRemoteKeys(keys.with(chosen, null)) }) { Text(stringResource(R.string.keys_remove)) }
                }
                if (shortcuts.isNotEmpty()) {
                    Text(stringResource(R.string.shortcuts), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        shortcuts.forEach { option ->
                            FilterChip(
                                option == shortcut, { viewModel.setRemoteKeys(keys.withShortcut(chosen, option.id)) }, { Text(nameOf(option)) },
                                leadingIcon = { Face(SHORTCUT_FACE, if (option == shortcut) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) },
                            )
                        }
                    }
                }
                ActionGroup.entries.forEach { group ->
                    Text(stringResource(group.title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        group.actions.forEach { option ->
                            FilterChip(
                                option == action, { viewModel.setRemoteKeys(keys.with(chosen, option)) }, { Text(stringResource(option.title)) },
                                leadingIcon = { Face(faceOf(option), if (option == action) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) },
                            )
                        }
                    }
                }
                QuietButton({ viewModel.setRemoteKeys(RemoteKeys.usual.copy(current = keys.current)) }, Modifier.padding(vertical = 16.dp)) { Text(stringResource(R.string.keys_reset)) }
            }
        }
    }
    if (isAdding) AlertDialog(
        { isAdding = false }, { QuietButton({ isAdding = false }) { Text(stringResource(R.string.cancel)) } },
        icon = { CircularProgressIndicator(Modifier.size(32.dp)) },
        title = { Text(stringResource(R.string.keys_press_now)) }, text = { Text(stringResource(R.string.keys_press_body)) },
        // A dialog has a window of its own, which would keep the button to itself.
        modifier = Modifier.listenForKeys { onKey(it) },
    )
}

@Composable
private fun Controller(keys: Map<Int, RemoteAction>, started: Map<Int, Shortcut>, chosen: Int, onChoose: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        BoxWithConstraints(Modifier.widthIn(max = 460.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).aspectRatio(1.62f)) {
            Canvas(Modifier.fillMaxSize()) {
                val body = colors.surfaceContainerHighest
                fun at(x: Float, y: Float) = Offset(size.width * x, size.height * y)
                // Two grips that lean outwards, and the middle that joins them.
                rotate(12f, at(0.17f, 0.6f)) { drawRoundRect(body, at(0.03f, 0.18f), Size(size.width * 0.28f, size.height * 0.8f), CornerRadius(size.width * 0.14f)) }
                rotate(-12f, at(0.83f, 0.6f)) { drawRoundRect(body, at(0.69f, 0.18f), Size(size.width * 0.28f, size.height * 0.8f), CornerRadius(size.width * 0.14f)) }
                drawRoundRect(body, at(0.06f, 0.18f), Size(size.width * 0.88f, size.height * 0.62f), CornerRadius(size.width * 0.13f))
                for (x in listOf(0.37f, 0.63f)) drawCircle(colors.surfaceContainerLow, size.width * 0.085f, at(x, 0.72f))
            }
            PAD.forEach { button ->
                val action = keys[button.key]
                val shortcut = started[button.key]
                val face = faceOf(action, shortcut)
                val isChosen = button.key == chosen
                val label = button.label + ", " + (shortcut?.let { nameOf(it) } ?: stringResource(action?.title ?: R.string.keys_nothing))
                val content = if (isChosen) colors.onPrimary else colors.onSurface
                val side = 40.dp
                Column(
                    Modifier.offset(maxWidth * button.x - side / 2, maxHeight * button.y - side / 2).size(side).clip(CircleShape)
                        .background(if (isChosen) colors.primary else colors.surfaceContainerLow).border(1.dp, if (face == null) colors.outlineVariant else colors.outline, CircleShape)
                        .clickable(role = Role.Button) { onChoose(button.key) }.semantics { contentDescription = label; selected = isChosen },
                    Arrangement.Center, Alignment.CenterHorizontally,
                ) {
                    if (face != null) Face(face, content, size = 16)
                    Text(button.label, color = if (face == null) colors.onSurfaceVariant else content.copy(alpha = 0.7f), style = if (face == null) MaterialTheme.typography.labelMedium else SMALL_LABEL, maxLines = 1)
                }
            }
            Surface(Modifier.align(Alignment.BottomCenter), CircleShape, colors.surfaceContainerLow) {
                Text(stringResource(R.string.keys_stick), Modifier.padding(horizontal = 10.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

private val SMALL_LABEL = TextStyle(fontSize = 8.sp, lineHeight = 9.sp)

/** Hears every button but those the phone needs, also inside of a dialog. */
private fun Modifier.listenForKeys(onKey: (Int) -> Unit): Modifier = composed {
    val focus = remember { FocusRequester() }
    LaunchedEffect(focus) { focus.requestFocus() }
    focusRequester(focus).onPreviewKeyEvent { event ->
        val key = event.nativeKeyEvent.keyCode
        if (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_VOLUME_UP || key == KeyEvent.KEYCODE_VOLUME_DOWN) return@onPreviewKeyEvent false
        // Only when it is let go. The page behind would otherwise get the second half of the press.
        if (event.nativeKeyEvent.action == KeyEvent.ACTION_UP) onKey(key)
        true
    }.focusable()
}
