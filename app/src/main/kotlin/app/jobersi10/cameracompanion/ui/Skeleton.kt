package app.jobersi10.cameracompanion.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Stands for something that is about to appear here, and breathes slowly, so that it is not taken for the thing itself. */
@Composable
fun Modifier.skeleton(shape: Shape = MaterialTheme.shapes.medium): Modifier {
    val color = MaterialTheme.colorScheme.surfaceContainerHighest
    val strength by rememberInfiniteTransition("skeleton").animateFloat(0.4f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), "strength")
    // Only drawn anew, and not laid out again.
    return clip(shape).drawBehind { drawRect(color, alpha = strength) }
}

/** Whether something takes long enough to say so. What is there at once should not flash. */
@Composable
fun takesAMoment(): Boolean {
    var isLong by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(150); isLong = true }
    return isLong
}

/** Photos that are still looked for, in the shape of the grid that they will stand in. */
@Composable
fun PhotosSkeleton(insets: PaddingValues, gap: Dp, text: String? = null) {
    if (!takesAMoment()) return
    LazyVerticalGrid(GridCells.Adaptive(112.dp), Modifier.fillMaxSize(), contentPadding = insets, horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap), userScrollEnabled = false) {
        if (text != null) item(span = { GridItemSpan(maxLineSpan) }) {
            Text(text, Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleSmall)
        }
        items(40) { Box(Modifier.aspectRatio(1f).skeleton(MaterialTheme.shapes.extraSmall)) }
    }
}

/** The tiles of the settings while the camera has not told them yet. */
@Composable
fun SettingsSkeleton(modifier: Modifier = Modifier, isCompact: Boolean = false) = Column(modifier, Arrangement.spacedBy(6.dp)) {
    Box(Modifier.fillMaxWidth().height(if (isCompact) 76.dp else 100.dp).padding(vertical = 12.dp).skeleton())
    repeat(2) { Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { repeat(4) { Box(Modifier.weight(1f).height(if (isCompact) 48.dp else 60.dp).skeleton()) } } }
}

/** The page of the camera before it is connected. [middle] stands where the live picture will be, and says what is going on. */
@Composable
fun RemoteSkeleton(modifier: Modifier = Modifier, middle: @Composable () -> Unit) = Column(modifier.fillMaxSize(), Arrangement.SpaceBetween) {
    Box(Modifier.fillMaxWidth().aspectRatio(1.5f).skeleton(MaterialTheme.shapes.extraSmall), Alignment.Center) { middle() }
    Column(Modifier.padding(bottom = 16.dp), Arrangement.spacedBy(20.dp)) {
        SettingsSkeleton(Modifier.padding(horizontal = 8.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            for (size in listOf(56.dp, 84.dp, 52.dp)) Box(Modifier.size(size).skeleton(CircleShape))
        }
    }
}
