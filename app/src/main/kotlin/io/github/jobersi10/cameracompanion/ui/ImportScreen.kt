package io.github.jobersi10.cameracompanion.ui

import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jobersi10.cameracompanion.ImportState
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.CameraShot
import io.github.jobersi10.cameracompanion.core.MediaKind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportScreen(viewModel: ImportViewModel) {
    val card by viewModel.card.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    // Read here so that the badges and the button update when either changes.
    val imported by viewModel.imported.collectAsStateWithLifecycle()
    val choice by viewModel.choice.collectAsStateWithLifecycle()
    val shots = (card as? CardState.Listed)?.shots.orEmpty()
    var previewed by remember { mutableStateOf<Long?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (selection.isEmpty()) stringResource(R.string.tab_import)
                        else stringResource(R.string.import_selected, selection.size),
                    )
                },
                navigationIcon = {
                    if (selection.isNotEmpty()) {
                        IconButton(viewModel::clearSelection) {
                            Icon(Icons.Default.Close, stringResource(R.string.import_clear))
                        }
                    }
                },
                actions = {
                    if (shots.isNotEmpty()) {
                        TextButton({ viewModel.selectNew(shots) }) { Text(stringResource(R.string.import_select_new)) }
                    }
                    if (card is CardState.Listed && !progress.isRunning) {
                        IconButton(viewModel::refresh) {
                            Icon(Icons.Default.Refresh, stringResource(R.string.try_again))
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (progress.total > 0) {
                ImportProgress(progress, viewModel)
            } else if (selection.isNotEmpty()) {
                val files = remember(shots, selection, imported, choice) { viewModel.filesToImport(shots, selection) }
                ImportBar(files.size, files.sumOf { it.size }) { viewModel.import(files) }
            }
        },
    ) { insets ->
        when (val state = card) {
            CardState.NotConnected -> Message(R.string.import_connect_first, insets)
            CardState.Unsupported -> Message(R.string.import_unsupported, insets)
            CardState.NoCard -> Message(R.string.import_no_card, insets)
            CardState.Failed -> Message(R.string.import_failed, insets, viewModel::refresh)
            is CardState.Listed -> when {
                state.shots.isNotEmpty() -> ShotGrid(
                    state, insets, viewModel, selection,
                    isImported = { shot -> remember(shot, imported, choice) { viewModel.isImported(shot) } },
                    onPreview = { previewed = it.id },
                )

                state.isComplete -> Message(R.string.import_empty, insets, viewModel::refresh)
                else -> Message(R.string.import_reading, insets, isBusy = true)
            }
        }
    }

    val previewIndex = shots.indexOfFirst { it.id == previewed }
    if (previewIndex >= 0) {
        ShotPreview(
            shots, previewIndex, viewModel,
            isBusy = progress.isRunning,
            onImport = { viewModel.import(viewModel.filesToImport(shots, setOf(it.id))) },
            onClose = { previewed = null },
            selection = selection,
        )
    }
}

@Composable
private fun AutoImportRow(viewModel: ImportViewModel) {
    val isOn by viewModel.isAutoImportOn.collectAsStateWithLifecycle()
    Row(
        Modifier.fillMaxWidth().toggleable(isOn, role = Role.Switch, onValueChange = viewModel::setAutoImport)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(stringResource(R.string.auto_import), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.auto_import_body),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(isOn, onCheckedChange = null)
    }
}

@Composable
private fun Message(text: Int, insets: PaddingValues, onRetry: (() -> Unit)? = null, isBusy: Boolean = false) =
    Box(Modifier.padding(insets)) {
        CenteredMessage {
            if (isBusy) CircularProgressIndicator()
            Text(stringResource(text), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            if (onRetry != null) Button(onRetry) { Text(stringResource(R.string.try_again)) }
        }
    }

private val dayFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)

/** The camera reports local time, so it is read without any time zone conversion. */
private val CameraShot.day: LocalDate get() = Instant.ofEpochMilli(takenAtMillis).atZone(ZoneOffset.UTC).toLocalDate()

@Composable
private fun ShotGrid(
    state: CardState.Listed,
    insets: PaddingValues,
    viewModel: ImportViewModel,
    selection: Set<Long>,
    isImported: @Composable (CameraShot) -> Boolean,
    onPreview: (CameraShot) -> Unit,
) {
    val days = remember(state.shots) { state.shots.groupBy { it.day } }
    val grid = rememberLazyGridState()
    LazyVerticalGrid(
        GridCells.Adaptive(112.dp),
        Modifier.fillMaxSize().dragToSelect(grid, state.shots.map { it.id }, selection, viewModel::select),
        grid,
        contentPadding = insets,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item(key = "auto import", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                AutoImportRow(viewModel)
                Text(
                    stringResource(R.string.import_hint), Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        days.forEach { (day, shots) ->
            item(key = day.toString(), span = { GridItemSpan(maxLineSpan) }, contentType = "day") {
                Text(
                    dayFormat.format(day),
                    Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            items(shots, key = { it.id }, contentType = { "shot" }) { shot ->
                ShotCell(shot, viewModel, shot.id in selection, isImported(shot)) {
                    if (selection.isEmpty()) onPreview(shot) else viewModel.toggle(shot)
                }
            }
        }
        if (!state.isComplete) {
            item(key = "loading", span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator() }
            }
        }
    }
}

private val CameraShot.typeLabel
    get() = files.joinToString("+") {
        when (it.kind) {
            MediaKind.Jpeg -> "JPG"
            MediaKind.Heif -> "HIF"
            MediaKind.Raw -> "RAW"
            MediaKind.Video -> "MP4"
        }
    }

@Composable
private fun ShotCell(
    shot: CameraShot,
    viewModel: ImportViewModel,
    isSelected: Boolean,
    isImported: Boolean,
    onClick: () -> Unit,
) {
    val thumbnail by produceState(viewModel.cachedThumbnail(shot), shot.id) { value = viewModel.thumbnail(shot) }
    Box(
        Modifier
            .aspectRatio(1f)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .semantics {
                selected = isSelected
                // Screen readers cannot drag, so selecting is offered as an action of its own.
                onLongClick {
                    viewModel.toggle(shot)
                    true
                }
            }
            .clickable(onClick = onClick),
    ) {
        thumbnail?.let {
            Image(
                it.asImageBitmap(), shot.files.first().name,
                Modifier.fillMaxSize().padding(if (isSelected) 10.dp else 0.dp),
                contentScale = ContentScale.Crop,
            )
        }
        Label(shot.typeLabel, Modifier.align(Alignment.BottomStart))
        if (isImported) Label(stringResource(R.string.imported), Modifier.align(Alignment.TopStart))
        SelectCircle(isSelected, shot.files.first().name, Modifier.align(Alignment.TopEnd)) { viewModel.toggle(shot) }
    }
}

/** The touch area is much larger than the circle, so that it is easy to hit without opening the photo. */
@Composable
fun SelectCircle(isSelected: Boolean, name: String, modifier: Modifier, onToggle: () -> Unit) {
    val description = stringResource(R.string.select_photo, name)
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.size(48.dp).toggleable(isSelected, role = Role.Checkbox) { onToggle() }
            .semantics { contentDescription = description },
        Alignment.TopEnd,
    ) {
        val circle = Modifier.padding(6.dp).size(26.dp)
        if (isSelected) {
            Icon(Icons.Default.Check, null, circle.background(colors.primary, CircleShape).padding(4.dp), tint = colors.onPrimary)
        } else {
            Box(circle.background(Color.Black.copy(alpha = 0.35f), CircleShape).border(2.dp, Color.White, CircleShape))
        }
    }
}

@Composable
fun Label(text: String, modifier: Modifier) = Text(
    text,
    modifier.padding(4.dp).background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.extraSmall)
        .padding(horizontal = 4.dp, vertical = 1.dp),
    color = Color.White,
    style = MaterialTheme.typography.labelSmall,
)

@Composable
private fun ImportBar(count: Int, bytes: Long, onImport: () -> Unit) = Surface(tonalElevation = 3.dp) {
    val size = Formatter.formatShortFileSize(LocalContext.current, bytes)
    Button(onImport, Modifier.fillMaxWidth().padding(16.dp), enabled = count > 0) {
        Text(stringResource(R.string.import_action, count, size))
    }
}

@Composable
private fun ImportProgress(state: ImportState, viewModel: ImportViewModel) = Surface(tonalElevation = 3.dp) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val current = state.current
        val finished = state.saved + state.failed.size
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                val title = when {
                    current != null -> stringResource(R.string.import_progress, finished + 1, state.total)
                    state.failed.isEmpty() -> stringResource(R.string.import_done, state.saved)
                    else -> stringResource(R.string.import_done_failed, state.saved, state.failed.size)
                }
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (current != null) Text(current.name, style = MaterialTheme.typography.bodySmall)
            }
            if (current != null) {
                TextButton(viewModel::cancelImport) { Text(stringResource(R.string.cancel)) }
            } else {
                if (state.failed.isNotEmpty()) {
                    TextButton(viewModel::retry) { Text(stringResource(R.string.import_retry)) }
                }
                TextButton(viewModel::dismissProgress) { Text(stringResource(R.string.close)) }
            }
        }
        if (current != null) {
            LinearProgressIndicator(
                progress = { (finished + state.currentBytes.toFloat() / current.size) / state.total },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
