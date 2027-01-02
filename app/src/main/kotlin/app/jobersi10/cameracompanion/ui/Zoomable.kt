package app.jobersi10.cameracompanion.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.toSize
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val HOLD_MILLIS = 280L

/** How a photo is enlarged and moved. Shared between two photos, both show the same part. */
@Stable
class ZoomState {
    /** 1 shows the whole photo. */
    var scale by mutableFloatStateOf(1f)
        private set

    /** How far the photo is moved, in parts of the space it is shown in. */
    var offset by mutableStateOf(Offset.Zero)
        private set
    private var space by mutableStateOf(Size.Zero)

    /** What is drawn over the photo, such as the frame for cropping, has to hear of it when the photo is turned. */
    private var fitted by mutableStateOf(Size.Zero)

    /** How much of the original is behind the picture that is drawn. Set once the size of the file is known. */
    var pixelsAcross by mutableFloatStateOf(0f)
    val isZoomed get() = scale > 1.01f

    /** 1 when a pixel of the photo covers a pixel of the screen. */
    val pixelScale get() = if (pixelsAcross > 0 && fitted.width > 0) fitted.width * scale / pixelsAcross else 0f

    fun measure(space: Size, picture: Size) {
        this.space = space
        if (space.width <= 0 || picture.width <= 0) return
        val fit = min(space.width / picture.width, space.height / picture.height)
        fitted = Size(picture.width * fit, picture.height * fit)
    }

    private val largest get() = if (pixelsAcross > 0 && fitted.width > 0) max(8f, pixelsAcross / fitted.width * 4) else 8f

    /** [center] and [pan] are in pixels of the screen. */
    fun zoom(center: Offset, factor: Float, pan: Offset) {
        if (space.width <= 0) return
        val old = scale
        val new = (old * factor).coerceIn(1f, largest)
        val fromMiddle = center - Offset(space.width / 2, space.height / 2)
        val before = Offset(offset.x * space.width, offset.y * space.height)
        set(new, (before - fromMiddle) * (new / old) + fromMiddle + pan)
    }

    private fun set(newScale: Float, moved: Offset) {
        // The edge of the photo stops at the edge of the screen, or stays in the middle if there is space left.
        val limitX = max(0f, fitted.width * newScale - space.width) / 2
        val limitY = max(0f, fitted.height * newScale - space.height) / 2
        scale = newScale
        offset = Offset(moved.x.coerceIn(-limitX, limitX) / space.width, moved.y.coerceIn(-limitY, limitY) / space.height)
    }

    /** How much of the width and the height of the photo is on the screen. */
    val shownShare get() = if (fitted.width <= 0) Size(1f, 1f) else Size(min(1f, space.width / (fitted.width * scale)), min(1f, space.height / (fitted.height * scale)))

    suspend fun animateTo(wanted: Float, center: Offset = Offset(space.width / 2, space.height / 2)) {
        val animation = Animatable(scale)
        animation.animateTo(wanted.coerceIn(1f, largest)) { zoom(center, value / scale, Offset.Zero) }
    }

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }

    val fillScale get() = if (fitted.width > 0) max(space.width / fitted.width, space.height / fitted.height) else 1f
    val actualScale get() = if (fitted.width > 0 && pixelsAcross > 0) max(1f, pixelsAcross / fitted.width) else 3f

    /** Where a point of the screen lies in the photo, from 0 to 1. Null beside it. */
    fun placeInPhoto(point: Offset): Offset? {
        if (fitted.width <= 0) return null
        val x = (point.x - space.width / 2 - offset.x * space.width) / (fitted.width * scale) + 0.5f
        val y = (point.y - space.height / 2 - offset.y * space.height) / (fitted.height * scale) + 0.5f
        return if (x in 0f..1f && y in 0f..1f) Offset(x, y) else null
    }

    /** Like [placeInPhoto], but also beside the photo. */
    fun placeUnlimited(point: Offset) = if (fitted.width <= 0) Offset.Zero else Offset(
        (point.x - space.width / 2 - offset.x * space.width) / (fitted.width * scale) + 0.5f,
        (point.y - space.height / 2 - offset.y * space.height) / (fitted.height * scale) + 0.5f,
    )

    /** How long the longer side of the photo is without enlarging it, in pixels of the screen. */
    val shownLongSide get() = max(fitted.width, fitted.height)

    /** The reverse of [placeInPhoto]. */
    fun placeOnScreen(place: Offset) = Offset(
        (place.x - 0.5f) * fitted.width * scale + space.width / 2 + offset.x * space.width,
        (place.y - 0.5f) * fitted.height * scale + space.height / 2 + offset.y * space.height,
    )
}

/** What one finger does on a photo instead of moving it. Two fingers still enlarge the photo. */
class DragHandler(
    /** Returns whether there is something to drag here. */
    val onStart: (Offset) -> Boolean, val onMove: (Offset) -> Unit,
    /** Not called with true when a second finger interrupted. */
    val onEnd: (isComplete: Boolean) -> Unit,
)

/** Shows [picture] with [marks] on it. Two fingers enlarge it, a double tap switches between everything and every pixel. */
@Composable
fun Zoomable(
    picture: Bitmap, zoom: ZoomState, modifier: Modifier = Modifier, marks: Bitmap? = null, description: String? = null,
    drag: DragHandler? = null, onHold: ((Boolean) -> Unit)? = null, /** Off where several quick taps mean something else. */ zoomsByTap: Boolean = true,
    onTap: (Offset) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val latestTap by rememberUpdatedState(onTap)
    val latestDrag by rememberUpdatedState(drag)
    val latestHold by rememberUpdatedState(onHold)
    val size = Size(picture.width.toFloat(), picture.height.toFloat())
    val latestSize by rememberUpdatedState(size)
    var space by remember { mutableStateOf(Size.Zero) }
    zoom.measure(space, size)
    Box(
        modifier.clipToBounds()
            .onSizeChanged {
                space = it.toSize()
                zoom.measure(it.toSize(), latestSize)
            }
            .pointerInput(zoom, zoomsByTap) {
                detectTapGestures(
                    onTap = { latestTap(it) },
                    onPress = {
                        val hold = latestHold ?: return@detectTapGestures
                        val isShort = withTimeoutOrNull(HOLD_MILLIS) { tryAwaitRelease() } != null
                        if (!isShort) {
                            hold(true)
                            tryAwaitRelease()
                            hold(false)
                        }
                    },
                    onDoubleTap = if (!zoomsByTap) null else { point -> scope.launch { zoom.animateTo(if (zoom.isZoomed) 1f else zoom.actualScale.coerceAtLeast(2f), point) } },
                )
            }
            .pointerInput(zoom) {
                awaitEachGesture {
                    val first = awaitFirstDown(requireUnconsumed = false)
                    val handler = latestDrag
                    var isDragging = handler?.onStart(first.position) == true
                    // A finger is never quite still. Until it clearly moves, this is a tap.
                    var hasMoved = false
                    do {
                        val event = awaitPointerEvent()
                        if (isDragging) {
                            val finger = event.changes.firstOrNull { it.id == first.id }
                            if (event.changes.count { it.pressed } > 1 || finger == null) {
                                handler?.onEnd(false)
                                isDragging = false
                            } else {
                                if (!finger.pressed) handler?.onEnd(true)
                                else if (!hasMoved && (finger.position - first.position).getDistance() < viewConfiguration.touchSlop) Unit
                                else if (finger.positionChanged()) {
                                    hasMoved = true
                                    handler?.onMove(finger.position)
                                    finger.consume()
                                }
                                continue
                            }
                        }
                        // One finger on a photo that is not enlarged turns the page.
                        if (zoom.isZoomed || event.changes.count { it.pressed } > 1) {
                            val factor = event.calculateZoom()
                            val pan = event.calculatePan()
                            if (factor != 1f || pan != Offset.Zero) {
                                zoom.zoom(event.calculateCentroid(), factor, pan)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        Alignment.Center,
    ) {
        val layer = Modifier.fillMaxSize().graphicsLayer {
            scaleX = zoom.scale
            scaleY = zoom.scale
            translationX = zoom.offset.x * this.size.width
            translationY = zoom.offset.y * this.size.height
        }
        // Beyond one to one, single pixels are what one wants to see.
        val quality = if (zoom.pixelScale > 1.5f) FilterQuality.None else FilterQuality.Medium
        Image(remember(picture) { picture.asImageBitmap() }, description, layer, contentScale = ContentScale.Fit, filterQuality = quality)
        if (marks != null) {
            Image(remember(marks) { marks.asImageBitmap() }, null, layer, contentScale = ContentScale.Fit, filterQuality = FilterQuality.None)
        }
    }
}
