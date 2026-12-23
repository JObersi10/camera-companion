package io.github.jobersi10.cameracompanion.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.jobersi10.cameracompanion.ColorTable
import io.github.jobersi10.cameracompanion.CompanionApplication
import io.github.jobersi10.cameracompanion.PhotoEdits
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.edit.EditStore
import io.github.jobersi10.cameracompanion.edit.PartFinder
import io.github.jobersi10.cameracompanion.levelAngle
import io.github.jobersi10.cameracompanion.media.DeepDecoder
import io.github.jobersi10.cameracompanion.media.PhotoDecoder
import io.github.jobersi10.cameracompanion.saveEditedCopy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PREVIEW_SIZE = 1600

private val Context.companion get() = applicationContext as CompanionApplication

/** Changes are previewed instantly and only applied to the full-size photo when saving a copy. They are remembered for each photo. */
@Composable
fun PhotoEditor(uri: Uri, name: String?, onClose: () -> Unit) {
    val context = LocalContext.current
    val store = remember { context.companion.cameras.edits }
    val state by produceState<EditorState?>(null, uri) {
        store.load()
        value = EditorState(store.record(uri))
    }
    val photo by produceState<Editable?>(null, uri) {
        value = PhotoDecoder.decode(context, uri, PREVIEW_SIZE)?.let { withContext(Dispatchers.Default) { Editable(it, null) } }
        // Developing a RAW file takes a second, so the camera's own picture is shown until then.
        val deep = DeepDecoder.preview(context, uri, PREVIEW_SIZE) ?: return@produceState
        value = withContext(Dispatchers.Default) { Editable(PhotoEdits().applyTo(deep), deep) }
    }
    val finder = remember { context.companion.cameras.createPartFinder() }
    DisposableEffect(finder) { onDispose { finder.close() } }
    val opened = state
    if (opened == null) Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    else EditorScreen(uri, name, opened, photo, store, finder, onClose)
}

private enum class EditPage(val title: Int) {
    Quick(R.string.edit_page_quick), Parts(R.string.edit_page_parts), Light(R.string.edit_page_light), Color(R.string.edit_page_color), Curves(R.string.edit_page_curves),
    Mixer(R.string.edit_page_mixer), Grade(R.string.edit_page_grade), Effects(R.string.edit_page_effects), Detail(R.string.edit_page_detail), Shape(R.string.edit_page_shape),
}

private enum class EditorSheet { History, Export, SavePreset }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorScreen(uri: Uri, name: String?, state: EditorState, photo: Editable?, store: EditStore, finder: PartFinder, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isSaving by remember { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf(EditPage.Quick) }
    var isSplit by rememberSaveable { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<EditorSheet?>(null) }
    val export by store.export.collectAsState()
    val zoom = remember { ZoomState() }
    val tools = remember { PartTools() }

    // Kept a moment after the last change, and once more on the way out.
    LaunchedEffect(state) { snapshotFlow { state.record }.collectLatest { delay(600); store.save(uri, it) } }
    val leave = {
        scope.launch { withContext(NonCancellable) { store.save(uri, state.record) }; onClose() }
        Unit
    }
    BackHandler(enabled = !isSaving) {
        when {
            page == EditPage.Parts && state.selected != null -> { state.selected = null; tools.use(PartTool.None) }
            else -> leave()
        }
    }
    val save = {
        isSaving = true
        scope.launch {
            store.save(uri, state.record)
            val isSaved = saveEditedCopy(context, uri, name, state.edits, export)
            isSaving = false
            Toast.makeText(context, if (isSaved) R.string.edit_saved else R.string.edit_failed, Toast.LENGTH_LONG).show()
        }
        Unit
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { },
                navigationIcon = { IconButton(leave, enabled = !isSaving) { Icon(Icons.Default.Close, stringResource(R.string.close)) } },
                actions = {
                    IconButton(state::undo, enabled = state.canUndo) { Icon(painterResource(R.drawable.ic_undo), stringResource(R.string.undo)) }
                    IconButton(state::redo, enabled = state.canRedo) { Icon(painterResource(R.drawable.ic_redo), stringResource(R.string.redo)) }
                    IconButton({ isSplit = !isSplit }) {
                        Icon(painterResource(R.drawable.ic_compare), stringResource(R.string.edit_side_by_side), tint = if (isSplit) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                    EditorMenu(state, store) { sheet = it }
                    Button(save, Modifier.padding(horizontal = 8.dp), enabled = !isSaving && photo != null && !state.edits.isUnchanged) { Text(stringResource(R.string.save)) }
                },
            )
        },
    ) { insets ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(insets)) {
            if (photo == null || isSaving) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
                return@BoxWithConstraints
            }
            val stage = @Composable { modifier: Modifier -> Stage(photo, state, store, zoom, tools, finder, page, isSplit, modifier) }
            val controls = @Composable { modifier: Modifier, height: Modifier ->
                Column(modifier) {
                    SecondaryScrollableTabRow(page.ordinal, edgePadding = 8.dp) {
                        EditPage.entries.forEach {
                            Tab(page == it, { page = it; tools.use(PartTool.None); if (it == EditPage.Shape) zoom.reset() }, text = { Text(stringResource(it.title)) })
                        }
                    }
                    Column(height.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp)) {
                        Page(page, photo, state, store, tools, finder) {
                            state.selected = null
                            page = EditPage.Parts
                            tools.use(PartTool.PickThing)
                        }
                    }
                }
            }
            if (maxWidth > maxHeight) Row {
                stage(Modifier.weight(1f).fillMaxHeight())
                controls(Modifier.width(360.dp).fillMaxHeight(), Modifier.weight(1f, false).fillMaxHeight())
            } else Column {
                stage(Modifier.weight(1f).fillMaxWidth())
                // A fixed height keeps the photo from jumping when the page changes.
                controls(Modifier.fillMaxWidth(), Modifier.height(268.dp))
            }
        }
    }

    when (sheet) {
        EditorSheet.History -> HistorySheet(state) { sheet = null }
        EditorSheet.Export -> ExportSheet(uri, name, { state.edits }, store) { sheet = null }
        EditorSheet.SavePreset -> NameDialog(R.string.preset_save, R.string.preset_name, { sheet = null }) { store.scoped(scope) { addPreset(it, state.edits) } }
        null -> Unit
    }
}

internal fun EditStore.scoped(scope: kotlinx.coroutines.CoroutineScope, block: suspend EditStore.() -> Unit) {
    scope.launch { block() }
}

@Composable
private fun EditorMenu(state: EditorState, store: EditStore, onSheet: (EditorSheet) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    val copied by store.copied.collectAsState()
    val context = LocalContext.current
    Box {
        IconButton({ isOpen = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.edit_more)) }
        DropdownMenu(isOpen, { isOpen = false }) {
            @Composable
            fun item(title: Int, enabled: Boolean = true, action: () -> Unit) =
                DropdownMenuItem({ Text(stringResource(title)) }, { isOpen = false; action() }, enabled = enabled)
            item(R.string.edit_export) { onSheet(EditorSheet.Export) }
            item(R.string.edit_history) { onSheet(EditorSheet.History) }
            HorizontalDivider()
            item(R.string.edit_copy, !state.edits.isUnchanged) {
                store.copy(state.edits)
                Toast.makeText(context, R.string.edit_copied, Toast.LENGTH_SHORT).show()
            }
            item(R.string.edit_paste, copied != null) { copied?.let { state.change(R.string.edit_paste, state.edits.withLookOf(it)) } }
            item(R.string.preset_save, !state.edits.lookOnly.isUnchanged) { onSheet(EditorSheet.SavePreset) }
            HorizontalDivider()
            state.versions.forEachIndexed { index, version ->
                DropdownMenuItem(
                    { Text(version.name.ifEmpty { stringResource(R.string.version_numbered, index + 1) }, color = if (index == state.version) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) },
                    { isOpen = false; state.open(index) },
                )
            }
            item(R.string.version_add) { state.addVersion("") }
            item(R.string.version_remove, state.versions.size > 1) { state.removeVersion() }
            HorizontalDivider()
            item(R.string.edit_reset, !state.edits.isUnchanged) { state.change(R.string.edit_reset, PhotoEdits()) }
        }
    }
}

/** Shows the edited picture, and on it what belongs to the page below. Holding a finger on it shows the original. */
@Composable
private fun Stage(
    photo: Editable, state: EditorState, store: EditStore, zoom: ZoomState, tools: PartTools, finder: PartFinder, page: EditPage, isSplit: Boolean, modifier: Modifier,
) {
    val luts = LocalContext.current.companion.cameras.luts
    var isComparing by remember { mutableStateOf(false) }
    val edits = state.edits
    // While cropping, everything around the frame stays visible.
    val wanted = if (page == EditPage.Shape) edits.copy(frame = null, crop = null) else edits
    val latest by rememberUpdatedState(wanted)
    val table by produceState<ColorTable?>(null, edits.lut) { value = edits.lut?.let { luts.table(it) } }
    // Keeps the edited picture while the developed RAW file replaces the first preview.
    var shown by remember { mutableStateOf(photo.picture) }
    LaunchedEffect(photo, table) {
        // A small picture follows the finger, and the sharp one comes as soon as it rests.
        snapshotFlow { latest }.collectLatest { now ->
            shown = withContext(Dispatchers.Default) { photo.with(now, table, isDraft = true) }
            delay(140)
            shown = withContext(Dispatchers.Default) { photo.with(now, table, isDraft = false) }
        }
    }
    val before by produceState(photo.picture, photo, wanted.shapeOnly, isComparing || isSplit) {
        if (isComparing || isSplit) value = withContext(Dispatchers.Default) { wanted.shapeOnly.applyTo(photo.picture) }
    }
    BoxWithConstraints(modifier.padding(6.dp)) {
        val main = @Composable { inner: Modifier ->
            Box(inner) {
                val overlay = if (page == EditPage.Parts) rememberOverlay(photo.picture, state, tools) else null
                val drag = when (page) {
                    EditPage.Parts -> tools.dragHandler(state, zoom, photo.picture)
                    EditPage.Shape -> rememberFrameDrag(state, zoom, photo.picture)
                    else -> null
                }
                val scope = rememberCoroutineScope()
                val context = LocalContext.current
                Zoomable(
                    if (isComparing) before else shown, zoom, Modifier.fillMaxSize(), if (isComparing) null else overlay, stringResource(R.string.edit_preview),
                    drag = drag, onHold = if (drag == null) ({ isComparing = it }) else null,
                ) { point ->
                    if (page == EditPage.Parts) scope.launch { tools.tap(context, point, state, zoom, photo.picture, finder) }
                }
                if (page == EditPage.Shape) FrameOverlay(state, zoom, photo.picture)
                if (page == EditPage.Parts) PartOverlay(state, zoom, tools, photo.picture)
                if (tools.isWorking) CircularProgressIndicator(Modifier.align(Alignment.Center))
                if (isComparing) Label(stringResource(R.string.edit_original), Modifier.align(Alignment.TopCenter))
            }
        }
        val original = @Composable { inner: Modifier ->
            Box(inner) {
                Zoomable(before, zoom, Modifier.fillMaxSize()) { }
                Label(stringResource(R.string.edit_original), Modifier.align(Alignment.TopStart))
            }
        }
        when {
            !isSplit || page == EditPage.Shape -> main(Modifier.fillMaxSize())
            // Upright photos fit side by side, wide ones above each other.
            shown.width > shown.height == maxWidth < maxHeight * 1.4f && shown.width > shown.height ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) { original(Modifier.weight(1f).fillMaxWidth()); main(Modifier.weight(1f).fillMaxWidth()) }
            else -> Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { original(Modifier.weight(1f).fillMaxHeight()); main(Modifier.weight(1f).fillMaxHeight()) }
        }
    }
}

@Composable
private fun Page(page: EditPage, photo: Editable, state: EditorState, store: EditStore, tools: PartTools, finder: PartFinder, onPickThing: () -> Unit) {
    val edits = state.edits
    fun change(title: Int, edits: PhotoEdits) = state.change(title, edits)
    when (page) {
        EditPage.Quick -> QuickPage(photo.picture, state, store, tools, finder, onPickThing)
        EditPage.Parts -> PartsPage(photo.picture, state, tools, finder)
        EditPage.Light -> {
            EditSlider(R.string.edit_exposure, edits.exposure) { change(R.string.edit_exposure, state.edits.copy(exposure = it)) }
            EditSlider(R.string.edit_contrast, edits.contrast) { change(R.string.edit_contrast, state.edits.copy(contrast = it)) }
            EditSlider(R.string.edit_highlights, edits.highlights) { change(R.string.edit_highlights, state.edits.copy(highlights = it)) }
            EditSlider(R.string.edit_shadows, edits.shadows) { change(R.string.edit_shadows, state.edits.copy(shadows = it)) }
            EditSlider(R.string.edit_whites, edits.whites) { change(R.string.edit_whites, state.edits.copy(whites = it)) }
            EditSlider(R.string.edit_blacks, edits.blacks) { change(R.string.edit_blacks, state.edits.copy(blacks = it)) }
        }
        EditPage.Color -> {
            EditSlider(R.string.edit_warmth, edits.warmth) { change(R.string.edit_warmth, state.edits.copy(warmth = it)) }
            EditSlider(R.string.edit_tint, edits.tint) { change(R.string.edit_tint, state.edits.copy(tint = it)) }
            EditSlider(R.string.edit_vibrance, edits.vibrance) { change(R.string.edit_vibrance, state.edits.copy(vibrance = it)) }
            EditSlider(R.string.edit_saturation, edits.saturation) { change(R.string.edit_saturation, state.edits.copy(saturation = it)) }
        }
        EditPage.Curves -> CurvePage(photo.picture, edits.curves) { change(R.string.edit_page_curves, state.edits.copy(curves = it)) }
        EditPage.Mixer -> MixerPage(edits.mixer) { change(R.string.edit_page_mixer, state.edits.copy(mixer = it)) }
        EditPage.Grade -> GradePage(edits.grade) { change(R.string.edit_page_grade, state.edits.copy(grade = it)) }
        EditPage.Effects -> {
            EditSlider(R.string.edit_clarity, edits.clarity) { change(R.string.edit_clarity, state.edits.copy(clarity = it)) }
            EditSlider(R.string.edit_dehaze, edits.dehaze) { change(R.string.edit_dehaze, state.edits.copy(dehaze = it)) }
            EditSlider(R.string.edit_vignette, edits.vignette) { change(R.string.edit_vignette, state.edits.copy(vignette = it)) }
            EditSlider(R.string.edit_grain, edits.grain, 0f..1f) { change(R.string.edit_grain, state.edits.copy(grain = it)) }
            LutPicker(edits) { change(R.string.edit_lut, it) }
        }
        EditPage.Detail -> {
            EditSlider(R.string.edit_sharpness, edits.sharpness, 0f..1f) { change(R.string.edit_sharpness, state.edits.copy(sharpness = it)) }
            EditSlider(R.string.edit_noise, edits.noise, 0f..1f) { change(R.string.edit_noise, state.edits.copy(noise = it)) }
            EditSlider(R.string.edit_color_noise, edits.colorNoise, 0f..1f) { change(R.string.edit_color_noise, state.edits.copy(colorNoise = it)) }
            EditSlider(R.string.edit_fringes, edits.fringes, 0f..1f) { change(R.string.edit_fringes, state.edits.copy(fringes = it)) }
            if (photo.deep != null) Quiet(stringResource(R.string.edit_deep))
            Quiet(stringResource(R.string.edit_detail_hint))
        }
        EditPage.Shape -> ShapePage(photo.picture, state)
    }
}

internal fun automaticFor(photo: Bitmap): PhotoEdits {
    // A small copy has the same brightness spread and is instant to read.
    val small = Bitmap.createScaledBitmap(photo, 128, 128, true)
    val pixels = IntArray(small.width * small.height)
    small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
    return PhotoEdits.automatic(pixels)
}

/** The angle that makes the photo look level, with turns and mirroring of [edits] worked in. */
internal fun levelOf(photo: Bitmap, edits: PhotoEdits): Float? {
    val upright = edits.shapeOnly.copy(angle = 0f, crop = null, frame = null).applyTo(photo)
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

/** Auto light and colour, and level if there is a clear horizon. What the user did to the shape stays. */
internal fun oneTap(photo: Bitmap, edits: PhotoEdits): PhotoEdits {
    val better = edits.withLookOf(automaticFor(photo))
    return if (edits.angle != 0f) better else levelOf(photo, edits)?.let { better.copy(angle = it) } ?: better
}
