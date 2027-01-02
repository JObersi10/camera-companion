package app.jobersi10.cameracompanion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.core.CameraSetting
import app.jobersi10.cameracompanion.core.CameraStatus
import app.jobersi10.cameracompanion.core.SettingKind
import app.jobersi10.cameracompanion.core.SettingOption
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

private const val COLUMNS = 4

/**
 * The settings photographers change between shots, with a wheel for the selected one. Nothing covers the
 * picture, except for the shooting mode, which has its own menu.
 */
@Composable
fun SettingsPanel(
    status: CameraStatus,
    selected: SettingKind,
    onSelect: (SettingKind) -> Unit,
    onChange: (SettingKind, SettingOption) -> Unit,
    onOpenTimeLapse: () -> Unit,
    onOpenPanorama: () -> Unit,
    /** Lower, for where the picture needs the room. */
    isCompact: Boolean = false,
    onZoom: (Int) -> Unit = { },
    /** In landscape the dial stands upright right beside the picture. This is what else stands beside it. */
    beside: (@Composable () -> Unit)? = null,
    /** Takes the place of the wheel while the lens is focused by hand. True if it has to stand upright. */
    focusDial: (@Composable (isUpright: Boolean) -> Unit)? = null,
) {
    val quick = status.settings.filter { status.quickKinds?.contains(it.kind) ?: it.kind.isQuick }
    if (quick.isEmpty()) {
        // A camera tells its settings within a few seconds, or has none.
        var isWaiting by remember { mutableStateOf(true) }
        LaunchedEffect(Unit) { delay(6_000); isWaiting = false }
        if (beside != null) beside() else if (isWaiting) SettingsSkeleton(Modifier.padding(horizontal = 8.dp), isCompact)
        return
    }
    var isModeOpen by remember { mutableStateOf(false) }
    val modeControl = status.settings.firstOrNull { it.kind == SettingKind.ModeControl }
    val adjustable = quick.filter { it.kind != SettingKind.ExposureMode }
    val current = adjustable.firstOrNull { it.kind == selected } ?: adjustable.firstOrNull()
    val zoom = status.zoom
    val isZoom = selected == SettingKind.Zoom && zoom != null
    val haptics = LocalHapticFeedback.current
    val tilesAndMore = @Composable { modifier: Modifier -> Column(modifier, Arrangement.spacedBy(if (isCompact) 4.dp else 6.dp, if (beside == null) Alignment.Top else Alignment.CenterVertically)) {
        if (beside == null) Box(Modifier.fillMaxWidth().height(if (isCompact) 76.dp else 100.dp), Alignment.Center) {
            // The rocker takes the place of the wheel.
            if (isZoom) ZoomRocker(zoom!!, text = zoomText(status), onZoom = onZoom)
            else if (current?.kind == SettingKind.FocusMode && status.canTurnFocus && focusDial != null) focusDial(false)
            else if (current != null) Adjuster(current, protuneToTurnOn(current.kind, status), onChange)
        }
        // Null stands for the zoom, which is no setting with a value. Two rows are enough for everything.
        val tiles: List<CameraSetting?> = if (zoom != null) quick + null else quick
        val columns = if (beside != null) COLUMNS - 1 else if (tiles.size > 2 * COLUMNS) COLUMNS + 1 else COLUMNS
        tiles.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { setting ->
                    if (setting == null) {
                        ZoomTile(lensText(status), zoomText(status), isZoom, isCompact, Modifier.weight(1f)) { onSelect(SettingKind.Zoom) }
                        return@forEach
                    }
                    val isMode = setting.kind == SettingKind.ExposureMode
                    val canChange = setting.options.isNotEmpty() || (isMode && modeControl?.options.orEmpty().isNotEmpty())
                    val isSelected = !isZoom && setting.kind == current?.kind
                    SettingTile(setting, isSelected, canChange, isCompact, Modifier.weight(1f)) {
                        // What is only on or off switches when it is tapped again.
                        val other = setting.options.takeIf { isSelected && it.size == 2 }?.firstOrNull { it.value != setting.current.value }
                        if (isMode) isModeOpen = true
                        else if (other != null) {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                            onChange(setting.kind, other)
                        } else onSelect(setting.kind)
                    }
                }
                repeat(columns - row.size) { Box(Modifier.weight(1f)) }
            }
        }
        beside?.invoke()
    } }
    if (beside == null) tilesAndMore(Modifier.fillMaxWidth().padding(horizontal = 8.dp))
    else Row(Modifier.fillMaxSize().padding(end = 8.dp)) {
        Box(Modifier.width(104.dp).fillMaxHeight(), Alignment.Center) {
            if (isZoom) ZoomRocker(zoom!!, Modifier.fillMaxHeight().padding(vertical = 8.dp), zoomText(status), isUpright = true, onZoom)
            else if (current?.kind == SettingKind.FocusMode && status.canTurnFocus && focusDial != null) focusDial(true)
            else if (current != null) Adjuster(current, protuneToTurnOn(current.kind, status), onChange, isUpright = true)
        }
        tilesAndMore(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()))
    }
    val mode = quick.firstOrNull { it.kind == SettingKind.ExposureMode }
    if (isModeOpen && mode != null) ModeSheet(mode, modeControl, status.settings.firstOrNull { it.kind == SettingKind.SubMode }, onChange, onOpenTimeLapse, onOpenPanorama) { isModeOpen = false }
}

@Composable
private fun ZoomTile(text: String?, longText: String?, isSelected: Boolean, isCompact: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val title = stringResource(R.string.zoom)
    Box(
        modifier.clip(MaterialTheme.shapes.medium).background(if (isSelected) colors.primary else colors.surfaceContainerHigh).clickable(role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = title; longText?.let { stateDescription = it }; this.selected = isSelected },
    ) {
        // In a low tile there is only room for one of the two, and millimetres need no explanation.
        TileContent(R.drawable.ic_zoom.takeIf { !isCompact || text == null }, text ?: title, if (isSelected) colors.onPrimary else colors.onSurface, isCompact)
    }
}

/** Icon and value on top of each other, or side by side where it has to be low. */
@Composable
private fun TileContent(icon: Int?, text: String, color: Color, isCompact: Boolean) {
    val picture = @Composable { icon?.let { Icon(painterResource(it), null, Modifier.size(if (isCompact) 16.dp else 22.dp), tint = color) } }
    val value = @Composable {
        val style = if (isCompact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium
        // A value that is cut off says nothing, so a long one becomes smaller instead.
        BasicText(
            text, style = style.copy(color = color, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
        )
    }
    if (isCompact) Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 4.dp), Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { picture(); value() }
    else Column(Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 4.dp), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) { picture(); value() }
}

@Composable
private fun SettingTile(setting: CameraSetting, isSelected: Boolean, canChange: Boolean, isCompact: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    val content = when {
        !canChange -> colors.onSurface.copy(alpha = 0.38f)
        isSelected -> colors.onPrimary
        else -> colors.onSurface
    }
    // What cannot be changed loses its filled background, so it no longer looks like a button.
    val look = when {
        !canChange -> Modifier.border(1.dp, if (isSelected) colors.outline else colors.outlineVariant.copy(alpha = 0.5f), shape)
        isSelected -> Modifier.background(colors.primary)
        else -> Modifier.background(colors.surfaceContainerHigh)
    }
    val title = stringResource(setting.kind.title)
    val state = setting.current.label + if (canChange) "" else ", " + stringResource(R.string.unavailable)
    Box(
        modifier.clip(shape).then(look).clickable(role = Role.Tab, onClick = onClick)
            .semantics {
                contentDescription = title
                stateDescription = state
                this.selected = isSelected
            },
    ) {
        TileContent(setting.current.symbol?.icon ?: setting.kind.icon, setting.current.short, content, isCompact)
        if (!canChange && !isCompact) {
            Icon(painterResource(R.drawable.ic_lock), null, Modifier.align(Alignment.TopEnd).padding(6.dp).size(14.dp), tint = colors.outline)
        }
    }
}

@Composable
private fun Adjuster(setting: CameraSetting, protune: SettingOption?, onChange: (SettingKind, SettingOption) -> Unit, isUpright: Boolean = false) {
    if (setting.options.isNotEmpty()) {
        // A fresh wheel per setting, so that one never scrolls to the position of another.
        key(setting.kind) { if (isUpright) UprightWheel(setting) { onChange(setting.kind, it) } else Wheel(setting) { onChange(setting.kind, it) } }
        return
    }
    if (protune != null) return QuietButton({ onChange(SettingKind.Protune, protune) }) { Text(stringResource(R.string.protune_on)) }
    if (isUpright) return Icon(painterResource(R.drawable.ic_lock), stringResource(R.string.setting_locked), Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        Icon(painterResource(R.drawable.ic_lock), null, Modifier.size(18.dp), tint = color)
        Text(stringResource(R.string.setting_locked), color = color, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModeSheet(
    mode: CameraSetting,
    control: CameraSetting?,
    subMode: CameraSetting?,
    onChange: (SettingKind, SettingOption) -> Unit,
    onOpenTimeLapse: () -> Unit,
    onOpenPanorama: () -> Unit,
    onClose: () -> Unit,
) = ModalBottomSheet(onDismissRequest = onClose) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.mode_menu), style = MaterialTheme.typography.titleLarge)
        // While the dial decides, the camera offers nothing to pick, so only the current mode is shown.
        OptionGrid(mode, mode.options.ifEmpty { listOf(mode.current) }) { onChange(mode.kind, it) }
        if (subMode != null) {
            Text(stringResource(subMode.kind.title), style = MaterialTheme.typography.titleMedium)
            OptionGrid(subMode) { onChange(subMode.kind, it) }
        }
        val otherSide = control?.options?.firstOrNull { it.value != control.current.value }
        val body = when {
            mode.options.isNotEmpty() -> R.string.mode_by_phone
            otherSide != null -> R.string.mode_by_dial
            else -> R.string.mode_unavailable
        }
        if (mode.options.isEmpty() || otherSide != null) {
            Text(stringResource(body), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        if (otherSide != null) {
            val change = { onChange(SettingKind.ModeControl, otherSide) }
            if (mode.options.isEmpty()) Button(change) { Text(stringResource(R.string.mode_dial_take)) }
            else QuietButton(change) { Text(stringResource(R.string.mode_dial_give_back)) }
        }
        // Ways of taking photos that this phone runs, whatever the camera itself can do.
        Text(stringResource(R.string.mode_from_phone), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PhoneMode(R.drawable.ic_interval, R.string.time_lapse) { onClose(); onOpenTimeLapse() }
            PhoneMode(R.drawable.ic_panorama, R.string.panorama) { onClose(); onOpenPanorama() }
        }
    }
}

@Composable
private fun PhoneMode(icon: Int, title: Int, onClick: () -> Unit) = FilledTonalButton(onClick) {
    Icon(painterResource(icon), null, Modifier.padding(end = 8.dp).size(20.dp))
    Text(stringResource(title))
}

/** All choices at once, with their symbols and full names. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OptionGrid(setting: CameraSetting, options: List<SettingOption> = setting.options, onPick: (SettingOption) -> Unit) {
    val canPick = setting.options.isNotEmpty()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(
                selected = option.value == setting.current.value,
                onClick = { onPick(option) },
                enabled = canPick,
                leadingIcon = option.symbol?.let { { Icon(painterResource(it.icon), null, Modifier.size(20.dp)) } },
                label = { Text(option.label, Modifier.padding(vertical = 10.dp)) },
            )
        }
    }
}

private class WheelState(val list: LazyListState, val middle: State<Int>)

/** Sends the value under the middle once the wheel stops, and follows the camera. */
@Composable
private fun rememberWheel(setting: CameraSetting, onPick: (SettingOption) -> Unit): WheelState {
    val options = setting.options
    val currentIndex = options.indexOfFirst { it.value == setting.current.value }.coerceAtLeast(0)
    val list = rememberLazyListState(currentIndex)
    val haptics = LocalHapticFeedback.current
    val latest by rememberUpdatedState(setting)
    val pick by rememberUpdatedState(onPick)
    val middle = remember {
        derivedStateOf {
            val layout = list.layoutInfo
            val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
            layout.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - center) }?.index ?: 0
        }
    }
    // Follows changes made on the camera itself, but never fights the user's finger.
    LaunchedEffect(currentIndex) { if (!list.isScrollInProgress && middle.value != currentIndex) list.animateScrollToItem(currentIndex) }
    LaunchedEffect(list) {
        snapshotFlow { list.isScrollInProgress }.drop(1).filter { !it }.collect {
            val option = latest.options.getOrNull(middle.value)
            if (option != null && option.value != latest.current.value) pick(option)
        }
    }
    LaunchedEffect(list) {
        snapshotFlow { middle.value }.drop(1).collect {
            if (list.isScrollInProgress) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }
    return WheelState(list, middle)
}

@Composable
private fun WheelValue(option: SettingOption, isMiddle: Boolean, modifier: Modifier, onClick: () -> Unit) = Box(
    modifier.clip(MaterialTheme.shapes.small).clickable(onClickLabel = option.label, onClick = onClick).padding(vertical = if (option.symbol == null) 12.dp else 6.dp), Alignment.Center,
) {
    val color = if (isMiddle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        option.symbol?.let { Icon(painterResource(it.icon), null, Modifier.size(if (isMiddle) 28.dp else 22.dp), tint = color) }
        val style = when {
            option.symbol != null -> MaterialTheme.typography.labelMedium
            isMiddle -> MaterialTheme.typography.titleLarge
            else -> MaterialTheme.typography.bodyMedium
        }
        BasicText(
            option.short, style = style.copy(color = color), maxLines = 1, overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
        )
    }
}

/** The same dial turned by a quarter, for landscape: values on the left, ribs under the thumb on the right. */
@Composable
private fun UprightWheel(setting: CameraSetting, onPick: (SettingOption) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val itemHeight = 52.dp
    val side = (maxHeight - itemHeight) / 2
    val wheel = rememberWheel(setting, onPick)
    val scope = rememberCoroutineScope()
    val fling = rememberSnapFlingBehavior(wheel.list)
    Row(Modifier.fillMaxSize()) {
        Dial(wheel.list, itemHeight, fling, isUpright = true)
        LazyColumn(
            Modifier.weight(1f).fillMaxHeight(), wheel.list, contentPadding = PaddingValues(vertical = side),
            flingBehavior = fling, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            itemsIndexed(setting.options, key = { _, option -> option.value }) { index, option ->
                WheelValue(option, index == wheel.middle.value, Modifier.fillMaxWidth().height(itemHeight)) { scope.launch { wheel.list.animateScrollToItem(index) } }
            }
        }
    }
}

/** Turns like the dial on a camera. The value under the middle is sent once the wheel stops. */
@Composable
fun Wheel(setting: CameraSetting, onPick: (SettingOption) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val itemWidth = 88.dp
    val options = setting.options
    val wheel = rememberWheel(setting, onPick)
    val list = wheel.list
    val middle by wheel.middle
    val scope = rememberCoroutineScope()
    val fling = rememberSnapFlingBehavior(list)
    val side = (maxWidth - itemWidth) / 2
    Column {
    LazyRow(
        Modifier.fillMaxWidth().height(62.dp), list,
        contentPadding = PaddingValues(horizontal = side),
        flingBehavior = fling,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        itemsIndexed(options, key = { _, option -> option.value }) { index, option ->
            WheelValue(option, index == middle, Modifier.width(itemWidth)) { scope.launch { list.animateScrollToItem(index) } }
        }
    }
    Dial(list, itemWidth, fling)
    }
}

/** A ribbed dial like the ones on a camera. It turns the wheel above it, and the ribs turn along. */
@Composable
private fun Dial(list: LazyListState, itemSize: Dp, fling: FlingBehavior, isUpright: Boolean = false) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val body = MaterialTheme.colorScheme.surfaceContainerHighest
    val accent = MaterialTheme.colorScheme.primary
    Canvas(
        (if (isUpright) Modifier.fillMaxHeight().width(38.dp).padding(horizontal = 3.dp, vertical = 16.dp) else Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 24.dp, vertical = 3.dp)).clip(MaterialTheme.shapes.small)
            .scrollable(list, if (isUpright) Orientation.Vertical else Orientation.Horizontal, reverseDirection = true, flingBehavior = fling),
    ) {
        val shades = listOf(Color.Black.copy(alpha = 0.5f), body, Color.Black.copy(alpha = 0.5f))
        drawRect(if (isUpright) Brush.verticalGradient(shades) else Brush.horizontalGradient(shades))
        val across = if (isUpright) size.width else size.height
        fun place(along: Float, depth: Float) = if (isUpright) Offset(across * depth, along) else Offset(along, across * depth)
        val turned = (list.firstVisibleItemIndex * itemSize.toPx() + list.firstVisibleItemScrollOffset) / itemSize.toPx()
        val ribs = 26
        val radius = (if (isUpright) size.height else size.width) / 2
        // Ribs sit evenly around a cylinder, so they look closer together towards its sides.
        for (rib in 0 until ribs * 2) {
            val angle = ((rib - turned * RIBS_PER_STEP) / ribs).mod(2f) * PI.toFloat() - PI.toFloat() / 2
            if (angle > PI.toFloat() / 2) continue
            val x = radius + radius * sin(angle)
            drawLine(
                color.copy(alpha = 0.75f * cos(angle).coerceIn(0f, 1f)), place(x, 0.16f), place(x, 0.84f),
                2.dp.toPx(), StrokeCap.Round,
            )
        }
        // Points at the value, which stands beside an upright dial and above a lying one.
        drawLine(accent, place(radius, if (isUpright) 0.7f else 0f), place(radius, if (isUpright) 1f else 0.3f), 3.dp.toPx(), StrokeCap.Round)
    }
}

private const val RIBS_PER_STEP = 3f
