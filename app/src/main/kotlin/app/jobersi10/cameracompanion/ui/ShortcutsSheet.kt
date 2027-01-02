package app.jobersi10.cameracompanion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.core.CameraSetting
import app.jobersi10.cameracompanion.core.CameraStatus
import app.jobersi10.cameracompanion.core.Cue
import app.jobersi10.cameracompanion.core.Framing
import app.jobersi10.cameracompanion.core.GimbalState
import app.jobersi10.cameracompanion.core.SettingKind
import app.jobersi10.cameracompanion.core.Shortcut
import app.jobersi10.cameracompanion.core.ShortcutStep
import app.jobersi10.cameracompanion.core.StepAction
import app.jobersi10.cameracompanion.core.StepProblem
import app.jobersi10.cameracompanion.core.takes.MarkerKind
import app.jobersi10.cameracompanion.stepped
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/** A list of things that camera and gimbal do by themselves, and the place to put them together. */
@Composable
fun ShortcutsSheet(viewModel: CameraViewModel, status: CameraStatus, onClose: () -> Unit) {
    var open by remember { mutableStateOf<Shortcut?>(null) }
    Sheet(R.string.shortcuts, onClose) {
        val shortcut = open
        if (shortcut == null) ShortcutList(viewModel, onRun = { viewModel.runShortcut(it); onClose() }) { open = it }
        else ShortcutEditor(viewModel, status, shortcut, onChange = { open = it; viewModel.saveShortcut(it) }, onDone = { open = null }, onPreview = { viewModel.runShortcut(it); onClose() }) { viewModel.runShortcut(shortcut); onClose() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShortcutList(viewModel: CameraViewModel, onRun: (Shortcut) -> Unit, onOpen: (Shortcut) -> Unit) {
    val shortcuts by viewModel.shortcuts.collectAsStateWithLifecycle()
    Quiet(stringResource(R.string.shortcuts_body))
    shortcuts.forEach { shortcut ->
        SoftCard(Modifier.fillMaxWidth()) {
            Row(Modifier.clickable { onOpen(shortcut) }.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                    Text(nameOf(shortcut), style = MaterialTheme.typography.titleMedium)
                    StepIcons(shortcut.steps)
                }
                IconButton({ onRun(shortcut) }, Modifier.size(48.dp).background(MaterialTheme.colorScheme.primary, CircleShape), enabled = shortcut.steps.isNotEmpty()) {
                    Icon(Icons.Default.PlayArrow, stringResource(R.string.shortcut_run_name, nameOf(shortcut)), tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
    }
    Button({ onOpen(Shortcut(UUID.randomUUID().toString(), "")) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.shortcut_new)) }
    Heading(R.string.shortcut_examples)
    SoftCard(Modifier.fillMaxWidth()) {
        EXAMPLES.forEach { (title, steps, times) ->
            val name = stringResource(title)
            Row(
                Modifier.fillMaxWidth().clickable { Shortcut(UUID.randomUUID().toString(), name, steps, times).let { viewModel.saveShortcut(it); onOpen(it) } }.padding(horizontal = 16.dp, vertical = 12.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                StepIcons(steps, 4)
            }
        }
    }
}

/** What a shortcut does, at one glance. What happens at the same time stands close together. */
@Composable
private fun StepIcons(steps: List<ShortcutStep>, most: Int = 7) {
    val colors = MaterialTheme.colorScheme
    val text = steps.map { textOf(it.action) }.joinToString(", ")
    Row(Modifier.clearAndSetSemantics { contentDescription = text }, verticalAlignment = Alignment.CenterVertically) {
        steps.take(most).forEachIndexed { index, step ->
            if (index > 0) Box(Modifier.size(if (step.isTogether) 3.dp else 12.dp, 2.dp).background(if (step.isTogether) colors.primary else colors.outlineVariant))
            Box(Modifier.size(28.dp).background(colors.surfaceContainerHighest, CircleShape), Alignment.Center) { Icon(painterResource(iconOf(step.action)), null, Modifier.size(16.dp), tint = colors.onSurface) }
        }
        if (steps.size > most) Text("+${steps.size - most}", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
    }
}

private fun steps(vararg actions: StepAction) = actions.map { ShortcutStep(it) }
private val EXAMPLES = listOf(
    Triple(R.string.shortcut_example_clip, steps(StepAction.Countdown(3), StepAction.Record(true), StepAction.Wait(10f), StepAction.Record(false)), 1),
    Triple(R.string.shortcut_example_timer, steps(StepAction.Countdown(10), StepAction.Photos(3, 2f)), 1),
    Triple(
        R.string.shortcut_example_focus,
        steps(StepAction.Focus(0, 0.5f), StepAction.Record(true), StepAction.Wait(1.5f), StepAction.Focus(1, 3f), StepAction.Wait(1.5f), StepAction.Record(false)), 1,
    ),
    Triple(R.string.shortcut_example_center, steps(StepAction.Center, StepAction.Follow(true), StepAction.Wait(2f), StepAction.Record(true)), 1),
    Triple(R.string.shortcut_example_turntable, steps(StepAction.Photo, StepAction.TurnBy(30f, 0f, 2f), StepAction.Wait(1f), StepAction.Repeat(3, 12)), 1),
    Triple(R.string.shortcut_example_visitor, steps(StepAction.WaitFor(Cue.Somebody), StepAction.Record(true), StepAction.WaitFor(Cue.Nobody), StepAction.Record(false)), Shortcut.ENDLESS),
)

@Composable
private fun Heading(title: Int) = Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

/** Every change is kept at once, so there is nothing to save. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShortcutEditor(viewModel: CameraViewModel, status: CameraStatus, shortcut: Shortcut, onChange: (Shortcut) -> Unit, onDone: () -> Unit, onPreview: (Shortcut) -> Unit, onRun: () -> Unit) {
    var isDeleting by remember { mutableStateOf(false) }
    fun change(index: Int, step: ShortcutStep) = onChange(shortcut.copy(steps = shortcut.steps.mapIndexed { at, old -> if (at == index) step else old }))
    // Only one step shows what can be changed about it, so that the whole way stays in sight.
    var opened by remember { mutableStateOf<Int?>(null) }
    val preview = shortcut.preview()
    OutlinedTextField(shortcut.name, { onChange(shortcut.copy(name = it)) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.shortcut_name)) }, singleLine = true)
    if (shortcut.steps.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onRun, Modifier.weight(1.4f)) { Text(stringResource(R.string.shortcut_run)) }
        QuietButton({ onPreview(preview) }, Modifier.weight(1f), enabled = preview.steps.isNotEmpty()) { Text(stringResource(R.string.preview_places)) }
    }
    if (shortcut.steps.isEmpty()) Quiet(stringResource(R.string.shortcut_empty))
    Column {
        shortcut.steps.forEachIndexed { index, step ->
            if (index > 0) Connector(step.isTogether, canJoin = step.action !is StepAction.Repeat && shortcut.steps[index - 1].action !is StepAction.Repeat, index) { change(index, step.copy(isTogether = !step.isTogether)) }
            StepCard(
                viewModel, index, step, isLast = index == shortcut.steps.lastIndex, isOpen = opened == index, onOpen = { opened = index.takeIf { opened != index } }, onChange = { change(index, it) },
                onMove = { by -> opened = index + by; onChange(shortcut.copy(steps = shortcut.steps.toMutableList().apply { add(index + by, removeAt(index)) })) },
            ) { opened = null; onChange(shortcut.copy(steps = shortcut.steps.filterIndexed { at, _ -> at != index })) }
        }
    }
    StepPicker(viewModel, status, shortcut.steps.isNotEmpty()) { new -> opened = null; onChange(shortcut.copy(steps = shortcut.steps + new.map { ShortcutStep(it) })) }
    Chips(R.string.shortcut_times, listOf(1, 2, 3, 5, 10, 20, Shortcut.ENDLESS), shortcut.times, { onChange(shortcut.copy(times = it)) }) { if (it == Shortcut.ENDLESS) stringResource(R.string.shortcut_endless) else "$it×" }
    QuietButton(onDone, Modifier.fillMaxWidth()) { Text(stringResource(R.string.done)) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuietButton({ viewModel.saveShortcut(shortcut.copy(id = UUID.randomUUID().toString())); onDone() }, Modifier.weight(1f)) { Text(stringResource(R.string.shortcut_copy)) }
        // In the main colour, so that it is clear that the next tap counts.
        if (isDeleting) Button({ viewModel.deleteShortcut(shortcut.id); onDone() }, Modifier.weight(1f)) { Text(stringResource(R.string.shortcut_delete_sure)) }
        else QuietButton({ isDeleting = true }, Modifier.weight(1f)) { Text(stringResource(R.string.delete)) }
    }
}

/** The line between two steps. A tap on it joins them, or lets them wait for each other. */
@Composable
private fun Connector(isTogether: Boolean, canJoin: Boolean, index: Int, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = 29.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
        Box(Modifier.size(if (isTogether) 4.dp else 2.dp, 40.dp).background(if (isTogether) colors.primary else colors.outlineVariant))
        if (canJoin) {
            val change = stringResource(R.string.step_join, index + 1)
            Text(
                stringResource(if (isTogether) R.string.step_together else R.string.step_then),
                Modifier.clip(CircleShape).background(if (isTogether) colors.primaryContainer else colors.surfaceContainerHigh).clickable(onClickLabel = change, role = Role.Button, onClick = onToggle).padding(horizontal = 14.dp, vertical = 6.dp),
                color = if (isTogether) colors.onPrimaryContainer else colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

/** The number that matters most about a step, for its closed card. */
private fun valueOf(action: StepAction): String? = when (action) {
    is StepAction.Wait -> shortSeconds(action.seconds)
    is StepAction.Zoom -> shortSeconds(action.seconds)
    is StepAction.Focus -> shortSeconds(action.seconds)
    is StepAction.Ramp -> shortSeconds(action.seconds)
    is StepAction.Turn -> shortSeconds(action.seconds)
    is StepAction.TurnBy -> shortSeconds(action.seconds)
    is StepAction.Move -> shortSeconds((action.seconds * 10).roundToInt() / 10f)
    else -> null
}

@Composable
private fun StepCard(
    viewModel: CameraViewModel, index: Int, step: ShortcutStep, isLast: Boolean, isOpen: Boolean, onOpen: () -> Unit, onChange: (ShortcutStep) -> Unit, onMove: (Int) -> Unit, onDelete: () -> Unit,
) = SoftCard(Modifier.fillMaxWidth()) {
    val action = step.action
    fun change(new: StepAction) = onChange(step.copy(action = new))
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).semantics { selected = isOpen }.padding(horizontal = 12.dp, vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).background(if (isOpen) colors.primary else colors.surfaceContainerHighest, CircleShape), Alignment.Center) { Icon(painterResource(iconOf(action)), null, Modifier.size(20.dp), tint = if (isOpen) colors.onPrimary else colors.primary) }
        Text(textOf(action), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        valueOf(action)?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant) }
    }
    if (isOpen) Column(Modifier.padding(start = 16.dp, end = 4.dp, bottom = 8.dp)) {
        Column(Modifier.padding(end = 12.dp)) {
            when (action) {
                is StepAction.Wait -> Seconds(R.string.step_for, action.seconds, 0.5f..60f) { change(action.copy(seconds = it)) }
                is StepAction.Zoom -> Seconds(R.string.step_for, action.seconds, 0.2f..15f) { change(action.copy(seconds = it)) }
                is StepAction.Focus -> Seconds(R.string.step_within, action.seconds, 0.2f..30f) { change(action.copy(seconds = it)) }
                is StepAction.Ramp -> Seconds(R.string.step_within, action.seconds, 1f..600f) { change(action.copy(seconds = it)) }
                is StepAction.Countdown -> Count(R.string.step_for, action.seconds, 1..30) { change(action.copy(seconds = it)) }
                is StepAction.Photos -> {
                    Count(R.string.step_count, action.count, 2..100) { change(action.copy(count = it)) }
                    Seconds(R.string.step_every, action.everySeconds, 0.5f..60f) { change(action.copy(everySeconds = it)) }
                }
                is StepAction.Repeat -> {
                    if (index > 1) Count(R.string.step_repeat_steps, action.steps.coerceAtMost(index), 1..index) { change(action.copy(steps = it)) }
                    Count(R.string.step_repeat_times, action.times, 2..100) { change(action.copy(times = it)) }
                }
                is StepAction.TurnBy -> {
                    Count(R.string.step_sideways, action.pan.roundToInt(), -180..180) { change(action.copy(pan = it.toFloat())) }
                    Count(R.string.step_up_down, action.tilt.roundToInt(), -60..60) { change(action.copy(tilt = it.toFloat())) }
                    Seconds(R.string.step_within, action.seconds, 1f..60f) { change(action.copy(seconds = it)) }
                }
                is StepAction.Move -> {
                    val least = action.movement.leastSeconds
                    Seconds(R.string.step_within, action.seconds, least..max(60f, action.movement.seconds * 3)) { change(action.copy(seconds = max(it, least))) }
                    FilterChip(action.isBackwards, { change(action.copy(isBackwards = !action.isBackwards)) }, { Text(stringResource(R.string.movement_backwards)) })
                }
                is StepAction.WaitFor -> if (action.cue != Cue.Tap) Quiet(stringResource(R.string.step_wait_faces))
                is StepAction.Place -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PlaceInPicture(action.framing, action.isFree, null, Modifier.fillMaxWidth(0.8f), viewModel) { change(StepAction.Place(it)) }
                    Segments(listOf(stringResource(R.string.place_fixed), stringResource(R.string.place_free)), if (action.isFree) 1 else 0) { change(action.copy(isFree = it == 1)) }
                    Quiet(stringResource(R.string.step_place_body))
                }
                is StepAction.Response -> Segments(TrackingSpeed.entries.map { stringResource(it.title) }, action.level) { change(StepAction.Response(it)) }
                StepAction.Beep -> Quiet(stringResource(R.string.step_beep_body))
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
        Row(Modifier.fillMaxWidth(), Arrangement.End) {
            IconButton({ onMove(-1) }, enabled = index > 0) { Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.step_earlier, index + 1)) }
            IconButton({ onMove(1) }, enabled = !isLast) { Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.step_later, index + 1)) }
            IconButton(onDelete) { Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.step_delete, index + 1), Modifier.size(20.dp)) }
        }
    }
}

@Composable
private fun Count(title: Int, value: Int, range: IntRange, onChange: (Int) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    val name = stringResource(title)
    Text(name, Modifier.width(80.dp), style = MaterialTheme.typography.bodyMedium)
    Slider(value.toFloat(), { onChange(it.roundToInt()) }, Modifier.weight(1f).semantics { contentDescription = name }, valueRange = range.first.toFloat()..range.last.toFloat())
    Text(value.toString(), Modifier.width(52.dp), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End)
}

private enum class StepGroup(val title: Int) { Camera(R.string.step_group_camera), Time(R.string.step_group_time), Gimbal(R.string.step_group_gimbal), Focus(R.string.step_group_focus) }

/** What can be added, one group at a time. It offers only what works at the moment, because places and focus points are taken from where things are now. */
/** Records a new movement with the phone, and puts it into the shortcut. */
@Composable
private fun MoveRecorder(viewModel: CameraViewModel, count: Int, onAdd: (StepAction) -> Unit) {
    val since by viewModel.recordsMovementSince.collectAsStateWithLifecycle()
    val steering by viewModel.phoneSteering.collectAsStateWithLifecycle()
    val add by rememberUpdatedState(onAdd)
    val name = stringResource(R.string.movement_name, count + 1)
    fun record() = viewModel.recordMovement(name) { add(StepAction.Move(it, max(it.seconds, it.leastSeconds))) }
    if (since == null) {
        QuietButton({ viewModel.steerByPhone(); record() }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.step_record_phone)) }
        Quiet(stringResource(R.string.step_record_body))
    } else {
        steering?.let { PhoneSteerCard(viewModel, it) }
        Button({ viewModel.stopRecordingMovement(); viewModel.stopPhoneSteering() }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.step_record_done) + " · " + clock(secondsSince(since!!))) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepPicker(viewModel: CameraViewModel, status: CameraStatus, hasSteps: Boolean, onAdd: (List<StepAction>) -> Unit) {
    val gimbal by viewModel.gimbalState.collectAsStateWithLifecycle()
    val report by viewModel.gimbalReport.collectAsStateWithLifecycle()
    val points by viewModel.focusMarks.collectAsStateWithLifecycle()
    val movements by viewModel.movements.collectAsStateWithLifecycle()
    var group by remember { mutableStateOf(StepGroup.Camera) }
    var isChoosing by remember { mutableStateOf(false) }
    @Composable
    fun Add(vararg actions: StepAction) = actions.forEach { action ->
        FilterChip(false, { onAdd(listOf(action)) }, { Text(addTextOf(action)) }, leadingIcon = { Icon(painterResource(iconOf(action)), null, Modifier.size(20.dp)) })
    }
    SoftCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Heading(R.string.step_add)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StepGroup.entries.forEach { FilterChip(it == group, { group = it; isChoosing = false }, { Text(stringResource(it.title)) }) }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            when (group) {
                StepGroup.Camera -> {
                    val settings = status.settings.filter { it.options.size > 1 && it.kind != SettingKind.ModeControl && it.kind != SettingKind.LiveViewQuality }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Add(StepAction.Record(true), StepAction.Record(false), StepAction.Photo, StepAction.Photos(3, 2f), StepAction.Autofocus, StepAction.Mark(MarkerKind.Good))
                        if (settings.isNotEmpty()) FilterChip(isChoosing, { isChoosing = !isChoosing }, { Text(stringResource(R.string.step_setting)) }, leadingIcon = { Icon(painterResource(R.drawable.ic_mode), null, Modifier.size(20.dp)) })
                    }
                    if (isChoosing) SettingStep(settings) { onAdd(it); isChoosing = false }
                }
                StepGroup.Time -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Add(StepAction.Wait(2f), StepAction.Countdown(3), StepAction.WaitFor(Cue.Tap), StepAction.WaitFor(Cue.Somebody), StepAction.WaitFor(Cue.Nobody), StepAction.Beep)
                    if (hasSteps) Add(StepAction.Repeat(1, 3))
                }
                StepGroup.Gimbal -> {
                    val angles = report.angles
                    if (gimbal == GimbalState.Ready) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (angles != null) Add(StepAction.Turn(angles, 5f))
                        Add(StepAction.TurnBy(30f, 0f, 3f), StepAction.Center, StepAction.Follow(true), StepAction.Follow(false), StepAction.Place(Framing(1f / 3, 0.5f)), StepAction.Response(1), StepAction.Push(true), StepAction.Push(false), StepAction.Sleep(true), StepAction.Sleep(false))
                        movements.forEach { Add(StepAction.Move(it, max(it.seconds, it.leastSeconds))) }
                    } else Quiet(stringResource(R.string.step_needs_gimbal))
                    if (gimbal == GimbalState.Ready) MoveRecorder(viewModel, movements.size) { onAdd(listOf(it)) }
                }
                StepGroup.Focus -> {
                    if (points.isNotEmpty() || status.zoom != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        points.indices.forEach { Add(StepAction.Focus(it, 2f)) }
                        if (status.zoom != null) Add(StepAction.Zoom(true, 2f), StepAction.Zoom(false, 2f))
                    }
                    FocusMarker(viewModel, status) { onAdd(listOf(StepAction.Focus(points.size, 2f))) }
                }
            }
        }
    }
}

/** Finds a focus with a tap into the live picture or with the ring, and adds the pull to it as a step. [onMarked] is called right after it was marked. */
@Composable
private fun FocusMarker(viewModel: CameraViewModel, status: CameraStatus, onMarked: () -> Unit) {
    if (!status.canTurnFocus) {
        val mode = status.settings.firstOrNull { it.kind == SettingKind.FocusMode }
        val manual = mode?.options?.firstOrNull { it.label == "MF" }
        Quiet(stringResource(R.string.step_needs_focus))
        if (manual != null) QuietButton({ viewModel.change(SettingKind.FocusMode, manual) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.step_manual_focus)) }
        return
    }
    val frame by viewModel.liveView.collectAsStateWithLifecycle(null)
    val tracking by viewModel.tracking.collectAsStateWithLifecycle()
    val options by viewModel.monitor.collectAsStateWithLifecycle()
    var tapped by remember { mutableStateOf<Offset?>(null) }
    Quiet(stringResource(R.string.step_focus_body))
    frame?.let { now -> Box(Modifier.fillMaxWidth().heightIn(max = 240.dp), Alignment.Center) { MonitorView(now, options, tracking, tapped, status.focus, null, onTap = { tapped = it; viewModel.focusAt(it.x, it.y) }, Modifier.clip(MaterialTheme.shapes.medium)) } }
    FocusRing(false, isFine = false, Modifier.fillMaxWidth().height(64.dp)) { viewModel.turnFocus(it, false) }
    Button({ viewModel.addFocusMark(); onMarked() }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.step_focus_add)) }
}

/** First which setting, then what to do with it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingStep(settings: List<CameraSetting>, onAdd: (List<StepAction>) -> Unit) {
    var kind by remember { mutableStateOf<SettingKind?>(null) }
    var isSlow by remember { mutableStateOf(false) }
    val setting = settings.firstOrNull { it.kind == kind }
    if (setting == null) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { settings.forEach { FilterChip(false, { kind = it.kind }, { Text(stringResource(it.kind.title)) }) } }
        return QuietButton({ onAdd(settings.filter { it.kind.isQuick || it.kind in ALSO_KEPT }.map { StepAction.Setting(it.kind, it.current.label) }) }) { Text(stringResource(R.string.step_all_settings)) }
    }
    Text(stringResource(setting.kind.title), style = MaterialTheme.typography.titleMedium)
    // Only what is a number has something above and below it.
    if (setting.stepped(true) != null || setting.stepped(false) != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuietButton({ onAdd(listOf(StepAction.Nudge(setting.kind, isUp = true))) }) { Text(stringResource(R.string.step_up)) }
        QuietButton({ onAdd(listOf(StepAction.Nudge(setting.kind, isUp = false))) }) { Text(stringResource(R.string.step_down)) }
        FilterChip(isSlow, { isSlow = !isSlow }, { Text(stringResource(R.string.step_slowly)) })
    }
    OptionGrid(setting) { onAdd(listOf(if (isSlow) StepAction.Ramp(setting.kind, it.label, 10f) else StepAction.Setting(setting.kind, it.label))) }
}

/** What makes a picture look the way it does, beside the settings that are always at hand. */
private val ALSO_KEPT = setOf(SettingKind.PictureProfile, SettingKind.CreativeLook, SettingKind.VideoFormat, SettingKind.VideoFrameRate, SettingKind.VideoQuality, SettingKind.Resolution, SettingKind.FieldOfView)

@Composable
internal fun nameOf(shortcut: Shortcut) = shortcut.name.ifBlank { stringResource(R.string.shortcut_unnamed) }

private fun iconOf(action: StepAction) = when (action) {
    is StepAction.Setting -> action.kind.icon ?: R.drawable.ic_mode
    is StepAction.Nudge -> action.kind.icon ?: R.drawable.ic_mode
    is StepAction.Ramp -> R.drawable.ic_ramp
    is StepAction.Mark -> R.drawable.ic_star
    StepAction.Autofocus -> R.drawable.ic_focus
    StepAction.Beep -> R.drawable.ic_bell
    is StepAction.WaitFor -> if (action.cue == Cue.Tap) R.drawable.ic_tap else R.drawable.ic_person
    is StepAction.Repeat -> R.drawable.ic_repeat
    is StepAction.Move -> R.drawable.ic_movement
    StepAction.Photo, is StepAction.Photos -> R.drawable.ic_camera
    is StepAction.Record -> if (action.isOn) R.drawable.ic_video else R.drawable.ic_stop
    is StepAction.Wait, is StepAction.Countdown -> R.drawable.ic_timer
    is StepAction.Turn, is StepAction.TurnBy, is StepAction.Follow -> R.drawable.ic_gimbal
    StepAction.Center -> R.drawable.ic_center
    is StepAction.Place -> R.drawable.ic_person
    is StepAction.Response -> R.drawable.ic_tune
    is StepAction.Push -> R.drawable.ic_tap
    is StepAction.Sleep -> R.drawable.ic_pause
    is StepAction.Focus -> R.drawable.ic_scene
    is StepAction.Zoom -> R.drawable.ic_zoom
}

@Composable
private fun addTextOf(action: StepAction) = when (action) {
    is StepAction.Turn -> stringResource(R.string.step_turn_here)
    is StepAction.Wait -> stringResource(R.string.step_wait)
    is StepAction.Photos -> stringResource(R.string.step_photos_add)
    is StepAction.Countdown -> stringResource(R.string.step_countdown_add)
    is StepAction.Repeat -> stringResource(R.string.step_repeat_add)
    is StepAction.TurnBy -> stringResource(R.string.step_turn_by_add)
    else -> textOf(action)
}

@Composable
internal fun textOf(action: StepAction): String = when (action) {
    is StepAction.Setting -> stringResource(action.kind.title) + ": " + action.label
    is StepAction.Nudge -> stringResource(if (action.isUp) R.string.step_nudge_up else R.string.step_nudge_down, stringResource(action.kind.title))
    is StepAction.Ramp -> stringResource(R.string.step_ramp, stringResource(action.kind.title), action.label)
    StepAction.Photo -> stringResource(R.string.key_shutter)
    is StepAction.Photos -> stringResource(R.string.step_photos, action.count)
    StepAction.Autofocus -> stringResource(R.string.step_autofocus)
    is StepAction.Mark -> stringResource(R.string.key_good)
    StepAction.Beep -> stringResource(R.string.step_beep)
    is StepAction.Countdown -> stringResource(R.string.step_countdown, action.seconds)
    is StepAction.WaitFor -> stringResource(when (action.cue) { Cue.Tap -> R.string.step_wait_tap; Cue.Somebody -> R.string.step_wait_somebody; Cue.Nobody -> R.string.step_wait_nobody })
    is StepAction.Repeat -> if (action.steps == 1) stringResource(R.string.step_repeat_one, action.times) else stringResource(R.string.step_repeat, action.steps, action.times)
    is StepAction.TurnBy -> stringResource(R.string.step_turn_by, action.pan.roundToInt(), action.tilt.roundToInt())
    is StepAction.Move -> stringResource(if (action.isBackwards) R.string.step_move_back else R.string.step_move, action.movement.name.ifBlank { stringResource(R.string.movement_unnamed) })
    is StepAction.Record -> stringResource(if (action.isOn) R.string.record_start else R.string.record_stop)
    is StepAction.Wait -> stringResource(R.string.step_wait)
    is StepAction.Turn -> stringResource(R.string.step_turn, action.angles.pan.roundToInt(), action.angles.tilt.roundToInt())
    StepAction.Center -> stringResource(R.string.key_center)
    is StepAction.Place -> stringResource(if (action.isFree) R.string.step_place_free else R.string.step_place)
    is StepAction.Response -> stringResource(R.string.step_response, stringResource(TrackingSpeed.entries[action.level].title))
    is StepAction.Push -> stringResource(if (action.isOn) R.string.step_push_on else R.string.step_push_off)
    is StepAction.Sleep -> stringResource(if (action.isOn) R.string.step_sleep else R.string.step_wake)
    is StepAction.Follow -> stringResource(if (action.isOn) R.string.step_follow else R.string.step_follow_stop)
    is StepAction.Focus -> stringResource(R.string.step_focus, action.point + 1)
    is StepAction.Zoom -> stringResource(if (action.isIn) R.string.key_zoom_in else R.string.key_zoom_out)
}

/** Shows over the picture what the shortcut is doing, or why it ended. */
@Composable
fun ShortcutNotice(run: ShortcutRun, waitsForTap: Boolean, onGoOn: () -> Unit, onStop: () -> Unit) = Row(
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
            StepProblem.MovieMode -> R.string.capture_movie_mode
            StepProblem.NoGimbal -> R.string.step_no_gimbal
            StepProblem.GimbalStuck -> R.string.gimbal_stuck_short
            StepProblem.NoFocusPoint -> R.string.step_no_focus
            StepProblem.NothingToMark -> R.string.step_nothing_to_mark
            StepProblem.NeedsScreen -> R.string.step_needs_screen
        }
        stringResource(if (run.hasBegun) R.string.shortcut_failed else R.string.shortcut_not_begun, failure.index + 1, textOf(steps[failure.index].action), stringResource(reason))
    } ?: if (run.shortcut.times == 1) doing else if (run.shortcut.times == Shortcut.ENDLESS) stringResource(R.string.shortcut_round_endless, run.round + 1, doing) else stringResource(R.string.shortcut_round, run.round + 1, run.shortcut.times, doing)
    Text(text, Modifier.weight(1f, fill = false).widthIn(max = 260.dp).padding(vertical = 6.dp), color = Color.White, style = MaterialTheme.typography.labelLarge)
    if (waitsForTap) Button(onGoOn) { Text(stringResource(R.string.shortcut_go_on)) }
    QuietButton(onStop) { Text(stringResource(if (run.failure == null) R.string.stop else R.string.close)) }
}
