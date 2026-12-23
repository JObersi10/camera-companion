package io.github.jobersi10.cameracompanion.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Size
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.jobersi10.cameracompanion.Inspection
import io.github.jobersi10.cameracompanion.InspectionOptions
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.Rating
import io.github.jobersi10.cameracompanion.SavedPhoto
import io.github.jobersi10.cameracompanion.exportJpeg
import io.github.jobersi10.cameracompanion.inspect
import io.github.jobersi10.cameracompanion.media.PhotoDecoder
import io.github.jobersi10.cameracompanion.media.PhotoDetails
import io.github.jobersi10.cameracompanion.media.readPhotoDetails
import io.github.jobersi10.cameracompanion.saveJpegCopy
import io.github.jobersi10.cameracompanion.saveJpegForEditing
import io.github.jobersi10.cameracompanion.saveJpegTo
import io.github.jobersi10.cameracompanion.saveOriginalTo
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [saved] is set for photos this app imported, which are the only ones it can delete. */
data class ViewerItem(val uri: Uri, val isVideo: Boolean = false, val saved: SavedPhoto? = null)

const val SCREEN_SIZE = 1600

@Composable
fun PhotoViewer(
    items: List<ViewerItem>,
    startIndex: Int = 0,
    onDelete: ((SavedPhoto) -> Unit)? = null,
    ratings: Map<String, Rating> = emptyMap(),
    onRate: ((Uri, Rating?) -> Unit)? = null,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(startIndex) { items.size }
    var showsControls by remember { mutableStateOf(true) }
    var showsDetails by remember { mutableStateOf(false) }
    var asksToDelete by remember { mutableStateOf(false) }
    var isEditing by remember { mutableStateOf(false) }
    var isInspecting by remember { mutableStateOf(false) }
    var isComparing by remember { mutableStateOf(false) }
    var other by remember { mutableStateOf<Int?>(null) }
    var options by remember { mutableStateOf(InspectionOptions()) }
    var result by remember { mutableStateOf<Inspection?>(null) }
    var turns by remember { mutableIntStateOf(0) }
    var isMirrored by remember { mutableStateOf(false) }
    val zoom = remember { ZoomState() }
    val current = items[pager.currentPage]
    LaunchedEffect(pager.settledPage) {
        zoom.reset()
        turns = 0
        isMirrored = false
        result = null
    }
    BackHandler(onBack = if (isComparing) ({ isComparing = false; other = null }) else onClose)

    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { } }) {
        val second = other?.let(items::getOrNull)
        if (isComparing && second != null) {
            ComparePage(current, second, zoom) { showsControls = !showsControls }
        } else HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoom.isZoomed && !isComparing, key = { items[it].uri.toString() }) { page ->
            val item = items[page]
            val isCurrent = page == pager.currentPage
            if (item.isVideo) VideoPage(item.uri)
            else PhotoPage(
                item.uri, load = { PhotoDecoder.decode(context, item.uri, it) }, isCurrent = isCurrent,
                zoom = if (isCurrent) zoom else remember { ZoomState() }, turns = if (isCurrent) turns else 0, isMirrored = isCurrent && isMirrored,
                options = if (isCurrent && isInspecting) options else InspectionOptions(), onInspected = { if (isCurrent) result = it },
                onTap = { showsControls = !showsControls },
            )
        }
        if (showsControls) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.5f)).statusBarsPadding().padding(4.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                IconButton(onClose) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back), tint = Color.White) }
                Box(Modifier.weight(1f))
                if (!current.isVideo) {
                    EditButton(current) { isEditing = true }
                }
                SaveButton(current)
                ShareButton(current)
                IconButton({ showsDetails = true }) {
                    Icon(Icons.Default.Info, stringResource(R.string.details), tint = Color.White)
                }
                if (current.saved != null && onDelete != null) {
                    IconButton({ asksToDelete = true }) {
                        Icon(Icons.Default.Delete, stringResource(R.string.delete), tint = Color.White)
                    }
                }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.5f)).navigationBarsPadding().padding(vertical = 6.dp),
                Arrangement.spacedBy(6.dp),
            ) {
                if (isInspecting && !current.isVideo) InspectionPanel(options, result) { options = it }
                if (isComparing && other == null) Text(
                    stringResource(R.string.compare_pick), Modifier.align(Alignment.CenterHorizontally), color = Color.White, style = MaterialTheme.typography.labelLarge,
                )
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onRate != null) RatingButtons(ratings[current.uri.toString()]) { onRate(current.uri, it) }
                    if (!current.isVideo) {
                        Tool(R.drawable.ic_inspect, R.string.inspect, isInspecting) { isInspecting = !isInspecting }
                        if (items.count { !it.isVideo } > 1) Tool(R.drawable.ic_compare, R.string.compare, isComparing) {
                            isComparing = !isComparing
                            other = null
                        }
                        Tool(R.drawable.ic_rotate, R.string.view_turn) { turns = (turns + 1) % 4; zoom.reset() }
                        Tool(R.drawable.ic_mirror, R.string.view_mirror, isMirrored) { isMirrored = !isMirrored }
                        listOf(R.string.zoom_fit to { 1f }, R.string.zoom_fill to { zoom.fillScale }, R.string.zoom_actual to { zoom.actualScale }).forEach { (title, scale) ->
                            QuietButton({ scope.launch { zoom.animateTo(scale()) } }, Modifier.padding(horizontal = 3.dp)) { Text(stringResource(title)) }
                        }
                        if (zoom.pixelScale > 0) Text(
                            "${(zoom.pixelScale * 100).roundToInt()} %", Modifier.padding(horizontal = 8.dp), color = Color.White, style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                if (items.size > 1) Filmstrip(items, pager.currentPage, other) { index ->
                    if (isComparing) other = index.takeIf { it != pager.currentPage && !items[it].isVideo }
                    else scope.launch { pager.scrollToPage(index) }
                }
            }
        }
    }

    if (isEditing) PhotoEditor(current.uri, current.saved?.name) { isEditing = false }
    if (showsDetails) FactsSheet(current.uri, current.saved?.name) { showsDetails = false }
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

@Composable
private fun Tool(icon: Int, title: Int, isOn: Boolean = false, onClick: () -> Unit) = IconButton(onClick) {
    Icon(painterResource(icon), stringResource(title), tint = if (isOn) MaterialTheme.colorScheme.primary else Color.White)
}

/** Tapping the same one again takes the rating back. */
@Composable
private fun RatingButtons(rating: Rating?, onRate: (Rating?) -> Unit) {
    val isFavourite = rating == Rating.Favourite
    IconButton({ onRate(Rating.Favourite.takeUnless { isFavourite }) }) {
        Icon(
            painterResource(if (isFavourite) R.drawable.ic_heart_full else R.drawable.ic_heart),
            stringResource(if (isFavourite) R.string.favourite_remove else R.string.favourite), tint = if (isFavourite) FavouriteRed else Color.White,
        )
    }
    val isRejected = rating == Rating.Rejected
    IconButton({ onRate(Rating.Rejected.takeUnless { isRejected }) }) {
        Icon(
            painterResource(R.drawable.ic_reject), stringResource(if (isRejected) R.string.reject_undo else R.string.reject),
            tint = if (isRejected) RejectedOrange else Color.White,
        )
    }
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

/** One zoomable picture. [load] gets the wanted length of the longer side. */
@Composable
fun PhotoPage(
    key: Any,
    load: suspend (maxSize: Int) -> Bitmap?,
    isCurrent: Boolean,
    zoom: ZoomState,
    unreadable: Int = R.string.photo_unreadable,
    turns: Int = 0,
    isMirrored: Boolean = false,
    options: InspectionOptions = InspectionOptions(),
    onInspected: (Inspection?) -> Unit = { },
    onTap: () -> Unit,
) {
    var needsFullSize by remember { mutableStateOf(false) }
    // A screen-sized version appears first. The original replaces it once the user zooms in or picks colours.
    val original by produceState<Picture>(Picture.Loading, key, needsFullSize) {
        val bitmap = load(if (needsFullSize) PhotoDecoder.FULL_SIZE else SCREEN_SIZE)
        if (bitmap != null) value = Picture.Ready(bitmap)
        else if (value !is Picture.Ready) value = Picture.Unreadable
    }
    LaunchedEffect(zoom.isZoomed, options.sampling) { if (isCurrent && (zoom.isZoomed || options.sampling)) needsFullSize = true }
    LaunchedEffect(isCurrent) { if (!isCurrent) needsFullSize = false }
    var sampled by remember(key, turns, isMirrored) { mutableStateOf<Offset?>(null) }

    Box(Modifier.fillMaxSize(), Alignment.Center) {
        when (val state = original) {
            Picture.Loading -> CircularProgressIndicator(color = Color.White)
            Picture.Unreadable -> Text(stringResource(unreadable), color = Color.White)
            is Picture.Ready -> {
                val shown = remember(state.bitmap, turns, isMirrored) { state.bitmap.viewed(turns, isMirrored) }
                LaunchedEffect(shown) { if (isCurrent) zoom.pixelsAcross = shown.width.toFloat() }
                val inspected by produceState<Inspection?>(null, shown, options) {
                    value = if (!options.needsPixels) null else withContext(Dispatchers.Default) { inspect(shown.forInspection(), options) }
                    onInspected(value)
                }
                Zoomable(shown, zoom, Modifier.fillMaxSize(), inspected?.marks) { point ->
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
private fun VideoPage(uri: Uri) {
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
        FilledIconButton({ context.play(uri) }, Modifier.size(72.dp)) {
            Icon(Icons.Default.PlayArrow, stringResource(R.string.play), Modifier.size(40.dp))
        }
    }
}

/** Photos from the camera are already on the phone, so for those saving means another format or place. */
@Composable
private fun SaveButton(item: ViewerItem) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isMenuOpen by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    val type = remember(item) { item.saved?.mimeType ?: context.contentResolver.getType(item.uri) ?: "application/octet-stream" }
    val name = item.saved?.name ?: "photo"

    fun save(done: Int, write: suspend () -> Boolean) {
        isSaving = true
        scope.launch {
            val isSaved = write()
            isSaving = false
            Toast.makeText(context, if (isSaved) done else R.string.edit_failed, Toast.LENGTH_LONG).show()
        }
    }
    val jpegPicker = rememberLauncherForActivityResult(CreateDocument("image/jpeg")) { target ->
        if (target != null) save(R.string.saved_there) { saveJpegTo(context, item.uri, target) }
    }
    val originalPicker = rememberLauncherForActivityResult(CreateDocument(type)) { target ->
        if (target != null) save(R.string.saved_there) { saveOriginalTo(context, item.uri, target) }
    }
    Box {
        IconButton({ isMenuOpen = true }, enabled = !isSaving) {
            if (isSaving) CircularProgressIndicator(Modifier.size(24.dp))
            else Icon(painterResource(R.drawable.ic_save), stringResource(R.string.save), tint = Color.White)
        }
        DropdownMenu(isMenuOpen, { isMenuOpen = false }) {
            if (!item.isVideo && !(item.saved != null && type == "image/jpeg")) {
                DropdownMenuItem({ Text(stringResource(R.string.save_jpeg)) }, {
                    isMenuOpen = false
                    save(R.string.saved_gallery) { saveJpegCopy(context, item.uri, item.saved?.name) }
                })
            }
            if (!item.isVideo) {
                DropdownMenuItem({ Text(stringResource(R.string.save_jpeg_as)) }, {
                    isMenuOpen = false
                    jpegPicker.launch(name.substringBeforeLast('.') + ".jpg")
                })
            }
            DropdownMenuItem({ Text(stringResource(R.string.save_original_as)) }, {
                isMenuOpen = false
                originalPicker.launch(name)
            })
        }
    }
}

private const val SAMSUNG_GALLERY = "com.sec.android.gallery3d"

/** Samsung's editor cannot be opened directly, but its gallery can, one tap away from auto adjust. */
@Composable
private fun EditButton(item: ViewerItem, onEditHere: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isMenuOpen by remember { mutableStateOf(false) }
    var isPreparing by remember { mutableStateOf(false) }
    val hasSamsungGallery = remember { context.packageManager.getLaunchIntentForPackage(SAMSUNG_GALLERY) != null }

    fun editElsewhere(createIntent: (Uri) -> Intent, hint: Int?) {
        isMenuOpen = false
        isPreparing = true
        scope.launch {
            // An imported JPEG can be handed over as it is. Everything else needs a copy that others can read.
            val photo = if (item.saved?.mimeType == "image/jpeg") item.uri
            else saveJpegForEditing(context, item.uri, item.saved?.name)
            isPreparing = false
            if (photo == null) {
                Toast.makeText(context, R.string.share_jpeg_failed, Toast.LENGTH_LONG).show()
                return@launch
            }
            val access = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            try {
                context.startActivity(createIntent(photo).addFlags(access))
                if (hint != null) Toast.makeText(context, hint, Toast.LENGTH_LONG).show()
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, R.string.no_app, Toast.LENGTH_LONG).show()
            }
        }
    }

    Box {
        QuietButton({ isMenuOpen = true }, enabled = !isPreparing) {
            if (isPreparing) CircularProgressIndicator(Modifier.size(24.dp))
            else Text(stringResource(R.string.edit))
        }
        DropdownMenu(isMenuOpen, { isMenuOpen = false }) {
            DropdownMenuItem({ Text(stringResource(R.string.edit_here)) }, {
                isMenuOpen = false
                onEditHere()
            })
            if (hasSamsungGallery) {
                DropdownMenuItem({ Text(stringResource(R.string.edit_samsung)) }, {
                    editElsewhere(
                        { Intent(Intent.ACTION_VIEW).setDataAndType(it, "image/jpeg").setPackage(SAMSUNG_GALLERY) },
                        R.string.edit_samsung_hint,
                    )
                })
            }
            DropdownMenuItem({ Text(stringResource(R.string.edit_other)) }, {
                editElsewhere({ Intent.createChooser(Intent(Intent.ACTION_EDIT).setDataAndType(it, "image/jpeg")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION), null) }, null)
            })
        }
    }
}

/** Most apps cannot open Sony's HIF and RAW files, so those can also be shared as JPEG. */
@Composable
private fun ShareButton(item: ViewerItem) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isMenuOpen by remember { mutableStateOf(false) }
    var isConverting by remember { mutableStateOf(false) }
    val type = remember(item) { item.saved?.mimeType ?: context.contentResolver.getType(item.uri) ?: "image/*" }

    Box {
        IconButton({ if (type in WIDELY_SUPPORTED) context.share(item.uri, type) else isMenuOpen = true }, enabled = !isConverting) {
            if (isConverting) CircularProgressIndicator(Modifier.size(24.dp))
            else Icon(Icons.Default.Share, stringResource(R.string.share), tint = Color.White)
        }
        DropdownMenu(isMenuOpen, { isMenuOpen = false }) {
            DropdownMenuItem({ Text(stringResource(R.string.share_jpeg)) }, {
                isMenuOpen = false
                isConverting = true
                scope.launch {
                    val jpeg = exportJpeg(context, item.uri, item.saved?.name)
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

private fun Context.play(uri: Uri) {
    val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        startActivity(view)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.no_app, Toast.LENGTH_LONG).show()
    }
}
