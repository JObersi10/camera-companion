package io.github.jobersi10.cameracompanion.ui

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.CameraSetting
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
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
) {
    val quick = status.settings.filter { status.quickKinds?.contains(it.kind) ?: it.kind.isQuick }
    if (quick.isEmpty()) return
    var isModeOpen by remember { mutableStateOf(false) }
    val modeControl = status.settings.firstOrNull { it.kind == SettingKind.ModeControl }
    val adjustable = quick.filter { it.kind != SettingKind.ExposureMode }
    val current = adjustable.firstOrNull { it.kind == selected } ?: adjustable.firstOrNull()
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().height(100.dp), Alignment.Center) {
            if (current != null) Adjuster(current, protuneToTurnOn(current.kind, status), onChange)
        }
        quick.chunked(COLUMNS).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { setting ->
                    val isMode = setting.kind == SettingKind.ExposureMode
                    val canChange = setting.options.isNotEmpty() || (isMode && modeControl?.options.orEmpty().isNotEmpty())
                    SettingTile(setting, setting.kind == current?.kind, canChange, Modifier.weight(1f)) {
                        if (isMode) isModeOpen = true else onSelect(setting.kind)
                    }
                }
                repeat(COLUMNS - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
    val mode = quick.firstOrNull { it.kind == SettingKind.ExposureMode }
    if (isModeOpen && mode != null) ModeSheet(mode, modeControl, status.settings.firstOrNull { it.kind == SettingKind.SubMode }, onChange, onOpenTimeLapse, onOpenPanorama) { isModeOpen = false }
}

@Composable
private fun SettingTile(setting: CameraSetting, isSelected: Boolean, canChange: Boolean, modifier: Modifier, onClick: () -> Unit) {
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
        Column(
            Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val icon = setting.current.symbol?.icon ?: setting.kind.icon
            icon?.let { Icon(painterResource(it), null, Modifier.size(22.dp), tint = content) }
            Text(
                setting.current.short, color = content, fontWeight = FontWeight.SemiBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium,
            )
        }
        if (!canChange) {
            Icon(painterResource(R.drawable.ic_lock), null, Modifier.align(Alignment.TopEnd).padding(6.dp).size(14.dp), tint = colors.outline)
        }
    }
}

@Composable
private fun Adjuster(setting: CameraSetting, protune: SettingOption?, onChange: (SettingKind, SettingOption) -> Unit) {
    if (setting.options.isNotEmpty()) {
        // A fresh wheel per setting, so that one never scrolls to the position of another.
        key(setting.kind) { Wheel(setting) { onChange(setting.kind, it) } }
        return
    }
    if (protune != null) return QuietButton({ onChange(SettingKind.Protune, protune) }) { Text(stringResource(R.string.protune_on)) }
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

/** Turns like the dial on a camera. The value under the middle is sent once the wheel stops. */
@Composable
fun Wheel(setting: CameraSetting, onPick: (SettingOption) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val itemWidth = 88.dp
    val options = setting.options
    val currentIndex = options.indexOfFirst { it.value == setting.current.value }.coerceAtLeast(0)
    val list = rememberLazyListState(currentIndex)
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val latest by rememberUpdatedState(setting)
    val pick by rememberUpdatedState(onPick)
    val middle by remember {
        derivedStateOf {
            val layout = list.layoutInfo
            val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
            layout.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - center) }?.index ?: 0
        }
    }
    // Follows changes made on the camera itself, but never fights the user's finger.
    LaunchedEffect(currentIndex) { if (!list.isScrollInProgress && middle != currentIndex) list.animateScrollToItem(currentIndex) }
    LaunchedEffect(list) {
        snapshotFlow { list.isScrollInProgress }.drop(1).filter { !it }.collect {
            val option = latest.options.getOrNull(middle)
            if (option != null && option.value != latest.current.value) pick(option)
        }
    }
    LaunchedEffect(list) {
        snapshotFlow { middle }.drop(1).collect {
            if (list.isScrollInProgress) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }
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
            val isMiddle = index == middle
            Box(
                Modifier.width(itemWidth).clip(MaterialTheme.shapes.small)
                    .clickable(onClickLabel = option.label) { scope.launch { list.animateScrollToItem(index) } }
                    .padding(vertical = if (option.symbol == null) 12.dp else 6.dp),
                Alignment.Center,
            ) {
                val color = if (isMiddle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    option.symbol?.let { Icon(painterResource(it.icon), null, Modifier.size(if (isMiddle) 28.dp else 22.dp), tint = color) }
                    Text(
                        option.short, maxLines = 1, overflow = TextOverflow.Ellipsis, color = color,
                        style = when {
                            option.symbol != null -> MaterialTheme.typography.labelMedium
                            isMiddle -> MaterialTheme.typography.titleLarge
                            else -> MaterialTheme.typography.bodyMedium
                        },
                    )
                }
            }
        }
    }
    Dial(list, itemWidth, fling)
    }
}

/** A ribbed dial like the ones on a camera. It turns the wheel above it, and the ribs turn along. */
@Composable
private fun Dial(list: LazyListState, itemWidth: Dp, fling: FlingBehavior) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val body = MaterialTheme.colorScheme.surfaceContainerHighest
    val accent = MaterialTheme.colorScheme.primary
    Canvas(
        Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 24.dp, vertical = 3.dp).clip(MaterialTheme.shapes.small)
            .scrollable(list, Orientation.Horizontal, reverseDirection = true, flingBehavior = fling),
    ) {
        drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.5f), body, Color.Black.copy(alpha = 0.5f))))
        val turned = (list.firstVisibleItemIndex * itemWidth.toPx() + list.firstVisibleItemScrollOffset) / itemWidth.toPx()
        val ribs = 26
        val radius = size.width / 2
        // Ribs sit evenly around a cylinder, so they look closer together towards its sides.
        for (rib in 0 until ribs * 2) {
            val angle = ((rib - turned * RIBS_PER_STEP) / ribs).mod(2f) * PI.toFloat() - PI.toFloat() / 2
            if (angle > PI.toFloat() / 2) continue
            val x = radius + radius * sin(angle)
            drawLine(
                color.copy(alpha = 0.75f * cos(angle).coerceIn(0f, 1f)), Offset(x, size.height * 0.16f), Offset(x, size.height * 0.84f),
                2.dp.toPx(), StrokeCap.Round,
            )
        }
        drawLine(accent, Offset(radius, 0f), Offset(radius, size.height * 0.3f), 3.dp.toPx(), StrokeCap.Round)
    }
}

private const val RIBS_PER_STEP = 3f
