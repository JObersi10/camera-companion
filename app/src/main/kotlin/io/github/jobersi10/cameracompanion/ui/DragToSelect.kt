package io.github.jobersi10.cameracompanion.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toIntRect
import androidx.compose.ui.unit.round
import kotlinx.coroutines.delay

/** Everything between [from] and [to] in [order], added to what was selected before the drag. */
fun selectRange(order: List<Long>, before: Set<Long>, from: Long, to: Long): Set<Long> {
    val start = order.indexOf(from)
    val end = order.indexOf(to)
    if (start < 0 || end < 0) return before
    return before + order.subList(minOf(start, end), maxOf(start, end) + 1)
}

/** Hold to select one photo, then drag over others. Near the edges the grid scrolls along. */
@Composable
fun Modifier.dragToSelect(
    grid: LazyGridState,
    order: List<Long>,
    selection: Set<Long>,
    onSelect: (Set<Long>) -> Unit,
): Modifier {
    val currentOrder by rememberUpdatedState(order)
    val currentSelection by rememberUpdatedState(selection)
    val haptics = LocalHapticFeedback.current
    val edge = with(LocalDensity.current) { 72.dp.toPx() }
    var first by remember { mutableStateOf<Long?>(null) }
    var before by remember { mutableStateOf(emptySet<Long>()) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    var scrollSpeed by remember { mutableFloatStateOf(0f) }

    fun shotUnder(position: Offset): Long? {
        // Item positions start below the padding, while touches start at the very top.
        val point = Offset(position.x, position.y + grid.layoutInfo.viewportStartOffset)
        return grid.layoutInfo.visibleItemsInfo
            .firstOrNull { it.key is Long && it.size.toIntRect().contains((point.round() - it.offset)) }?.key as Long?
    }

    fun extend() {
        val start = first ?: return
        val end = shotUnder(finger) ?: return
        onSelect(selectRange(currentOrder, before, start, end))
    }

    LaunchedEffect(scrollSpeed) {
        while (scrollSpeed != 0f) {
            grid.scrollBy(scrollSpeed)
            extend()
            delay(10)
        }
    }

    return pointerInput(grid) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            val start = shotUnder(held.position) ?: return@awaitEachGesture
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            first = start
            before = currentSelection
            finger = held.position
            extend()
            // The first pass runs before the grid sees the touch, which would otherwise start scrolling.
            do {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                change.consume()
                finger = change.position
                scrollSpeed = when {
                    finger.y < edge -> (finger.y - edge) / 6
                    finger.y > size.height - edge -> (finger.y - size.height + edge) / 6
                    else -> 0f
                }
                extend()
            } while (change.pressed)
            first = null
            scrollSpeed = 0f
        }
    }
}
