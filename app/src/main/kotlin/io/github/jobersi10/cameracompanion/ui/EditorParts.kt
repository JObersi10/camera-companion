package io.github.jobersi10.cameracompanion.ui

import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke as LineStyle
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.jobersi10.cameracompanion.CropShape
import io.github.jobersi10.cameracompanion.PhotoEdits
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.edit.CropFrame
import io.github.jobersi10.cameracompanion.edit.FoundKind
import io.github.jobersi10.cameracompanion.edit.LocalEdit
import io.github.jobersi10.cameracompanion.edit.MaskGrid
import io.github.jobersi10.cameracompanion.edit.MaskShape
import io.github.jobersi10.cameracompanion.edit.PartFinder
import io.github.jobersi10.cameracompanion.edit.PlaceMap
import io.github.jobersi10.cameracompanion.edit.Stroke
import io.github.jobersi10.cameracompanion.edit.joined
import io.github.jobersi10.cameracompanion.edit.maskOverlay
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What a finger on the photo does while parts are edited. */
enum class PartTool { None, PickThing, PickPoint, PickColor, Paint, Erase }

/** Parts that are found without pointing at them. */
enum class AutoPart(val title: Int) { Subject(R.string.part_subject), Sky(R.string.part_sky), Background(R.string.part_blur_background) }

private fun newId() = UUID.randomUUID().toString().take(8)

@Stable
class PartTools {
    var tool by mutableStateOf(PartTool.None)
        private set
    var isWorking by mutableStateOf(false)
        private set
    var showsMask by mutableStateOf(true)

    /** Radius of the brush, as a part of the longer side of what is on the screen. */
    var brush by mutableFloatStateOf(0.05f)

    /** The line that is being painted, on the screen. */
    var line by mutableStateOf(emptyList<Offset>())
    private var grip: Int? = null
    private var last = Offset.Zero

    fun use(tool: PartTool) {
        this.tool = tool
        line = emptyList()
    }

    private suspend fun <T> working(block: suspend () -> T): T {
        isWorking = true
        return try {
            block()
        } finally {
            isWorking = false
        }
    }

    private fun tell(context: Context, text: Int) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    suspend fun addAutomatic(context: Context, part: AutoPart, state: EditorState, photo: Bitmap, finder: PartFinder) {
        val grid = working { if (part == AutoPart.Sky) finder.sky(photo) else finder.subject(photo) }
            ?: return tell(context, if (part == AutoPart.Sky) R.string.part_sky_none else R.string.part_subject_none)
        val shape = MaskShape.Found(if (part == AutoPart.Sky) FoundKind.Sky else FoundKind.Subject, grid)
        state.addLocal(
            part.title,
            when (part) {
                // A first suggestion that shows right away what was found.
                AutoPart.Subject -> LocalEdit(newId(), shape, exposure = 0.12f, shadows = 0.15f)
                AutoPart.Sky -> LocalEdit(newId(), shape, exposure = -0.12f, highlights = -0.35f, dehaze = 0.2f, saturation = 0.1f)
                AutoPart.Background -> LocalEdit(newId(), shape, isInverted = true, blur = 0.45f)
            },
        )
        showsMask = false
    }

    /** [point] is a place on the screen. */
    suspend fun tap(context: Context, point: Offset, state: EditorState, zoom: ZoomState, photo: Bitmap, finder: PartFinder) {
        val place = zoom.placeInPhoto(point) ?: return
        val (x, y) = PlaceMap(state.edits, photo.width, photo.height).toOriginal(place.x, place.y)
        when (tool) {
            PartTool.PickThing -> {
                val found = working { finder.thing(photo, x.coerceIn(0f, 1f), y.coerceIn(0f, 1f)) } ?: return tell(context, R.string.part_thing_none)
                val known = state.local?.shape as? MaskShape.Found
                // Tapping on more things adds them.
                if (known != null) state.changeLocal(R.string.part_thing) { it.copy(shape = MaskShape.Found(known.kind, known.grid.joined(found))) }
                else state.addLocal(R.string.part_thing, LocalEdit(newId(), MaskShape.Found(FoundKind.Object, found)))
                showsMask = true
            }
            PartTool.PickPoint -> {
                val color = averageAround(photo, (x * photo.width).toInt(), (y * photo.height).toInt())
                state.addLocal(R.string.part_point, LocalEdit(newId(), MaskShape.Point(x, y, 0.22f, color shr 16 and 0xff, color shr 8 and 0xff, color and 0xff, photo.width / photo.height.toFloat())))
                use(PartTool.None)
                showsMask = true
            }
            PartTool.PickColor -> {
                val color = averageAround(photo, (x * photo.width).toInt(), (y * photo.height).toInt())
                val shape = MaskShape.ColorRange(color shr 16 and 0xff, color shr 8 and 0xff, color and 0xff, (state.local?.shape as? MaskShape.ColorRange)?.reach ?: 0.3f)
                if (state.local?.shape is MaskShape.ColorRange) state.changeLocal(R.string.part_color) { it.copy(shape = shape) }
                else state.addLocal(R.string.part_color, LocalEdit(newId(), shape))
                showsMask = true
            }
            else -> showsMask = !showsMask
        }
    }

    fun dragHandler(state: EditorState, zoom: ZoomState, photo: Bitmap): DragHandler? {
        if (tool == PartTool.Paint || tool == PartTool.Erase) return DragHandler(
            onStart = { line = listOf(it); true },
            onMove = { if (hypot(it.x - line.last().x, it.y - line.last().y) > 3) line = line + it },
            onEnd = { isComplete ->
                if (isComplete) paint(state, zoom, photo)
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
                grip = nearest?.takeIf { (handles[it] - point).getDistance() < GRIP_PIXELS } ?: if (nearest != null) MIDDLE else null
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
        showsMask = true
    }

    companion object {
        const val MIDDLE = 99
        const val GRIP_PIXELS = 90f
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
    val isShown = tools.showsMask && local != null
    // The sliders of the part do not change what is selected.
    val shape = local?.let { LocalEdit(it.id, it.shape, it.touchUp, it.isInverted) }
    val overlay by produceState<Bitmap?>(null, shape, isShown, state.edits.shapeOnly) {
        value = if (!isShown || shape == null) null else withContext(Dispatchers.Default) { maskOverlay(photo, state.edits, shape) }
    }
    return if (isShown) overlay else null
}

@Composable
fun PartOverlay(state: EditorState, zoom: ZoomState, tools: PartTools, photo: Bitmap) = Canvas(Modifier.fillMaxSize()) {
    if (tools.line.isNotEmpty()) {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PartsPage(photo: Bitmap, state: EditorState, tools: PartTools, finder: PartFinder) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val local = state.local
    if (local != null) return PartControls(local, state, tools)
    if (state.edits.locals.isNotEmpty()) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), Arrangement.spacedBy(8.dp)) {
            state.edits.locals.forEachIndexed { index, part ->
                FilterChip(true, { state.selected = part.id; tools.use(PartTool.None); tools.showsMask = true }, { Text("${index + 1}  " + stringResource(part.title)) })
            }
        }
    }
    Text(stringResource(R.string.part_add), Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AutoPart.entries.forEach { part ->
            Button({ scope.launch { tools.addAutomatic(context, part, state, photo, finder) } }, enabled = !tools.isWorking) { Text(stringResource(part.title)) }
        }
        fun pick(tool: PartTool) = tools.use(if (tools.tool == tool) PartTool.None else tool)
        FilterChip(tools.tool == PartTool.PickThing, { pick(PartTool.PickThing) }, { Text(stringResource(R.string.part_thing)) })
        FilterChip(tools.tool == PartTool.PickPoint, { pick(PartTool.PickPoint) }, { Text(stringResource(R.string.part_point)) })
        FilterChip(tools.tool == PartTool.Paint, { pick(PartTool.Paint) }, { Text(stringResource(R.string.part_brush)) })
        FilterChip(false, { tools.use(PartTool.None); state.addLocal(R.string.part_linear, LocalEdit(newId(), MaskShape.Linear(0.5f, 0.1f, 0.5f, 0.6f))); tools.showsMask = true }, { Text(stringResource(R.string.part_linear)) })
        FilterChip(false, {
            tools.use(PartTool.None)
            val aspect = photo.width / photo.height.toFloat()
            state.addLocal(R.string.part_radial, LocalEdit(newId(), MaskShape.Radial(0.5f, 0.5f, 0.28f / aspect.coerceAtLeast(1f), 0.28f * aspect.coerceAtMost(1f))))
            tools.showsMask = true
        }, { Text(stringResource(R.string.part_radial)) })
        FilterChip(tools.tool == PartTool.PickColor, { pick(PartTool.PickColor) }, { Text(stringResource(R.string.part_color)) })
        FilterChip(false, { tools.use(PartTool.None); state.addLocal(R.string.part_light, LocalEdit(newId(), MaskShape.LightRange(0.7f, 1f))); tools.showsMask = true }, { Text(stringResource(R.string.part_light)) })
    }
    when (tools.tool) {
        PartTool.PickThing -> Quiet(stringResource(R.string.part_thing_hint))
        PartTool.PickPoint -> Quiet(stringResource(R.string.part_point_hint))
        PartTool.PickColor -> Quiet(stringResource(R.string.part_color_hint))
        PartTool.Paint -> {
            Quiet(stringResource(R.string.part_brush_hint))
            EditSlider(R.string.part_brush_size, tools.brush, 0.01f..0.2f, neutral = 0.05f) { tools.brush = it }
        }
        else -> Unit
    }
}

@Composable
private fun PartControls(local: LocalEdit, state: EditorState, tools: PartTools) {
    val shape = local.shape
    fun change(title: Int, block: (LocalEdit) -> LocalEdit) {
        // The red paint would hide what the sliders do.
        tools.showsMask = false
        state.changeLocal(title, block)
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        Button({ state.selected = null; tools.use(PartTool.None) }) { Text(stringResource(R.string.done)) }
        fun use(tool: PartTool) = tools.use(if (tools.tool == tool) PartTool.None else tool)
        if (shape is MaskShape.Found) FilterChip(tools.tool == PartTool.PickThing, { use(PartTool.PickThing) }, { Text(stringResource(R.string.part_add_thing)) })
        if (shape is MaskShape.ColorRange) FilterChip(tools.tool == PartTool.PickColor, { use(PartTool.PickColor) }, { Text(stringResource(R.string.part_pick)) })
        FilterChip(tools.tool == PartTool.Paint, { use(PartTool.Paint) }, { Text(stringResource(R.string.part_paint)) })
        FilterChip(tools.tool == PartTool.Erase, { use(PartTool.Erase) }, { Text(stringResource(R.string.part_erase)) })
        FilterChip(local.isInverted, { state.changeLocal(R.string.part_invert) { it.copy(isInverted = !it.isInverted) }; tools.showsMask = true }, { Text(stringResource(R.string.part_invert)) })
        FilterChip(tools.showsMask, { tools.showsMask = !tools.showsMask }, { Text(stringResource(R.string.part_show)) })
        QuietButton({ state.addLocal(R.string.part_duplicate, local.copy(id = newId())) }) { Text(stringResource(R.string.part_duplicate)) }
        QuietButton({
            state.change(R.string.part_delete, state.edits.copy(locals = state.edits.locals.filterNot { it.id == local.id }))
            state.selected = null
            tools.use(PartTool.None)
        }) { Text(stringResource(R.string.part_delete)) }
    }
    if (tools.tool == PartTool.Paint || tools.tool == PartTool.Erase) EditSlider(R.string.part_brush_size, tools.brush, 0.01f..0.2f, neutral = 0.05f) { tools.brush = it }
    fun reshape(new: MaskShape) {
        tools.showsMask = true
        state.changeLocal(R.string.part_moved) { it.copy(shape = new) }
    }
    when (shape) {
        is MaskShape.Radial -> EditSlider(R.string.part_feather, shape.feather, 0f..1f, neutral = 0.5f) { reshape(shape.copy(feather = it)) }
        is MaskShape.Point -> EditSlider(R.string.part_size, shape.size, 0.03f..0.8f, neutral = 0.22f) { reshape(shape.copy(size = it)) }
        is MaskShape.ColorRange -> EditSlider(R.string.part_reach, shape.reach, 0.05f..1f, neutral = 0.3f) { reshape(shape.copy(reach = it)) }
        is MaskShape.LightRange -> {
            EditSlider(R.string.part_light_from, shape.from, 0f..1f) { reshape(shape.copy(from = it.coerceAtMost(shape.until))) }
            EditSlider(R.string.part_light_until, shape.until, 0f..1f, neutral = 1f) { reshape(shape.copy(until = it.coerceAtLeast(shape.from))) }
        }
        else -> Unit
    }
    EditSlider(R.string.edit_exposure, local.exposure) { v -> change(R.string.edit_exposure) { it.copy(exposure = v) } }
    EditSlider(R.string.edit_contrast, local.contrast) { v -> change(R.string.edit_contrast) { it.copy(contrast = v) } }
    EditSlider(R.string.edit_highlights, local.highlights) { v -> change(R.string.edit_highlights) { it.copy(highlights = v) } }
    EditSlider(R.string.edit_shadows, local.shadows) { v -> change(R.string.edit_shadows) { it.copy(shadows = v) } }
    EditSlider(R.string.edit_whites, local.whites) { v -> change(R.string.edit_whites) { it.copy(whites = v) } }
    EditSlider(R.string.edit_blacks, local.blacks) { v -> change(R.string.edit_blacks) { it.copy(blacks = v) } }
    EditSlider(R.string.edit_warmth, local.warmth) { v -> change(R.string.edit_warmth) { it.copy(warmth = v) } }
    EditSlider(R.string.edit_tint, local.tint) { v -> change(R.string.edit_tint) { it.copy(tint = v) } }
    EditSlider(R.string.edit_saturation, local.saturation) { v -> change(R.string.edit_saturation) { it.copy(saturation = v) } }
    EditSlider(R.string.edit_clarity, local.clarity) { v -> change(R.string.edit_clarity) { it.copy(clarity = v) } }
    EditSlider(R.string.edit_dehaze, local.dehaze) { v -> change(R.string.edit_dehaze) { it.copy(dehaze = v) } }
    EditSlider(R.string.edit_sharpness, local.sharpness) { v -> change(R.string.edit_sharpness) { it.copy(sharpness = v) } }
    EditSlider(R.string.edit_blur, local.blur, 0f..1f) { v -> change(R.string.edit_blur) { it.copy(blur = v) } }
}

// Cropping

private fun uprightRatio(edits: PhotoEdits, photo: Bitmap) =
    if (edits.turns % 2 == 0) photo.width / photo.height.toFloat() else photo.height / photo.width.toFloat()

private val WHOLE = CropFrame(0f, 0f, 1f, 1f)

private fun frameOf(edits: PhotoEdits, photo: Bitmap) = edits.frame ?: edits.crop?.let { CropFrame.centered(it.ratio, uprightRatio(edits, photo)) } ?: WHOLE

@Composable
fun rememberFrameDrag(state: EditorState, zoom: ZoomState, photo: Bitmap): DragHandler {
    val held = remember { arrayOfNulls<FrameGrip>(1) }
    val last = remember { arrayOf(Offset.Zero) }
    return DragHandler(
        onStart = { point ->
            val place = zoom.placeUnlimited(point)
            val reach = zoom.placeUnlimited(point + Offset(GRIP, GRIP)) - place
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

private const val GRIP = 60f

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
    EditSlider(R.string.edit_straighten, edits.angle, -PhotoEdits.MAX_ANGLE..PhotoEdits.MAX_ANGLE, "%+.1f°") { state.change(R.string.edit_straighten, state.edits.copy(angle = it)) }
    EditSlider(R.string.edit_vertical, edits.vertical) { state.change(R.string.edit_vertical, state.edits.copy(vertical = it)) }
    EditSlider(R.string.edit_horizontal, edits.horizontal) { state.change(R.string.edit_horizontal, state.edits.copy(horizontal = it)) }
}
