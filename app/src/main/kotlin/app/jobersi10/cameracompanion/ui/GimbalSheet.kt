package app.jobersi10.cameracompanion.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.core.ConnectionState
import app.jobersi10.cameracompanion.core.Framing
import app.jobersi10.cameracompanion.core.GimbalAngles
import app.jobersi10.cameracompanion.core.GimbalState
import app.jobersi10.cameracompanion.core.Movement
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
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
    val colors = MaterialTheme.colorScheme
    Text(
        stringResource(text),
        modifier.background(if (isProblem) colors.errorContainer else Color.Black.copy(alpha = 0.6f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = if (isProblem) colors.onErrorContainer else Color.White,
        style = MaterialTheme.typography.labelMedium,
    )
}

@Composable
private fun Problem(text: Int) = Text(
    stringResource(text),
    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer, MaterialTheme.shapes.medium).padding(12.dp),
    color = MaterialTheme.colorScheme.onErrorContainer,
    style = MaterialTheme.typography.bodyMedium,
)

private enum class GimbalPage(val title: Int) { Main(R.string.gimbal_short), Following(R.string.gimbal_following_page), Moves(R.string.gimbal_moves_page), Options(R.string.gimbal_options_page) }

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

/** One page to move the gimbal at once, and three behind it for everything that is set up now and then. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GimbalSheet(viewModel: CameraViewModel, tracking: TrackingState, onClose: () -> Unit) {
    val state by viewModel.gimbalState.collectAsStateWithLifecycle()
    val report by viewModel.gimbalReport.collectAsStateWithLifecycle()
    var chosen by rememberSaveable { mutableStateOf(GimbalPage.Main) }
    var series by remember { mutableStateOf<SeriesKind?>(null) }
    val calibration = report.calibrationPercent
    val isUsable = state == GimbalState.Ready && !report.isAsleep && calibration == null
    val page = if (isUsable) chosen else GimbalPage.Main
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // Only the handle moves the sheet. Otherwise a finger beside the stick closes it, and it springs up and down while its pages are scrolled.
    ModalBottomSheet(onClose, sheetState = sheet, sheetGesturesEnabled = false, dragHandle = { Handle { scope.launch { sheet.hide(); onClose() } } }) {
        BackHandler(page != GimbalPage.Main) { chosen = GimbalPage.Main }
        // A new page begins at its top.
        key(page) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(Modifier.heightIn(min = 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    if (page != GimbalPage.Main) IconButton({ chosen = GimbalPage.Main }, Modifier.offset(x = (-12).dp)) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(page.title), style = MaterialTheme.typography.titleLarge)
                        if (state == GimbalState.Ready && page == GimbalPage.Main) StatusLine(
                            listOfNotNull(stringResource(if (report.isAsleep) R.string.gimbal_asleep else state.text), report.batteryPercent?.let { stringResource(R.string.gimbal_battery, it) }).joinToString(" · "), isGood = true,
                        )
                    }
                    if (isUsable && page == GimbalPage.Main) QuietButton({ viewModel.setGimbalAsleep(true) }) { Text(stringResource(R.string.gimbal_sleep)) }
                }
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
                        Text(stringResource(R.string.gimbal_asleep_body), style = MaterialTheme.typography.bodyMedium)
                        Button({ viewModel.setGimbalAsleep(false) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.gimbal_wake)) }
                        QuietButton(viewModel::disconnectGimbal, Modifier.fillMaxWidth()) { Text(stringResource(R.string.disconnect)) }
                    }
                    calibration != null -> {
                        Text(stringResource(R.string.gimbal_calibrating, calibration), style = MaterialTheme.typography.titleMedium)
                        LinearProgressIndicator({ calibration / 100f }, Modifier.fillMaxWidth())
                        Text(stringResource(R.string.gimbal_calibrating_body), style = MaterialTheme.typography.bodyMedium)
                    }
                    page == GimbalPage.Main -> MainPage(viewModel, tracking, onOpen = { chosen = it }, onClose)
                    page == GimbalPage.Following -> FollowingPage(viewModel, tracking)
                    page == GimbalPage.Moves -> MovesPage(viewModel, tracking) { series = it }
                    else -> OptionsPage(viewModel)
                }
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
private fun Toggle(title: Int, body: Int, isOn: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(isOn, role = Role.Switch, onValueChange = onChange), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 16.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(isOn, onCheckedChange = null)
}

/** How fast the stick turns the gimbal at its edge. */
private enum class StickSpeed(val title: Int, val factor: Float) { Slow(R.string.stick_slow, 0.25f), Medium(R.string.stick_medium, 0.55f), Fast(R.string.stick_fast, 1f) }

@Composable
private fun MainPage(viewModel: CameraViewModel, tracking: TrackingState, onOpen: (GimbalPage) -> Unit, onClose: () -> Unit) = BoxWithConstraints {
    val report by viewModel.gimbalReport.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val steering by viewModel.phoneSteering.collectAsStateWithLifecycle()
    val movements by viewModel.movements.collectAsStateWithLifecycle()
    var speed by rememberSaveable { mutableStateOf(StickSpeed.Fast) }
    val stick = @Composable {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            Stick(report.angles, isEnabled = !tracking.followsHand) { pan, tilt -> viewModel.moveGimbal(pan * speed.factor, tilt * speed.factor) }
            Lean(report.angles, isEnabled = !tracking.followsHand) { viewModel.leanGimbal(it * speed.factor) }
            if (tracking.isOn) Text(stringResource(if (tracking.isPaused) R.string.gimbal_manual_paused else R.string.gimbal_manual_following), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(4.dp)) {
                StickSpeed.entries.forEach { option ->
                    val name = stringResource(option.title)
                    val description = stringResource(R.string.stick_speed_of, name)
                    val isChosen = option == speed
                    Text(
                        name,
                        Modifier.clip(CircleShape).background(if (isChosen) MaterialTheme.colorScheme.primary else Color.Transparent).selectable(isChosen, role = Role.RadioButton) { speed = option }
                            .semantics { contentDescription = description }.padding(horizontal = 18.dp, vertical = 10.dp),
                        color = if (isChosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
    val rest = @Composable {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val since by viewModel.recordsMovementSince.collectAsStateWithLifecycle()
            val nextName = stringResource(R.string.movement_name, movements.size + 1)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile(R.drawable.ic_person, stringResource(R.string.gimbal_follow_tile), tracking.isOn) { viewModel.setTracking(!tracking.isOn) }
                Tile(R.drawable.ic_phone_steer, stringResource(R.string.gimbal_phone_tile), steering != null) {
                    if (steering != null) viewModel.stopPhoneSteering()
                    else {
                        viewModel.steerByPhone()
                        // The picture tells where it looks. Without one, this page stays.
                        if (connection is ConnectionState.Connected) onClose()
                    }
                }
                Tile(R.drawable.ic_center, stringResource(R.string.gimbal_center), false, viewModel::centerGimbal)
                Tile(if (since == null) R.drawable.ic_movement else R.drawable.ic_stop, since?.let { clock(secondsSince(it)) } ?: stringResource(R.string.gimbal_record_tile), since != null) {
                    if (since == null) viewModel.recordMovement(nextName) else viewModel.stopRecordingMovement()
                }
            }
            if (steering != null) PhoneSteerCard(viewModel, steering!!)
            val follows = listOf(tracking.speed.title, if (tracking.source == TrackingSource.Phone) R.string.tracking_phone else R.string.tracking_camera).map { stringResource(it) }.joinToString(" · ")
            SoftCard {
                PageRow(R.drawable.ic_person, R.string.gimbal_following_page, follows) { onOpen(GimbalPage.Following) }
                PageRow(R.drawable.ic_movement, R.string.gimbal_moves_page, movements.takeIf { it.isNotEmpty() }?.joinToString(" · ") { it.name } ?: stringResource(R.string.gimbal_moves_none)) { onOpen(GimbalPage.Moves) }
                PageRow(R.drawable.ic_tune, R.string.gimbal_options_page, stringResource(R.string.gimbal_options_body)) { onOpen(GimbalPage.Options) }
            }
        }
    }
    if (maxWidth > 520.dp) Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(0.8f)) { stick() }; Box(Modifier.weight(1f)) { rest() } }
    else Column(verticalArrangement = Arrangement.spacedBy(20.dp)) { stick(); rest() }
}

@Composable
private fun RowScope.Tile(icon: Int, title: String, isOn: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val color = if (isOn) colors.onPrimary else colors.onSurface
    Column(
        Modifier.weight(1f).clip(MaterialTheme.shapes.medium).background(if (isOn) colors.primary else colors.surfaceContainerHighest).clickable(role = Role.Button, onClick = onClick).semantics { selected = isOn }
            .heightIn(min = 80.dp).padding(horizontal = 4.dp, vertical = 12.dp),
        Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), null, Modifier.size(24.dp), tint = color)
        Text(title, color = color, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2)
    }
}

@Composable
private fun PageRow(icon: Int, title: Int, body: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    Icon(painterResource(icon), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
    Column(Modifier.weight(1f)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
        Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Icon(Icons.AutoMirrored.Default.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

private val TrackingSpeed.title
    get() = when (this) {
        TrackingSpeed.Slow -> R.string.speed_slow
        TrackingSpeed.Normal -> R.string.speed_normal
        TrackingSpeed.Fast -> R.string.speed_fast
    }

@Composable
private fun FollowingPage(viewModel: CameraViewModel, tracking: TrackingState) {
    Toggle(R.string.gimbal_track, R.string.gimbal_track_body, tracking.isOn, viewModel::setTracking)
    val isRaisedHandOn by viewModel.isRaisedHandOn.collectAsStateWithLifecycle()
    Toggle(R.string.hand_title, R.string.hand_body, isRaisedHandOn, viewModel::setRaisedHand)
    Chips(R.string.speed_title, TrackingSpeed.entries, tracking.speed, viewModel::setTrackingSpeed) { stringResource(it.title) }
    Column {
        Chips(R.string.tracking_source, TrackingSource.entries.reversed(), tracking.source, viewModel::setTrackingSource) { stringResource(if (it == TrackingSource.Camera) R.string.tracking_camera else R.string.tracking_phone) }
        Quiet(stringResource(if (tracking.source == TrackingSource.Camera) R.string.tracking_camera_body else R.string.tracking_phone_body))
    }
    Toggle(R.string.following_free, R.string.following_free_body, tracking.isFree, viewModel::setFollowingFree)
    if (tracking.isFree) return
    Text(stringResource(R.string.gimbal_framing), style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        FramingPicker(tracking.framing, viewModel::setFraming)
        QuietButton(viewModel::keepHere, enabled = tracking.isOn && tracking.subject != null && !tracking.followsHand) { Text(stringResource(R.string.framing_now), textAlign = TextAlign.Center) }
    }
    val keepsStart by viewModel.keepsStartPlace.collectAsStateWithLifecycle()
    Toggle(R.string.framing_start, R.string.framing_start_body, keepsStart, viewModel::setKeepsStartPlace)
}

@Composable
private fun MovesPage(viewModel: CameraViewModel, tracking: TrackingState, onOpenSeries: (SeriesKind) -> Unit) {
    val movements by viewModel.movements.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val since by viewModel.recordsMovementSince.collectAsStateWithLifecycle()
    val playing by viewModel.playingMovement.collectAsStateWithLifecycle()
    var opened by remember { mutableStateOf<String?>(null) }
    Quiet(stringResource(R.string.movements_body))
    movements.forEach { movement ->
        MovementCard(viewModel, movement, playing == movement.id, opened == movement.id) { opened = if (opened == movement.id) null else movement.id }
    }
    val nextName = stringResource(R.string.movement_name, movements.size + 1)
    if (since == null) Button({ viewModel.recordMovement(nextName) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.movement_record)) }
    else Button(viewModel::stopRecordingMovement, Modifier.fillMaxWidth()) { Text(stringResource(R.string.stop) + " · " + clock(secondsSince(since!!))) }
    GimbalPath(viewModel, isEnabled = !tracking.isOn)
    if (connection is ConnectionState.Connected) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton({ onOpenSeries(SeriesKind.Panorama) }, Modifier.weight(1f)) { Text(stringResource(R.string.panorama)) }
        FilledTonalButton({ onOpenSeries(SeriesKind.TimeLapse) }, Modifier.weight(1f)) { Text(stringResource(R.string.time_lapse)) }
    }
}

@Composable
private fun MovementCard(viewModel: CameraViewModel, movement: Movement, isPlaying: Boolean, isOpen: Boolean, onOpen: () -> Unit) = SoftCard(Modifier.fillMaxWidth()) {
    var seconds by rememberSaveable(movement.id) { mutableFloatStateOf(max(movement.seconds, movement.leastSeconds)) }
    var isBackwards by rememberSaveable(movement.id) { mutableStateOf(false) }
    val name = movement.name.ifBlank { stringResource(R.string.movement_unnamed) }
    val open = stringResource(R.string.movement_open, name)
    Row(Modifier.clickable(onClickLabel = open, onClick = onOpen).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        MovementShape(movement)
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.movement_seconds, String.format(Locale.getDefault(), "%.1f", seconds)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton({ if (isPlaying) viewModel.stopMovement() else viewModel.playMovement(movement, seconds, isBackwards) }) {
            if (isPlaying) Icon(painterResource(R.drawable.ic_stop), stringResource(R.string.stop), tint = MaterialTheme.colorScheme.primary)
            else Icon(Icons.Default.PlayArrow, stringResource(R.string.movement_play, name), Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
    if (isOpen) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(movement.name, { viewModel.renameMovement(movement.id, it) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.shortcut_name)) }, singleLine = true)
        Seconds(R.string.step_within, seconds, movement.leastSeconds..max(60f, movement.seconds * 3)) { seconds = max(it, movement.leastSeconds) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(isBackwards, { isBackwards = !isBackwards }, { Text(stringResource(R.string.movement_backwards)) })
            QuietButton({ viewModel.deleteMovement(movement.id) }) { Text(stringResource(R.string.delete)) }
        }
    }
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
    val isPushModeOn by viewModel.isPushModeOn.collectAsStateWithLifecycle()
    Toggle(R.string.gimbal_push, R.string.gimbal_push_body, isPushModeOn, viewModel::setPushMode)
    AutomaticSwitch(viewModel)
    Calibration(viewModel::calibrateGimbal)
    QuietButton(viewModel::disconnectGimbal, Modifier.fillMaxWidth()) { Text(stringResource(R.string.disconnect)) }
}

/** The strengths that make sense: half for long lenses, double to turn far without turning oneself. */
private val STRENGTHS = listOf(0.5f, 1f, 2f)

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
    val playing by viewModel.playingMovement.collectAsStateWithLifecycle()
    steering?.let {
        Column(Modifier.background(Color.Black.copy(alpha = 0.7f), MaterialTheme.shapes.large).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            Text(stringResource(if (it.isCentering) R.string.phone_steer_centering else if (it.isPaused) R.string.phone_steer_paused else R.string.phone_steer_on), color = Color.White, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            PhoneSteerButtons(viewModel, it)
        }
    }
    since?.let { Motion(stringResource(R.string.movement_recording) + "  " + clock(secondsSince(it)), viewModel::stopRecordingMovement) }
    if (playing != null) Motion(stringResource(R.string.movement_playing), viewModel::stopMovement)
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
    Text(stringResource(R.string.gimbal_calibration), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.gimbal_calibration_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    QuietButton({ isAsking = true }) { Text(stringResource(R.string.gimbal_calibrate)) }
    if (isAsking) AlertDialog(
        onDismissRequest = { isAsking = false },
        title = { Text(stringResource(R.string.gimbal_calibration)) },
        text = { Text(stringResource(R.string.gimbal_calibration_ask)) },
        confirmButton = { Button({ isAsking = false; onStart() }) { Text(stringResource(R.string.gimbal_calibration_start)) } },
        dismissButton = { QuietButton({ isAsking = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

private val PLACES = listOf(1f / 3, 0.5f, 2f / 3)

/** A small picture with nine places. The filled one is where the subject will sit. */
@Composable
private fun FramingPicker(framing: Framing, onPick: (Framing) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.border(1.dp, colors.outline, MaterialTheme.shapes.small).padding(4.dp)) {
        PLACES.forEachIndexed { row, y ->
            Row {
                PLACES.forEachIndexed { column, x ->
                    val place = Framing(x, y)
                    val description = stringResource(R.string.framing_place, row + 1, column + 1)
                    Box(
                        Modifier.size(48.dp, 40.dp).clickable(role = Role.RadioButton) { onPick(place) }
                            .semantics {
                                contentDescription = description
                                selected = place == framing
                            },
                        Alignment.Center,
                    ) {
                        val isPicked = place == framing
                        Box(Modifier.size(if (isPicked) 18.dp else 8.dp).background(if (isPicked) colors.primary else colors.outline, CircleShape))
                    }
                }
            }
        }
    }
}

/** Leans the picture to the left or right for as long as its knob is held away from the middle. */
@Composable
private fun Lean(angles: GimbalAngles?, isEnabled: Boolean, onLean: (Float) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var knob by remember { mutableFloatStateOf(0f) }
    val latest by rememberUpdatedState(onLean)
    LaunchedEffect(isEnabled, knob == 0f) {
        while (isEnabled && knob != 0f) {
            latest(knob * abs(knob))
            delay(40)
        }
    }
    val description = stringResource(R.string.gimbal_lean)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(264.dp, 44.dp).background(colors.surfaceContainerHighest, CircleShape).semantics { contentDescription = description }.pointerInput(isEnabled) {
                if (!isEnabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var change = down
                    try {
                        while (change.pressed) {
                            change.consume()
                            val away = ((change.position.x - size.width / 2f) / (size.width / 2f - 22.dp.toPx())).coerceIn(-1f, 1f)
                            knob = if (abs(away) < 0.08f) 0f else away
                            change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        }
                    } finally {
                        knob = 0f
                        latest(0f)
                    }
                }
            },
            Alignment.Center,
        ) {
            Box(Modifier.offset { IntOffset((knob * 110.dp.toPx()).roundToInt(), 0) }.size(36.dp).background(if (isEnabled) colors.primary else colors.outline, CircleShape), Alignment.Center) {
                Icon(painterResource(R.drawable.ic_rotate), null, Modifier.size(20.dp), tint = colors.onPrimary)
            }
        }
        Text(listOfNotNull(description, angles?.let { "${it.roll.roundToInt()}°" }).joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
    }
}

/** A stick inside a ring that shows where the gimbal points: around it for pan, and on the scale beside it for tilt. */
@Composable
private fun Stick(angles: GimbalAngles?, isEnabled: Boolean, onMove: (pan: Float, tilt: Float) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var knob by remember { mutableStateOf(Offset.Zero) }
    val latestMove by rememberUpdatedState(onMove)
    // The gimbal stops unless the speed is repeated, so a held finger has to keep sending it.
    LaunchedEffect(isEnabled, knob == Offset.Zero) {
        while (isEnabled && knob != Offset.Zero) {
            // Small ways of the finger turn it a little less, to aim calmly. More than that feels sluggish.
            val push = knob.getDistance().pow(0.3f)
            latestMove(knob.x * push, -knob.y * push)
            delay(40)
        }
    }
    val description = stringResource(R.string.gimbal_manual)
    val gauge = angles?.let { stringResource(R.string.gimbal_gauge, it.pan.roundToInt(), it.tilt.roundToInt()) }.orEmpty()
    val pan by animateFloatAsState(angles?.pan ?: 0f, tween(900, easing = LinearEasing), label = "pan")
    val tilt by animateFloatAsState(angles?.tilt ?: 0f, tween(900, easing = LinearEasing), label = "tilt")
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
        // As wide as the scale on the other side, so that the stick is in the middle.
        Spacer(Modifier.width(28.dp))
        Box(Modifier.size(208.dp), Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val radius = size.minDimension / 2 - 6.dp.toPx()
                fun on(degrees: Float, reach: Float) = center + Offset(sin(Math.toRadians(degrees.toDouble())).toFloat(), -cos(Math.toRadians(degrees.toDouble())).toFloat()) * reach
                for (mark in 0 until 360 step 15) {
                    val isLarge = mark % 90 == 0
                    drawLine(if (isLarge) colors.onSurfaceVariant else colors.outlineVariant, on(mark.toFloat(), radius), on(mark.toFloat(), radius - (if (isLarge) 9.dp else 5.dp).toPx()), 1.5.dp.toPx(), StrokeCap.Round)
                }
                if (angles != null) {
                    drawArc(colors.primary, -90f, pan, false, center - Offset(radius, radius), Size(radius * 2, radius * 2), style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
                    drawCircle(TrackingOrange, 6.dp.toPx(), on(pan, radius))
                }
            }
            Box(
                Modifier.size(164.dp).background(colors.surfaceContainerHighest, CircleShape)
                    .semantics { contentDescription = description; stateDescription = gauge }
                    .pointerInput(isEnabled) {
                        if (!isEnabled) return@pointerInput
                        val radius = size.width / 2f
                        awaitEachGesture {
                            // Also a finger that goes down and stays, and at once, not only after some way.
                            val down = awaitFirstDown()
                            var change = down
                            try {
                                while (change.pressed) {
                                    change.consume()
                                    val away = (change.position - Offset(radius, radius)) / (radius * 0.72f)
                                    val length = away.getDistance()
                                    knob = if (length > 1) away / length else if (length < 0.08f) Offset.Zero else away
                                    change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                }
                            } finally {
                                knob = Offset.Zero
                                latestMove(0f, 0f)
                            }
                        }
                    },
                Alignment.Center,
            ) {
                Box(
                    Modifier.offset { IntOffset((knob.x * 46.dp.toPx()).roundToInt(), (knob.y * 46.dp.toPx()).roundToInt()) }
                        .size(64.dp).background(if (isEnabled) colors.primary else colors.outline, CircleShape),
                )
            }
        }
        Canvas(Modifier.size(28.dp, 164.dp)) {
            fun height(degrees: Float) = size.height / 2 - degrees.coerceIn(-90f, 90f) / 90 * (size.height / 2 - 6.dp.toPx())
            for (mark in -90..90 step 15) drawLine(if (mark % 45 == 0) colors.onSurfaceVariant else colors.outlineVariant, Offset(0f, height(mark.toFloat())), Offset((if (mark % 45 == 0) 9.dp else 5.dp).toPx(), height(mark.toFloat())), 1.5.dp.toPx(), StrokeCap.Round)
            if (angles != null) {
                drawLine(colors.primary, Offset(4.dp.toPx(), height(0f)), Offset(4.dp.toPx(), height(tilt)), 4.dp.toPx(), StrokeCap.Round)
                drawCircle(TrackingOrange, 6.dp.toPx(), Offset(6.dp.toPx(), height(tilt)))
            }
        }
    }
}
