package app.jobersi10.cameracompanion.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

private const val PAGE_MILLIS = 280

/** Pages that lead to each other. What is [depthOf] deeper comes in from the right while the one before makes way, and back it is the other way round. */
@Composable
fun <T> Sliding(page: T, depthOf: (T) -> Int, content: @Composable (T) -> Unit) = AnimatedContent(
    page,
    transitionSpec = {
        val way = if (depthOf(targetState) >= depthOf(initialState)) 1 else -1
        val slide = tween<androidx.compose.ui.unit.IntOffset>(PAGE_MILLIS, easing = FastOutSlowInEasing)
        (slideInHorizontally(slide) { it / 3 * way } + fadeIn(tween(PAGE_MILLIS))) togetherWith (slideOutHorizontally(slide) { -it / 6 * way } + fadeOut(tween(PAGE_MILLIS / 2)))
    },
    label = "pages",
) { content(it) }

/**
 * For pages beside each other, where two at a time would cost too much, such as with a live picture. The new one glides in, from the right if [way] is 1
 * and from the left if it is -1. With 0 it only appears.
 */
@Composable
fun Modifier.arriving(page: Any?, way: Int = 1): Modifier {
    val share = remember(page) { Animatable(0f) }
    LaunchedEffect(page) { share.animateTo(1f, tween(PAGE_MILLIS - 60, easing = FastOutSlowInEasing)) }
    return graphicsLayer {
        alpha = share.value
        translationX = (1 - share.value) * 32.dp.toPx() * way
    }
}
