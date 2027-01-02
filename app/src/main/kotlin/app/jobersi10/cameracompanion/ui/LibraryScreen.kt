package app.jobersi10.cameracompanion.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.Rating
import app.jobersi10.cameracompanion.SavedPhoto
import kotlinx.coroutines.launch

private enum class RatingFilter(val title: Int, val accepts: (Rating?) -> Boolean) {
    All(R.string.filter_all, { true }), Favourites(R.string.filter_favourites, { it == Rating.Favourite }),
    Unrated(R.string.filter_unrated, { it == null }), Rejected(R.string.filter_rejected, { it == Rating.Rejected }),
}

/** What the viewer shows. It lies over the whole app, so that no other button can close it by accident. */
class OpenViewer(val items: List<ViewerItem>, val startIndex: Int, val stars: Set<Uri> = emptySet())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(viewModel: LibraryViewModel) {
    val photos by viewModel.photos.collectAsStateWithLifecycle()
    val ratings by viewModel.ratings.collectAsStateWithLifecycle()
    val stacks by viewModel.stacks.collectAsStateWithLifecycle()
    photos?.let { all -> LaunchedEffect(all) { viewModel.comparePictures(all) } }
    val scope = rememberCoroutineScope()
    var filter by rememberSaveable { mutableStateOf(RatingFilter.All) }
    val picker = rememberLauncherForActivityResult(OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isNotEmpty()) viewModel.open(OpenViewer(uris.map { ViewerItem(it) }, 0))
    }
    // Some file managers do not know RAW files as images, so any file can be picked.
    val openFiles = { picker.launch(arrayOf("image/*", "application/octet-stream")) }

    // Holding a photo starts choosing several.
    var chosen by remember { mutableStateOf(emptySet<Uri>()) }
    var isBatchOpen by remember { mutableStateOf(false) }
    var asksToDelete by remember { mutableStateOf(false) }
    val picked = photos.orEmpty().filter { it.uri in chosen }
    BackHandler(chosen.isNotEmpty()) { chosen = emptySet() }

    Scaffold(
        topBar = {
            if (chosen.isNotEmpty()) TopAppBar(
                title = { Text(stringResource(R.string.library_chosen, picked.size)) },
                navigationIcon = { IconButton({ chosen = emptySet() }) { Icon(Icons.Default.Close, stringResource(R.string.cancel)) } },
                actions = {
                    IconButton({ picked.forEach { viewModel.rate(it.uri, Rating.Favourite) }; chosen = emptySet() }) { Icon(painterResource(R.drawable.ic_heart), stringResource(R.string.favourite)) }
                    IconButton({ picked.forEach { viewModel.rate(it.uri, Rating.Rejected) }; chosen = emptySet() }) { Icon(painterResource(R.drawable.ic_reject), stringResource(R.string.reject)) }
                    IconButton({ asksToDelete = true }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) }
                    Button({ isBatchOpen = true }, Modifier.padding(horizontal = 8.dp), enabled = picked.any { !it.isVideo }) { Text(stringResource(R.string.edit)) }
                },
            ) else TopAppBar(
                title = { Text(stringResource(R.string.tab_library)) },
                actions = {
                    IconButton(openFiles) {
                        Icon(painterResource(R.drawable.ic_open), stringResource(R.string.library_open))
                    }
                },
            )
        },
    ) { insets ->
        val galleryMode by viewModel.galleryMode.collectAsStateWithLifecycle()
        val saved = photos ?: return@Scaffold PhotosSkeleton(insets, 2.dp)
        if (saved.isEmpty()) {
            Box(Modifier.padding(insets)) {
                CenteredMessage {
                    Text(
                        stringResource(R.string.library_empty),
                        style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                    )
                    Button(openFiles) { Text(stringResource(R.string.library_open)) }
                }
            }
        } else {
            LazyVerticalGrid(
                GridCells.Adaptive(112.dp),
                Modifier.fillMaxSize(),
                contentPadding = insets,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val wrong = galleryMode?.let { mode -> saved.filter { it.isWronglyInGallery(mode) } }.orEmpty()
                if (wrong.isNotEmpty()) item(key = "broken", span = { GridItemSpan(maxLineSpan) }) {
                    MoveCard(wrong.size, viewModel) { viewModel.hideFromGallery(wrong) }
                }
                if (ratings.isNotEmpty() || filter != RatingFilter.All) item(key = "filter", span = { GridItemSpan(maxLineSpan) }) {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
                        RatingFilter.entries.forEach { FilterChip(filter == it, { filter = it }, { Text(stringResource(it.title)) }) }
                    }
                }
                val shown = (stacks ?: saved.map(::listOf)).mapNotNull { stack -> stack.filter { filter.accepts(ratings[it.uri.toString()]) }.ifEmpty { null } }
                val flat = shown.flatten()
                items(shown, key = { it.first().uri.toString() }) { stack ->
                    val uris = stack.map { it.uri }.toSet()
                    val isChosen = chosen.containsAll(uris)
                    val toggle = { chosen = if (isChosen) chosen - uris else chosen + uris }
                    val best by viewModel.sharpest.collectAsStateWithLifecycle()
                    val front = best[stack.first().uri]?.firstOrNull()?.let { uri -> stack.find { it.uri == uri } } ?: stack.first()
                    PhotoCell(front, ratings[front.uri.toString()], viewModel, isChosen, toggle, stack.size) {
                        if (chosen.isNotEmpty()) toggle()
                        else if (stack.size == 1) viewModel.open(OpenViewer(flat.map { ViewerItem(it.uri, it.isVideo, it) }, flat.indexOf(front)))
                        else {
                            // Opens at once, and goes on to the sharpest as soon as that is known.
                            val items = stack.map { ViewerItem(it.uri, it.isVideo, it) }
                            val open = OpenViewer(items, stack.indexOf(front))
                            viewModel.open(open)
                            scope.launch {
                                val stars = viewModel.findSharpest(stack)
                                if (stars.isNotEmpty() && viewModel.viewer.value === open) viewModel.open(OpenViewer(items, stack.indexOfFirst { it.uri == stars.first() }, stars.toSet()))
                            }
                        }
                    }
                }
            }
        }
    }
    if (isBatchOpen) BatchSheet(picked.filterNot { it.isVideo }.map { it.uri to it.name }, viewModel.edits) {
        isBatchOpen = false
        chosen = emptySet()
    }
    if (asksToDelete) AlertDialog(
        { asksToDelete = false }, title = { Text(pluralStringResource(R.plurals.delete_several, picked.size, picked.size)) }, text = { Text(stringResource(R.string.delete_body)) },
        confirmButton = { QuietButton({ asksToDelete = false; picked.forEach(viewModel::delete); chosen = emptySet() }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { QuietButton({ asksToDelete = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun MoveCard(count: Int, viewModel: LibraryViewModel, onMove: () -> Unit) {
    val hasFailed by viewModel.hasMoveFailed.collectAsStateWithLifecycle()
    Card(Modifier.padding(12.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(pluralStringResource(R.plurals.gallery_move_title, count, count), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(if (hasFailed) R.string.gallery_move_failed else R.string.gallery_move_body), style = MaterialTheme.typography.bodyMedium)
            Button(onMove, Modifier.align(Alignment.End)) { Text(stringResource(R.string.gallery_move)) }
        }
    }
}

@Composable
private fun PhotoCell(photo: SavedPhoto, rating: Rating?, viewModel: LibraryViewModel, isChosen: Boolean, onHold: () -> Unit, count: Int = 1, onClick: () -> Unit) {
    var isLooking by remember(photo.uri) { mutableStateOf(true) }
    val thumbnail by produceState(viewModel.cachedThumbnail(photo.uri), photo.uri) {
        value = viewModel.thumbnail(photo.uri, photo.isVideo)
        isLooking = false
    }
    Box(
        Modifier.aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceContainerHigh).combinedClickable(onLongClickLabel = stringResource(R.string.library_choose), onLongClick = onHold, onClick = onClick).semantics { selected = isChosen },
    ) {
        if (thumbnail == null && isLooking) Box(Modifier.fillMaxSize().skeleton(RectangleShape))
        thumbnail?.let {
            Image(it.asImageBitmap(), photo.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        when (rating) {
            Rating.Favourite -> Icon(painterResource(R.drawable.ic_heart_full), stringResource(R.string.filter_favourites), Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp), tint = FavouriteRed)
            Rating.Rejected -> {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
                Icon(painterResource(R.drawable.ic_reject), stringResource(R.string.filter_rejected), Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp), tint = RejectedOrange)
            }
            null -> Unit
        }
        Label(photo.name.substringAfterLast('.').uppercase(), Modifier.align(Alignment.BottomStart))
        if (count > 1) Row(
            Modifier.align(Alignment.BottomEnd).padding(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
            Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_burst), pluralStringResource(R.plurals.moment, count, count), Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimary)
            Text(count.toString(), color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelMedium)
        }
        if (isChosen) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)).border(4.dp, MaterialTheme.colorScheme.primary))
    }
}
