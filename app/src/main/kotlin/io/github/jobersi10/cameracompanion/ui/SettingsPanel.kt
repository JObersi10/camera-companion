package io.github.jobersi10.cameracompanion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.CameraSetting
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val COLUMNS = 4

/** The settings photographers change between shots, with a wheel for the selected one. Nothing covers the picture. */
@Composable
fun SettingsPanel(
    status: CameraStatus,
    selected: SettingKind,
    onSelect: (SettingKind) -> Unit,
    onChange: (SettingKind, SettingOption) -> Unit,
) {
    val quick = status.settings.filter { it.kind.isQuick }
    if (quick.isEmpty()) return
    val current = quick.firstOrNull { it.kind == selected } ?: quick.first()
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().height(60.dp), Alignment.Center) {
            Adjuster(current, status.settings.firstOrNull { it.kind == SettingKind.ModeControl }, onChange)
        }
        quick.chunked(COLUMNS).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { setting ->
                    SettingTile(setting, setting.kind == current.kind, Modifier.weight(1f)) { onSelect(setting.kind) }
                }
                repeat(COLUMNS - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun SettingTile(setting: CameraSetting, isSelected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val background = if (isSelected) colors.primaryContainer else colors.surfaceContainerHigh
    val content = when {
        isSelected -> colors.onPrimaryContainer
        setting.options.isEmpty() -> colors.outline
        else -> colors.onSurface
    }
    val title = stringResource(setting.kind.title)
    Column(
        modifier.clip(MaterialTheme.shapes.medium).background(background)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics {
                contentDescription = title
                this.selected = isSelected
            }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        setting.kind.icon?.let { Icon(painterResource(it), null, Modifier.size(20.dp), tint = content) }
        Text(
            setting.current.label, color = content, fontWeight = FontWeight.SemiBold, maxLines = 1,
            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun Adjuster(setting: CameraSetting, modeControl: CameraSetting?, onChange: (SettingKind, SettingOption) -> Unit) {
    val isMode = setting.kind == SettingKind.ExposureMode
    val otherSide = modeControl?.options?.firstOrNull { it.value != modeControl.current.value }
    when {
        setting.options.isNotEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                // A fresh wheel per setting, so that one never scrolls to the position of another.
                key(setting.kind) { Wheel(setting) { onChange(setting.kind, it) } }
            }
            if (isMode && otherSide != null) {
                TextButton({ onChange(SettingKind.ModeControl, otherSide) }, Modifier.width(132.dp)) {
                    Text(stringResource(R.string.mode_dial_give_back), style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        isMode && otherSide != null ->
            Button({ onChange(SettingKind.ModeControl, otherSide) }) { Text(stringResource(R.string.mode_dial_take)) }

        else -> Text(
            stringResource(R.string.setting_locked),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** Turns like the dial on a camera. The value under the middle is sent once the wheel stops. */
@Composable
private fun Wheel(setting: CameraSetting, onPick: (SettingOption) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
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
    LazyRow(
        Modifier.fillMaxWidth().fillMaxHeight(), list,
        contentPadding = PaddingValues(horizontal = (maxWidth - itemWidth) / 2),
        flingBehavior = rememberSnapFlingBehavior(list),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        itemsIndexed(options, key = { _, option -> option.value }) { index, option ->
            val isMiddle = index == middle
            Box(
                Modifier.width(itemWidth).clip(MaterialTheme.shapes.small)
                    .clickable { scope.launch { list.animateScrollToItem(index) } }.padding(vertical = 12.dp),
                Alignment.Center,
            ) {
                Text(
                    option.label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = if (isMiddle) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyMedium,
                    color = if (isMiddle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
