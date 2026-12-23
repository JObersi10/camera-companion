package io.github.jobersi10.cameracompanion.ui

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.jobersi10.cameracompanion.CropShape
import io.github.jobersi10.cameracompanion.PhotoEdits
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.levelAngle
import io.github.jobersi10.cameracompanion.media.DeepDecoder
import io.github.jobersi10.cameracompanion.media.DeepPhoto
import io.github.jobersi10.cameracompanion.media.PhotoDecoder
import io.github.jobersi10.cameracompanion.saveEditedCopy
import io.github.jobersi10.cameracompanion.saveJpegTo
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PREVIEW_SIZE = 1200

/** A photo in the size of the screen. [deep] holds more shades than [picture], if its file does. */
private class Editable(val picture: Bitmap, val deep: DeepPhoto?) {
    fun with(edits: PhotoEdits): Bitmap = if (deep != null) edits.applyTo(deep) else edits.applyTo(picture)
}

/** Changes are previewed instantly and only applied to the full-size photo when saving a copy. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoEditor(uri: Uri, name: String?, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var edits by remember { mutableStateOf(PhotoEdits()) }
    var isSaving by remember { mutableStateOf(false) }
    val photo by produceState<Editable?>(null, uri) {
        value = PhotoDecoder.decode(context, uri, PREVIEW_SIZE)?.let { Editable(it, null) }
        // Developing a RAW file takes a second, so the camera's own picture is shown until then.
        val deep = DeepDecoder.preview(context, uri, PREVIEW_SIZE) ?: return@produceState
        value = withContext(Dispatchers.Default) { Editable(PhotoEdits().applyTo(deep), deep) }
    }
    BackHandler(enabled = !isSaving, onBack = onClose)

    val save = {
        isSaving = true
        scope.launch {
            val isSaved = saveEditedCopy(context, uri, name, edits)
            isSaving = false
            val message = if (isSaved) R.string.edit_saved else R.string.edit_failed
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            if (isSaved) onClose()
        }
        Unit
    }

    val saveAs = rememberLauncherForActivityResult(CreateDocument("image/jpeg")) { target ->
        if (target == null) return@rememberLauncherForActivityResult
        isSaving = true
        scope.launch {
            val isSaved = saveJpegTo(context, uri, target, edits)
            isSaving = false
            Toast.makeText(context, if (isSaved) R.string.saved_there else R.string.edit_failed, Toast.LENGTH_LONG).show()
            if (isSaved) onClose()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.edit))
                        if (photo?.deep != null) Text(stringResource(R.string.edit_deep), style = MaterialTheme.typography.labelMedium)
                    }
                },
                navigationIcon = {
                    IconButton(onClose, enabled = !isSaving) { Icon(Icons.Default.Close, stringResource(R.string.close)) }
                },
                actions = {
                    QuietButton(
                        { saveAs.launch((name?.substringBeforeLast('.') ?: "photo") + "-edited.jpg") },
                        enabled = !isSaving && photo != null && !edits.isUnchanged,
                    ) { Text(stringResource(R.string.save_as)) }
                    Button(save, Modifier.padding(horizontal = 8.dp), enabled = !isSaving && photo != null && !edits.isUnchanged) {
                        Text(stringResource(R.string.save))
                    }
                },
            )
        },
    ) { insets ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(insets)) {
            val current = photo
            if (current == null || isSaving) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else if (maxWidth > maxHeight) {
                Row {
                    Preview(current, edits, Modifier.weight(1f).fillMaxHeight())
                    EditControls(current.picture, edits, { edits = it }, Modifier.width(320.dp).fillMaxHeight())
                }
            } else {
                Column {
                    Preview(current, edits, Modifier.weight(1f).fillMaxWidth())
                    EditControls(current.picture, edits, { edits = it }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** Shows the edited picture. Holding a finger on it shows the original for comparison. */
@Composable
private fun Preview(photo: Editable, edits: PhotoEdits, modifier: Modifier) {
    var isComparing by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(edits)
    // Keeps the edited picture while the developed RAW file replaces the first preview.
    var shown by remember { mutableStateOf(photo.picture) }
    LaunchedEffect(photo) {
        // Only the newest slider position is worth drawing, so positions in between are skipped.
        snapshotFlow { latest }.conflate().collect { wanted -> shown = withContext(Dispatchers.Default) { photo.with(wanted) } }
    }
    val before = remember(photo, edits.turns, edits.angle, edits.crop) {
        PhotoEdits(turns = edits.turns, angle = edits.angle, crop = edits.crop).applyTo(photo.picture).asImageBitmap()
    }
    val after = remember(shown) { shown.asImageBitmap() }
    Box(
        modifier.padding(8.dp).pointerInput(Unit) {
            detectTapGestures(onPress = {
                isComparing = true
                tryAwaitRelease()
                isComparing = false
            })
        },
        Alignment.Center,
    ) {
        Image(
            if (isComparing) before else after, stringResource(R.string.edit_preview), Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
        )
        if (isComparing) Label(stringResource(R.string.edit_original), Modifier.align(Alignment.TopCenter))
    }
}

private enum class EditPage(val title: Int) {
    Light(R.string.edit_page_light), Color(R.string.edit_page_color), Detail(R.string.edit_page_detail), Shape(R.string.edit_page_shape),
}

@Composable
private fun EditControls(photo: Bitmap, edits: PhotoEdits, onChange: (PhotoEdits) -> Unit, modifier: Modifier) {
    var page by rememberSaveable { mutableStateOf(EditPage.Light) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(edits)
    val level = {
        scope.launch {
            val angle = withContext(Dispatchers.Default) { levelOf(photo, latest.turns) }
            if (angle == null) Toast.makeText(context, R.string.edit_level_unclear, Toast.LENGTH_SHORT).show()
            else onChange(latest.copy(angle = angle))
        }
        Unit
    }
    Column(modifier.padding(vertical = 8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            FilledTonalButton({ onChange(automaticFor(photo).copy(turns = edits.turns, angle = edits.angle, crop = edits.crop)) }) {
                Text(stringResource(R.string.edit_auto))
            }
            FilledTonalButton(level) { Text(stringResource(R.string.edit_level)) }
            QuietButton({ onChange(PhotoEdits()) }, enabled = !edits.isUnchanged) { Text(stringResource(R.string.edit_reset)) }
        }
        SecondaryTabRow(page.ordinal) {
            EditPage.entries.forEach { Tab(page == it, { page = it }, text = { Text(stringResource(it.title)) }) }
        }
        // A fixed height keeps the photo from jumping when the page changes.
        Column(Modifier.height(232.dp).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp)) {
            when (page) {
                EditPage.Light -> {
                    EditSlider(R.string.edit_exposure, edits.exposure) { onChange(latest.copy(exposure = it)) }
                    EditSlider(R.string.edit_contrast, edits.contrast) { onChange(latest.copy(contrast = it)) }
                    EditSlider(R.string.edit_highlights, edits.highlights) { onChange(latest.copy(highlights = it)) }
                    EditSlider(R.string.edit_shadows, edits.shadows) { onChange(latest.copy(shadows = it)) }
                    EditSlider(R.string.edit_whites, edits.whites) { onChange(latest.copy(whites = it)) }
                    EditSlider(R.string.edit_blacks, edits.blacks) { onChange(latest.copy(blacks = it)) }
                }

                EditPage.Color -> {
                    EditSlider(R.string.edit_warmth, edits.warmth) { onChange(latest.copy(warmth = it)) }
                    EditSlider(R.string.edit_tint, edits.tint) { onChange(latest.copy(tint = it)) }
                    EditSlider(R.string.edit_vibrance, edits.vibrance) { onChange(latest.copy(vibrance = it)) }
                    EditSlider(R.string.edit_saturation, edits.saturation) { onChange(latest.copy(saturation = it)) }
                }

                EditPage.Detail -> {
                    EditSlider(R.string.edit_sharpness, edits.sharpness, 0f..1f) { onChange(latest.copy(sharpness = it)) }
                    EditSlider(R.string.edit_vignette, edits.vignette, 0f..1f) { onChange(latest.copy(vignette = it)) }
                }

                EditPage.Shape -> {
                    EditSlider(R.string.edit_straighten, edits.angle, -PhotoEdits.MAX_ANGLE..PhotoEdits.MAX_ANGLE, "%+.1f°") {
                        onChange(latest.copy(angle = it))
                    }
                    ShapePicker(edits, onChange)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShapePicker(edits: PhotoEdits, onChange: (PhotoEdits) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    AssistChip(
        { onChange(edits.copy(turns = (edits.turns + 1) % 4)) }, { Text(stringResource(R.string.edit_rotate)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_rotate), null, Modifier.size(18.dp)) },
    )
    FilterChip(edits.crop == null, { onChange(edits.copy(crop = null)) }, { Text(stringResource(R.string.edit_uncropped)) })
    CropShape.entries.forEach { shape ->
        FilterChip(edits.crop == shape, { onChange(edits.copy(crop = shape)) }, { Text(shape.label) })
    }
}

/** Tapping the value puts it back to zero. */
@Composable
private fun EditSlider(
    title: Int, value: Float, range: ClosedFloatingPointRange<Float> = -1f..1f, format: String? = null, onChange: (Float) -> Unit,
) {
    val label = stringResource(title)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(88.dp), style = MaterialTheme.typography.bodyMedium)
        Slider(value, onChange, Modifier.weight(1f).semantics { contentDescription = label }, valueRange = range)
        Text(
            format?.let { String.format(Locale.getDefault(), it, value) } ?: (value * 100).roundToInt().toString(),
            Modifier.width(56.dp).clickable(enabled = value != 0f) { onChange(0f) }.padding(vertical = 8.dp),
            style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End,
        )
    }
}

private fun automaticFor(photo: Bitmap): PhotoEdits {
    // A small copy has the same brightness spread and is instant to read.
    val small = Bitmap.createScaledBitmap(photo, 128, 128, true)
    val pixels = IntArray(small.width * small.height)
    small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
    return PhotoEdits.automatic(pixels)
}

private fun levelOf(photo: Bitmap, turns: Int): Float? {
    val upright = PhotoEdits(turns = turns).applyTo(photo)
    val scale = 480f / maxOf(upright.width, upright.height)
    val small = Bitmap.createScaledBitmap(
        upright, (upright.width * scale).toInt().coerceAtLeast(3), (upright.height * scale).toInt().coerceAtLeast(3), true,
    )
    val pixels = IntArray(small.width * small.height)
    small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
    val light = FloatArray(pixels.size) {
        (pixels[it] shr 16 and 0xff) * 0.21f + (pixels[it] shr 8 and 0xff) * 0.72f + (pixels[it] and 0xff) * 0.07f
    }
    return levelAngle(light, small.width, small.height)
}
