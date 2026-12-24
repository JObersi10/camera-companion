package io.github.jobersi10.cameracompanion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.GimbalState
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.Shortcut
import io.github.jobersi10.cameracompanion.core.ShortcutStep
import io.github.jobersi10.cameracompanion.core.StepAction
import io.github.jobersi10.cameracompanion.core.StepProblem
import java.util.UUID
import kotlin.math.roundToInt

/** A list of things that camera and gimbal do by themselves, and the place to put them together. */
@Composable
fun ShortcutsSheet(viewModel: CameraViewModel, status: CameraStatus, onClose: () -> Unit) {
    var open by remember { mutableStateOf<Shortcut?>(null) }
    Sheet(R.string.shortcuts, onClose) {
        val shortcut = open
        if (shortcut == null) ShortcutList(viewModel, onRun = { viewModel.runShortcut(it); onClose() }) { open = it }
        else ShortcutEditor(viewModel, status, shortcut, onChange = { open = it; viewModel.saveShortcut(it) }, onDone = { open = null }) { viewModel.runShortcut(shortcut); onClose() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShortcutList(viewModel: CameraViewModel, onRun: (Shortcut) -> Unit, onOpen: (Shortcut) -> Unit) {
    val shortcuts by viewModel.shortcuts.collectAsStateWithLifecycle()
    Quiet(stringResource(R.string.shortcuts_body))
    shortcuts.forEach { shortcut ->
        val texts = shortcut.steps.map { textOf(it.action) }
        SoftCard(Modifier.fillMaxWidth()) {
            Row(Modifier.clickable { onOpen(shortcut) }.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(nameOf(shortcut), style = MaterialTheme.typography.titleMedium)
                    Text(texts.joinToString(" → "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                IconButton({ onRun(shortcut) }, enabled = shortcut.steps.isNotEmpty()) { Icon(Icons.Default.PlayArrow, stringResource(R.string.shortcut_run_name, nameOf(shortcut)), Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary) }
            }
        }
    }
    Button({ onOpen(Shortcut(UUID.randomUUID().toString(), "")) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.shortcut_new)) }
    Heading(R.string.shortcut_examples)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EXAMPLES.forEach { (title, steps) ->
            val name = stringResource(title)
            QuietButton({ Shortcut(UUID.randomUUID().toString(), name, steps).let { viewModel.saveShortcut(it); onOpen(it) } }) { Text(name) }
        }
    }
}

private fun steps(vararg actions: StepAction) = actions.map { ShortcutStep(it) }
private val EXAMPLES = listOf(
    R.string.shortcut_example_clip to steps(StepAction.Record(true), StepAction.Wait(10f), StepAction.Record(false)),
    R.string.shortcut_example_focus to steps(
        StepAction.Focus(0, 0.5f), StepAction.Record(true), StepAction.Wait(1.5f), StepAction.Focus(1, 3f), StepAction.Wait(1.5f), StepAction.Record(false),
    ),
    R.string.shortcut_example_center to steps(StepAction.Center, StepAction.Follow(true), StepAction.Wait(2f), StepAction.Record(true)),
    R.string.shortcut_example_photos to steps(StepAction.Photo, StepAction.Wait(2f), StepAction.Photo, StepAction.Wait(2f), StepAction.Photo),
)

@Composable
private fun Heading(title: Int) = Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

/** Every change is kept at once, so there is nothing to save. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShortcutEditor(viewModel: CameraViewModel, status: CameraStatus, shortcut: Shortcut, onChange: (Shortcut) -> Unit, onDone: () -> Unit, onRun: () -> Unit) {
    var isDeleting by remember { mutableStateOf(false) }
    fun change(index: Int, step: ShortcutStep) = onChange(shortcut.copy(steps = shortcut.steps.mapIndexed { at, old -> if (at == index) step else old }))
    OutlinedTextField(shortcut.name, { onChange(shortcut.copy(name = it)) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.shortcut_name)) }, singleLine = true)
    if (shortcut.steps.isEmpty()) Quiet(stringResource(R.string.shortcut_empty))
    shortcut.steps.forEachIndexed { index, step ->
        if (index > 0) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            FilterChip(!step.isTogether, { change(index, step.copy(isTogether = false)) }, { Text(stringResource(R.string.step_then)) })
            FilterChip(step.isTogether, { change(index, step.copy(isTogether = true)) }, { Text(stringResource(R.string.step_together)) })
        }
        StepCard(
            viewModel, index, step, isLast = index == shortcut.steps.lastIndex, onChange = { change(index, it) },
            onMove = { by -> onChange(shortcut.copy(steps = shortcut.steps.toMutableList().apply { add(index + by, removeAt(index)) })) },
        ) { onChange(shortcut.copy(steps = shortcut.steps.filterIndexed { at, _ -> at != index })) }
    }
    StepPicker(viewModel, status) { new -> onChange(shortcut.copy(steps = shortcut.steps + new.map { ShortcutStep(it) })) }
    Chips(R.string.shortcut_times, listOf(1, 2, 3, 5, 10, 20), shortcut.times, { onChange(shortcut.copy(times = it)) }) { "$it×" }
    Button(onRun, Modifier.fillMaxWidth(), enabled = shortcut.steps.isNotEmpty()) { Text(stringResource(R.string.shortcut_run)) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuietButton(onDone, Modifier.weight(1f)) { Text(stringResource(R.string.done)) }
        QuietButton({
            if (isDeleting) {
                viewModel.deleteShortcut(shortcut.id)
                onDone()
            } else isDeleting = true
        }, Modifier.weight(1f)) { Text(stringResource(if (isDeleting) R.string.shortcut_delete_sure else R.string.delete)) }
    }
}

@Composable
private fun StepCard(viewModel: CameraViewModel, index: Int, step: ShortcutStep, isLast: Boolean, onChange: (ShortcutStep) -> Unit, onMove: (Int) -> Unit, onDelete: () -> Unit) = SoftCard(Modifier.fillMaxWidth()) {
    val action = step.action
    fun change(new: StepAction) = onChange(step.copy(action = new))
    Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(iconOf(action)), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
            Text(textOf(action), Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.titleSmall)
            IconButton({ onMove(-1) }, Modifier.size(40.dp), enabled = index > 0) { Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.step_earlier, index + 1)) }
            IconButton({ onMove(1) }, Modifier.size(40.dp), enabled = !isLast) { Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.step_later, index + 1)) }
            IconButton(onDelete, Modifier.size(40.dp)) { Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.step_delete, index + 1), Modifier.size(20.dp)) }
        }
        Column(Modifier.padding(end = 12.dp)) {
            when (action) {
                is StepAction.Wait -> Seconds(R.string.step_for, action.seconds, 0.5f..60f) { change(action.copy(seconds = it)) }
                is StepAction.Zoom -> Seconds(R.string.step_for, action.seconds, 0.2f..15f) { change(action.copy(seconds = it)) }
                is StepAction.Focus -> Seconds(R.string.step_within, action.seconds, 0.2f..30f) { change(action.copy(seconds = it)) }
                is StepAction.Turn -> {
                    Seconds(R.string.step_within, action.seconds, 1f..60f) { change(action.copy(seconds = it)) }
                    val report by viewModel.gimbalReport.collectAsStateWithLifecycle()
                    val gimbal by viewModel.gimbalState.collectAsStateWithLifecycle()
                    QuietButton({ report.angles?.let { change(action.copy(angles = it)) } }, enabled = gimbal == GimbalState.Ready && report.angles != null) { Text(stringResource(R.string.gimbal_path_here)) }
                }
                else -> Unit
            }
            if (step.isTogether && index > 0) Seconds(R.string.step_after, step.afterSeconds, 0f..30f) { onChange(step.copy(afterSeconds = it)) }
        }
    }
}

/** What can be added. It offers only what works at the moment, because places and focus points are taken from where things are now. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepPicker(viewModel: CameraViewModel, status: CameraStatus, onAdd: (List<StepAction>) -> Unit) {
    val gimbal by viewModel.gimbalState.collectAsStateWithLifecycle()
    val report by viewModel.gimbalReport.collectAsStateWithLifecycle()
    val points by viewModel.focusMarks.collectAsStateWithLifecycle()
    var isChoosing by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf<SettingKind?>(null) }
    val settings = status.settings.filter { it.options.size > 1 && it.kind != SettingKind.ModeControl && it.kind != SettingKind.LiveViewQuality }
    @Composable
    fun Add(vararg actions: StepAction) = actions.forEach { action ->
        FilterChip(false, { onAdd(listOf(action)) }, { Text(addTextOf(action)) }, leadingIcon = { Icon(painterResource(iconOf(action)), null, Modifier.size(20.dp)) })
    }
    Heading(R.string.step_add)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Add(StepAction.Record(true), StepAction.Record(false), StepAction.Photo, StepAction.Wait(2f))
        if (settings.isNotEmpty()) FilterChip(isChoosing, { isChoosing = !isChoosing; kind = null }, { Text(stringResource(R.string.step_setting)) }, leadingIcon = { Icon(painterResource(R.drawable.ic_mode), null, Modifier.size(20.dp)) })
    }
    val setting = settings.firstOrNull { it.kind == kind }
    if (isChoosing && setting == null) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { settings.forEach { FilterChip(false, { kind = it.kind }, { Text(stringResource(it.kind.title)) }) } }
        QuietButton({
            onAdd(settings.filter { it.kind.isQuick || it.kind in ALSO_KEPT }.map { StepAction.Setting(it.kind, it.current.label) })
            isChoosing = false
        }) { Text(stringResource(R.string.step_all_settings)) }
    }
    if (isChoosing && setting != null) {
        Text(stringResource(setting.kind.title), style = MaterialTheme.typography.titleMedium)
        OptionGrid(setting) {
            onAdd(listOf(StepAction.Setting(setting.kind, it.label)))
            isChoosing = false
        }
    }
    val angles = report.angles
    if (gimbal == GimbalState.Ready) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (angles != null) Add(StepAction.Turn(angles, 5f))
        Add(StepAction.Center, StepAction.Follow(true), StepAction.Follow(false))
    } else Quiet(stringResource(R.string.step_needs_gimbal))
    if (points.isNotEmpty() || status.zoom != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        points.indices.forEach { Add(StepAction.Focus(it, 2f)) }
        if (status.zoom != null) Add(StepAction.Zoom(true, 2f), StepAction.Zoom(false, 2f))
    }
    if (points.isEmpty()) Quiet(stringResource(R.string.step_needs_focus))
}

/** What makes a picture look the way it does, beside the settings that are always at hand. */
private val ALSO_KEPT = setOf(SettingKind.PictureProfile, SettingKind.CreativeLook, SettingKind.VideoFormat, SettingKind.VideoFrameRate, SettingKind.VideoQuality, SettingKind.Resolution, SettingKind.FieldOfView)

@Composable
internal fun nameOf(shortcut: Shortcut) = shortcut.name.ifBlank { stringResource(R.string.shortcut_unnamed) }

private fun iconOf(action: StepAction) = when (action) {
    is StepAction.Setting -> action.kind.icon ?: R.drawable.ic_mode
    StepAction.Photo -> R.drawable.ic_camera
    is StepAction.Record -> if (action.isOn) R.drawable.ic_video else R.drawable.ic_stop
    is StepAction.Wait -> R.drawable.ic_timer
    is StepAction.Turn, is StepAction.Follow -> R.drawable.ic_gimbal
    StepAction.Center -> R.drawable.ic_focus
    is StepAction.Focus -> R.drawable.ic_scene
    is StepAction.Zoom -> R.drawable.ic_zoom
}

@Composable
private fun addTextOf(action: StepAction) = when (action) {
    is StepAction.Turn -> stringResource(R.string.step_turn_here)
    is StepAction.Wait -> stringResource(R.string.step_wait)
    else -> textOf(action)
}

@Composable
internal fun textOf(action: StepAction): String = when (action) {
    is StepAction.Setting -> stringResource(action.kind.title) + ": " + action.label
    StepAction.Photo -> stringResource(R.string.key_shutter)
    is StepAction.Record -> stringResource(if (action.isOn) R.string.record_start else R.string.record_stop)
    is StepAction.Wait -> stringResource(R.string.step_wait)
    is StepAction.Turn -> stringResource(R.string.step_turn, action.angles.pan.roundToInt(), action.angles.tilt.roundToInt())
    StepAction.Center -> stringResource(R.string.key_center)
    is StepAction.Follow -> stringResource(if (action.isOn) R.string.step_follow else R.string.step_follow_stop)
    is StepAction.Focus -> stringResource(R.string.step_focus, action.point + 1)
    is StepAction.Zoom -> stringResource(if (action.isIn) R.string.key_zoom_in else R.string.key_zoom_out)
}

/** Shows over the picture what the shortcut is doing, or why it ended. */
@Composable
fun ShortcutNotice(run: ShortcutRun, onStop: () -> Unit) = Row(
    Modifier.padding(horizontal = 12.dp).background(Color.Black.copy(alpha = 0.7f), if (run.failure == null) CircleShape else MaterialTheme.shapes.large).padding(start = 16.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    val steps = run.shortcut.steps
    val doing = run.steps.map { textOf(steps[it].action) }.joinToString(" + ")
    val text = run.failure?.let { failure ->
        val reason = when (failure.problem) {
            StepProblem.Refused -> R.string.step_refused
            StepProblem.NotOffered -> R.string.step_not_offered
            StepProblem.NotSaved -> R.string.capture_not_saved
            StepProblem.NoGimbal -> R.string.step_no_gimbal
            StepProblem.GimbalStuck -> R.string.gimbal_stuck_short
            StepProblem.NoFocusPoint -> R.string.step_no_focus
        }
        stringResource(if (run.hasBegun) R.string.shortcut_failed else R.string.shortcut_not_begun, failure.index + 1, textOf(steps[failure.index].action), stringResource(reason))
    } ?: if (run.shortcut.times == 1) doing else stringResource(R.string.shortcut_round, run.round + 1, run.shortcut.times, doing)
    Text(text, Modifier.weight(1f, fill = false).widthIn(max = 260.dp).padding(vertical = 6.dp), color = Color.White, style = MaterialTheme.typography.labelLarge)
    QuietButton(onStop) { Text(stringResource(if (run.failure == null) R.string.stop else R.string.close)) }
}
