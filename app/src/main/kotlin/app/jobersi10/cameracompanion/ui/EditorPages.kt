package app.jobersi10.cameracompanion.ui

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.jobersi10.cameracompanion.CompanionApplication
import app.jobersi10.cameracompanion.LutStore
import app.jobersi10.cameracompanion.PhotoEdits
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.edit.BUILT_IN_PRESETS
import app.jobersi10.cameracompanion.edit.ChannelCurves
import app.jobersi10.cameracompanion.edit.ColorGrade
import app.jobersi10.cameracompanion.edit.Curve
import app.jobersi10.cameracompanion.edit.EditStore
import app.jobersi10.cameracompanion.edit.HUES
import app.jobersi10.cameracompanion.edit.HueChange
import app.jobersi10.cameracompanion.edit.PartFinder
import app.jobersi10.cameracompanion.edit.Tone
import app.jobersi10.cameracompanion.edit.matchLook
import app.jobersi10.cameracompanion.media.PhotoDecoder
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Tapping the value puts it back to [neutral]. */
@Composable
fun EditSlider(
    title: Int, value: Float, range: ClosedFloatingPointRange<Float> = -1f..1f, format: String? = null, neutral: Float = 0f, onChange: (Float) -> Unit,
) {
    val label = stringResource(title)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(92.dp), style = MaterialTheme.typography.bodyMedium)
        CalmSlider(value, range, neutral, label, Modifier.weight(1f), onChange)
        val reset = stringResource(R.string.edit_reset_one, label)
        Text(
            format?.let { String.format(Locale.getDefault(), it, value) } ?: (value * 100).roundToInt().toString(),
            Modifier.width(56.dp).clickable(enabled = value != neutral, onClickLabel = reset) { onChange(neutral) }.padding(vertical = 8.dp),
            style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End, color = if (value != neutral) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private const val MATCH_SIZE = 640

private fun Bitmap.smallPixels(size: Int): IntArray {
    val scale = minOf(1f, size / maxOf(width, height).toFloat())
    val small = Bitmap.createScaledBitmap(this, maxOf(1, (width * scale).toInt()), maxOf(1, (height * scale).toInt()), true)
    return IntArray(small.width * small.height).also { small.getPixels(it, 0, small.width, 0, 0, small.width, small.height) }
}

/** What most photos need, one tap each: automatic changes, the subject and the sky, and looks to choose from. */
@Composable
fun QuickPage(photo: Bitmap, state: EditorState, store: EditStore, tools: PartTools, finder: PartFinder, onPickThing: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        Button({ scope.launch { val better = withContext(Dispatchers.Default) { oneTap(photo, state.edits) }; state.offer(R.string.edit_auto, better) } }) { Text(stringResource(R.string.edit_auto)) }
        FilledTonalButton(onPickThing) { Text(stringResource(R.string.part_select)) }
        val picker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null) scope.launch {
                val wanted = PhotoDecoder.decode(context, uri, MATCH_SIZE)
                if (wanted == null) Toast.makeText(context, R.string.edit_match_failed, Toast.LENGTH_LONG).show()
                else state.offer(R.string.edit_match, state.edits.withLookOf(withContext(Dispatchers.Default) { matchLook(photo.smallPixels(MATCH_SIZE), wanted.smallPixels(MATCH_SIZE)) }))
            }
        }
        FilledTonalButton({ picker.launch(arrayOf("image/*", "application/octet-stream")) }) { Text(stringResource(R.string.edit_match)) }
        listOf(AutoPart.Subject to R.string.quick_subject, AutoPart.Sky to R.string.quick_sky, AutoPart.Background to R.string.part_blur_background).forEach { (part, title) ->
            FilledTonalButton({ scope.launch { tools.improve(context, part, state, photo, finder) } }, enabled = !tools.isWorking) { Text(stringResource(title)) }
        }
    }
    state.offered?.takeIf { state.isOfferCurrent }?.let { offer ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.edit_strength), Modifier.width(76.dp), style = MaterialTheme.typography.bodyMedium)
            CalmSlider(offer.amount, 0f..1f, 1f, stringResource(R.string.edit_strength), Modifier.weight(1f)) { state.setStrength(it) }
            Text("${(offer.amount * 100).roundToInt()} %", Modifier.width(52.dp), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End)
        }
    }
    PresetPicker(photo, state, store)
}

/** Looks shown on the photo itself. Holding one of the user's own offers to delete it. */
@Composable
private fun PresetPicker(photo: Bitmap, state: EditorState, store: EditStore) {
    val own by store.presets.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    var asksToDelete by remember { mutableStateOf<String?>(null) }
    val small = remember(photo) {
        val scale = 200f / minOf(photo.width, photo.height)
        Bitmap.createScaledBitmap(photo, (photo.width * scale).roundToInt().coerceAtLeast(1), (photo.height * scale).roundToInt().coerceAtLeast(1), true)
    }
    val all = listOf(stringResource(R.string.edit_original) to PhotoEdits()) + own.map { it.name to it.edits } + BUILT_IN_PRESETS.map { (name, edits) -> stringResource(name) to edits }
    val current = state.edits.lookOnly
    Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
        all.forEachIndexed { index, (name, look) ->
            val picture by produceState<Bitmap?>(null, small, look) { value = withContext(Dispatchers.Default) { look.copy(lut = null).applyTo(small) } }
            val isOwn = index in 1..own.size
            Column(
                // The name belongs to it too, because fingers land there as well.
                Modifier.width(84.dp).clip(RoundedCornerShape(16.dp))
                    .combinedClickable(
                    onLongClickLabel = if (isOwn) stringResource(R.string.delete) else null, onLongClick = if (isOwn) ({ asksToDelete = name }) else null, onClickLabel = name,
                ) { state.offer(R.string.edit_preset, (state.offered?.takeIf { state.isOfferCurrent && it.title == R.string.edit_preset }?.from ?: state.edits).withLookOf(look)) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(84.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(if (current == look) 3.dp else 0.dp, if (current == look) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(16.dp)),
                ) { picture?.let { Image(it.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) } }
                Text(name, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    val importer = rememberLauncherForActivityResult(OpenMultipleDocuments()) { chosen ->
        if (chosen.isNotEmpty()) scope.launch {
            val count = chosen.mapNotNull { file -> store.importPresets(file) { (context.applicationContext as CompanionApplication).cameras.luts.add(it) == LutStore.Added.Yes } }.takeIf { it.isNotEmpty() }?.sum()
            val message = if (count == null) resources.getString(R.string.preset_import_failed) else resources.getQuantityString(R.plurals.preset_imported, count, count)
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
    val exporter = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { Toast.makeText(context, if (store.exportPresets(uri)) R.string.saved_there else R.string.edit_failed, Toast.LENGTH_LONG).show() }
    }
    Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
        QuietButton({ importer.launch(PRESET_TYPES) }) { Text(stringResource(R.string.preset_import)) }
        if (own.isNotEmpty()) QuietButton({ exporter.launch("camera-companion-presets.json") }) { Text(stringResource(R.string.preset_export)) }
    }
    asksToDelete?.let { name ->
        AlertDialog(
            { asksToDelete = null }, title = { Text(stringResource(R.string.preset_delete, name)) },
            confirmButton = { QuietButton({ asksToDelete = null; scope.launch { store.deletePreset(name) } }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { QuietButton({ asksToDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
fun NameDialog(title: Int, label: Int, onClose: () -> Unit, start: String = "", onName: (String) -> Unit) {
    var text by remember { mutableStateOf(start) }
    AlertDialog(
        onClose, title = { Text(stringResource(title)) },
        text = { TextField(text, { text = it.take(60) }, singleLine = true, label = { Text(stringResource(label)) }) },
        confirmButton = { Button({ onName(text.trim()); onClose() }, enabled = text.isNotBlank()) { Text(stringResource(R.string.save)) } },
        dismissButton = { QuietButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

private enum class Channel(val title: Int, val color: Color, val read: (ChannelCurves) -> Curve, val write: (ChannelCurves, Curve) -> ChannelCurves) {
    All(R.string.curve_all, Color(0xffb8b8b8), { it.all }, { all, curve -> all.copy(all = curve) }),
    Red(R.string.curve_red, Color(0xffff6b6b), { it.red }, { all, curve -> all.copy(red = curve) }),
    Green(R.string.curve_green, Color(0xff5fd38a), { it.green }, { all, curve -> all.copy(green = curve) }),
    Blue(R.string.curve_blue, Color(0xff6ea8ff), { it.blue }, { all, curve -> all.copy(blue = curve) }),
}

private val CURVE_HEIGHT = 250.dp

/** On a phone that lies on its side, all of it should be seen at once. */
private val LOW_CURVE_HEIGHT = 196.dp

/** Tapping adds a point, dragging moves it, and a double tap removes it. Behind the line is how often each brightness occurs. */
@Composable
fun CurvePage(photo: Bitmap, curves: ChannelCurves, onChange: (ChannelCurves) -> Unit) {
    var channel by rememberSaveable { mutableStateOf(Channel.All) }
    val latest by rememberUpdatedState(curves)
    val latestChange by rememberUpdatedState(onChange)
    val heights by produceState<FloatArray?>(null, photo, channel) { value = withContext(Dispatchers.Default) { spread(photo, channel.ordinal) } }
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Channel.entries.forEach { FilterChip(channel == it, { channel = it }, { Text(stringResource(it.title)) }) }
        QuietButton({ onChange(channel.write(curves, Curve())) }, enabled = !channel.read(curves).isStraight) { Text(stringResource(R.string.edit_reset)) }
    }
    val points = channel.read(curves).points
    val line = MaterialTheme.colorScheme.outlineVariant
    // Grey on grey would be hard to see.
    val color = if (channel == Channel.All) MaterialTheme.colorScheme.onSurface else channel.color
    val description = stringResource(R.string.curve_description)
    Canvas(
        Modifier.padding(vertical = 10.dp).fillMaxWidth().height(if (LocalConfiguration.current.screenHeightDp < 480) LOW_CURVE_HEIGHT else CURVE_HEIGHT).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest).semantics { contentDescription = description }
            .pointerInput(channel) {
                detectTapGestures(onDoubleTap = { point ->
                    val now = channel.read(latest).points
                    val nearest = now.minByOrNull { hypot(it.first * size.width - point.x, (1 - it.second) * size.height - point.y) } ?: return@detectTapGestures
                    if (hypot(nearest.first * size.width - point.x, (1 - nearest.second) * size.height - point.y) < 40.dp.toPx()) latestChange(channel.write(latest, Curve(now - nearest)))
                })
            }
            .pointerInput(channel) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    fun place(at: Offset) = (at.x / size.width).coerceIn(0f, 1f) to (1 - at.y / size.height).coerceIn(0f, 1f)
                    val reach = 44.dp.toPx()
                    val start = channel.read(latest).points
                    val held = start.indices.minByOrNull { hypot(start[it].first * size.width - down.position.x, (1 - start[it].second) * size.height - down.position.y) }
                        ?.takeIf { hypot(start[it].first * size.width - down.position.x, (1 - start[it].second) * size.height - down.position.y) < reach }
                    val grip = held?.let { Offset(start[it].first * size.width, (1 - start[it].second) * size.height) } ?: down.position
                    // A new point only counts when it changes something or is moved, so that a double tap adds none.
                    var others = if (held == null) start else start - start[held]
                    others = others.sortedBy { it.first }
                    do {
                        val finger = awaitPointerEvent().changes.first()
                        if (finger.position != down.position || held == null && !finger.pressed) {
                            // A point keeps its distance to the finger. It neither jumps there nor hides below it.
                            val (x, y) = place(finger.position - down.position + grip)
                            // Points keep their order and a little distance.
                            val from = held?.let { start.sortedBy { p -> p.first }.let { sorted -> sorted.getOrNull(sorted.indexOf(start[held]) - 1)?.first?.plus(0.02f) } } ?: 0f
                            val until = held?.let { start.sortedBy { p -> p.first }.let { sorted -> sorted.getOrNull(sorted.indexOf(start[held]) + 1)?.first?.minus(0.02f) } } ?: 1f
                            val moved = x.coerceIn(from, until.coerceAtLeast(from)) to y
                            if (held != null || others.none { kotlin.math.abs(it.first - moved.first) < 0.02f } && others.size < 12) {
                                latestChange(channel.write(latest, Curve((others + moved).sortedBy { it.first })))
                            }
                        }
                        finger.consume()
                    } while (finger.pressed)
                }
            },
    ) {
        heights?.let { values ->
            val step = size.width / values.size
            values.forEachIndexed { index, value ->
                drawRect(color.copy(alpha = 0.25f), Offset(index * step, size.height * (1 - value)), androidx.compose.ui.geometry.Size(step + 0.5f, size.height * value))
            }
        }
        for (part in 1..3) {
            drawLine(line, Offset(size.width * part / 4, 0f), Offset(size.width * part / 4, size.height))
            drawLine(line, Offset(0f, size.height * part / 4), Offset(size.width, size.height * part / 4))
        }
        drawLine(line, Offset(0f, size.height), Offset(size.width, 0f), 1.5.dp.toPx())
        val table = Curve(points).table(65)
        val path = Path()
        table.forEachIndexed { index, value ->
            val x = size.width * index / 64
            val y = size.height * (1 - value)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(3.5.dp.toPx()))
        points.forEach { (x, y) ->
            drawCircle(Color.White, 11.dp.toPx(), Offset(x * size.width, (1 - y) * size.height))
            drawCircle(color, 8.dp.toPx(), Offset(x * size.width, (1 - y) * size.height))
        }
    }
    Quiet(stringResource(R.string.curve_hint))
}

/** How often each of 64 levels occurs. The most frequent one is 1, unless a single level towers above the rest. */
/** Android knows files by their type and not by their ending. Most presets have none of their own, but this leaves out all photos, videos and songs. */
private val PRESET_TYPES = arrayOf(
    "application/octet-stream", "application/rdf+xml", "application/xml", "text/xml", "application/json", "application/zip", "application/x-zip-compressed", "image/x-adobe-dng", "image/dng", "text/plain",
)

internal fun spread(photo: Bitmap, channel: Int): FloatArray {
    val small = Bitmap.createScaledBitmap(photo, 160, 160, true)
    val colors = IntArray(160 * 160).also { small.getPixels(it, 0, 160, 0, 0, 160, 160) }
    val counts = FloatArray(64)
    for (color in colors) {
        val red = color shr 16 and 0xff
        val green = color shr 8 and 0xff
        val blue = color and 0xff
        counts[when (channel) { 1 -> red; 2 -> green; 3 -> blue; else -> (red * 54 + green * 183 + blue * 19) shr 8 } / 4]++
    }
    val top = counts.sortedDescending()[2].coerceAtLeast(1f)
    return FloatArray(64) { min(1f, counts[it] / top) }
}

private val HUE_NAMES = listOf(R.string.hue_red, R.string.hue_orange, R.string.hue_yellow, R.string.hue_green, R.string.hue_aqua, R.string.hue_blue, R.string.hue_purple, R.string.hue_magenta)

@Composable
fun MixerPage(mixer: Map<Int, HueChange>, onChange: (Map<Int, HueChange>) -> Unit) {
    var chosen by rememberSaveable { mutableIntStateOf(5) }
    val latest by rememberUpdatedState(mixer)
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), Arrangement.SpaceBetween) {
        HUES.forEachIndexed { index, hue ->
            val isChosen = index == chosen
            val name = stringResource(HUE_NAMES[index])
            Box(
                Modifier.size(38.dp).clip(CircleShape).background(Color.hsl(hue, 0.85f, 0.55f))
                    .border(if (isChosen) 4.dp else 0.dp, if (isChosen) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                    .semantics { contentDescription = name }.clickable { chosen = index },
                Alignment.Center,
            ) { if (mixer[index]?.isNothing == false) Box(Modifier.size(8.dp).clip(CircleShape).background(Color.White)) }
        }
    }
    val change = mixer[chosen] ?: HueChange()
    fun set(new: (HueChange) -> HueChange) = onChange(latest + (chosen to new(latest[chosen] ?: HueChange())))
    ToolPicker(listOf(
        EditTool(R.string.mixer_hue, change.hue) { value -> set { it.copy(hue = value) } }, EditTool(R.string.edit_saturation, change.saturation) { value -> set { it.copy(saturation = value) } },
        EditTool(R.string.mixer_light, change.light) { value -> set { it.copy(light = value) } },
    ))
}

@Composable
fun GradePage(grade: ColorGrade, onChange: (ColorGrade) -> Unit) {
    val latest by rememberUpdatedState(grade)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
        ToneWheel(R.string.edit_shadows, grade.shadows, Modifier.weight(1f)) { onChange(latest.copy(shadows = it)) }
        ToneWheel(R.string.grade_middle, grade.middle, Modifier.weight(1f)) { onChange(latest.copy(middle = it)) }
        ToneWheel(R.string.edit_highlights, grade.highlights, Modifier.weight(1f)) { onChange(latest.copy(highlights = it)) }
    }
    Quiet(stringResource(R.string.grade_hint))
}

/** How far the colour goes for the way of the finger. Three strokes from the middle to the edge. */
private const val WHEEL_SPEED = 0.33f

/** The angle chooses the colour, the distance from the middle how much of it. Tapping the name puts it back. */
@Composable
private fun ToneWheel(title: Int, tone: Tone, modifier: Modifier, onChange: (Tone) -> Unit) = Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    val latestChange by rememberUpdatedState(onChange)
    val name = stringResource(title)
    val latest by rememberUpdatedState(tone)
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = name }.pointerInput(Unit) {
            awaitEachGesture {
                // Like a trackball: it does not matter where the finger is, only how far it goes, and the colour follows slowly.
                var finger = awaitFirstDown()
                finger.consume()
                val angle = latest.hue / 180 * PI.toFloat()
                var spot = Offset(cos(angle), -sin(angle)) * latest.amount
                while (finger.pressed) {
                    val next = awaitPointerEvent().changes.firstOrNull { it.id == finger.id } ?: break
                    val way = (next.position - finger.position) / (size.width / 2f) * WHEEL_SPEED
                    if (way != Offset.Zero) {
                        spot += way
                        if (spot.getDistance() > 1f) spot /= spot.getDistance()
                        latestChange(Tone((atan2(-spot.y, spot.x) * 180 / PI.toFloat()).mod(360f), spot.getDistance().let { if (it < 0.01f) 0f else it }))
                    }
                    next.consume()
                    finger = next
                }
            }
        },
    ) {
        val radius = size.minDimension / 2
        drawCircle(Brush.sweepGradient((0..12).map { Color.hsl((360f - it * 30f).mod(360f), 0.8f, 0.55f) }, center), radius)
        drawCircle(Brush.radialGradient(listOf(Color(0xff8a8a8a), Color(0x008a8a8a)), center, radius), radius)
        val angle = tone.hue / 180 * PI.toFloat()
        val spot = center + Offset(cos(angle), -sin(angle)) * (radius * tone.amount * 0.92f)
        drawCircle(Color.Black.copy(alpha = 0.4f), 9.dp.toPx(), spot)
        drawCircle(Color.White, 7.dp.toPx(), spot)
    }
    Text(
        name, Modifier.clickable(enabled = tone.amount != 0f) { onChange(Tone()) }.padding(8.dp), style = MaterialTheme.typography.labelMedium,
        color = if (tone.amount != 0f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
fun LutPicker(edits: PhotoEdits, onChange: (PhotoEdits) -> Unit) {
    val luts = (LocalContext.current.applicationContext as CompanionApplication).cameras.luts
    val files by luts.files.collectAsState()
    androidx.compose.runtime.LaunchedEffect(luts) { luts.refresh() }
    Text(stringResource(R.string.edit_lut), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
    if (files.isEmpty()) return Quiet(stringResource(R.string.edit_lut_none))
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        FilterChip(edits.lut == null, { onChange(edits.copy(lut = null)) }, { Text(stringResource(R.string.off)) })
        files.forEach { file -> FilterChip(edits.lut == file.name, { onChange(edits.copy(lut = file.name)) }, { Text(file.name.removeSuffix(".cube")) }) }
    }
    if (edits.lut != null) EditSlider(R.string.edit_lut_strength, edits.lutStrength, 0f..1f, neutral = 1f) { onChange(edits.copy(lutStrength = it)) }
}
