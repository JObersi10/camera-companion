package app.jobersi10.cameracompanion.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.core.ConnectionState
import app.jobersi10.cameracompanion.core.Framing
import app.jobersi10.cameracompanion.core.GimbalAxis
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
    val motion by viewModel.motionProgress.collectAsStateWithLifecycle()
    val problem by viewModel.problem.collectAsStateWithLifecycle()
    val calibration = report.calibrationPercent
    val isUsable = state == GimbalState.Ready && !report.isAsleep && calibration == null
    val page = if (isUsable) chosen else GimbalPage.Main
    // While the gimbal moves by itself, the picture is what counts. This page comes back afterwards, and a bar over the picture can stop it.
    if (motion != null) return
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
                // Messages would appear behind this page.
                problem?.let { Problem(it) }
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
private enum class StickSpeed(val title: Int, val percent: Int) { Slow(R.string.stick_slow, 25), Medium(R.string.stick_medium, 55), Fast(R.string.stick_fast, 100) }

@Composable
private fun MainPage(viewModel: CameraViewModel, tracking: TrackingState, onOpen: (GimbalPage) -> Unit, onClose: () -> Unit) = BoxWithConstraints {
    val report by viewModel.gimbalReport.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val steering by viewModel.phoneSteering.collectAsStateWithLifecycle()
    val movements by viewModel.movements.collectAsStateWithLifecycle()
    val feel by viewModel.stickFeel.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    var isFeelOpen by rememberSaveable { mutableStateOf(false) }
    val stick = @Composable {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            GimbalPad(report.angles, isEnabled = !tracking.followsHand, { pan, tilt -> viewModel.holdStick(pan = pan, tilt = tilt) }, { viewModel.holdStick(roll = it) }, viewModel::centerGimbal)
            if (tracking.isOn) Text(stringResource(if (tracking.isPaused) R.string.gimbal_manual_paused else R.string.gimbal_manual_following), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val names = StickSpeed.entries.map { stringResource(it.title) }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                // This page lies over the button for it.
                if ((connection as? ConnectionState.Connected)?.capabilities?.canRecord == true) RecordButton(status.isRecording) { viewModel.setRecording(!status.isRecording) } else Spacer(Modifier.width(48.dp))
                Segments(names, StickSpeed.entries.indexOfFirst { it.percent == feel.common }, Modifier, describe = { stringResource(R.string.stick_speed_of, names[it]) }) { chosen -> viewModel.changeStickFeel { it.withSpeed(StickSpeed.entries[chosen].percent) } }
                IconButton({ isFeelOpen = !isFeelOpen }, Modifier.background(if (isFeelOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)) {
                    Icon(painterResource(R.drawable.ic_tune), stringResource(R.string.stick_feel), tint = if (isFeelOpen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                }
            }
            if (isFeelOpen) FeelCard(feel, viewModel::changeStickFeel, viewModel::centerAxis)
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
                    .selectable(isChosen, role = Role.RadioButton) { onChoose(index) }.semantics { contentDescription = description }.padding(horizontal = 18.dp, vertical = 10.dp),
                color = if (isChosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
            )
        }
    }

/** Every direction with its own speed, and how softly the gimbal starts and stops. */
@Composable
private fun FeelCard(feel: StickFeel, onChange: ((StickFeel) -> StickFeel) -> Unit, onCenter: (GimbalAxis) -> Unit) = SoftCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Percent(R.string.gimbal_pan, feel.pan, 5) { value -> onChange { it.copy(pan = value) } }
        Percent(R.string.gimbal_tilt, feel.tilt, 5) { value -> onChange { it.copy(tilt = value) } }
        Percent(R.string.gimbal_lean, feel.roll, 5) { value -> onChange { it.copy(roll = value) } }
        Percent(R.string.stick_smoothing, feel.smoothing, 0) { value -> onChange { it.copy(smoothing = value) } }
        Text(stringResource(R.string.center_only), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
            listOf(GimbalAxis.Pan to R.string.gimbal_pan, GimbalAxis.Tilt to R.string.gimbal_tilt, GimbalAxis.Roll to R.string.gimbal_lean).forEach { (axis, title) ->
                val name = stringResource(title)
                val label = stringResource(R.string.center_axis, name)
                QuietButton({ onCenter(axis) }, Modifier.weight(1f).semantics { contentDescription = label }) { Text(name, maxLines = 1) }
            }
        }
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
    val playing by viewModel.playingMovement.collectAsStateWithLifecycle()
    var opened by remember { mutableStateOf<String?>(null) }
    val films by viewModel.filmsMovements.collectAsStateWithLifecycle()
    if (tracking.isOn && !tracking.isPaused) Text(
        stringResource(R.string.moves_pause_following), Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.medium).padding(12.dp),
        color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.bodyMedium,
    )
    GimbalPath(viewModel)
    if ((connection as? ConnectionState.Connected)?.capabilities?.canRecord == true) Toggle(R.string.moves_film, R.string.moves_film_body, films, viewModel::setFilmsMovements)
    if (connection is ConnectionState.Connected) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton({ onOpenSeries(SeriesKind.Panorama) }, Modifier.weight(1f)) { Text(stringResource(R.string.panorama)) }
        FilledTonalButton({ onOpenSeries(SeriesKind.TimeLapse) }, Modifier.weight(1f)) { Text(stringResource(R.string.time_lapse)) }
    }
    // They are made with the button on the first page. Here they can be repeated, renamed and deleted.
    if (movements.isNotEmpty()) {
        Text(stringResource(R.string.moves_recorded), style = MaterialTheme.typography.titleMedium)
        movements.forEach { movement ->
            MovementCard(viewModel, movement, playing == movement.id, opened == movement.id) { opened = if (opened == movement.id) null else movement.id }
        }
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
    val motion by viewModel.motionProgress.collectAsStateWithLifecycle()
    motion?.let {
        val text = if (it.isOnWayToBegin) stringResource(R.string.moves_to_begin) else stringResource(if (playing != null) R.string.movement_playing else R.string.moves_running) + "  " + clock(min(secondsSince(it.sinceMillis), it.seconds)) + " / " + clock(it.seconds)
        Motion(text, if (playing != null) viewModel::stopMovement else viewModel::stopRoute)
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
