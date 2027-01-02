package app.jobersi10.cameracompanion.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Slider
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.core.CameraStatus
import app.jobersi10.cameracompanion.core.ConnectionState
import app.jobersi10.cameracompanion.core.Framing
import app.jobersi10.cameracompanion.core.GimbalState
import app.jobersi10.cameracompanion.core.Movement
import app.jobersi10.cameracompanion.core.StickFeel
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val GimbalState.text
    get() = when (this) {
        GimbalState.Off -> R.string.gimbal_off
        GimbalState.Searching -> R.string.gimbal_searching
        GimbalState.Connecting -> R.string.gimbal_connecting
        GimbalState.Ready -> R.string.gimbal_ready
        GimbalState.NotFound -> R.string.gimbal_not_found
        GimbalState.Unreachable -> R.string.gimbal_unreachable
        GimbalState.Unsupported -> R.string.gimbal_unsupported
        GimbalState.MissingPermission -> R.string.failure_permission
        GimbalState.PairingFailed -> R.string.gimbal_pairing_failed
        GimbalState.BluetoothOff -> R.string.failure_bluetooth_off
        GimbalState.Lost -> R.string.gimbal_lost
    }

private val GimbalState.isProblem
    get() = when (this) {
        GimbalState.Off, GimbalState.Searching, GimbalState.Connecting, GimbalState.Ready -> false
        else -> true
    }

/** Tells over the picture why the gimbal does not follow, because the gimbal's own sheet is closed by then. */
@Composable
fun GimbalNotice(viewModel: CameraViewModel, tracking: TrackingState, modifier: Modifier) {
    val state by viewModel.gimbalState.collectAsStateWithLifecycle()
    val report by viewModel.gimbalReport.collectAsStateWithLifecycle()
    val (text, isProblem) = when {
        state == GimbalState.Lost -> R.string.gimbal_lost_short to true
        state != GimbalState.Ready -> return
        report.isAsleep -> R.string.gimbal_asleep to false
        report.isStuck -> R.string.gimbal_stuck_short to true
        !tracking.isOn -> return
        tracking.isPaused -> R.string.gimbal_paused to false
        tracking.followsHand -> (if (tracking.subject == null) R.string.gimbal_no_hand else R.string.gimbal_follows_hand) to false
        tracking.subject == null -> R.string.gimbal_no_subject to false
        else -> R.string.gimbal_following to false
    }
    if (isProblem) ProblemPill(stringResource(text), modifier)
    else Text(
        stringResource(text),
        modifier.background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(horizontal = 12.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = Color.White, style = MaterialTheme.typography.labelMedium,
    )
}

/** Something is wrong, over the picture. Larger than what is only going on, and with a sign, so that it is seen without reading. */
@Composable
fun ProblemPill(text: String, modifier: Modifier = Modifier) = Row(
    modifier.background(MaterialTheme.colorScheme.errorContainer, CircleShape).padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Assertive },
    Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    Icon(Icons.Default.Warning, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onErrorContainer)
    Text(text, Modifier.weight(1f, fill = false), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun Problem(text: Int) = Row(
    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer, MaterialTheme.shapes.medium).padding(12.dp).semantics { liveRegion = LiveRegionMode.Assertive },
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Icon(Icons.Default.Warning, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onErrorContainer)
    Text(stringResource(text), Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
}

/** Messages at the lower edge. Those about problems are red and stay longer. */
@Composable
fun MessageHost(state: SnackbarHostState, modifier: Modifier = Modifier) = SnackbarHost(state, modifier) { data ->
    if (data.visuals is ProblemMessage) ProblemPill(data.visuals.message, Modifier.padding(16.dp)) else Snackbar(data)
}

class ProblemMessage(override val message: String) : SnackbarVisuals {
    override val actionLabel: String? = null
    override val withDismissAction = false
    override val duration = SnackbarDuration.Long
}

/** Everything about the gimbal lies side by side, so that nothing has to be looked for behind something else. */
enum class GimbalPage(val title: Int, val icon: Int) {
    Main(R.string.gimbal_tab_control, R.drawable.ic_gimbal), Following(R.string.gimbal_tab_follow, R.drawable.ic_person),
    Moves(R.string.gimbal_moves_page, R.drawable.ic_movement), Options(R.string.gimbal_tab_setup, R.drawable.ic_tune)
}

/** Closes the sheet with a tap or by pulling it down. */
@Composable
private fun Handle(onClose: () -> Unit) {
    val close = stringResource(R.string.close)
    val latest by rememberUpdatedState(onClose)
    Box(
        Modifier.fillMaxWidth().height(36.dp).pointerInput(Unit) {
            var way = 0f
            detectVerticalDragGestures(onDragStart = { way = 0f }, onDragEnd = { if (way > 40.dp.toPx()) latest() }) { change, amount -> change.consume(); way += amount }
        }.clickable(onClickLabel = close, role = Role.Button) { latest() }.semantics { contentDescription = close; dismiss { latest(); true } },
        Alignment.Center,
    ) { Box(Modifier.size(40.dp, 4.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), CircleShape)) }
}

/** Lies over whatever is there. Used where no live picture is. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GimbalSheet(viewModel: CameraViewModel, tracking: TrackingState, onClose: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // Only the handle moves the sheet. Otherwise a finger beside the stick closes it, and it springs up and down while its pages are scrolled.
    ModalBottomSheet(onClose, sheetState = sheet, sheetGesturesEnabled = false, dragHandle = { Handle { scope.launch { sheet.hide(); onClose() } } }) {
        GimbalPages(viewModel, tracking, rememberSaveable { mutableStateOf(GimbalPage.Main) }, isDocked = false, onClose = onClose)
    }
}

/** The same pages as part of the live view's own page. [pull] moves them with the finger that holds their upper end. */
@Composable
fun GimbalDock(viewModel: CameraViewModel, tracking: TrackingState, page: MutableState<GimbalPage>, pull: DockPull, isLow: Boolean, modifier: Modifier = Modifier) = Column(modifier) {
    val close = stringResource(R.string.close)
    val size = stringResource(if (pull.isFull) R.string.dock_small else R.string.dock_open)
    Box(
        Modifier.fillMaxWidth().height(if (isLow) 18.dp else 28.dp).pullable(pull).clickable(onClickLabel = size, role = Role.Button) { pull.go(if (pull.isFull) DockPull.HALF else DockPull.FULL) }
            .semantics { contentDescription = size; dismiss { pull.go(DockPull.GONE); true } },
        Alignment.Center,
    ) { Box(Modifier.size(40.dp, 4.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), CircleShape)) }
    GimbalPages(viewModel, tracking, page, isDocked = true, isFull = pull.isFull, expansion = { pull.expansion }, onClose = { if (pull.isFull) pull.go(DockPull.HALF) else pull.go(DockPull.GONE) }, isLow = isLow, header = Modifier.pullable(pull)) {
        IconButton({ pull.go(DockPull.GONE) }, Modifier.size(if (isLow) 36.dp else 40.dp)) { Icon(Icons.Default.Close, close) }
    }
}

@Composable
private fun Tabs(page: GimbalPage, modifier: Modifier, isLow: Boolean, onOpen: (GimbalPage) -> Unit, record: @Composable () -> Unit, corner: @Composable () -> Unit) = Row(modifier, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
    val colors = MaterialTheme.colorScheme
    record()
    GimbalPage.entries.forEach {
        val isOpen = it == page
        val color = if (isOpen) colors.onSecondaryContainer else colors.onSurfaceVariant
        Column(
            Modifier.weight(if (it == GimbalPage.Moves && !isLow) 1.5f else 1f).clip(MaterialTheme.shapes.medium).background(if (isOpen) colors.secondaryContainer else Color.Transparent).selectable(isOpen, role = Role.Tab) { onOpen(it) }.padding(vertical = 6.dp),
            Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally,
        ) {
            // Beside a wide picture, every line counts.
            Icon(painterResource(it.icon), if (isLow) stringResource(it.title) else null, Modifier.size(22.dp), tint = color)
            if (!isLow) Text(stringResource(it.title), color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
    corner()
}

/** [corner] is at the top right. */
@Composable
private fun ColumnScope.GimbalPages(
    viewModel: CameraViewModel, tracking: TrackingState, opened: MutableState<GimbalPage>, isDocked: Boolean, isFull: Boolean = true, expansion: () -> Float = { 1f }, onClose: () -> Unit, isLow: Boolean = false, header: Modifier = Modifier, corner: @Composable () -> Unit = { },
) {
    val state by viewModel.gimbalState.collectAsStateWithLifecycle()
    val report by viewModel.gimbalReport.collectAsStateWithLifecycle()
    var page by opened
    var series by remember { mutableStateOf<SeriesKind?>(null) }
    val problem by viewModel.problem.collectAsStateWithLifecycle()
    val calibration = report.calibrationPercent
    val isUsable = state == GimbalState.Ready && !report.isAsleep && calibration == null
    val side = Modifier.padding(horizontal = if (isDocked) 16.dp else 24.dp)
    BackHandler(isDocked, onClose)
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val record = @Composable {
        // The only thing of the controls behind this page that is needed while the gimbal is used.
        if ((connection as? ConnectionState.Connected)?.capabilities?.canRecord == true) {
            RecordButton(status.isRecording, if (isLow) 34.dp else 40.dp) { viewModel.setRecording(!status.isRecording) }
            Spacer(Modifier.width(4.dp))
        }
    }
    if (isUsable) Tabs(page, header.then(side), isLow, { page = it }, record, corner)
    else Row(header.then(side).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        record()
        Text(stringResource(R.string.gimbal_short), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        corner()
    }
    // It comes from the side where its name stands.
    var before by remember { mutableStateOf(page) }
    val way = remember(page) { (page.ordinal - before.ordinal).coerceIn(-1, 1).also { before = page } }
    // A new page begins at its top.
    key(page, isUsable) {
        Column(Modifier.weight(1f, fill = isDocked).fillMaxWidth().arriving(page, way).verticalScroll(rememberScrollState()).then(side).wrapContentWidth().widthIn(max = if (page == GimbalPage.Main || page == GimbalPage.Following) 900.dp else 560.dp).fillMaxWidth().padding(top = if (isDocked) 6.dp else 12.dp, bottom = if (isDocked) 8.dp else 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Messages would appear behind this page.
            if (!isDocked) problem?.let { Problem(it) }
            // Over the live picture, this stands there.
            if (!isDocked) RunningMotion(viewModel)
            if (state.isProblem) Problem(state.text)
            if (state == GimbalState.Ready && report.isStuck) Problem(R.string.gimbal_stuck)
            if (state == GimbalState.Ready && report.refusedCenter) Problem(R.string.gimbal_center_refused)
            when {
                state == GimbalState.Connecting -> {
                    Text(stringResource(state.text), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                state != GimbalState.Ready -> {
                    if (!state.isProblem) Text(stringResource(state.text), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    GimbalPicker(viewModel, isSearching = state == GimbalState.Searching)
                    AutomaticSwitch(viewModel)
                }
                report.isAsleep -> {
                    Text(stringResource(R.string.gimbal_asleep), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.gimbal_asleep_body), style = MaterialTheme.typography.bodyMedium)
                    Button({ viewModel.setGimbalAsleep(false) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.gimbal_wake)) }
                    QuietButton(viewModel::disconnectGimbal, Modifier.fillMaxWidth()) { Text(stringResource(R.string.disconnect)) }
                }
                calibration != null -> {
                    Text(stringResource(R.string.gimbal_calibrating, calibration), style = MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator({ calibration / 100f }, Modifier.fillMaxWidth())
                    Text(stringResource(R.string.gimbal_calibrating_body), style = MaterialTheme.typography.bodyMedium)
                }
                page == GimbalPage.Main -> MainPage(viewModel, tracking, isDocked, isFull, isLow, expansion, onClose)
                page == GimbalPage.Following -> FollowingPage(viewModel, tracking, expansion)
                page == GimbalPage.Moves -> MovesPage(viewModel, tracking, expansion) { series = it }
                else -> OptionsPage(viewModel)
            }
        }
    }
    when (series) {
        SeriesKind.Panorama -> PanoramaSheet(viewModel, tracking.turn.isSideways) { series = null }
        SeriesKind.TimeLapse -> TimeLapseSheet(viewModel) { series = null }
        null -> Unit
    }
}

@Composable
private fun AutomaticSwitch(viewModel: CameraViewModel) {
    val isAutomatic by viewModel.isGimbalAutomatic.collectAsStateWithLifecycle()
    Toggle(R.string.gimbal_automatic, R.string.gimbal_automatic_body, isAutomatic, viewModel::setGimbalAutomatic)
}

@Composable
internal fun Toggle(title: Int, body: Int, isOn: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHigh).toggleable(isOn, role = Role.Switch, onValueChange = onChange).padding(horizontal = 16.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 20.dp), Arrangement.spacedBy(2.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(isOn, onCheckedChange = null)
}

/** How fast the stick turns the gimbal at its edge. */
private enum class StickSpeed(val title: Int, val percent: Int) { Slow(R.string.stick_slow, 25), Medium(R.string.stick_medium, 55), Fast(R.string.stick_fast, 100) }

/** The stick, with what one does now and then to both sides of it. Nothing here opens something else. */
@Composable
private fun MainPage(viewModel: CameraViewModel, tracking: TrackingState, isDocked: Boolean, isFull: Boolean, isLow: Boolean, expansion: () -> Float, onClose: () -> Unit) = BoxWithConstraints {
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val steering by viewModel.phoneSteering.collectAsStateWithLifecycle()
    val feel by viewModel.stickFeel.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val isPushModeOn by viewModel.isPushModeOn.collectAsStateWithLifecycle()
    val since by viewModel.recordsMovementSince.collectAsStateWithLifecycle()
    val tiles by viewModel.gimbalTiles.collectAsStateWithLifecycle()
    var held by remember { mutableStateOf<GimbalTile?>(null) }
    held?.let { TileSheet(viewModel, it) { held = null } }
    // All alike, whether a name needs one line or two.
    val tileHeight = with(LocalDensity.current) { MaterialTheme.typography.labelMedium.lineHeight.toDp() * 2 } + 50.dp
    val show = @Composable { tile: GimbalTile ->
        val isOn = when (tile) {
            GimbalTile.Phone -> steering != null
            GimbalTile.Push -> isPushModeOn
            GimbalTile.Follow -> tracking.isOn
            GimbalTile.Record -> since != null
            GimbalTile.Center, GimbalTile.Sleep -> false
        }
        Tile(tile.icon, stringResource(tile.title), isOn, Modifier.fillMaxWidth().height(tileHeight), onHold = { held = tile }) {
            when (tile) {
                GimbalTile.Phone -> if (steering != null) viewModel.stopPhoneSteering() else {
                    viewModel.steerByPhone()
                    // The picture tells where it looks. Without one, this page stays.
                    if (!isDocked && connection is ConnectionState.Connected) onClose()
                }
                GimbalTile.Center -> viewModel.centerGimbal()
                GimbalTile.Push -> viewModel.setPushMode(!isPushModeOn)
                GimbalTile.Sleep -> viewModel.setGimbalAsleep(true)
                GimbalTile.Follow -> if (tracking.isOn) viewModel.setTracking(false) else viewModel.startFollowing()
                GimbalTile.Record -> if (since != null) viewModel.stopRecordingMovement() else viewModel.recordPlaces()
            }
        }
    }
    val isWide = maxWidth > 520.dp
    val stick = @Composable {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            val wanted = if (isWide) 0.78f else if (isLow) LOW_PAD_SCALE else PAD_SCALE + (MOST_PAD_SCALE - PAD_SCALE) * growth(expansion)
            val scale = wanted.coerceAtMost(((this@BoxWithConstraints.maxWidth - LEAST_TILES) / 272.dp).coerceAtLeast(LEAST_PAD_SCALE))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                // Beside the round part, and not beside the angles below it as well.
                val beside = Modifier.weight(1f).heightIn(min = 272.dp * scale)
                Column(beside, Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) { tiles.take(2).forEach { show(it) } }
                Pad(viewModel, tracking, scale)
                Column(beside, Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) { tiles.drop(2).forEach { show(it) } }
            }
            if (tracking.isOn) Quiet(stringResource(if (tracking.isPaused) R.string.gimbal_manual_paused else R.string.gimbal_manual_following))
            val names = StickSpeed.entries.map { stringResource(it.title) }
            Segments(names, StickSpeed.entries.indexOfFirst { it.percent == feel.common }, describe = { stringResource(R.string.stick_speed_of, names[it]) }) { chosen -> viewModel.changeStickFeel { it.withSpeed(StickSpeed.entries[chosen].percent) } }
            if (connection is ConnectionState.Connected) Shortcuts(viewModel, status)
        }
    }
    val rest = @Composable {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Over the picture, the same is there already.
            if (isFull) steering?.let { PhoneSteerCard(viewModel, it) }
            FeelCard(feel, viewModel::changeStickFeel)
        }
    }
    if (isWide) Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(0.8f)) { stick() }; Box(Modifier.weight(1f)) { rest() } }
    else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { stick(); rest() }
}

/** A tap runs one. They turn the gimbal more often than not, so this is where they are wanted. */
@Composable
private fun Shortcuts(viewModel: CameraViewModel, status: CameraStatus) {
    val shortcuts by viewModel.shortcuts.collectAsStateWithLifecycle()
    var isOpen by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        AssistChip({ isOpen = true }, { Text(stringResource(R.string.shortcuts)) }, leadingIcon = { Icon(painterResource(R.drawable.ic_shortcut), null, Modifier.size(18.dp)) })
        shortcuts.filter { it.steps.isNotEmpty() }.forEach {
            val name = nameOf(it)
            val run = stringResource(R.string.shortcut_run_name, name)
            AssistChip({ viewModel.runShortcut(it) }, { Text(name) }, Modifier.semantics { contentDescription = run }, leadingIcon = { Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp)) })
        }
    }
    if (isOpen) ShortcutsSheet(viewModel, status) { isOpen = false }
}

/** So that there is room for the tiles beside it on a phone. */
private const val PAD_SCALE = 0.72f
private val LEAST_TILES = 152.dp

/** Before the page knows its width, it has none. */
private const val LEAST_PAD_SCALE = 0.3f
private const val LOW_PAD_SCALE = 0.54f
private const val MOST_PAD_SCALE = 0.88f

/** A few choices of which one always counts, in one pill. */
@Composable
internal fun Segments(names: List<String>, chosen: Int, modifier: Modifier = Modifier.fillMaxWidth(), describe: @Composable (Int) -> String = { names[it] }, onChoose: (Int) -> Unit) =
    Row(modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(4.dp)) {
        names.forEachIndexed { index, name ->
            val description = describe(index)
            val isChosen = index == chosen
            Text(
                name,
                (if (modifier == Modifier) Modifier else Modifier.weight(1f)).clip(CircleShape).background(if (isChosen) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .selectable(isChosen, role = Role.RadioButton) { onChoose(index) }.semantics { contentDescription = description }.padding(horizontal = if (modifier == Modifier) 18.dp else 4.dp, vertical = 10.dp),
                color = if (isChosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 1,
            )
        }
    }

/** Every direction with its own speed, and how softly the gimbal starts and stops. */
@Composable
private fun FeelCard(feel: StickFeel, onChange: ((StickFeel) -> StickFeel) -> Unit) = SoftCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(stringResource(R.string.stick_feel), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall)
        Percent(R.string.gimbal_pan, feel.pan, 5) { value -> onChange { it.copy(pan = value) } }
        Percent(R.string.gimbal_tilt, feel.tilt, 5) { value -> onChange { it.copy(tilt = value) } }
        Percent(R.string.gimbal_lean, feel.roll, 5) { value -> onChange { it.copy(roll = value) } }
        Percent(R.string.stick_smoothing, feel.smoothing, 0) { value -> onChange { it.copy(smoothing = value) } }
        Text(stringResource(R.string.stick_feel_body), Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Percent(title: Int, value: Int, least: Int, onChange: (Int) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    val name = stringResource(title)
    Text(name, Modifier.width(88.dp), style = MaterialTheme.typography.bodyMedium)
    // Kept here while it moves, because saving takes a moment.
    var moved by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Slider(moved, { moved = it }, Modifier.weight(1f).semantics { contentDescription = name }, valueRange = least.toFloat()..100f, onValueChangeFinished = { onChange(moved.roundToInt()) })
    Text(moved.roundToInt().toString(), Modifier.width(40.dp), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.End)
}

@Composable
private fun Tile(icon: Int, title: String, isOn: Boolean, modifier: Modifier = Modifier, onHold: (() -> Unit)? = null, onClick: () -> Unit) {
    val options = stringResource(R.string.tile_options)
    val colors = MaterialTheme.colorScheme
    val color = if (isOn) colors.onPrimary else colors.onSurface
    Column(
        modifier.clip(MaterialTheme.shapes.medium).background(if (isOn) colors.primary else colors.surfaceContainerHighest).combinedClickable(role = Role.Button, onLongClickLabel = options.takeIf { onHold != null }, onLongClick = onHold, onClick = onClick).semantics { selected = isOn }
            .heightIn(min = 72.dp).padding(horizontal = 2.dp, vertical = 10.dp),
        Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), null, Modifier.size(24.dp), tint = if (isOn) color else colors.primary)
        Text(title, color = color, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2)
    }
}

internal val TrackingSpeed.title
    get() = when (this) {
        TrackingSpeed.Slow -> R.string.speed_slow
        TrackingSpeed.Normal -> R.string.speed_normal
        TrackingSpeed.Fast -> R.string.speed_fast
    }

@Composable
private fun FollowingPage(viewModel: CameraViewModel, tracking: TrackingState, expansion: () -> Float) = BoxWithConstraints {
  val isWide = maxWidth > 520.dp
  val place = @Composable { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    FollowCard(viewModel, tracking)
    Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
        PlaceInPicture(
            tracking.framing, tracking.isFree, tracking.eyes ?: tracking.subject?.takeIf { !tracking.followsHand }?.let { Framing(it.centerX, it.centerY) },
            // Pulled up, there is room to aim at a larger picture.
            Modifier.weight(1.6f + 0.6f * growth(expansion)), viewModel,
        ) {
            if (tracking.isFree) viewModel.setFollowingFree(false)
            viewModel.setFraming(it)
        }
        Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(8.dp)) {
            Choice(R.string.place_fixed, !tracking.isFree, Modifier.weight(1f)) { viewModel.setFollowingFree(false) }
            Choice(R.string.place_free, tracking.isFree, Modifier.weight(1f)) { viewModel.setFollowingFree(true) }
        }
    }
    Text(stringResource(if (tracking.isFree) R.string.place_free_body else R.string.place_fixed_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  } }
  val rest = @Composable { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val speeds = TrackingSpeed.entries.map { stringResource(it.title) }
    Group(R.string.speed_title) { Segments(speeds, TrackingSpeed.entries.indexOf(tracking.speed)) { viewModel.setTrackingSpeed(TrackingSpeed.entries[it]) } }
    val isRaisedHandOn by viewModel.isRaisedHandOn.collectAsStateWithLifecycle()
    val keepsPlace by viewModel.signKeepsPlace.collectAsStateWithLifecycle()
    Toggle(R.string.hand_title, R.string.hand_body, isRaisedHandOn, viewModel::setRaisedHand)
    if (isRaisedHandOn && !tracking.isFree) Toggle(R.string.sign_place, R.string.sign_place_body, keepsPlace, viewModel::setSignKeepsPlace)
    Group(R.string.tracking_source) {
        val sources = TrackingSource.entries.reversed()
        Segments(sources.map { stringResource(if (it == TrackingSource.Camera) R.string.tracking_camera else R.string.tracking_phone) }, sources.indexOf(tracking.source)) { viewModel.setTrackingSource(sources[it]) }
        Text(stringResource(if (tracking.source == TrackingSource.Camera) R.string.tracking_camera_body else R.string.tracking_phone_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  } }
  if (isWide) Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) { Box(Modifier.weight(1f)) { place() }; Box(Modifier.weight(1f)) { rest() } }
  else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { place(); rest() }
}

/** How far a page is pulled up beyond the picture, in steps that are too small to see, so that not every pixel of the way is a new layout. */
@Composable
internal fun growth(expansion: () -> Float): Float {
    val latest by rememberUpdatedState(expansion)
    return remember { derivedStateOf { (latest() * 40).roundToInt() / 40f } }.value
}

/** One thing to decide, with its name, on a surface of its own. */
@Composable
internal fun Group(title: Int, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp), Arrangement.spacedBy(10.dp),
) {
    Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
    content()
}

/** Says what is going on, and has the one or two buttons that fit to it. */
@Composable
private fun FollowCard(viewModel: CameraViewModel, tracking: TrackingState) {
    val colors = MaterialTheme.colorScheme
    val isFollowing = tracking.isOn && !tracking.isPaused && tracking.subject != null
    val (title, body) = when {
        !tracking.isOn -> R.string.follow_ready to R.string.follow_ready_body
        tracking.isPaused -> R.string.gimbal_paused to R.string.follow_paused_body
        tracking.followsHand -> R.string.gimbal_follows_hand to R.string.follow_hand_body
        tracking.subject == null -> R.string.follow_looking to R.string.follow_tap
        else -> R.string.gimbal_following to R.string.follow_running_body
    }
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(if (isFollowing) colors.secondaryContainer else colors.surfaceContainerHigh).padding(16.dp), Arrangement.spacedBy(12.dp)) {
        val color = if (isFollowing) colors.onSecondaryContainer else colors.onSurface
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_person), null, Modifier.size(28.dp), tint = if (isFollowing) color else colors.primary)
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(stringResource(title), color = color, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(body), color = color, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (!tracking.isOn) Button(viewModel::startFollowing, Modifier.fillMaxWidth()) { Text(stringResource(R.string.follow_begin)) }
        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (tracking.subject != null || tracking.isPaused) Button({ viewModel.setFollowingPaused(!tracking.isPaused) }, Modifier.weight(1f)) { Text(stringResource(if (tracking.isPaused) R.string.follow_go_on else R.string.pause)) }
            QuietButton({ viewModel.setTracking(false) }, Modifier.weight(1f)) { Text(stringResource(R.string.stop)) }
        }
    }
}

@Composable
private fun Choice(title: Int, isChosen: Boolean, modifier: Modifier, onChoose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(if (isChosen) colors.primary else colors.surfaceContainerHighest).selectable(isChosen, role = Role.RadioButton, onClick = onChoose).padding(horizontal = 12.dp, vertical = 8.dp),
        Arrangement.Center,
    ) {
        Text(stringResource(title), color = if (isChosen) colors.onPrimary else colors.onSurface, style = MaterialTheme.typography.titleSmall)
    }
}

/** The stick for the whole gimbal, in any size. Everything of it shrinks alike. */
@Composable
private fun Pad(viewModel: CameraViewModel, tracking: TrackingState, scale: Float, hasReadings: Boolean = true) {
    val report by viewModel.gimbalReport.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density * scale, density.fontScale)) {
        GimbalPad(report.angles, isEnabled = !tracking.followsHand, { pan, tilt -> viewModel.holdStick(pan = pan, tilt = tilt) }, { viewModel.holdStick(roll = it) }, viewModel::centerGimbal, onCenter = if (hasReadings) viewModel::centerAxis else null)
    }
}

/** One line of places. They are put there by hand or by recording, and can be changed, saved and loaded either way. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MovesPage(viewModel: CameraViewModel, tracking: TrackingState, expansion: () -> Float, onOpenSeries: (SeriesKind) -> Unit) {
    val movements by viewModel.movements.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val since by viewModel.recordsMovementSince.collectAsStateWithLifecycle()
    val places by viewModel.waypoints.collectAsStateWithLifecycle()
    val films by viewModel.filmsMovements.collectAsStateWithLifecycle()
    val isPushModeOn by viewModel.isPushModeOn.collectAsStateWithLifecycle()
    var asksForName by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        if (since == null) QuietButton(viewModel::recordPlaces) { Text(stringResource(R.string.moves_record)) }
        else Button(viewModel::stopRecordingMovement) { Text(stringResource(R.string.stop) + "  " + clock(secondsSince(since!!))) }
        FilterChip(isPushModeOn, { viewModel.setPushMode(!isPushModeOn) }, { Text(stringResource(R.string.gimbal_push)) })
    }
    if (since != null) Text(stringResource(R.string.moves_record_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (tracking.isOn && !tracking.isPaused) Text(
        stringResource(R.string.moves_pause_following), Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.medium).padding(12.dp),
        color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.bodyMedium,
    )
    GimbalPath(viewModel, expansion)
    if ((connection as? ConnectionState.Connected)?.capabilities?.canRecord == true) Toggle(R.string.moves_film, R.string.moves_film_body, films, viewModel::setFilmsMovements)
    if (places.size > 1) Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile(R.drawable.ic_save, stringResource(R.string.save), false, Modifier.weight(1f).fillMaxHeight()) { asksForName = true }
        Tile(R.drawable.ic_mirror, stringResource(R.string.movement_backwards), false, Modifier.weight(1f).fillMaxHeight()) { viewModel.turnRouteAround() }
        Tile(R.drawable.ic_delete, stringResource(R.string.moves_clear), false, Modifier.weight(1f).fillMaxHeight()) { viewModel.clearRoute() }
    }
    if (movements.isNotEmpty()) {
        Text(stringResource(R.string.moves_saved), style = MaterialTheme.typography.titleMedium)
        movements.forEach { SavedMovement(viewModel, it) }
    }
    if (connection is ConnectionState.Connected) Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile(R.drawable.ic_panorama, stringResource(R.string.panorama), false, Modifier.weight(1f).fillMaxHeight()) { onOpenSeries(SeriesKind.Panorama) }
        Tile(R.drawable.ic_interval, stringResource(R.string.time_lapse), false, Modifier.weight(1f).fillMaxHeight()) { onOpenSeries(SeriesKind.TimeLapse) }
    }
    if (asksForName) NameDialog(R.string.moves_save, R.string.shortcut_name, { asksForName = false }, stringResource(R.string.movement_name, movements.size + 1), viewModel::saveRoute)
}

/** A tap puts it on the line above. */
@Composable
private fun SavedMovement(viewModel: CameraViewModel, movement: Movement) = SoftCard(Modifier.fillMaxWidth()) {
    val name = movement.name.ifBlank { stringResource(R.string.movement_unnamed) }
    val load = stringResource(R.string.moves_load, name)
    var isMenuOpen by remember { mutableStateOf(false) }
    var isRenamed by remember { mutableStateOf(false) }
    Row(Modifier.clickable(onClickLabel = load) { viewModel.loadMovement(movement) }.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        MovementShape(movement)
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.movement_seconds, String.format(Locale.getDefault(), "%.0f", movement.seconds)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box {
            IconButton({ isMenuOpen = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.moves_options, name)) }
            DropdownMenu(isMenuOpen, { isMenuOpen = false }) {
                DropdownMenuItem({ Text(stringResource(R.string.moves_rename)) }, { isMenuOpen = false; isRenamed = true })
                DropdownMenuItem({ Text(stringResource(R.string.delete)) }, { isMenuOpen = false; viewModel.deleteMovement(movement.id) })
            }
        }
    }
    if (isRenamed) NameDialog(R.string.moves_rename, R.string.shortcut_name, { isRenamed = false }, movement.name) { viewModel.renameMovement(movement.id, it) }
}

/** The way as a small drawing, so that movements can be told apart. */
@Composable
private fun MovementShape(movement: Movement) {
    val line = MaterialTheme.colorScheme.primary
    val points = remember(movement.points) { (0..40).map { movement.at(movement.seconds * 1000 * it / 40) } }
    Canvas(Modifier.size(44.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(8.dp)) {
        val left = points.minOf { it.pan }
        val top = points.maxOf { it.tilt }
        val reach = max(1f, max(points.maxOf { it.pan } - left, top - points.minOf { it.tilt }))
        val room = Offset((reach - (points.maxOf { it.pan } - left)) / 2, (reach - (top - points.minOf { it.tilt })) / 2)
        val places = points.map { Offset((it.pan - left + room.x) / reach * size.width, (top - it.tilt + room.y) / reach * size.height) }
        places.zipWithNext { from, to -> drawLine(line, from, to, 2.5.dp.toPx(), StrokeCap.Round) }
        drawCircle(line, 3.5.dp.toPx(), places.last())
    }
}

@Composable
private fun OptionsPage(viewModel: CameraViewModel) {
    val report by viewModel.gimbalReport.collectAsStateWithLifecycle()
    StatusLine(listOfNotNull(stringResource(R.string.gimbal_ready), report.batteryPercent?.let { stringResource(R.string.gimbal_battery, it) }).joinToString(" · "), isGood = true)
    AutomaticSwitch(viewModel)
    Group(R.string.tile_group) {
        val tiles by viewModel.gimbalTiles.collectAsStateWithLifecycle()
        var changed by remember { mutableStateOf<GimbalTile?>(null) }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) { tiles.forEach { tile -> Tile(tile.icon, stringResource(tile.title), false, Modifier.weight(1f).fillMaxHeight()) { changed = tile } } }
        Text(stringResource(R.string.tile_group_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        changed?.let { TileSheet(viewModel, it) { changed = null } }
    }
    Calibration(viewModel::calibrateGimbal)
    QuietButton(viewModel::disconnectGimbal, Modifier.fillMaxWidth()) { Text(stringResource(R.string.disconnect)) }
}

/** The strengths that make sense: half for long lenses, double to turn far without turning oneself. */
internal val STRENGTHS = listOf(0.5f, 1f, 2f)

@Composable
internal fun PhoneSteerCard(viewModel: CameraViewModel, steering: CameraViewModel.PhoneSteering) = SoftCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
        Text(stringResource(if (steering.isCentering) R.string.phone_steer_centering else if (steering.isPaused) R.string.phone_steer_paused else R.string.phone_steer_body), style = MaterialTheme.typography.bodyMedium)
        PhoneSteerButtons(viewModel, steering)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhoneSteerButtons(viewModel: CameraViewModel, steering: CameraViewModel.PhoneSteering) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), itemVerticalAlignment = Alignment.CenterVertically) {
    Button({ viewModel.pausePhoneSteering(!steering.isPaused) }) { Text(stringResource(if (steering.isPaused) R.string.phone_steer_go else R.string.pause)) }
    val strength = if (steering.strength == 0.5f) "½×" else "${steering.strength.roundToInt()}×"
    val description = stringResource(R.string.phone_steer_strength, strength)
    QuietButton({ viewModel.setPhoneStrength(STRENGTHS[(STRENGTHS.indexOf(steering.strength) + 1) % STRENGTHS.size]) }, Modifier.semantics { contentDescription = description }) { Text(strength) }
    val lean = stringResource(R.string.phone_steer_lean)
    IconButton({ viewModel.setPhoneLeans(!steering.leans) }, Modifier.size(40.dp).background(if (steering.leans) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape).semantics { contentDescription = lean; selected = steering.leans }) {
        Icon(painterResource(R.drawable.ic_rotate), null, Modifier.size(20.dp), tint = if (steering.leans) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
    }
    val center = stringResource(R.string.button_center)
    IconButton(viewModel::centerPhoneSteering, Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape).semantics { contentDescription = center }, enabled = !steering.isCentering) { Icon(painterResource(R.drawable.ic_center), null, Modifier.size(20.dp)) }
    QuietButton(viewModel::stopPhoneSteering) { Text(stringResource(R.string.stop)) }
}

/** Shows over the picture what turns the gimbal right now, with a way to end it. */
@Composable
fun MotionNotices(viewModel: CameraViewModel) {
    val steering by viewModel.phoneSteering.collectAsStateWithLifecycle()
    val since by viewModel.recordsMovementSince.collectAsStateWithLifecycle()
    steering?.let {
        Column(Modifier.background(Color.Black.copy(alpha = 0.7f), MaterialTheme.shapes.large).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            Text(stringResource(if (it.isCentering) R.string.phone_steer_centering else if (it.isPaused) R.string.phone_steer_paused else R.string.phone_steer_on), color = Color.White, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            PhoneSteerButtons(viewModel, it)
        }
    }
    since?.let { Motion(stringResource(R.string.movement_recording) + "  " + clock(secondsSince(it)), viewModel::stopRecordingMovement) }
    RunningMotion(viewModel)
}

/** How far a movement is, with a way to stop it. */
@Composable
private fun RunningMotion(viewModel: CameraViewModel) {
    val motion by viewModel.motionProgress.collectAsStateWithLifecycle()
    motion?.let {
        val text = if (it.isOnWayToBegin) stringResource(R.string.moves_to_begin) else stringResource(R.string.moves_running) + "  " + clock(min(secondsSince(it.sinceMillis), it.seconds)) + " / " + clock(it.seconds)
        Motion(text, viewModel::stopRoute)
    }
}

@Composable
private fun Motion(text: String, onStop: () -> Unit) = Row(Modifier.background(Color.Black.copy(alpha = 0.7f), CircleShape).padding(start = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Text(text, Modifier.weight(1f, fill = false), color = Color.White, style = MaterialTheme.typography.labelLarge)
    QuietButton(onStop) { Text(stringResource(R.string.stop)) }
}

@Composable
private fun GimbalPicker(viewModel: CameraViewModel, isSearching: Boolean) {
    val found by viewModel.foundGimbals.collectAsStateWithLifecycle()
    found.forEach { device ->
        OutlinedCard({ viewModel.connectGimbal(device) }, Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(device.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(if (!device.isNearby) R.string.gimbal_remembered else if (device.isKnownToWork) R.string.gimbal_tap_connect else R.string.gimbal_untested),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
    if (isSearching) LinearProgressIndicator(Modifier.fillMaxWidth())
    else Button(viewModel::searchGimbals) { Text(stringResource(R.string.gimbal_search)) }
}

/** Everything that can be used together with the camera. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccessoriesSheet(viewModel: CameraViewModel, onOpenGimbal: () -> Unit, onClose: () -> Unit) {
    val state by viewModel.gimbalState.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.padding(bottom = 32.dp)) {
            Text(stringResource(R.string.accessories), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpenGimbal).padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_gimbal), null)
                Column {
                    Text(stringResource(R.string.gimbal), style = MaterialTheme.typography.titleMedium)
                    val isReady = state == GimbalState.Ready
                    val battery = gimbalBattery(viewModel)?.let { " · " + stringResource(R.string.gimbal_battery, it) }.orEmpty()
                    StatusLine(stringResource(if (isReady) R.string.connected else R.string.failed_title) + battery, isReady)
                }
            }
        }
    }
}

/** Asks first, because the camera is shaken and has to be balanced and free. */
@Composable
private fun Calibration(onStart: () -> Unit) {
    var isAsking by remember { mutableStateOf(false) }
    Group(R.string.gimbal_calibration) {
        Text(stringResource(R.string.gimbal_calibration_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        QuietButton({ isAsking = true }) { Text(stringResource(R.string.gimbal_calibrate)) }
    }
    if (isAsking) AlertDialog(
        onDismissRequest = { isAsking = false },
        title = { Text(stringResource(R.string.gimbal_calibration)) },
        text = { Text(stringResource(R.string.gimbal_calibration_ask)) },
        confirmButton = { Button({ isAsking = false; onStart() }) { Text(stringResource(R.string.gimbal_calibration_start)) } },
        dismissButton = { QuietButton({ isAsking = false }) { Text(stringResource(R.string.cancel)) } },
    )
}
