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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.SavedPhoto
import io.github.jobersi10.cameracompanion.exportJpeg
import io.github.jobersi10.cameracompanion.media.PhotoDecoder
import io.github.jobersi10.cameracompanion.media.PhotoDetails
import io.github.jobersi10.cameracompanion.media.readPhotoDetails
import io.github.jobersi10.cameracompanion.saveJpegCopy
import io.github.jobersi10.cameracompanion.saveJpegForEditing
import io.github.jobersi10.cameracompanion.saveJpegTo
import io.github.jobersi10.cameracompanion.saveOriginalTo
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [saved] is set for photos this app imported, which are the only ones it can delete. */
data class ViewerItem(val uri: Uri, val isVideo: Boolean = false, val saved: SavedPhoto? = null)

const val SCREEN_SIZE = 1600
private const val MAX_ZOOM = 8f

@Composable
fun PhotoViewer(
    items: List<ViewerItem>,
    startIndex: Int = 0,
    onDelete: ((SavedPhoto) -> Unit)? = null,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val pager = rememberPagerState(startIndex) { items.size }
    var showsControls by remember { mutableStateOf(true) }
    var isZoomed by remember { mutableStateOf(false) }
    var showsDetails by remember { mutableStateOf(false) }
    var asksToDelete by remember { mutableStateOf(false) }
    var isEditing by remember { mutableStateOf(false) }
    val current = items[pager.currentPage]
    BackHandler(onBack = onClose)

    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { } }) {
        HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !isZoomed, key = { items[it].uri.toString() }) { page ->
            val item = items[page]
            if (item.isVideo) {
                VideoPage(item.uri)
            } else {
                PhotoPage(
                    item.uri, load = { PhotoDecoder.decode(context, item.uri, it) }, isCurrent = page == pager.settledPage,
                    onTap = { showsControls = !showsControls },
                    onZoomChange = { if (page == pager.currentPage) isZoomed = it },
                )
            }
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
                if (!current.isVideo) {
                    IconButton({ showsDetails = true }) {
                        Icon(Icons.Default.Info, stringResource(R.string.details), tint = Color.White)
                    }
                }
                if (current.saved != null && onDelete != null) {
                    IconButton({ asksToDelete = true }) {
                        Icon(Icons.Default.Delete, stringResource(R.string.delete), tint = Color.White)
                    }
                }
            }
        }
    }

    if (isEditing) PhotoEditor(current.uri, current.saved?.name) { isEditing = false }
    if (showsDetails) DetailsSheet(current) { showsDetails = false }
    if (asksToDelete) {
        AlertDialog(
            onDismissRequest = { asksToDelete = false },
            title = { Text(stringResource(R.string.delete_question)) },
            text = { Text(stringResource(R.string.delete_body)) },
            confirmButton = {
                TextButton({
                    asksToDelete = false
                    current.saved?.let { onDelete?.invoke(it) }
                    onClose()
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton({ asksToDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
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
    unreadable: Int = R.string.photo_unreadable,
    onTap: () -> Unit,
    onZoomChange: (Boolean) -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val isZoomed = scale > 1.01f
    var needsFullSize by remember { mutableStateOf(false) }

    // A screen-sized version appears first. The original replaces it once the user zooms in.
    val picture by produceState<Picture>(Picture.Loading, key, needsFullSize) {
        val bitmap = load(if (needsFullSize) PhotoDecoder.FULL_SIZE else SCREEN_SIZE)
        if (bitmap != null) value = Picture.Ready(bitmap)
        else if (value !is Picture.Ready) value = Picture.Unreadable
    }
    LaunchedEffect(isZoomed) {
        if (isZoomed) needsFullSize = true
        onZoomChange(isZoomed)
    }
    LaunchedEffect(isCurrent) {
        if (!isCurrent) {
            scale = 1f
            offset = Offset.Zero
            needsFullSize = false
        }
    }

    fun zoom(size: IntSize, center: Offset, factor: Float, pan: Offset) {
        val newScale = (scale * factor).coerceIn(1f, MAX_ZOOM)
        val fromMiddle = center - Offset(size.width / 2f, size.height / 2f)
        val moved = (offset - fromMiddle) * (newScale / scale) + fromMiddle + pan
        val limitX = size.width * (newScale - 1) / 2
        val limitY = size.height * (newScale - 1) / 2
        scale = newScale
        offset = Offset(moved.x.coerceIn(-limitX, limitX), moved.y.coerceIn(-limitY, limitY))
    }

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { zoom(size, it, if (scale > 1.01f) 1f / scale else 3f, Offset.Zero) },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        // One finger on an unzoomed photo belongs to the pager.
                        if (scale > 1.01f || event.changes.count { it.pressed } > 1) {
                            val factor = event.calculateZoom()
                            val pan = event.calculatePan()
                            if (factor != 1f || pan != Offset.Zero) {
                                zoom(size, event.calculateCentroid(), factor, pan)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        Alignment.Center,
    ) {
        when (val state = picture) {
            Picture.Loading -> CircularProgressIndicator(color = Color.White)
            Picture.Unreadable -> Text(stringResource(unreadable), color = Color.White)
            is Picture.Ready -> Image(
                state.bitmap.asImageBitmap(), null,
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
                contentScale = ContentScale.Fit,
            )
        }
    }
}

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailsSheet(item: ViewerItem, onClose: () -> Unit) {
    val context = LocalContext.current
    val details by produceState<PhotoDetails?>(null, item.uri) { value = readPhotoDetails(context, item.uri) }
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
                .windowInsetsPadding(WindowInsets.navigationBars),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(item.saved?.name ?: stringResource(R.string.details), style = MaterialTheme.typography.titleLarge)
            val lines = details?.let { listOfNotNull(it.exposure, it.camera, it.lens, it.takenAt) }.orEmpty()
            if (lines.isEmpty()) Text(stringResource(R.string.no_details))
            lines.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
            if (item.saved?.name?.endsWith(".ARW", ignoreCase = true) == true) {
                Text(stringResource(R.string.photo_raw_note), style = MaterialTheme.typography.bodySmall)
            }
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
            if (isSaving) CircularProgressIndicator(Modifier.size(24.dp), color = Color.White)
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
        TextButton({ isMenuOpen = true }, enabled = !isPreparing) {
            if (isPreparing) CircularProgressIndicator(Modifier.size(24.dp), color = Color.White)
            else Text(stringResource(R.string.edit), color = Color.White)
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
            if (isConverting) CircularProgressIndicator(Modifier.size(24.dp), color = Color.White)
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
