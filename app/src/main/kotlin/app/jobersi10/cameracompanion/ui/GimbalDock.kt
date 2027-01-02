package app.jobersi10.cameracompanion.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** How far a page that comes from below is pulled up: not at all, below the picture, or over everything. Anything in between while a finger holds it. */
@Stable
class DockPull(private val goal: MutableIntState, private val scope: CoroutineScope) {
    private val way = Animatable(goal.intValue.toFloat()).apply { updateBounds(GONE.toFloat(), FULL.toFloat()) }

    /** Read this only while something is laid out or drawn, because it changes with every picture of a movement. */
    val place get() = way.value
    val isOpen get() = goal.intValue != GONE
    val isFull get() = goal.intValue == FULL

    /** 0 below the picture, 1 over everything. */
    val expansion get() = (way.value - 1f).coerceIn(0f, 1f)
    val isVisible by derivedStateOf { isOpen || way.value > 0f }

    /** Whether nothing of what is behind it can be seen. */
    val isCovering by derivedStateOf { way.value >= 1f }

    /** In pixels: where it lies below the picture, how high it is there, and how far its upper end is from the top. */
    var spot by mutableStateOf(Rect.Zero)
    var half = 1f

    fun go(to: Int, speed: Float = 0f) {
        goal.intValue = to
        scope.launch { way.animateTo(to.toFloat(), spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow, 0.001f), speed) }
    }

    /** How many pixels one step is at this place, so that the page stays below the finger. */
    private val step get() = (if (way.value < 1f || way.value == 1f && !isFull) half else spot.bottom - half).coerceAtLeast(1f)
    internal fun drag(pixels: Float) {
        val length = if (way.value == 1f) (if (pixels < 0) spot.bottom - half else half).coerceAtLeast(1f) else step
        scope.launch { way.snapTo((way.value - pixels / length).coerceIn(GONE.toFloat(), FULL.toFloat())) }
    }

    /** [speed] is how fast the finger was when it let go. A flick is enough for the next step. */
    internal fun release(speed: Float, flick: Float) {
        val to = if (speed < -flick) ceil(way.value) else if (speed > flick) floor(way.value) else way.value.roundToInt().toFloat()
        go(to.toInt().coerceIn(GONE, FULL), -speed / step)
    }

    companion object {
        const val GONE = 0
        const val HALF = 1
        const val FULL = 2
    }
}

@Composable
fun rememberDockPull(): DockPull {
    val scope = rememberCoroutineScope()
    val goal = rememberSaveable { mutableIntStateOf(DockPull.GONE) }
    return remember { DockPull(goal, scope) }
}

@Composable
fun Modifier.pullable(pull: DockPull): Modifier {
    val flick = with(LocalDensity.current) { 300.dp.toPx() }
    return draggable(rememberDraggableState(pull::drag), Orientation.Vertical, onDragStopped = { pull.release(it, flick) })
}

/** What is behind grows or shrinks to the height of the page meanwhile, so that the picture above never jumps. */
fun Modifier.behind(pull: DockPull) = layout { content, limits ->
    val place = content.measure(limits.copy(minHeight = 0))
    val share = pull.place.coerceAtMost(1f)
    val height = if (share >= 1f) pull.half else lerp(place.height.toFloat(), pull.half, share)
    layout(maxOf(place.width, limits.minWidth), height.roundToInt().coerceAtMost(limits.maxHeight)) { place.place(0, 0) }
}

/** Lies over the page at [DockPull.spot], and from there grows over all of it. What lies below that spot stays free until then. */
@Composable
fun Dock(pull: DockPull, content: @Composable () -> Unit) {
    if (!pull.isVisible) return
    Box(Modifier.fillMaxSize().drawWithContent {
        val bottom = lerp(pull.spot.bottom, size.height, (pull.place - 1f).coerceIn(0f, 1f))
        clipRect(bottom = bottom) { this@drawWithContent.drawContent() }
    }) {
        Surface(
            Modifier.layout { page, limits ->
                val spot = pull.spot
                val more = (pull.place - 1f).coerceIn(0f, 1f)
                val top = lerp(spot.bottom - pull.half, 0f, more)
                val bottom = lerp(spot.bottom, limits.maxHeight.toFloat(), more)
                val left = lerp(spot.left, 0f, more)
                val right = lerp(spot.right, limits.maxWidth.toFloat(), more)
                val shown = page.measure(Constraints.fixed((right - left).roundToInt().coerceAtLeast(0), (bottom - top).roundToInt().coerceAtLeast(0)))
                layout(limits.maxWidth, limits.maxHeight) { shown.place(left.roundToInt(), (top + pull.half * (1f - pull.place.coerceAtMost(1f))).roundToInt()) }
            },
            RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), MaterialTheme.colorScheme.surfaceContainerLow, content = content,
        )
    }
}
