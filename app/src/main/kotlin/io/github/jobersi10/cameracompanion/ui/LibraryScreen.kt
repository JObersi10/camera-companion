package io.github.jobersi10.cameracompanion.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.SavedPhoto

private class OpenViewer(val items: List<ViewerItem>, val startIndex: Int)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(viewModel: LibraryViewModel) {
    val photos by viewModel.photos.collectAsStateWithLifecycle()
    var viewer by remember { mutableStateOf<OpenViewer?>(null) }
    val picker = rememberLauncherForActivityResult(OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isNotEmpty()) viewer = OpenViewer(uris.map { ViewerItem(it) }, 0)
    }
    // Some file managers do not know RAW files as images, so any file can be picked.
    val openFiles = { picker.launch(arrayOf("image/*", "application/octet-stream")) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_library)) },
                actions = {
                    IconButton(openFiles) {
                        Icon(painterResource(R.drawable.ic_open), stringResource(R.string.library_open))
                    }
                },
            )
        },
    ) { insets ->
        val saved = photos ?: return@Scaffold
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
                val broken = saved.filter { it.isBrokenInGalleries }
                if (broken.isNotEmpty()) item(key = "broken", span = { GridItemSpan(maxLineSpan) }) {
                    MoveCard(broken.size, viewModel) { viewModel.hideOlder(broken) }
                }
                itemsIndexed(saved, key = { _, photo -> photo.uri.toString() }) { index, photo ->
                    PhotoCell(photo, viewModel) {
                        viewer = OpenViewer(saved.map { ViewerItem(it.uri, it.isVideo, it) }, index)
                    }
                }
            }
        }
    }
    viewer?.let { open ->
        PhotoViewer(open.items, open.startIndex, onDelete = viewModel::delete, onClose = { viewer = null })
    }
}

@Composable
private fun MoveCard(count: Int, viewModel: LibraryViewModel, onMove: () -> Unit) {
    val hasFailed by viewModel.hasMoveFailed.collectAsStateWithLifecycle()
    Card(Modifier.padding(12.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(pluralStringResource(R.plurals.heif_move_title, count, count), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(if (hasFailed) R.string.heif_move_failed else R.string.heif_move_body), style = MaterialTheme.typography.bodyMedium)
            Button(onMove, Modifier.align(Alignment.End)) { Text(stringResource(R.string.heif_move)) }
        }
    }
}

@Composable
private fun PhotoCell(photo: SavedPhoto, viewModel: LibraryViewModel, onClick: () -> Unit) {
    val thumbnail by produceState(viewModel.cachedThumbnail(photo.uri), photo.uri) {
        value = viewModel.thumbnail(photo.uri, photo.isVideo)
    }
    Box(
        Modifier.aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onClick),
    ) {
        thumbnail?.let {
            Image(it.asImageBitmap(), photo.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Label(photo.name.substringAfterLast('.').uppercase(), Modifier.align(Alignment.BottomStart))
    }
}
