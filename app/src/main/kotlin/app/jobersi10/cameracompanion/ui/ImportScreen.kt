package app.jobersi10.cameracompanion.ui

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.ImportState
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.core.CameraShot
import app.jobersi10.cameracompanion.core.MediaKind
import app.jobersi10.cameracompanion.core.SeriesKind
import app.jobersi10.cameracompanion.core.WifiBand
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportScreen(viewModel: ImportViewModel, onOpenProgress: () -> Unit = {}) {
    LifecycleStartEffect(viewModel) {
        viewModel.setOpen(true)
        onStopOrDispose { viewModel.setOpen(false) }
    }
    val card by viewModel.card.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    // Read here so that the badges and the button update when either changes.
    val imported by viewModel.imported.collectAsStateWithLifecycle()
    val choice by viewModel.choice.collectAsStateWithLifecycle()
    val shots = (card as? CardState.Listed)?.shots.orEmpty()
    var previewed by remember { mutableStateOf<Long?>(null) }
    val tiles by viewModel.tiles.collectAsStateWithLifecycle()
    val band by viewModel.bandChange.collectAsStateWithLifecycle()
    val changing by viewModel.changingBand.collectAsStateWithLifecycle()
    val slow by viewModel.slowImport.collectAsStateWithLifecycle()
    // Whoever selects again is done with the last import. Its bar would stand where the button for the next one belongs.
    LaunchedEffect(selection) { if (selection.isNotEmpty() && progress.total > 0 && !progress.isRunning) viewModel.dismissProgress() }
    val sharpest by viewModel.sharpest.collectAsStateWithLifecycle()
    if ((card as? CardState.Listed)?.isComplete == true) LaunchedEffect(shots) { viewModel.comparePictures(shots) }
    var openedSeries by rememberSaveable { mutableStateOf<Long?>(null) }
    val series = tiles.firstOrNull { tile -> tile.size > 1 && tile.any { it.id == openedSeries } }
    val overview = rememberLazyGridState()
    BackHandler(enabled = series != null) { openedSeries = null }
    // A stack opens at once with its sharpest picture. Until that is known, with the one that stood on top.
    var opensBest by remember { mutableStateOf(false) }
    val stars = series?.let { sharpest[it.first().id] }.orEmpty()
    if (series != null) LaunchedEffect(series.first().id) { viewModel.findSharpest(series) }
    LaunchedEffect(stars) {
        if (opensBest && stars.isNotEmpty()) previewed = stars.first()
        if (stars.isNotEmpty()) opensBest = false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            selection.isNotEmpty() -> stringResource(R.string.import_selected, selection.size)
                            series != null -> stackTitle(series)
                            else -> stringResource(R.string.tab_import)
                        },
                    )
                },
                navigationIcon = {
                    if (series != null) {
                        IconButton({ openedSeries = null }) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
                    } else if (selection.isNotEmpty()) {
                        IconButton(viewModel::clearSelection) {
                            Icon(Icons.Default.Close, stringResource(R.string.import_clear))
                        }
                    }
                },
                actions = {
                    if (shots.isNotEmpty()) {
                        QuietButton({ viewModel.selectNew(series ?: shots) }) { Text(stringResource(R.string.import_select_new)) }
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
                ImportProgress(progress, viewModel, onOpenProgress)
            } else if (selection.isNotEmpty()) {
                val files = remember(shots, selection, imported, choice) { viewModel.filesToImport(shots, selection) }
                ImportBar(files.size, files.sumOf { it.size }) { viewModel.import(files) }
            }
        },
    ) { insets ->
        when (val state = card) {
            CardState.NotConnected -> if (changing == WifiBand.Ghz24) Message(R.string.band_changing_back, insets, isBusy = true) else if (band.isRunning || changing != null) Message(R.string.band_changing, insets, isBusy = true) else Message(R.string.import_connect_first, insets)
            CardState.Unsupported -> Message(R.string.import_unsupported, insets)
            CardState.NoCard -> Message(R.string.import_no_card, insets)
            CardState.Failed -> Message(R.string.import_failed, insets, viewModel::refresh)
            is CardState.Listed -> when {
                series != null -> ShotGrid(
                    series.map(::listOf), isComplete = true, rememberLazyGridState(), insets, viewModel, selection,
                    isImported = { shot -> remember(shot, imported, choice) { viewModel.isImported(shot) } },
                    onPreview = { previewed = it.id }, stars = stars,
                )

                state.shots.isNotEmpty() -> ShotGrid(
                    tiles, state.isComplete, overview, insets, viewModel, selection,
                    isImported = { shot -> remember(shot, imported, choice) { viewModel.isImported(shot) } },
                    onPreview = { previewed = it.id },
                    onOpenSeries = { stack ->
                        openedSeries = stack.first().id
                        opensBest = true
                        val front = sharpest[stack.first().id]?.firstOrNull() ?: stack.firstOrNull { it.series?.isRepresentative == true }?.id
                        previewed = front ?: stack.first().id
                    },
                    header = { ImportHeader(viewModel) },
                )

                state.isComplete -> Message(R.string.import_empty, insets, viewModel::refresh)
                else -> PhotosSkeleton(insets, 4.dp, stringResource(R.string.import_reading))
            }
        }
    }

    val swiped = series ?: shots
    val previewIndex = swiped.indexOfFirst { it.id == previewed }
    if (previewIndex >= 0) {
        ShotPreview(
            swiped, previewIndex, viewModel,
            isBusy = progress.isRunning,
            onImport = { viewModel.import(viewModel.filesToImport(shots, setOf(it.id))) },
            onClose = { previewed = null; opensBest = false },
            selection = selection, stars = stars, onSwipe = { opensBest = false },
        )
    }
    if (slow != null) AlertDialog(
        onDismissRequest = viewModel::dismissSlowImport,
        title = { Text(stringResource(R.string.band_slow)) },
        text = { Text(stringResource(R.string.band_slow_body)) },
        confirmButton = { Button({ previewed = null; viewModel.importOverFastWifi() }) { Text(stringResource(R.string.band_switch)) } },
        dismissButton = { QuietButton(viewModel::importSlowly) { Text(stringResource(R.string.band_import_anyway)) } },
    )
}

/** After an import for which the app changed the camera to 5 GHz. Lies over every page, because nobody waits on this one. */
@Composable
fun OldBandQuestion(viewModel: ImportViewModel) {
    val isAsking by viewModel.asksForOldBand.collectAsStateWithLifecycle()
    if (!isAsking) return
    var isAlways by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = viewModel::stayOnFastBand,
        title = { Text(stringResource(R.string.band_back)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.band_back_body))
                Row(Modifier.fillMaxWidth().toggleable(isAlways, role = Role.Checkbox) { isAlways = it }.padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Checkbox(isAlways, onCheckedChange = null)
                    Text(stringResource(R.string.band_back_always))
                }
            }
        },
        confirmButton = { Button({ viewModel.returnToOldBand(isAlways) }) { Text(stringResource(R.string.band_back_switch)) } },
        dismissButton = { QuietButton(viewModel::stayOnFastBand) { Text(stringResource(R.string.band_back_stay)) } },
    )
}

private val SeriesKind.title
    get() = when (this) {
        SeriesKind.Burst -> R.string.series_burst
        SeriesKind.TimeLapse -> R.string.series_time_lapse
        SeriesKind.Bracket -> R.string.series_bracket
    }

@Composable
private fun ImportHeader(viewModel: ImportViewModel) = Column {
    val isAutomatic by viewModel.isAutoImportOn.collectAsStateWithLifecycle()
    val isFast by viewModel.isFastWifiPreferred.collectAsStateWithLifecycle()
    val left by viewModel.leftCount.collectAsStateWithLifecycle()
    if (left > 0) Surface(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp), MaterialTheme.shapes.large, MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(pluralStringResource(R.plurals.import_left, left, left), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.import_left_body), style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), Arrangement.End) {
                QuietButton(viewModel::cancelImport) { Text(stringResource(R.string.import_left_drop)) }
                QuietButton(viewModel::continueImport) { Text(stringResource(R.string.import_left_continue)) }
            }
        }
    }
    val change by viewModel.bandChange.collectAsStateWithLifecycle()
    change.message?.let {
        Text(stringResource(it), Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), style = MaterialTheme.typography.bodyMedium)
    }
    Surface(Modifier.padding(12.dp), MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(vertical = 8.dp)) {
            SwitchRow(R.string.auto_import, R.string.auto_import_body, isAutomatic, R.drawable.ic_import, viewModel::setAutoImport)
            SwitchRow(R.string.fast_wifi, R.string.fast_wifi_body, isFast, R.drawable.ic_wifi, viewModel::setFastWifiPreferred)
            val returns by viewModel.returnsToOldBand.collectAsStateWithLifecycle()
            if (!isFast) SwitchRow(R.string.band_returns, R.string.band_returns_body, returns, R.drawable.ic_undo, viewModel::setReturnsToOldBand)
        }
    }
    Text(
        stringResource(R.string.import_hint), Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The sign at the beginning of a row. In colour while what it stands for counts. */
@Composable
fun RowIcon(icon: Int, isOn: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.padding(end = 16.dp).size(40.dp).background(if (isOn) colors.primary else colors.surfaceContainerHighest, CircleShape), Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(22.dp), tint = if (isOn) colors.onPrimary else colors.onSurfaceVariant)
    }
}

@Composable
fun SwitchRow(title: Int, body: Int, isOn: Boolean, icon: Int? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(isOn, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) RowIcon(icon, isOn)
        Column(Modifier.weight(1f).padding(end = 20.dp), Arrangement.spacedBy(2.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(body),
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
    tiles: List<List<CameraShot>>,
    isComplete: Boolean,
    grid: LazyGridState,
    insets: PaddingValues,
    viewModel: ImportViewModel,
    selection: Set<Long>,
    isImported: @Composable (CameraShot) -> Boolean,
    onPreview: (CameraShot) -> Unit,
    onOpenSeries: (List<CameraShot>) -> Unit = { },
    stars: List<Long> = emptyList(),
    header: (@Composable () -> Unit)? = null,
) {
    val days = remember(tiles) { tiles.groupBy { it.first().day } }
    // A burst counts as one while dragging, and then all of its shots are selected.
    val members = remember(tiles) { tiles.associate { tile -> tile.first().id to tile.map { it.id } } }
    LazyVerticalGrid(
        GridCells.Adaptive(112.dp),
        Modifier.fillMaxSize().dragToSelect(grid, members.keys.toList(), selection) { ids ->
            viewModel.select(ids.flatMapTo(HashSet()) { members[it] ?: listOf(it) })
        },
        grid,
        contentPadding = insets,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (header != null) item(key = "header", span = { GridItemSpan(maxLineSpan) }) { header() }
        days.forEach { (day, dayTiles) ->
            item(key = day.toString(), span = { GridItemSpan(maxLineSpan) }, contentType = "day") {
                Text(
                    dayFormat.format(day),
                    Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            items(dayTiles, key = { it.first().id }, contentType = { if (it.size > 1) "series" else "shot" }) { tile ->
                val shot = tile.first()
                if (tile.size > 1) SeriesCell(
                    tile, viewModel, tile.count { it.id in selection }, tile.all { isImported(it) },
                ) { onOpenSeries(tile) } else ShotCell(shot, viewModel, shot.id in selection, isImported(shot), shot.id in stars) {
                    if (selection.isEmpty()) onPreview(shot) else viewModel.toggle(shot)
                }
            }
        }
        if (!isComplete) {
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
    isSharpest: Boolean,
    onClick: () -> Unit,
) {
    var isLooking by remember(shot.id) { mutableStateOf(true) }
    val thumbnail by produceState(viewModel.cachedThumbnail(shot), shot.id) { value = viewModel.thumbnail(shot); isLooking = false }
    val inset by animateDpAsState(if (isSelected) 10.dp else 0.dp, bouncy(), label = "selected photo")
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(MaterialTheme.shapes.extraSmall)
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
        if (thumbnail == null && isLooking) Box(Modifier.fillMaxSize().skeleton(RectangleShape))
        thumbnail?.let {
            Image(
                it.asImageBitmap(), shot.files.first().name,
                Modifier.fillMaxSize().padding(inset.coerceAtLeast(0.dp)).clip(RoundedCornerShape((inset * 2).coerceAtLeast(0.dp))),
                contentScale = ContentScale.Crop,
            )
        }
        Label(shot.typeLabel, Modifier.align(Alignment.BottomStart))
        if (isImported) Label(stringResource(R.string.imported), Modifier.align(Alignment.TopStart))
        SelectCircle(isSelected, shot.files.first().name, Modifier.align(Alignment.TopEnd)) { viewModel.toggle(shot) }
        if (isSharpest) Icon(painterResource(R.drawable.ic_star), stringResource(R.string.sharpest), Modifier.align(Alignment.BottomEnd).padding(6.dp).size(20.dp), tint = StarYellow)
    }
}

internal val StarYellow = Color(0xffffd54a)

@Composable
private fun stackTitle(shots: List<CameraShot>): String {
    val series = shots.first().series
    return if (series != null && shots.all { it.series?.id == series.id && it.series?.kind == series.kind }) stringResource(series.kind.title, shots.size)
    else pluralStringResource(R.plurals.moment, shots.size, shots.size)
}

/** Three photos of the burst on top of each other, like the symbol for burst shooting. */
@Composable
private fun SeriesCell(shots: List<CameraShot>, viewModel: ImportViewModel, selectedCount: Int, isImported: Boolean, onClick: () -> Unit) {
    val description = stackTitle(shots)
    val isSelected = selectedCount == shots.size
    val front = shots.firstOrNull { it.series?.isRepresentative == true } ?: shots.last()
    val stack = (listOf(front) + shots.filter { it !== front }.asReversed()).take(3)
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.aspectRatio(1f).clip(MaterialTheme.shapes.extraSmall)
            .background(if (selectedCount > 0) colors.surfaceContainerHigh else Color.Transparent)
            .semantics {
                contentDescription = description
                selected = isSelected
                onLongClick {
                    viewModel.toggleAll(shots)
                    true
                }
            }
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        // Drawn from the back, each a little further left and up than the one in front of it.
        stack.withIndex().reversed().forEach { (depth, shot) ->
            val thumbnail by produceState(viewModel.cachedThumbnail(shot), shot.id) { value = viewModel.thumbnail(shot) }
            val shape = RoundedCornerShape(12.dp)
            Box(
                Modifier.fillMaxSize(0.8f).align(BiasAlignment(1f - depth, 1f - depth))
                    .shadow(2.dp, shape).background(colors.surfaceContainerHighest).border(1.5.dp, colors.surface, shape),
            ) {
                thumbnail?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                if (depth > 0) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.15f * depth)))
            }
        }
        Row(
            Modifier.align(Alignment.BottomEnd).padding(6.dp).background(colors.primary, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
            Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_burst), null, Modifier.size(14.dp), tint = colors.onPrimary)
            Text(
                if (selectedCount in 1 until shots.size) "$selectedCount/${shots.size}" else shots.size.toString(),
                color = colors.onPrimary, style = MaterialTheme.typography.labelMedium,
            )
        }
        if (isImported) Label(stringResource(R.string.imported), Modifier.align(Alignment.TopStart))
        SelectCircle(isSelected, description, Modifier.align(Alignment.TopEnd)) { viewModel.toggleAll(shots) }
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
private fun ImportProgress(state: ImportState, viewModel: ImportViewModel, onOpen: () -> Unit) = Surface(tonalElevation = 3.dp) {
    val previews by viewModel.previews.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.transfer_show), onClick = onOpen).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val current = state.current
        val finished = state.saved + state.failed.size
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransferThumbnail(previews[(current ?: state.files.lastOrNull())?.id], isDone = false, isWaiting = false, Modifier.size(48.dp))
            Column(Modifier.weight(1f)) {
                val title = when {
                    current != null -> stringResource(R.string.import_progress, finished + 1, state.total)
                    state.failed.isEmpty() -> stringResource(R.string.import_done, state.saved)
                    else -> stringResource(R.string.import_done_failed, state.saved, state.failed.size)
                }
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (current != null) Text(current.name, style = MaterialTheme.typography.bodySmall)
                else if (state.isPhoneFull) Text(stringResource(R.string.import_phone_full), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (current != null) {
                QuietButton(viewModel::cancelImport) { Text(stringResource(R.string.cancel)) }
            } else {
                if (state.failed.isNotEmpty()) {
                    QuietButton(viewModel::retry) { Text(stringResource(R.string.import_retry)) }
                }
                QuietButton(viewModel::dismissProgress) { Text(stringResource(R.string.close)) }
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
