package app.jobersi10.cameracompanion.ui

import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke as LineStyle
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.jobersi10.cameracompanion.CropShape
import app.jobersi10.cameracompanion.PhotoEdits
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.edit.CropFrame
import app.jobersi10.cameracompanion.edit.FoundKind
import app.jobersi10.cameracompanion.edit.LocalEdit
import app.jobersi10.cameracompanion.edit.MaskGrid
import app.jobersi10.cameracompanion.edit.MaskShape
import app.jobersi10.cameracompanion.edit.PartFinder
import app.jobersi10.cameracompanion.edit.PlaceMap
import app.jobersi10.cameracompanion.edit.Stroke
import app.jobersi10.cameracompanion.edit.cutOut
import app.jobersi10.cameracompanion.edit.joined
import app.jobersi10.cameracompanion.edit.maskOverlay
import app.jobersi10.cameracompanion.edit.neutral
import app.jobersi10.cameracompanion.edit.without
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * What a finger on the photo does while parts are edited. Without a tool, a tap selects whatever it lands on.
 * Adding and removing work with taps and swipes for whole things. Only the brush paints.
 */
enum class PartTool { None, Add, Remove, Paint, Erase, PickPoint, PickColor }

/** Parts that the app looks for by itself. */
enum class AutoPart(val title: Int) { Subject(R.string.part_subject), Background(R.string.part_background), Sky(R.string.part_sky) }

private fun newId() = UUID.randomUUID().toString().take(8)

@Stable
class PartTools {
    var tool by mutableStateOf(PartTool.None)
        private set
    var isWorking by mutableStateOf(false)
        private set

    /** Shows what is selected for a moment. While something is added or removed, it stays visible. */
    var isFlashing by mutableStateOf(false)
    var flashes by mutableIntStateOf(0)
        private set
    val isPainting get() = tool == PartTool.Paint || tool == PartTool.Erase
    val showsMask get() = isFlashing || isPainting || tool == PartTool.Add || tool == PartTool.Remove

    /** What was found in this photo without being asked. Missing until the app has looked. */
    val found = mutableStateMapOf<AutoPart, MaskGrid>()
    var isLooking by mutableStateOf(false)
        private set
    private var searched: Bitmap? = null

    /** Whether the app has looked and found no subject. */
    var hasNoSubject by mutableStateOf(false)
        private set

    /** Quick taps are answered one after the other, so that each builds on the one before. */
    private val tapping = Mutex()

    /** The next tap says what should be white or grey. */
    var picksWhite by mutableStateOf(false)

    fun pickWhite(point: Offset, state: EditorState, zoom: ZoomState, photo: Bitmap) {
        val place = zoom.placeInPhoto(point) ?: return
        val (x, y) = PlaceMap(state.edits, photo.width, photo.height).toOriginal(place.x, place.y)
        val color = averageAround(photo, (x * photo.width).toInt(), (y * photo.height).toInt())
        val (warmth, tint) = neutral((color shr 16 and 0xff).toFloat(), (color shr 8 and 0xff).toFloat(), (color and 0xff).toFloat())
        state.change(R.string.color_pick, state.edits.copy(warmth = warmth, tint = tint))
        picksWhite = false
    }

    /** Radius of the brush, as a part of the longer side of what is on the screen. */
    var brush by mutableFloatStateOf(0.05f)

    /** The line that is being painted, on the screen. */
    var line by mutableStateOf(emptyList<Offset>())

    /** Where the last tap was, until its answer is there. */
    var asked by mutableStateOf<Offset?>(null)
        private set

    /** How close a finger has to come to a handle, in pixels. */
    var reach = 90f
    private var grip: Int? = null
    private var last = Offset.Zero

    fun use(tool: PartTool) {
        this.tool = tool
        line = emptyList()
    }

    /**
     * Adding and removing need something selected. It can be gone by undoing, deleting, or removing all of it, and then the buttons for
     * them are gone as well. A touch would go on removing from nothing forever.
     */
    private fun leaveIfNothingIsSelected(state: EditorState) {
        if ((tool == PartTool.Add || tool == PartTool.Remove) && state.local?.shape !is MaskShape.Found) use(PartTool.None)
    }

    fun flash() {
        flashes++
    }

    private suspend fun <T> working(block: suspend () -> T): T {
        isWorking = true
        return try {
            block()
        } finally {
            isWorking = false
            asked = null
        }
    }

    private fun tell(context: Context, text: Int) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    /** Looks for the subject and the sky once for each photo. */
    suspend fun look(photo: Bitmap, finder: PartFinder) {
        if (searched === photo) return
        searched = photo
        isLooking = true
        try {
            finder.subject(photo)?.let {
                found[AutoPart.Subject] = it
                found[AutoPart.Background] = it
            }
            hasNoSubject = found[AutoPart.Subject] == null
            finder.sky(photo)?.let { found[AutoPart.Sky] = it }
        } finally {
            isLooking = false
        }
    }

    fun select(part: AutoPart, state: EditorState) {
        val grid = found[part] ?: return
        val same = state.edits.locals.find { (it.shape as? MaskShape.Found)?.grid === grid && it.isInverted == (part == AutoPart.Background) }
        if (same != null) state.selected = same.id
        else state.addLocal(part.title, LocalEdit(newId(), MaskShape.Found(if (part == AutoPart.Sky) FoundKind.Sky else FoundKind.Subject, grid), isInverted = part == AutoPart.Background))
        use(PartTool.None)
        flash()
    }

    /** One tap on the first page: finds the part and changes it right away. */
    suspend fun improve(context: Context, part: AutoPart, state: EditorState, photo: Bitmap, finder: PartFinder) {
        working { look(photo, finder) }
        if (found[part] == null) return tell(context, if (part == AutoPart.Sky) R.string.part_sky_none else R.string.part_subject_none)
        select(part, state)
        state.changeLocal(part.title) {
            when (part) {
                AutoPart.Subject -> it.copy(exposure = 0.12f, shadows = 0.15f)
                AutoPart.Sky -> it.copy(exposure = -0.12f, highlights = -0.35f, dehaze = 0.2f, saturation = 0.1f)
                AutoPart.Background -> it.copy(blur = 0.45f)
            }
        }
    }

    /** [point] is a place on the screen. */
    suspend fun tap(context: Context, point: Offset, state: EditorState, zoom: ZoomState, photo: Bitmap, finder: PartFinder) =
        tapping.withLock { answer(context, point, state, zoom, photo, finder) }

    private suspend fun answer(context: Context, point: Offset, state: EditorState, zoom: ZoomState, photo: Bitmap, finder: PartFinder) {
        val place = zoom.placeInPhoto(point) ?: return
        val (x, y) = PlaceMap(state.edits, photo.width, photo.height).toOriginal(place.x, place.y).let { it.first.coerceIn(0f, 1f) to it.second.coerceIn(0f, 1f) }
        val color = averageAround(photo, (x * photo.width).toInt(), (y * photo.height).toInt())
        val red = color shr 16 and 0xff
        val green = color shr 8 and 0xff
        val blue = color and 0xff
        leaveIfNothingIsSelected(state)
        when (tool) {
            PartTool.PickPoint -> state.addLocal(R.string.part_point, LocalEdit(newId(), MaskShape.Point(x, y, 0.22f, red, green, blue, photo.width / photo.height.toFloat())))
            PartTool.PickColor -> state.addLocal(R.string.part_color, LocalEdit(newId(), MaskShape.ColorRange(red, green, blue)))
            PartTool.None -> {
                // Something that is selected already is picked up again instead of being selected twice.
                val known = state.edits.locals.lastOrNull { it.id != state.selected && it.shape is MaskShape.Found && !it.isInverted && it.strength(x, y, red.toFloat(), green.toFloat(), blue.toFloat()) > 0.5f }
                val open = state.local?.takeIf { it.shape is MaskShape.Found }
                if (known != null) state.selected = known.id
                else if (open != null) {
                    // More taps add more things. Only the button for removing takes something away.
                    asked = point
                    val grid = working { find(finder, photo, x, y, zoom, state.edits) } ?: return tell(context, R.string.part_thing_none)
                    change(state, open, grid, isAdded = true)
                } else {
                    asked = point
                    val grid = working { find(finder, photo, x, y, zoom, state.edits) } ?: return tell(context, R.string.part_thing_none)
                    state.addLocal(R.string.part_thing, LocalEdit(newId(), MaskShape.Found(FoundKind.Object, grid)))
                }
            }
            PartTool.Add, PartTool.Remove -> {
                if (state.local?.shape !is MaskShape.Found) return
                asked = point
                val grid = working { find(finder, photo, x, y, zoom, state.edits) } ?: return tell(context, R.string.part_thing_none)
                state.local?.let { change(state, it, grid, isAdded = tool == PartTool.Add) }
                leaveIfNothingIsSelected(state)
                return
            }
            PartTool.Paint, PartTool.Erase -> return
        }
        use(PartTool.None)
        flash()
    }

    /** Zoomed in, somebody means what they see, and not all of something that goes on beyond the screen. */
    private suspend fun find(finder: PartFinder, photo: Bitmap, x: Float, y: Float, zoom: ZoomState, edits: PhotoEdits): MaskGrid? {
        val share = zoom.shownShare.let { if (edits.turns % 2 == 0) it else androidx.compose.ui.geometry.Size(it.height, it.width) }
        return if (zoom.scale < CLOSE) finder.thing(photo, x, y) else finder.detail(photo, x, y, share.width, share.height)
    }

    private fun change(state: EditorState, part: LocalEdit, grid: MaskGrid, isAdded: Boolean) {
        val shape = part.shape as? MaskShape.Found ?: return
        // On the background, adding something means taking it out of the subject.
        val changed = if (isAdded != part.isInverted) shape.grid.joined(grid) else shape.grid.without(grid)
        if (!part.isInverted && changed.coverage < NOTHING_LEFT) {
            state.change(R.string.part_delete, state.edits.copy(locals = state.edits.locals.filterNot { it.id == part.id }))
            state.selected = null
        } else state.changeLocal(R.string.part_changed) { it.copy(shape = MaskShape.Found(shape.kind, changed)) }
    }

    /** Whether a finger that swipes selects everything it comes across. Painting needs a button, so that it never happens by mistake. */
    fun selectsBySwipe(state: EditorState) = (tool == PartTool.None || tool == PartTool.Add || tool == PartTool.Remove) && (state.local == null || state.local?.shape is MaskShape.Found)

    /** Where a finger is that selects by swiping. Null once it is gone. */
    var finger by mutableStateOf<Offset?>(null)
        private set
    private var wasInterrupted = false

    /** Where it was, and nobody has looked yet. */
    private val swiped = ArrayDeque<Offset>()

    /** Selects everything that a finger comes across while it swipes. */
    suspend fun sweep(context: Context, state: EditorState, zoom: ZoomState, photo: Bitmap, finder: PartFinder) = tapping.withLock {
        var hasFound = false
        leaveIfNothingIsSelected(state)
        // One swipe either adds or removes, also if nothing is left halfway.
        val isAdded = tool != PartTool.Remove
        while (!wasInterrupted) {
            val at = swiped.removeFirstOrNull()
            if (at != null) {
                val (x, y) = zoom.placeInPhoto(at)?.let { PlaceMap(state.edits, photo.width, photo.height).toOriginal(it.x, it.y) } ?: continue
                if (x !in 0f..1f || y !in 0f..1f) continue
                val open = state.local?.takeIf { it.shape is MaskShape.Found }
                if (open == null && !isAdded) break
                // What is selected already needs no second look, and neither does what is not, if it should go.
                if (open != null && (((open.shape as MaskShape.Found).grid.at(x, y) > 0.5f) != open.isInverted) == isAdded) continue
                if (finger == null) asked = at
                val grid = working { find(finder, photo, x, y, zoom, state.edits) }
                // Two fingers meant to zoom.
                if (wasInterrupted) break
                if (grid == null) continue
                hasFound = true
                if (open != null) change(state, open, grid, isAdded) else state.addLocal(R.string.part_thing, LocalEdit(newId(), MaskShape.Found(FoundKind.Object, grid)))
                isFlashing = true
            } else if (finger != null) delay(16) else break
        }
        leaveIfNothingIsSelected(state)
        if (hasFound) flash() else if (!wasInterrupted && state.local == null) tell(context, R.string.part_thing_none)
    }

    /** [onSwipe] is called when a finger begins to swipe, and has to call [sweep]. */
    fun dragHandler(state: EditorState, zoom: ZoomState, photo: Bitmap, onSwipe: () -> Unit): DragHandler? {
        if (selectsBySwipe(state)) return DragHandler(
            onStart = { true },
            onMove = {
                val isNew = finger == null
                finger = it
                if (isNew) {
                    wasInterrupted = false
                    swiped.clear()
                }
                // Close to the last place there is nothing else to find.
                if (swiped.lastOrNull().let { last -> last == null || (it - last).getDistance() > reach / 2 }) swiped += it
                if (isNew) onSwipe()
            },
            onEnd = { isComplete ->
                if (finger != null && !isComplete) wasInterrupted = true
                finger = null
            },
        )
        if (isPainting) return DragHandler(
            onStart = { line = listOf(it); true },
            onMove = { if (hypot(it.x - line.last().x, it.y - line.last().y) > 3) line = line + it },
            onEnd = { isComplete ->
                // A finger that hardly moved was a tap.
                if (isComplete && line.zipWithNext { a, b -> (b - a).getDistance() }.sum() > reach / 6) paint(state, zoom, photo)
                line = emptyList()
            },
        )
        val shape = state.local?.shape
        if (shape !is MaskShape.Linear && shape !is MaskShape.Radial && shape !is MaskShape.Point) return null
        return DragHandler(
            onStart = { point ->
                val now = state.local?.shape
                val handles = now?.let { handlesOf(it, state.edits, zoom, photo) }.orEmpty()
                val nearest = handles.indices.minByOrNull { (handles[it] - point).getDistance() }
                grip = nearest?.takeIf { (handles[it] - point).getDistance() < reach } ?: if (nearest != null) MIDDLE else null
                last = point
                grip != null
            },
            onMove = { point ->
                val map = PlaceMap(state.edits, photo.width, photo.height)
                val from = zoom.placeInPhoto(last)
                val until = zoom.placeInPhoto(point)
                if (from != null && until != null) {
                    val (x1, y1) = map.toOriginal(from.x, from.y)
                    val (x2, y2) = map.toOriginal(until.x, until.y)
                    state.changeLocal(R.string.part_moved) { it.copy(shape = it.shape.dragged(grip ?: MIDDLE, x2, y2, x2 - x1, y2 - y1).seenIn(photo)) }
                }
                last = point
            },
            onEnd = { grip = null },
        )
    }

    private fun paint(state: EditorState, zoom: ZoomState, photo: Bitmap) {
        val map = PlaceMap(state.edits, photo.width, photo.height)
        val points = line.mapNotNull { zoom.placeInPhoto(it) }.flatMap { place -> map.toOriginal(place.x, place.y).let { listOf(it.first, it.second) } }
        if (points.isEmpty()) return
        val stroke = Stroke(points, brush / zoom.scale, tool == PartTool.Erase)
        val aspect = photo.width / photo.height.toFloat()
        val local = state.local
        if (local == null) {
            if (tool == PartTool.Paint) state.addLocal(R.string.part_brush, LocalEdit(newId(), MaskShape.Brush(listOf(stroke), aspect)))
        } else state.changeLocal(R.string.part_brush) {
            // On an inverted part, painting adds to what the user sees as selected.
            val fitting = if (it.isInverted) stroke.copy(isErasing = !stroke.isErasing) else stroke
            val shape = it.shape
            if (shape is MaskShape.Brush) it.copy(shape = shape.copy(strokes = shape.strokes + fitting))
            else it.copy(touchUp = MaskShape.Brush(it.touchUp?.strokes.orEmpty() + fitting, aspect))
        }
    }

    companion object {
        const val MIDDLE = 99
        private const val NOTHING_LEFT = 0.0003f
        private const val CLOSE = 1.6f
    }
}

private fun averageAround(photo: Bitmap, x: Int, y: Int): Int {
    var red = 0
    var green = 0
    var blue = 0
    var count = 0
    for (row in y - 3..y + 3) for (column in x - 3..x + 3) if (row in 0 until photo.height && column in 0 until photo.width) {
        val color = photo.getPixel(column, row)
        red += color shr 16 and 0xff
        green += color shr 8 and 0xff
        blue += color and 0xff
        count++
    }
    return if (count == 0) 0 else (red / count shl 16) or (green / count shl 8) or (blue / count)
}

/** A point that was moved takes on the colour below it. */
private fun MaskShape.seenIn(photo: Bitmap): MaskShape = if (this !is MaskShape.Point) this else {
    val color = averageAround(photo, (x * photo.width).toInt(), (y * photo.height).toInt())
    copy(red = color shr 16 and 0xff, green = color shr 8 and 0xff, blue = color and 0xff)
}

/** [grip] is one of the handles of [handlesOf], or the middle. [x] and [y] are where the finger is, [dx] and [dy] how far it moved. */
private fun MaskShape.dragged(grip: Int, x: Float, y: Float, dx: Float, dy: Float): MaskShape = when (this) {
    is MaskShape.Linear -> when (grip) {
        0 -> copy(x1 = x, y1 = y)
        1 -> copy(x2 = x, y2 = y)
        else -> copy(x1 = x1 + dx, y1 = y1 + dy, x2 = x2 + dx, y2 = y2 + dy)
    }
    is MaskShape.Radial -> when (grip) {
        1 -> copy(width = abs(x - this.x).coerceAtLeast(0.02f))
        2 -> copy(height = abs(y - this.y).coerceAtLeast(0.02f))
        else -> copy(x = this.x + dx, y = this.y + dy)
    }
    is MaskShape.Point -> copy(x = this.x + dx, y = this.y + dy)
    else -> this
}

/** Where the handles of a shape are on the screen. */
private fun handlesOf(shape: MaskShape, edits: PhotoEdits, zoom: ZoomState, photo: Bitmap): List<Offset> {
    val map = PlaceMap(edits, photo.width, photo.height)
    fun spot(x: Float, y: Float) = map.toResult(x, y).let { zoom.placeOnScreen(Offset(it.first, it.second)) }
    return when (shape) {
        is MaskShape.Linear -> listOf(spot(shape.x1, shape.y1), spot(shape.x2, shape.y2))
        is MaskShape.Radial -> listOf(spot(shape.x, shape.y), spot(shape.x + shape.width, shape.y), spot(shape.x, shape.y + shape.height))
        is MaskShape.Point -> listOf(spot(shape.x, shape.y))
        else -> emptyList()
    }
}

/** What is selected, painted red over the photo. */
@Composable
fun rememberOverlay(photo: Bitmap, state: EditorState, tools: PartTools): Bitmap? {
    val local = state.local
    // Until something is changed, what is selected is all there is to see.
    val isShown = local != null && (tools.showsMask || local.isUntouched)
    LaunchedEffect(tools.flashes) {
        if (tools.flashes == 0) return@LaunchedEffect
        tools.isFlashing = true
        delay(900)
        tools.isFlashing = false
    }
    // The sliders of the part do not change what is selected.
    val shape = local?.let { LocalEdit(it.id, it.shape, it.touchUp, it.isInverted) }
    val wanted by rememberUpdatedState(Triple(shape, isShown, state.edits.shapeOnly))
    var overlay by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(photo) {
        // What was begun is shown, although the finger went on meanwhile. Otherwise nothing would be seen until it rests.
        snapshotFlow { wanted }.conflate().collect { (now, isWanted, edits) ->
            overlay = if (!isWanted || now == null) null else withContext(Dispatchers.Default) { maskOverlay(photo, edits, now) }
        }
    }
    return if (isShown) overlay else null
}

@Composable
fun PartOverlay(state: EditorState, zoom: ZoomState, tools: PartTools, photo: Bitmap) = Canvas(Modifier.fillMaxSize()) {
    (tools.finger ?: tools.asked)?.let {
        drawCircle(Color.White.copy(alpha = 0.35f), 26.dp.toPx(), it)
        drawCircle(Color.White, 26.dp.toPx(), it, style = LineStyle(2.dp.toPx()))
    }
    if (tools.line.size > 1) {
        val path = Path().apply {
            moveTo(tools.line.first().x, tools.line.first().y)
            tools.line.forEach { lineTo(it.x, it.y) }
        }
        val across = zoom.shownLongSide * tools.brush * 2
        val color = if (tools.tool == PartTool.Erase) Color.White.copy(alpha = 0.45f) else Color(0x73ff2d55)
        drawPath(path, color, style = LineStyle(across, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    val shape = state.local?.shape ?: return@Canvas
    val handles = handlesOf(shape, state.edits, zoom, photo)
    if (handles.isEmpty()) return@Canvas
    val dashes = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
    if (shape is MaskShape.Linear) {
        val (start, end) = handles
        val along = end - start
        val side = Offset(-along.y, along.x) / along.getDistance().coerceAtLeast(1f) * size.maxDimension
        drawLine(Color.White, start - side, start + side, 1.5.dp.toPx())
        drawLine(Color.White, end - side, end + side, 1.5.dp.toPx(), pathEffect = dashes)
        drawLine(Color.White, start, end, 1.dp.toPx(), pathEffect = dashes)
    }
    if (shape is MaskShape.Radial) {
        val map = PlaceMap(state.edits, photo.width, photo.height)
        val path = Path()
        for (step in 0..72) {
            val angle = step / 36f * Math.PI.toFloat()
            val (x, y) = map.toResult(shape.x + kotlin.math.cos(angle) * shape.width, shape.y + kotlin.math.sin(angle) * shape.height)
            val spot = zoom.placeOnScreen(Offset(x, y))
            if (step == 0) path.moveTo(spot.x, spot.y) else path.lineTo(spot.x, spot.y)
        }
        drawPath(path, Color.White, style = LineStyle(1.5.dp.toPx()))
    }
    handles.forEach {
        drawCircle(Color.Black.copy(alpha = 0.35f), 11.dp.toPx(), it)
        drawCircle(Color.White, 8.dp.toPx(), it)
    }
}

private val LocalEdit.title
    get() = when (val shape = shape) {
        is MaskShape.Found -> when (shape.kind) {
            FoundKind.Subject -> if (isInverted) R.string.part_background else R.string.part_subject
            FoundKind.Sky -> R.string.part_sky
            FoundKind.Object -> R.string.part_thing
        }
        is MaskShape.Brush -> R.string.part_brush
        is MaskShape.Linear -> R.string.part_linear
        is MaskShape.Radial -> R.string.part_radial
        is MaskShape.ColorRange -> R.string.part_color
        is MaskShape.Point -> R.string.part_point
        is MaskShape.LightRange -> R.string.part_light
    }

/** Cut-outs of everything that can be changed. Tapping the photo itself selects whatever is there. */
@Composable
fun PartsPage(photo: Bitmap, state: EditorState, tools: PartTools, finder: PartFinder) {
    LaunchedEffect(photo) { tools.look(photo, finder) }
    state.local?.let { return PartControls(photo, it, state, tools) }
    val small = remember(photo) {
        val scale = 220f / minOf(photo.width, photo.height)
        Bitmap.createScaledBitmap(photo, (photo.width * scale).toInt().coerceAtLeast(1), (photo.height * scale).toInt().coerceAtLeast(1), true)
    }
    val hint = when (tools.tool) {
        PartTool.PickColor -> R.string.part_color_hint
        PartTool.PickPoint -> R.string.part_point_hint
        PartTool.Paint -> R.string.part_brush_hint
        else -> if (tools.hasNoSubject && state.edits.locals.isEmpty()) R.string.part_subject_none else R.string.part_hint
    }
    Text(stringResource(hint), Modifier.fillMaxWidth().padding(bottom = 10.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
    AddOrRemove(state, tools)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
        state.edits.locals.forEachIndexed { index, part -> key(part.id) { Layer(small, part, index, state, tools) } }
        AutoPart.entries.forEach { part ->
            val grid = tools.found[part] ?: return@forEach
            val isInverted = part == AutoPart.Background
            if (state.edits.locals.any { (it.shape as? MaskShape.Found)?.grid === grid && it.isInverted == isInverted }) return@forEach
            val preview = remember(grid, isInverted) { LocalEdit("", MaskShape.Found(FoundKind.Subject, grid), isInverted = isInverted) }
            CutOut(small, preview, stringResource(part.title), isUsed = false) { tools.select(part, state) }
        }
        if (tools.isLooking) Box(Modifier.size(76.dp), Alignment.Center) { CircularProgressIndicator() }
        MoreShapes(photo, state, tools)
    }
    if (state.edits.locals.size > 1) Quiet(stringResource(R.string.part_order))
}

/** Goes on with what was selected last. As long as there is nothing, every touch adds, and there is nothing to remove. */
@Composable
private fun AddOrRemove(state: EditorState, tools: PartTools) {
    val last = state.edits.locals.lastOrNull { it.shape is MaskShape.Found }
    fun goOn(tool: PartTool) {
        if (last != null) state.selected = last.id
        tools.use(if (last != null) tool else PartTool.None)
    }
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        FilterChip(last == null && tools.tool == PartTool.None, { goOn(PartTool.Add) }, { Text(stringResource(R.string.part_plus)) })
        FilterChip(false, { goOn(PartTool.Remove) }, { Text(stringResource(R.string.part_minus)) }, enabled = last != null)
    }
}

/** A part that was made. Held, it can be pulled to another place in the row, or let go for what can be done with it. */
@Composable
private fun Layer(photo: Bitmap, part: LocalEdit, index: Int, state: EditorState, tools: PartTools) {
    val title = stringResource(part.title)
    val haptics = LocalHapticFeedback.current
    var away by remember { mutableFloatStateOf(0f) }
    var isHeld by remember { mutableStateOf(false) }
    var isMenuOpen by remember { mutableStateOf(false) }
    val options = stringResource(R.string.part_options)
    Box(
        Modifier.zIndex(if (isHeld) 1f else 0f).graphicsLayer { translationX = away; scaleX = if (isHeld) 1.08f else 1f; scaleY = scaleX }
            .semantics { onLongClick(options) { isMenuOpen = true; true } }
            .pointerInput(part.id) {
                val step = 86.dp.toPx()
                var hasMoved = false
                detectDragGesturesAfterLongPress(
                    onDragStart = { isHeld = true; hasMoved = false; away = 0f; haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                    onDragEnd = { isHeld = false; away = 0f; if (!hasMoved) isMenuOpen = true },
                    onDragCancel = { isHeld = false; away = 0f },
                ) { change, moved ->
                    change.consume()
                    away += moved.x
                    if (abs(away) > viewConfiguration.touchSlop) hasMoved = true
                    val by = if (away > step / 2) 1 else if (away < -step / 2) -1 else 0
                    if (by != 0 && state.moveLocal(part.id, by)) {
                        away -= by * step
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    }
                }
            },
    ) {
        CutOut(photo, part, if (state.edits.locals.size > 1) "${index + 1}  $title" else title, isUsed = true) {
            state.selected = part.id
            tools.use(PartTool.None)
            tools.flash()
        }
        DropdownMenu(isMenuOpen, { isMenuOpen = false }) {
            @Composable
            fun item(name: Int, action: () -> Unit) = DropdownMenuItem({ Text(stringResource(name)) }, { isMenuOpen = false; action() })
            if (index > 0) item(R.string.part_earlier) { state.moveLocal(part.id, -1) }
            if (index < state.edits.locals.lastIndex) item(R.string.part_later) { state.moveLocal(part.id, 1) }
            item(R.string.part_duplicate) { state.addLocal(R.string.part_duplicate, part.copy(id = newId())); state.selected = null }
            item(R.string.part_delete) { state.change(R.string.part_delete, state.edits.copy(locals = state.edits.locals.filterNot { it.id == part.id })) }
        }
    }
}

/** The part as it is, on a dark background. */
@Composable
private fun CutOut(photo: Bitmap, part: LocalEdit, title: String, isUsed: Boolean, onClick: () -> Unit) {
    val picture by produceState<Bitmap?>(null, photo, part.shape, part.touchUp, part.isInverted) { value = withContext(Dispatchers.Default) { cutOut(photo, part) } }
    Column(Modifier.width(76.dp).clip(MaterialTheme.shapes.small).clickable(onClickLabel = title, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(76.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .border(if (isUsed) 2.dp else 0.dp, if (isUsed) MaterialTheme.colorScheme.primary else Color.Transparent, MaterialTheme.shapes.small),
        ) { picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
        Text(title, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Everything that is not a thing in the photo. */
@Composable
private fun MoreShapes(photo: Bitmap, state: EditorState, tools: PartTools) {
    var isOpen by remember { mutableStateOf(false) }
    val aspect = photo.width / photo.height.toFloat()
    val title = stringResource(R.string.part_more)
    Box {
        Column(Modifier.width(76.dp).clip(MaterialTheme.shapes.small).clickable(onClickLabel = title) { isOpen = true }, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(76.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest), Alignment.Center) { Text("+", style = MaterialTheme.typography.headlineMedium) }
            Text(title, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium)
        }
        DropdownMenu(isOpen, { isOpen = false }) {
            @Composable
            fun item(title: Int, action: () -> Unit) = DropdownMenuItem({ Text(stringResource(title)) }, { isOpen = false; action() })
            fun add(title: Int, shape: MaskShape) {
                state.addLocal(title, LocalEdit(newId(), shape))
                tools.flash()
            }
            item(R.string.part_brush) { tools.use(PartTool.Paint) }
            item(R.string.part_linear) { add(R.string.part_linear, MaskShape.Linear(0.5f, 0.1f, 0.5f, 0.6f)) }
            item(R.string.part_radial) { add(R.string.part_radial, MaskShape.Radial(0.5f, 0.5f, 0.28f / aspect.coerceAtLeast(1f), 0.28f * aspect.coerceAtMost(1f))) }
            item(R.string.part_point) { tools.use(PartTool.PickPoint) }
            item(R.string.part_color) { tools.use(PartTool.PickColor) }
            item(R.string.part_light) { add(R.string.part_light, MaskShape.LightRange(0.7f, 1f)) }
        }
    }
}

@Composable
private fun PartControls(photo: Bitmap, local: LocalEdit, state: EditorState, tools: PartTools) {
    val shape = local.shape
    fun change(title: Int, block: (LocalEdit) -> LocalEdit) = state.changeLocal(title, block)
    fun use(tool: PartTool) = tools.use(if (tools.tool == tool) PartTool.None else tool)
    var isMenuOpen by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Button({ state.selected = null; tools.use(PartTool.None) }) { Text(stringResource(R.string.done)) }
        // Painting has to be chosen. What was painted in the first place is the only thing that goes on with it.
        val paints = tools.isPainting || shape is MaskShape.Brush
        if (paints) {
            FilterChip(tools.tool == PartTool.Paint, { use(PartTool.Paint) }, { Text(stringResource(R.string.part_paint)) })
            FilterChip(tools.tool == PartTool.Erase, { use(PartTool.Erase) }, { Text(stringResource(R.string.part_erase)) })
        } else if (shape is MaskShape.Found) {
            FilterChip(tools.tool == PartTool.Add, { use(PartTool.Add) }, { Text(stringResource(R.string.part_plus)) })
            FilterChip(tools.tool == PartTool.Remove, { use(PartTool.Remove) }, { Text(stringResource(R.string.part_minus)) })
        }
        Box(Modifier.weight(1f))
        Box {
            IconButton({ isMenuOpen = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.part_options)) }
            DropdownMenu(isMenuOpen, { isMenuOpen = false }) {
                DropdownMenuItem({ Text(stringResource(R.string.part_invert)) }, { isMenuOpen = false; state.changeLocal(R.string.part_invert) { it.copy(isInverted = !it.isInverted) }; tools.flash() })
                DropdownMenuItem({ Text(stringResource(R.string.part_brush)) }, { isMenuOpen = false; tools.use(PartTool.Paint) })
                val place = state.edits.locals.indexOfFirst { it.id == local.id }
                if (place > 0) DropdownMenuItem({ Text(stringResource(R.string.part_earlier)) }, { isMenuOpen = false; state.moveLocal(-1) })
                if (place < state.edits.locals.lastIndex) DropdownMenuItem({ Text(stringResource(R.string.part_later)) }, { isMenuOpen = false; state.moveLocal(1) })
                DropdownMenuItem({ Text(stringResource(R.string.part_duplicate)) }, { isMenuOpen = false; state.addLocal(R.string.part_duplicate, local.copy(id = newId())) })
                DropdownMenuItem({ Text(stringResource(R.string.part_delete)) }, {
                    isMenuOpen = false
                    state.change(R.string.part_delete, state.edits.copy(locals = state.edits.locals.filterNot { it.id == local.id }))
                    state.selected = null
                    tools.use(PartTool.None)
                })
            }
        }
    }
    fun reshape(new: MaskShape) {
        tools.flash()
        state.changeLocal(R.string.part_moved) { it.copy(shape = new) }
    }
    val own = when (shape) {
        is MaskShape.Radial -> listOf(EditTool(R.string.part_feather, shape.feather, 0f..1f, neutral = 0.5f) { reshape(shape.copy(feather = it)) })
        is MaskShape.Point -> listOf(EditTool(R.string.part_size, shape.size, 0.03f..0.8f, neutral = 0.22f) { reshape(shape.copy(size = it)) })
        else -> emptyList()
    }
    if (shape is MaskShape.Found && tools.tool == PartTool.None) Text(
        stringResource(R.string.part_tap_more), Modifier.fillMaxWidth().padding(top = 4.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
    )
    if (shape is MaskShape.LightRange) LightCurve(photo, shape, ::reshape)
    if (shape is MaskShape.ColorRange) ColorCurve(shape, ::reshape)
    if (tools.tool == PartTool.Add || tools.tool == PartTool.Remove)
        Text(stringResource(if (tools.tool == PartTool.Add) R.string.part_add_hint else R.string.part_remove_hint), Modifier.fillMaxWidth().padding(top = 8.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
    // While painting, only the size of the brush matters.
    if (tools.isPainting) {
        Text(stringResource(R.string.part_paint_only), Modifier.fillMaxWidth().padding(top = 8.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
        ToolPicker(listOf(EditTool(R.string.part_brush_size, tools.brush, 0.01f..0.2f, neutral = 0.05f) { tools.brush = it }), Modifier.padding(top = 8.dp))
        return
    }
    val blur = EditTool(R.string.edit_blur, local.blur, 0f..1f) { v -> change(R.string.edit_blur) { it.copy(blur = v) } }
    val light = listOf(
        EditTool(R.string.edit_exposure, local.exposure) { v -> change(R.string.edit_exposure) { it.copy(exposure = v) } },
        EditTool(R.string.edit_contrast, local.contrast) { v -> change(R.string.edit_contrast) { it.copy(contrast = v) } },
        EditTool(R.string.edit_highlights, local.highlights) { v -> change(R.string.edit_highlights) { it.copy(highlights = v) } },
        EditTool(R.string.edit_shadows, local.shadows) { v -> change(R.string.edit_shadows) { it.copy(shadows = v) } },
        EditTool(R.string.edit_whites, local.whites) { v -> change(R.string.edit_whites) { it.copy(whites = v) } },
        EditTool(R.string.edit_blacks, local.blacks) { v -> change(R.string.edit_blacks) { it.copy(blacks = v) } },
        EditTool(R.string.edit_warmth, local.warmth) { v -> change(R.string.edit_warmth) { it.copy(warmth = v) } },
        EditTool(R.string.edit_tint, local.tint) { v -> change(R.string.edit_tint) { it.copy(tint = v) } },
        EditTool(R.string.edit_saturation, local.saturation) { v -> change(R.string.edit_saturation) { it.copy(saturation = v) } },
        EditTool(R.string.edit_clarity, local.clarity) { v -> change(R.string.edit_clarity) { it.copy(clarity = v) } },
        EditTool(R.string.edit_dehaze, local.dehaze) { v -> change(R.string.edit_dehaze) { it.copy(dehaze = v) } },
        EditTool(R.string.edit_sharpness, local.sharpness) { v -> change(R.string.edit_sharpness) { it.copy(sharpness = v) } },
    )
    // Behind somebody, blurring is what one wants most.
    ToolPicker(if (local.isInverted) listOf(blur) + light + own else light + blur + own, Modifier.padding(top = 8.dp))
}

// Cropping

private fun uprightRatio(edits: PhotoEdits, photo: Bitmap) =
    if (edits.turns % 2 == 0) photo.width / photo.height.toFloat() else photo.height / photo.width.toFloat()

private val WHOLE = CropFrame(0f, 0f, 1f, 1f)

private fun frameOf(edits: PhotoEdits, photo: Bitmap) = edits.frame ?: edits.crop?.let { CropFrame.centered(it.ratio, uprightRatio(edits, photo)) } ?: WHOLE

@Composable
fun rememberFrameDrag(state: EditorState, zoom: ZoomState, photo: Bitmap): DragHandler {
    val held = remember { arrayOfNulls<FrameGrip>(1) }
    val finger = with(LocalDensity.current) { 40.dp.toPx() }
    val last = remember { arrayOf(Offset.Zero) }
    return DragHandler(
        onStart = { point ->
            val place = zoom.placeUnlimited(point)
            val reach = zoom.placeUnlimited(point + Offset(finger, finger)) - place
            held[0] = gripOf(frameOf(state.edits, photo), place.x, place.y, reach.x, reach.y)
            last[0] = place
            held[0] != null
        },
        onMove = { point ->
            val place = zoom.placeUnlimited(point)
            val moved = place - last[0]
            last[0] = place
            val edits = state.edits
            // The shape is kept in parts of the photo, which is not square itself.
            val ratio = edits.crop?.let { it.ratio / uprightRatio(edits, photo) }
            held[0]?.let { grip -> state.change(R.string.edit_page_shape, edits.copy(frame = frameOf(edits, photo).moved(grip, moved.x, moved.y, ratio))) }
        },
        onEnd = { held[0] = null },
    )
}

@Composable
fun FrameOverlay(state: EditorState, zoom: ZoomState, photo: Bitmap) = Canvas(Modifier.fillMaxSize()) {
    val frame = frameOf(state.edits, photo)
    val start = zoom.placeOnScreen(Offset(frame.left, frame.top))
    val end = zoom.placeOnScreen(Offset(frame.right, frame.bottom))
    val from = zoom.placeOnScreen(Offset.Zero)
    val until = zoom.placeOnScreen(Offset(1f, 1f))
    val shade = Color.Black.copy(alpha = 0.6f)
    drawRect(shade, from, Size(until.x - from.x, start.y - from.y))
    drawRect(shade, Offset(from.x, end.y), Size(until.x - from.x, until.y - end.y))
    drawRect(shade, Offset(from.x, start.y), Size(start.x - from.x, end.y - start.y))
    drawRect(shade, Offset(end.x, start.y), Size(until.x - end.x, end.y - start.y))
    val inside = Rect(start, end)
    for (part in 1..2) {
        val x = inside.left + inside.width * part / 3
        val y = inside.top + inside.height * part / 3
        drawLine(Color.White.copy(alpha = 0.5f), Offset(x, inside.top), Offset(x, inside.bottom))
        drawLine(Color.White.copy(alpha = 0.5f), Offset(inside.left, y), Offset(inside.right, y))
    }
    drawRect(Color.White, inside.topLeft, inside.size, style = LineStyle(1.5.dp.toPx()))
    val arm = 20.dp.toPx().coerceAtMost(minOf(inside.width, inside.height) / 2)
    for ((corner, x, y) in listOf(Triple(inside.topLeft, 1, 1), Triple(inside.topRight, -1, 1), Triple(inside.bottomLeft, 1, -1), Triple(inside.bottomRight, -1, -1))) {
        drawLine(Color.White, corner, corner + Offset(arm * x, 0f), 4.dp.toPx())
        drawLine(Color.White, corner, corner + Offset(0f, arm * y), 4.dp.toPx())
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShapePage(photo: Bitmap, state: EditorState) {
    val edits = state.edits
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        FilledTonalButton({
            scope.launch {
                val angle = withContext(Dispatchers.Default) { levelOf(photo, state.edits) }
                if (angle == null) Toast.makeText(context, R.string.edit_level_unclear, Toast.LENGTH_SHORT).show()
                else state.change(R.string.edit_level, state.edits.copy(angle = angle))
            }
        }) { Text(stringResource(R.string.edit_level)) }
        QuietButton({ state.change(R.string.edit_rotate, edits.turned()) }) { Text(stringResource(R.string.edit_rotate)) }
        QuietButton({ state.change(R.string.edit_mirror, edits.mirrored()) }) { Text(stringResource(R.string.edit_mirror)) }
        QuietButton({ state.change(R.string.edit_flip, edits.flipped()) }) { Text(stringResource(R.string.edit_flip)) }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        FilterChip(edits.crop == null && edits.frame == null, { state.change(R.string.edit_page_shape, edits.copy(crop = null, frame = null)) }, { Text(stringResource(R.string.edit_uncropped)) })
        FilterChip(edits.crop == null && edits.frame != null, { state.change(R.string.edit_page_shape, edits.copy(crop = null, frame = frameOf(edits, photo))) }, { Text(stringResource(R.string.edit_crop_free)) })
        CropShape.entries.forEach { shape ->
            FilterChip(edits.crop == shape, {
                state.change(R.string.edit_page_shape, edits.copy(crop = shape, frame = CropFrame.centered(shape.ratio, uprightRatio(edits, photo))))
            }, { Text(shape.label) })
        }
    }
    ToolPicker(listOf(
        EditTool(R.string.edit_straighten, edits.angle, -PhotoEdits.MAX_ANGLE..PhotoEdits.MAX_ANGLE, "%+.1f°") { state.change(R.string.edit_straighten, state.edits.copy(angle = it)) },
        EditTool(R.string.edit_vertical, edits.vertical) { state.change(R.string.edit_vertical, state.edits.copy(vertical = it)) },
        EditTool(R.string.edit_horizontal, edits.horizontal) { state.change(R.string.edit_horizontal, state.edits.copy(horizontal = it)) },
    ))
}
