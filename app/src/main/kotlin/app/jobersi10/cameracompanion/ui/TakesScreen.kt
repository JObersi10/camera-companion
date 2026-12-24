package app.jobersi10.cameracompanion.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.canHearNotes
import app.jobersi10.cameracompanion.core.CameraStatus
import app.jobersi10.cameracompanion.core.ConnectionState
import app.jobersi10.cameracompanion.core.takes.MarkerKind
import app.jobersi10.cameracompanion.core.takes.RecordingMarker
import app.jobersi10.cameracompanion.core.takes.RecordingSession
import app.jobersi10.cameracompanion.core.takes.StartSource
import app.jobersi10.cameracompanion.core.takes.TakeExports
import app.jobersi10.cameracompanion.core.takes.TakeLogger
import app.jobersi10.cameracompanion.hearNote
import app.jobersi10.cameracompanion.saveZip
import app.jobersi10.cameracompanion.shareFiles
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val MarkerKind.title
    get() = when (this) {
        MarkerKind.Good -> R.string.mark_good
        MarkerKind.Bad -> R.string.mark_bad
        MarkerKind.Favourite -> R.string.mark_favourite
        MarkerKind.Review -> R.string.mark_review
        MarkerKind.Note -> R.string.mark_note
    }

/** The same colours that the exported marks get in Resolve. */
val MarkerKind.color
    get() = when (this) {
        MarkerKind.Good -> Color(0xff2fa866)
        MarkerKind.Bad -> Color(0xffd8433b)
        MarkerKind.Favourite -> Color(0xffe0a100)
        MarkerKind.Review -> Color(0xff8a5cd6)
        MarkerKind.Note -> Color(0xff3f7fd9)
    }

/** Milliseconds of the running take, counting on. */
@Composable
fun elapsedMillis(logger: TakeLogger, isRunning: Boolean): Long {
    val elapsed by produceState(0L, isRunning) {
        while (isRunning) {
            value = logger.elapsed() ?: 0
            delay(100)
        }
    }
    return elapsed
}

/** Small marks below the live view, there while a recording runs. */
/** The picture, only to see what is being marked. */
@Composable
private fun TakePicture(viewModel: CameraViewModel, state: ConnectionState.Connected, status: CameraStatus, tracking: TrackingState) {
    val live = rememberLiveTouch()
    Box(contentAlignment = Alignment.TopCenter) {
        LiveView(viewModel, state, status, tracking, live)
        LiveNotices(viewModel, status, tracking, live)
    }
}

@Composable
fun MarkRow(logger: TakeLogger) = Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), Arrangement.spacedBy(8.dp)) { MARKS.forEach { MarkButton(logger, it, Modifier.weight(1f)) } }

/** The same below each other, for the side of a picture. */
@Composable
fun MarkColumn(logger: TakeLogger) = Column(Modifier.width(IntrinsicSize.Max), Arrangement.spacedBy(6.dp)) { MARKS.forEach { MarkButton(logger, it, Modifier.fillMaxWidth()) } }

private val MARKS = listOf(MarkerKind.Good, MarkerKind.Bad, MarkerKind.Favourite, MarkerKind.Review)

@Composable
private fun MarkButton(logger: TakeLogger, kind: MarkerKind, modifier: Modifier) {
    val haptics = LocalHapticFeedback.current
    val label = stringResource(kind.title)
    Box(
        modifier.clip(CircleShape).background(kind.color).clickable(onClickLabel = label) {
            logger.mark(kind)
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        }.padding(horizontal = 6.dp, vertical = 10.dp),
        Alignment.Center,
    ) {
        val style = MaterialTheme.typography.labelLarge.copy(color = Color.White)
        // A narrow button makes the word smaller instead of cutting it off.
        BasicText(label, style = style, maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp))
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TakesScreen(viewModel: CameraViewModel, onClose: () -> Unit) {
    val logger = viewModel.takes
    val sessions by logger.sessions.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    var opened by remember { mutableStateOf<String?>(null) }
    var isExporting by remember { mutableStateOf(false) }
    var isNoteOpen by remember { mutableStateOf(false) }
    BackHandler(onBack = onClose)
    val status by viewModel.status.collectAsStateWithLifecycle()
    val tracking by viewModel.tracking.collectAsStateWithLifecycle()
    val connected = connection as? ConnectionState.Connected
    val view = LocalView.current
    // The picture stays, so that one sees what is being marked.
    DisposableEffect(view, connected != null) {
        view.keepScreenOn = connected != null
        viewModel.isLiveViewShown = connected?.capabilities?.canCapture == true
        onDispose {
            view.keepScreenOn = false
            viewModel.isLiveViewShown = false
        }
    }
    val log = @Composable { modifier: Modifier ->
        LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "now") {
                NowCard(viewModel, sessions, connected, status) { isNoteOpen = true }
            }
            if (connection is ConnectionState.Connected && sessions.any { !it.isRunning && it.clip == null }) item(key = "match") { MatchCard(viewModel) }
            sessions.filterNot { it.isRunning }.groupBy { it.day }.forEach { (day, members) ->
                item(key = "day $day") { Text(day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium) }
                items(members, key = { it.id }) { session -> TakeRow(session) { opened = session.id } }
            }
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.takes)) },
                navigationIcon = { IconButton(onClose) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) } },
                actions = { FilledTonalButton({ isExporting = true }, Modifier.padding(horizontal = 8.dp), enabled = sessions.any { !it.isRunning }) { Text(stringResource(R.string.edit_export)) } },
            )
        },
    ) { insets ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(insets)) {
            val half = maxHeight * 0.42f
            when {
                connected == null -> log(Modifier.fillMaxSize())
                maxWidth > maxHeight -> Row {
                    Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) { TakePicture(viewModel, connected, status, tracking) }
                    log(Modifier.width(360.dp).fillMaxHeight())
                }
                else -> Column {
                    Box(Modifier.fillMaxWidth().heightIn(max = half), Alignment.Center) { TakePicture(viewModel, connected, status, tracking) }
                    log(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
    if (isNoteOpen) NoteDialog({ isNoteOpen = false }) { logger.mark(MarkerKind.Note, it) }
    sessions.find { it.id == opened }?.let { TakeSheet(it, logger) { opened = null } }
    if (isExporting) TakesExportSheet(sessions.filterNot { it.isRunning }) { isExporting = false }
}

/** The running take, or the next one, and everything it can be marked with. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NowCard(viewModel: CameraViewModel, sessions: List<RecordingSession>, connected: ConnectionState.Connected?, status: CameraStatus, onNote: () -> Unit) {
    val logger = viewModel.takes
    val next by logger.next.collectAsStateWithLifecycle()
    val running = sessions.firstOrNull { it.isRunning }
    val haptics = LocalHapticFeedback.current
    SoftCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            val elapsed = elapsedMillis(logger, running != null)
            Text(
                if (running == null) stringResource(R.string.takes_ready) else stringResource(R.string.takes_recording, running.camera),
                color = if (running == null) MaterialTheme.colorScheme.onSurfaceVariant else MarkerKind.Bad.color, style = MaterialTheme.typography.titleMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                if (connected?.capabilities?.canRecord == true) RecordButton(status.isRecording) { viewModel.setRecording(!status.isRecording) }
                Text(
                    if (running == null) "0:00.0" else "${clock((elapsed / 1000).toInt())}.${elapsed / 100 % 10}",
                    fontSize = if (connected == null) 64.sp else 44.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                )
            }
            if (running?.startSource == StartSource.Unknown) Quiet(stringResource(R.string.takes_start_unknown))
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                var isSceneOpen by remember { mutableStateOf(false) }
                QuietButton({ isSceneOpen = true }) { Text(stringResource(R.string.takes_scene, next.first)) }
                Stepper(stringResource(R.string.takes_take, running?.take ?: next.second), { logger.setNext(next.first, (running?.take ?: next.second) - 1) }) { logger.setNext(next.first, (running?.take ?: next.second) + 1) }
                if (isSceneOpen) NameDialog(R.string.takes_scene_title, R.string.takes_scene_title, { isSceneOpen = false }, next.first) { logger.setNext(it, 1) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(10.dp), maxItemsInEachRow = 3) {
                MarkerKind.entries.forEach { kind ->
                    val label = stringResource(kind.title)
                    Box(
                        Modifier.width(98.dp).background(if (sessions.isEmpty()) kind.color.copy(alpha = 0.35f) else kind.color, MaterialTheme.shapes.medium)
                            .clickable(sessions.isNotEmpty()) {
                                if (kind == MarkerKind.Note) onNote()
                                else logger.mark(kind)
                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            }.padding(vertical = 14.dp),
                        Alignment.Center,
                    ) { Text(label, color = Color.White, style = MaterialTheme.typography.titleSmall) }
                }
            }
            if (running == null && sessions.isNotEmpty()) Quiet(stringResource(R.string.takes_marks_last))
            when {
                running?.startSource == StartSource.ByHand -> Button(logger::stopByHand) { Text(stringResource(R.string.takes_stop)) }
                running == null && connected == null -> {
                    val name = stringResource(R.string.takes_other_camera)
                    FilledTonalButton({ logger.startByHand(name) }) { Text(stringResource(R.string.takes_start)) }
                    Quiet(stringResource(R.string.takes_by_hand))
                }
                running == null -> Quiet(stringResource(R.string.takes_automatic))
            }
        }
    }
}

private val RecordingSession.day: LocalDate get() = Instant.ofEpochMilli(startedAtMillis).atZone(ZoneId.systemDefault()).toLocalDate()

@Composable
private fun Stepper(text: String, onLess: () -> Unit, onMore: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    val less = stringResource(R.string.less)
    val more = stringResource(R.string.more_one)
    IconButton(onLess, Modifier.semantics { contentDescription = less }) { Text("−", style = MaterialTheme.typography.titleLarge) }
    Text(text, style = MaterialTheme.typography.titleMedium)
    IconButton(onMore, Modifier.semantics { contentDescription = more }) { Text("+", style = MaterialTheme.typography.titleLarge) }
}

/** The names of the clips are only on the card, and reading it pauses the live view. */
@Composable
private fun MatchCard(viewModel: CameraViewModel) = SoftCard(Modifier.fillMaxWidth()) {
    var isWorking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.takes_match_title), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.takes_match_body), style = MaterialTheme.typography.bodyMedium)
        if (isWorking) CircularProgressIndicator() else FilledTonalButton({
            isWorking = true
            scope.launch {
                val found = viewModel.matchTakes()
                isWorking = false
                Toast.makeText(context, if (found == null) resources.getString(R.string.takes_match_failed) else resources.getQuantityString(R.plurals.takes_matched, found, found), Toast.LENGTH_LONG).show()
            }
        }) { Text(stringResource(R.string.takes_match)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TakeRow(session: RecordingSession, onOpen: () -> Unit) = SoftCard(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
    Column(Modifier.padding(14.dp), Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(stringResource(R.string.takes_row, session.scene, session.take), style = MaterialTheme.typography.titleMedium)
            Text(clock((session.length / 1000).toInt()), style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace)
        }
        Quiet(listOfNotNull(session.clip, session.details?.start?.toString(), session.camera).joinToString("  "))
        if (session.markers.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { session.markers.forEach { MarkerLabel(it) } }
    }
}

@Composable
private fun MarkerLabel(marker: RecordingMarker) = Text(
    clock((marker.atMillis / 1000).toInt()) + "  " + marker.note.ifEmpty { stringResource(marker.kind.title) },
    Modifier.background(marker.kind.color, CircleShape).padding(horizontal = 10.dp, vertical = 3.dp), color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1,
)

/** Typed or spoken. What is said is turned into text on the phone, and the sound is not kept. */
@Composable
private fun NoteDialog(onClose: () -> Unit, onNote: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var isListening by remember { mutableStateOf(false) }
    val listen = {
        isListening = true
        scope.launch {
            val before = text
            fun joined(said: String) = listOf(before, said).filter { it.isNotEmpty() }.joinToString(" ")
            hearNote(context) { text = joined(it) }?.let { text = joined(it) }
            isListening = false
        }
        Unit
    }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { if (it) listen() }
    AlertDialog(
        onClose, title = { Text(stringResource(R.string.mark_note)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(text, { text = it.take(300) }, label = { Text(stringResource(R.string.note_text)) })
                if (remember { canHearNotes(context) }) FilledTonalButton(
                    { if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen() else permission.launch(Manifest.permission.RECORD_AUDIO) }, enabled = !isListening,
                ) { Text(stringResource(if (isListening) R.string.note_listening else R.string.note_speak)) }
            }
        },
        confirmButton = { Button({ onNote(text); onClose() }, enabled = text.isNotBlank() && !isListening) { Text(stringResource(R.string.save)) } },
        dismissButton = { QuietButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun TakeSheet(session: RecordingSession, logger: TakeLogger, onClose: () -> Unit) = Sheet(R.string.takes_details, onClose) {
    var asksToDelete by remember { mutableStateOf(false) }
    var isSceneOpen by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        QuietButton({ isSceneOpen = true }) { Text(stringResource(R.string.takes_scene, session.scene)) }
        Stepper(stringResource(R.string.takes_take, session.take), { logger.change(session.id) { it.copy(take = (it.take - 1).coerceAtLeast(1)) } }) { logger.change(session.id) { it.copy(take = it.take + 1) } }
    }
    Quiet(listOfNotNull(session.camera, session.clip ?: stringResource(R.string.takes_no_clip), session.details?.run { "$start – $end, ${rate.label} fps" }).joinToString("\n"))
    if (session.settings.isNotEmpty()) Quiet(session.settings.values.filter { it.isNotBlank() && it != "–" }.take(8).joinToString("  ·  "))
    session.markers.forEach { marker ->
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).background(marker.kind.color, CircleShape))
            Column(Modifier.weight(1f)) {
                Text(stringResource(marker.kind.title) + if (marker.note.isEmpty()) "" else ": " + marker.note)
                Quiet(session.timecodeAt(marker.atMillis)?.toString() ?: clock((marker.atMillis / 1000).toInt()))
            }
            IconButton({ logger.change(session.id) { it.copy(markers = it.markers - marker) } }) { Icon(Icons.Default.Close, stringResource(R.string.delete)) }
        }
    }
    QuietButton({ asksToDelete = true }) { Text(stringResource(R.string.takes_delete)) }
    if (isSceneOpen) NameDialog(R.string.takes_scene_title, R.string.takes_scene_title, { isSceneOpen = false }, session.scene) { name -> logger.change(session.id) { it.copy(scene = name.take(20)) } }
    if (asksToDelete) AlertDialog(
        { asksToDelete = false }, title = { Text(stringResource(R.string.takes_delete_question)) }, text = { Text(stringResource(R.string.takes_delete_body)) },
        confirmButton = { QuietButton({ logger.delete(session); onClose() }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { QuietButton({ asksToDelete = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

private enum class Span(val title: Int) { Day(R.string.export_last_day), Scene(R.string.export_last_scene), All(R.string.filter_all) }

@Composable
private fun TakesExportSheet(sessions: List<RecordingSession>, onClose: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var span by remember { mutableStateOf(Span.Day) }
    var keepsBad by remember { mutableStateOf(true) }
    val newest = sessions.maxByOrNull { it.startedAtMillis } ?: return
    val chosen = sessions.filter { session ->
        when (span) { Span.Day -> session.day == newest.day; Span.Scene -> session.day == newest.day && session.scene == newest.scene; Span.All -> true }
    }.filter { keepsBad || it.verdict != MarkerKind.Bad }
    val title = "Takes ${newest.day}" + if (span == Span.Scene) " scene ${newest.scene.filter { it.isLetterOrDigit() }}" else ""
    val exports = TakeExports(chosen, title) { resources.getString(it.title) }
    val picker = rememberLauncherForActivityResult(CreateDocument("application/zip")) { target ->
        if (target != null) scope.launch {
            Toast.makeText(context, if (saveZip(context, target, exports.all())) R.string.saved_there else R.string.edit_failed, Toast.LENGTH_LONG).show()
            onClose()
        }
    }
    Sheet(R.string.takes_export, onClose) {
        Chips(R.string.export_which, Span.entries, span, { span = it }) { stringResource(it.title) }
        FilterChip(keepsBad, { keepsBad = !keepsBad }, { Text(stringResource(R.string.export_bad)) })
        val without = chosen.count { it.clip == null }
        if (without > 0) Quiet(resources.getQuantityString(R.plurals.export_without_clip, without, without))
        Quiet(stringResource(R.string.export_how))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({
                scope.launch {
                    val files = shareFiles(context, exports.all())
                    if (files.isEmpty()) return@launch Toast.makeText(context, R.string.edit_failed, Toast.LENGTH_LONG).show()
                    val send = Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(files)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(Intent.createChooser(send, null))
                }
            }, enabled = chosen.isNotEmpty()) { Text(stringResource(R.string.share)) }
            FilledTonalButton({ picker.launch("$title.zip") }, enabled = chosen.isNotEmpty()) { Text(stringResource(R.string.export_zip)) }
        }
    }
}
