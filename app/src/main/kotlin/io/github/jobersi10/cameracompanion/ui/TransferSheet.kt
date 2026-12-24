package io.github.jobersi10.cameracompanion.ui

import android.graphics.Bitmap
import android.text.format.Formatter
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jobersi10.cameracompanion.ImportState
import io.github.jobersi10.cameracompanion.R

/** Pops up on every page of the app when photos were chosen on the camera. */
@Composable
fun SendingDialog(camera: String, onAnswer: (isWanted: Boolean) -> Unit) = AlertDialog(
    onDismissRequest = { onAnswer(false) },
    icon = { Icon(painterResource(R.drawable.ic_import), null) },
    title = { Text(camera) },
    text = { Text(stringResource(R.string.sending_body)) },
    confirmButton = { Button({ onAnswer(true) }) { Text(stringResource(R.string.sending_receive)) } },
    dismissButton = { QuietButton({ onAnswer(false) }) { Text(stringResource(R.string.sending_later)) } },
)

/** Shows the photos as they arrive. Closing it while they do only hides it. */
@Composable
fun TransferSheet(viewModel: ImportViewModel, state: ImportState, onOpenLibrary: () -> Unit, onClose: () -> Unit) {
    val previews by viewModel.previews.collectAsStateWithLifecycle()
    val large by viewModel.largePreview.collectAsStateWithLifecycle()
    val current = state.current
    val finished = state.saved + state.failed.size
    Sheet(if (state.isFromCamera) R.string.transfer_from_camera else R.string.tab_import, onClose) {
        val shown = current ?: state.files.lastOrNull()
        Box(Modifier.fillMaxWidth().aspectRatio(3f / 2f).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHigh), Alignment.Center) {
            Crossfade(large ?: previews[shown?.id], label = "arriving photo") { picture ->
                if (picture != null) Image(remember(picture) { picture.asImageBitmap() }, shown?.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                else Box(Modifier.fillMaxSize(), Alignment.Center) { Icon(painterResource(R.drawable.ic_library), null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        val title = when {
            current != null -> stringResource(R.string.import_progress, finished + 1, state.total)
            state.failed.isEmpty() -> stringResource(R.string.import_done, state.saved)
            else -> stringResource(R.string.import_done_failed, state.saved, state.failed.size)
        }
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (current != null) {
            val context = LocalContext.current
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                Text(current.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (state.bytesPerSecond > 0) Text(
                    stringResource(R.string.transfer_speed, Formatter.formatShortFileSize(context, state.bytesPerSecond)),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LinearProgressIndicator({ (state.currentBytes.toFloat() / current.size).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
        }
        if (state.files.size > 1) {
            val row = rememberLazyListState()
            LaunchedEffect(finished) { row.animateScrollToItem((finished - 1).coerceIn(0, state.files.lastIndex)) }
            LazyRow(state = row, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(state.files, key = { _, file -> file.id }) { index, file ->
                    TransferThumbnail(previews[file.id], isDone = index < finished && file !in state.failed, isWaiting = index > finished, Modifier.size(64.dp).semantics { contentDescription = file.name })
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(8.dp, Alignment.End), Alignment.CenterVertically) {
            if (current != null) {
                QuietButton(viewModel::cancelImport) { Text(stringResource(R.string.cancel)) }
                Button(onClose) { Text(stringResource(R.string.transfer_hide)) }
            } else {
                if (state.failed.isNotEmpty()) QuietButton(viewModel::retry) { Text(stringResource(R.string.import_retry)) }
                if (state.saved > 0) QuietButton(onOpenLibrary) { Text(stringResource(R.string.transfer_library)) }
                Button(onClose) { Text(stringResource(R.string.done)) }
            }
        }
    }
}

/** One photo of an import. Those that still wait are pale, and those that arrived have a tick. */
@Composable
fun TransferThumbnail(picture: Bitmap?, isDone: Boolean, isWaiting: Boolean, modifier: Modifier = Modifier) =
    Box(modifier.clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest), Alignment.Center) {
        if (picture != null) Image(remember(picture) { picture.asImageBitmap() }, null, Modifier.fillMaxSize().alpha(if (isWaiting) 0.45f else 1f), contentScale = ContentScale.Crop)
        else Icon(painterResource(R.drawable.ic_library), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        if (isDone) Icon(
            Icons.Default.Check, null, Modifier.align(Alignment.BottomEnd).padding(4.dp).size(18.dp).background(MaterialTheme.colorScheme.primary, CircleShape).padding(2.dp),
            tint = MaterialTheme.colorScheme.onPrimary,
        )
    }
