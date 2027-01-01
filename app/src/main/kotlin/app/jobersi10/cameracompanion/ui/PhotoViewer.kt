package app.jobersi10.cameracompanion.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Size
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.jobersi10.cameracompanion.ColorTable
import app.jobersi10.cameracompanion.CompanionApplication
import app.jobersi10.cameracompanion.Inspection
import app.jobersi10.cameracompanion.InspectionOptions
import app.jobersi10.cameracompanion.PhotoEdits
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.Rating
import app.jobersi10.cameracompanion.SavedPhoto
import app.jobersi10.cameracompanion.exportCopy
import app.jobersi10.cameracompanion.inspect
import app.jobersi10.cameracompanion.media.PhotoDecoder
import app.jobersi10.cameracompanion.media.PhotoDetails
import app.jobersi10.cameracompanion.media.readPhotoDetails
import app.jobersi10.cameracompanion.saveCopyTo
import app.jobersi10.cameracompanion.saveJpegCopy
import app.jobersi10.cameracompanion.saveJpegForEditing
import app.jobersi10.cameracompanion.saveOriginalTo
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [saved] is set for photos this app imported, which are the only ones it can delete. */
data class ViewerItem(val uri: Uri, val isVideo: Boolean = false, val saved: SavedPhoto? = null)

/** Photos from other folders and apps have a name too, which their copies should keep. */
@Composable
private fun nameOf(item: ViewerItem): String? {
    val context = LocalContext.current
    return remember(item) {
        item.saved?.name ?: try {
            context.contentResolver.query(item.uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (_: RuntimeException) {
            // Whoever shared the photo does not say.
            null
        }
    }
}

const val SCREEN_SIZE = 1600

@Composable
fun PhotoViewer(
    items: List<ViewerItem>,
    startIndex: Int = 0,
    onDelete: ((SavedPhoto) -> Unit)? = null,
    ratings: Map<String, Rating> = emptyMap(),
    onRate: ((Uri, Rating?) -> Unit)? = null,
    /** The sharpest of a stack. They are found a moment after it was opened. */
    stars: Set<Uri> = emptySet(),
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(startIndex) { items.size }
    var showsControls by remember { mutableStateOf(true) }
    var showsDetails by remember { mutableStateOf(false) }
    var asksToDelete by remember { mutableStateOf(false) }
    // Saveable, so that turning the phone or a short visit to another app changes nothing.
    var isEditing by rememberSaveable { mutableStateOf(false) }
    var playing by remember { mutableStateOf<ViewerItem?>(null) }
    var isInspecting by remember { mutableStateOf(false) }
    var isComparing by remember { mutableStateOf(false) }
    var other by remember { mutableStateOf<Int?>(null) }
    var options by remember { mutableStateOf(InspectionOptions()) }
    var result by remember { mutableStateOf<Inspection?>(null) }
    val zoom = remember { ZoomState() }
    // Goes up when the editor closes, so that the page looks for new edits.
    var editRound by remember { mutableIntStateOf(0) }
    val current = items[pager.currentPage]
    val currentName = nameOf(current)
    LaunchedEffect(pager.settledPage) {
        zoom.reset()
        result = null
    }
    var hasSwiped by remember { mutableStateOf(false) }
    LaunchedEffect(pager) { pager.interactionSource.interactions.collect { hasSwiped = true } }
    LaunchedEffect(startIndex, stars) { if (stars.isNotEmpty() && !hasSwiped && startIndex in items.indices) pager.scrollToPage(startIndex) }
    BackHandler(onBack = if (isComparing) ({ isComparing = false; other = null }) else onClose)

    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { } }) {
        val second = other?.let(items::getOrNull)
        if (isComparing && second != null) {
            ComparePage(current, second, zoom) { showsControls = !showsControls }
        } else HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoom.isZoomed && !isComparing, key = { items[it].uri.toString() }) { page ->
            val item = items[page]
            val isCurrent = page == pager.currentPage
            if (item.isVideo) VideoPage(item.uri) { playing = item }
            else PhotoPage(
                item.uri, load = { PhotoDecoder.decode(context, item.uri, it) }, isCurrent = isCurrent, editsOf = { savedEdits(context, item.uri) }, editRound = editRound,
                zoom = if (isCurrent) zoom else remember { ZoomState() },
                options = if (isCurrent && isInspecting) options else InspectionOptions(), onInspected = { if (isCurrent) result = it },
                onTap = { showsControls = !showsControls },
            )
        }
        if (showsControls) {
            Row(Modifier.fillMaxWidth().background(Shade).statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back), tint = Color.White) }
                Text(currentName.orEmpty(), Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                if (current.uri in stars) Icon(painterResource(R.drawable.ic_star), stringResource(R.string.sharpest), tint = StarYellow)
                IconButton({ showsDetails = true }) { Icon(Icons.Default.Info, stringResource(R.string.details), tint = Color.White) }
                ViewerMenu(
                    current, isInspecting, isRejected = ratings[current.uri.toString()] == Rating.Rejected, onInspect = { isInspecting = !isInspecting },
                    onCompare = { isComparing = true; other = null }.takeIf { items.count { !it.isVideo } > 1 && !current.isVideo },
                    onReject = onRate?.let { rate -> { rate(current.uri, Rating.Rejected.takeUnless { ratings[current.uri.toString()] == it }) } },
                )
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Shade).navigationBarsPadding().padding(vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                if (isInspecting && !current.isVideo) InspectionPanel(options, result) { options = it }
                if (isComparing) {
                    if (other == null) Text(
                        stringResource(R.string.compare_pick), Modifier.align(Alignment.CenterHorizontally), color = Color.White, style = MaterialTheme.typography.labelLarge,
                    )
                    Filmstrip(items, pager.currentPage, other) { index -> other = index.takeIf { it != pager.currentPage && !items[it].isVideo } }
                } else Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
                    if (onRate != null) {
                        val isFavourite = ratings[current.uri.toString()] == Rating.Favourite
                        Tool(if (isFavourite) R.drawable.ic_heart_full else R.drawable.ic_heart, R.string.favourite, if (isFavourite) FavouriteRed else Color.White) { onRate(current.uri, Rating.Favourite.takeUnless { isFavourite }) }
                    }
                    if (!current.isVideo) Tool(R.drawable.ic_look, R.string.edit) { isEditing = true }
                    ShareButton(current)
                    if (current.saved != null && onDelete != null) Tool(R.drawable.ic_delete, R.string.delete) { asksToDelete = true }
                }
            }
        }
    }

    playing?.let { video -> VideoPlayer(video.uri, video.saved?.name, items.filter { it.isVideo && it.uri != video.uri }) { playing = null } }
    if (isEditing) PhotoEditor(current.uri, currentName) {
        isEditing = false
        editRound++
    }
    if (showsDetails) FactsSheet(current.uri, currentName) { showsDetails = false }
    if (asksToDelete) {
        AlertDialog(
            onDismissRequest = { asksToDelete = false },
            title = { Text(stringResource(R.string.delete_question)) },
            text = { Text(stringResource(R.string.delete_body)) },
            confirmButton = {
                QuietButton({
                    asksToDelete = false
                    current.saved?.let { onDelete?.invoke(it) }
                    onClose()
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { QuietButton({ asksToDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private val Shade = Color.Black.copy(alpha = 0.5f)

@Composable
private fun Tool(icon: Int, title: Int, color: Color = Color.White, enabled: Boolean = true, onClick: () -> Unit) = Column(
    Modifier.clip(MaterialTheme.shapes.small).clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
) {
    Icon(painterResource(icon), null, Modifier.size(24.dp), tint = color)
    Text(stringResource(title), color = Color.White, style = MaterialTheme.typography.labelMedium)
}

val FavouriteRed = Color(0xffff5a6e)
val RejectedOrange = Color(0xffffa726)

/** Two photos that show the same part at the same size, so that sharpness can be compared. */
@Composable
private fun ComparePage(first: ViewerItem, second: ViewerItem, zoom: ZoomState, onTap: () -> Unit) {
    val context = LocalContext.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val pages = @Composable { modifier: Modifier ->
            listOf(first, second).forEach { item ->
                Box(modifier) {
                    val picture by produceState<Bitmap?>(null, item.uri, zoom.isZoomed) {
                        value = PhotoDecoder.decode(context, item.uri, if (zoom.isZoomed) PhotoDecoder.FULL_SIZE else SCREEN_SIZE) ?: value
                    }
                    picture?.let {
                        LaunchedEffect(it) { zoom.pixelsAcross = maxOf(zoom.pixelsAcross, it.width.toFloat()) }
                        Zoomable(it, zoom, Modifier.fillMaxSize(), onTap = { onTap() })
                    } ?: CircularProgressIndicator(Modifier.align(Alignment.Center), Color.White)
                    item.saved?.let { saved -> Label(saved.name, Modifier.align(Alignment.TopStart).padding(top = 72.dp)) }
                }
            }
        }
        if (maxWidth > maxHeight) Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { pages(Modifier.weight(1f).fillMaxHeight()) }
        else Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { pages(Modifier.weight(1f).fillMaxWidth()) }
    }
}

private sealed interface Picture {
    data object Loading : Picture
    data object Unreadable : Picture
    data class Ready(val bitmap: Bitmap) : Picture
}

/** How the user edited this photo, or null if they did not. */
private suspend fun savedEdits(context: Context, uri: Uri): Pair<PhotoEdits, ColorTable?>? {
    val cameras = (context.applicationContext as CompanionApplication).cameras
    // The editor writes a moment after it closes.
    delay(150)
    val edits = cameras.edits.record(uri)?.let { it.versions[it.current].edits }?.takeUnless { it.isUnchanged } ?: return null
    return edits to edits.lut?.let { cameras.luts.table(it) }
}

/** One zoomable picture. [load] gets the wanted length of the longer side. With [editsOf], it is shown the way it was edited, and as it was while a finger rests on it. */
@Composable
fun PhotoPage(
    key: Any,
    load: suspend (maxSize: Int) -> Bitmap?,
    isCurrent: Boolean,
    zoom: ZoomState,
    unreadable: Int = R.string.photo_unreadable,
    options: InspectionOptions = InspectionOptions(),
    onInspected: (Inspection?) -> Unit = { },
    editsOf: (suspend () -> Pair<PhotoEdits, ColorTable?>?)? = null,
    editRound: Int = 0,
    onTap: () -> Unit,
) {
    var showsBefore by remember(key) { mutableStateOf(false) }
    var needsFullSize by remember { mutableStateOf(false) }
    // A screen-sized version appears first. The original replaces it once the user zooms in or picks colours.
    val original by produceState<Picture>(Picture.Loading, key, needsFullSize) {
        val bitmap = load(if (needsFullSize) PhotoDecoder.FULL_SIZE else SCREEN_SIZE)
        if (bitmap != null) value = Picture.Ready(bitmap)
        else if (value !is Picture.Ready) value = Picture.Unreadable
    }
    LaunchedEffect(zoom.isZoomed, options.sampling) { if (isCurrent && (zoom.isZoomed || options.sampling)) needsFullSize = true }
    LaunchedEffect(isCurrent) { if (!isCurrent) needsFullSize = false }
    var sampled by remember(key) { mutableStateOf<Offset?>(null) }

    Box(Modifier.fillMaxSize(), Alignment.Center) {
        when (val state = original) {
            Picture.Loading -> CircularProgressIndicator(color = Color.White)
            Picture.Unreadable -> Text(stringResource(unreadable), color = Color.White)
            is Picture.Ready -> {
                val source = state.bitmap
                val edited by produceState<Pair<Bitmap, Bitmap>?>(null, key, source, editRound) {
                    val (edits, table) = editsOf?.invoke() ?: return@produceState run { value = null }
                    value = withContext(Dispatchers.Default) {
                        try {
                            // Before and after have the same shape, so that nothing jumps.
                            edits.shapeOnly.applyTo(source) to edits.applyTo(source, table)
                        } catch (_: OutOfMemoryError) {
                            null
                        }
                    }
                }
                val shown = edited?.let { (before, after) -> if (showsBefore) before else after } ?: source
                LaunchedEffect(shown) { if (isCurrent) zoom.pixelsAcross = shown.width.toFloat() }
                val inspected by produceState<Inspection?>(null, shown, options) {
                    value = if (!options.needsPixels) null else withContext(Dispatchers.Default) { inspect(shown.forInspection(), options) }
                    onInspected(value)
                }
                if (edited != null) Label(stringResource(if (showsBefore) R.string.edited_before else R.string.edited), Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 60.dp).zIndex(1f))
                Zoomable(shown, zoom, Modifier.fillMaxSize(), inspected?.marks, onHold = if (edited != null) ({ showsBefore = it }) else null) { point ->
                    if (options.sampling) sampled = zoom.placeInPhoto(point) else onTap()
                }
                val place = sampled
                if (options.sampling && place != null) Loupe(shown, place, zoom.placeOnScreen(place))
            }
        }
    }
}

/** Large enough to find lost detail, small enough to be quick. */
private fun Bitmap.forInspection(): Bitmap {
    val largest = maxOf(width, height)
    return if (largest <= INSPECTION_SIZE) this
    else Bitmap.createScaledBitmap(this, width * INSPECTION_SIZE / largest, height * INSPECTION_SIZE / largest, true)
}

private const val INSPECTION_SIZE = 2400

@Composable
private fun VideoPage(uri: Uri, onPlay: () -> Unit) {
    val context = LocalContext.current
    val preview by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            try {
                context.contentResolver.loadThumbnail(uri, Size(1280, 1280), null)
            } catch (_: IOException) {
                null
            }
        }
    }
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        preview?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        FilledIconButton(onPlay, Modifier.size(72.dp)) {
            Icon(Icons.Default.PlayArrow, stringResource(R.string.play), Modifier.size(40.dp))
        }
    }
}

private const val SAMSUNG_GALLERY = "com.sec.android.gallery3d"

/** Everything that is needed now and then. */
@Composable
private fun ViewerMenu(item: ViewerItem, isInspecting: Boolean, isRejected: Boolean, onInspect: () -> Unit, onCompare: (() -> Unit)?, onReject: (() -> Unit)?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isMenuOpen by remember { mutableStateOf(false) }
    var isWorking by remember { mutableStateOf(false) }
    var areNotesOpen by remember { mutableStateOf(false) }
    val type = remember(item) { item.saved?.mimeType ?: context.contentResolver.getType(item.uri) ?: "application/octet-stream" }
    val knownName = nameOf(item)
    val name = knownName ?: "photo"
    // Samsung's editor cannot be opened directly, but its gallery can, one tap away from it.
    val hasSamsungGallery = remember { context.packageManager.getLaunchIntentForPackage(SAMSUNG_GALLERY) != null }

    fun save(done: Int, write: suspend () -> Boolean) {
        isWorking = true
        scope.launch {
            val isSaved = write()
            isWorking = false
            Toast.makeText(context, if (isSaved) done else R.string.edit_failed, Toast.LENGTH_LONG).show()
        }
    }
    fun editElsewhere(hint: Int?, createIntent: (Uri) -> Intent) {
        isWorking = true
        scope.launch {
            // An imported JPEG can be handed over as it is. Everything else needs a copy that others can read.
            val photo = if (item.saved?.mimeType == "image/jpeg" && item.saved.isInGallery) item.uri else saveJpegForEditing(context, item.uri, knownName)
            isWorking = false
            if (photo == null) {
                Toast.makeText(context, R.string.share_jpeg_failed, Toast.LENGTH_LONG).show()
                return@launch
            }
            try {
                context.startActivity(createIntent(photo).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
                if (hint != null) Toast.makeText(context, hint, Toast.LENGTH_LONG).show()
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, R.string.no_app, Toast.LENGTH_LONG).show()
            }
        }
    }
    val jpegPicker = rememberLauncherForActivityResult(CreateDocument("image/jpeg")) { target ->
        if (target != null) save(R.string.saved_there) { saveCopyTo(context, item.uri, target) }
    }
    val originalPicker = rememberLauncherForActivityResult(CreateDocument(type)) { target ->
        if (target != null) save(R.string.saved_there) { saveOriginalTo(context, item.uri, target) }
    }
    if (areNotesOpen) NotesSheet(item.uri, knownName, type) { areNotesOpen = false }
    Box {
        IconButton({ isMenuOpen = true }, enabled = !isWorking) {
            if (isWorking) CircularProgressIndicator(Modifier.size(24.dp)) else Icon(Icons.Default.MoreVert, stringResource(R.string.view_more), tint = Color.White)
        }
        DropdownMenu(isMenuOpen, { isMenuOpen = false }) {
            @Composable
            fun entry(title: Int, action: () -> Unit) = DropdownMenuItem({ Text(stringResource(title)) }, { isMenuOpen = false; action() })
            if (!item.isVideo) entry(if (isInspecting) R.string.inspect_end else R.string.inspect, onInspect)
            onCompare?.let { entry(R.string.compare, it) }
            if (!item.isVideo) entry(R.string.notes) { areNotesOpen = true }
            onReject?.let { entry(if (isRejected) R.string.reject_undo else R.string.reject, it) }
            HorizontalDivider()
            if (!item.isVideo && !(item.saved?.isInGallery == true && type == "image/jpeg")) entry(R.string.save_jpeg) { save(R.string.saved_gallery) { saveJpegCopy(context, item.uri, knownName) } }
            if (!item.isVideo) entry(R.string.save_jpeg_as) { jpegPicker.launch(name.substringBeforeLast('.') + ".jpg") }
            entry(R.string.save_original_as) { originalPicker.launch(name) }
            if (!item.isVideo) {
                HorizontalDivider()
                if (hasSamsungGallery) entry(R.string.edit_samsung) { editElsewhere(R.string.edit_samsung_hint) { Intent(Intent.ACTION_VIEW).setDataAndType(it, "image/jpeg").setPackage(SAMSUNG_GALLERY) } }
                entry(R.string.edit_other) {
                    editElsewhere(null) {
                        Intent.createChooser(Intent(Intent.ACTION_EDIT).setDataAndType(it, "image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION), null)
                    }
                }
            }
        }
    }
}

/** Most apps cannot open Sony's HIF and RAW files, so those can also be shared as JPEG. */
@Composable
private fun ShareButton(item: ViewerItem) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val name = nameOf(item)
    var isMenuOpen by remember { mutableStateOf(false) }
    var isConverting by remember { mutableStateOf(false) }
    val type = remember(item) { item.saved?.mimeType ?: context.contentResolver.getType(item.uri) ?: "image/*" }

    Box {
        Tool(R.drawable.ic_share, R.string.share, enabled = !isConverting) { if (type in WIDELY_SUPPORTED) context.share(item.uri, type) else isMenuOpen = true }
        if (isConverting) CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp))
        DropdownMenu(isMenuOpen, { isMenuOpen = false }) {
            DropdownMenuItem({ Text(stringResource(R.string.share_jpeg)) }, {
                isMenuOpen = false
                isConverting = true
                scope.launch {
                    val jpeg = exportCopy(context, item.uri, name)
                    isConverting = false
                    if (jpeg != null) context.share(jpeg, "image/jpeg")
                    else Toast.makeText(context, R.string.share_jpeg_failed, Toast.LENGTH_LONG).show()
                }
            })
            DropdownMenuItem({ Text(stringResource(R.string.share_original)) }, {
                isMenuOpen = false
                context.share(item.uri, type)
            })
        }
    }
}

private val WIDELY_SUPPORTED = setOf("image/jpeg", "image/png", "image/webp", "video/mp4")

private fun Context.share(uri: Uri, type: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType(type)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    startActivity(Intent.createChooser(send, null))
}
