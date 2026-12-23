package io.github.jobersi10.cameracompanion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** One thing that can be set with a slider. [neutral] is where it changes nothing. */
class EditTool(
    val title: Int, val value: Float, val range: ClosedFloatingPointRange<Float> = -1f..1f, val format: String? = null, val neutral: Float = 0f, val onChange: (Float) -> Unit,
) {
    val isChanged get() = value != neutral
    val label get() = format?.let { String.format(Locale.getDefault(), it, value) } ?: (value * 100).roundToInt().toString()
}

/** Where a slider ends up when a finger moved by [moved] of its length. It holds on to [neutral] a little. */
fun slid(start: Float, moved: Float, range: ClosedFloatingPointRange<Float>, neutral: Float): Float {
    val length = range.endInclusive - range.start
    val value = (start + moved * length).coerceIn(range)
    return if (abs(value - neutral) < length * 0.012f) neutral else value
}

/**
 * A slider that moves along with the finger from wherever it was touched, instead of jumping to it. Scrolling past
 * it changes nothing. A double tap puts it back.
 */
@Composable
fun CalmSlider(value: Float, range: ClosedFloatingPointRange<Float>, neutral: Float, label: String, modifier: Modifier = Modifier, onChange: (Float) -> Unit) {
    val latest by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val haptics = LocalHapticFeedback.current
    var isHeld by remember { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary
    val quiet = MaterialTheme.colorScheme.surfaceContainerHighest
    val mark = MaterialTheme.colorScheme.outline
    Canvas(
        modifier.height(48.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(range), range)
                setProgress { change(it.coerceIn(range)); true }
            }
            .pointerInput(range, neutral) { detectTapGestures(onDoubleTap = { change(neutral) }) }
            .pointerInput(range, neutral) {
                var start = 0f
                var moved = 0f
                detectHorizontalDragGestures(
                    onDragStart = { start = latest; moved = 0f; isHeld = true }, onDragEnd = { isHeld = false }, onDragCancel = { isHeld = false },
                ) { finger, amount ->
                    finger.consume()
                    moved += amount / (size.width - 2 * EDGE.toPx())
                    val new = slid(start, moved, range, neutral)
                    if (new != latest) {
                        if (new == neutral) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        change(new)
                    }
                }
            },
    ) {
        val edge = EDGE.toPx()
        val room = size.width - 2 * edge
        val middle = size.height / 2
        val high = 6.dp.toPx()
        fun place(of: Float) = edge + room * ((of - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
        drawRoundRect(quiet, Offset(edge, middle - high / 2), Size(room, high), CornerRadius(high))
        val from = place(neutral)
        val until = place(value)
        // Filled from where it changes nothing, so that the direction is clear at a glance.
        drawRoundRect(accent, Offset(minOf(from, until), middle - high / 2), Size(abs(until - from), high), CornerRadius(high))
        drawRoundRect(mark, Offset(from - 1.dp.toPx(), middle - 8.dp.toPx()), Size(2.dp.toPx(), 16.dp.toPx()), CornerRadius(2.dp.toPx()))
        drawCircle(accent, (if (isHeld) 14 else 11).dp.toPx(), Offset(until, middle))
    }
}

private val EDGE = 16.dp

/** All tools of a page as names to choose from, with one large slider for the chosen one. */
@Composable
fun ToolPicker(tools: List<EditTool>, modifier: Modifier = Modifier) {
    var chosen by rememberSaveable(tools.first().title) { mutableIntStateOf(0) }
    val tool = tools[chosen.coerceIn(tools.indices)]
    val list = rememberLazyListState()
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        LazyRow(Modifier.fillMaxWidth(), list, horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
            itemsIndexed(tools) { index, it ->
                val isChosen = it === tool
                Column(
                    Modifier.clip(MaterialTheme.shapes.small).background(if (isChosen) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                        .clickable { chosen = index }.padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(it.title), style = MaterialTheme.typography.labelLarge, color = if (isChosen) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(it.label, style = MaterialTheme.typography.labelMedium, color = if (isChosen) MaterialTheme.colorScheme.onSecondaryContainer else if (it.isChanged) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                }
            }
        }
        CalmSlider(tool.value, tool.range, tool.neutral, stringResource(tool.title), Modifier.fillMaxWidth().padding(top = 4.dp), tool.onChange)
    }
}
