package io.github.jobersi10.cameracompanion.ui

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.jobersi10.cameracompanion.PhotoEdits
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.media.PhotoDecoder
import io.github.jobersi10.cameracompanion.saveEditedCopy
import kotlinx.coroutines.launch

private const val PREVIEW_SIZE = 1600

/** Changes are previewed instantly and only applied to the full-size photo when saving a copy. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoEditor(uri: Uri, name: String?, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var edits by remember { mutableStateOf(PhotoEdits()) }
    var isSaving by remember { mutableStateOf(false) }
    val photo by produceState<Bitmap?>(null, uri) { value = PhotoDecoder.decode(context, uri, PREVIEW_SIZE) }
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.edit)) },
                navigationIcon = {
                    IconButton(onClose, enabled = !isSaving) { Icon(Icons.Default.Close, stringResource(R.string.close)) }
                },
                actions = {
                    TextButton(save, enabled = !isSaving && photo != null && !edits.isUnchanged) {
                        Text(stringResource(R.string.edit_save))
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
                    EditControls(current, edits, { edits = it }, Modifier.width(320.dp).fillMaxHeight())
                }
            } else {
                Column {
                    Preview(current, edits, Modifier.weight(1f).fillMaxWidth())
                    EditControls(current, edits, { edits = it }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun Preview(photo: Bitmap, edits: PhotoEdits, modifier: Modifier) {
    val turned = remember(photo, edits.turns) { PhotoEdits(turns = edits.turns).applyTo(photo).asImageBitmap() }
    Box(modifier.padding(8.dp), Alignment.Center) {
        Image(
            turned, null, Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.colorMatrix(ColorMatrix(edits.colorMatrix())),
        )
    }
}

@Composable
private fun EditControls(photo: Bitmap, edits: PhotoEdits, onChange: (PhotoEdits) -> Unit, modifier: Modifier) =
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp)) {
        Row {
            TextButton({ onChange(automaticFor(photo).copy(turns = edits.turns)) }) { Text(stringResource(R.string.edit_auto)) }
            TextButton({ onChange(edits.copy(turns = (edits.turns + 1) % 4)) }) { Text(stringResource(R.string.edit_rotate)) }
            TextButton({ onChange(PhotoEdits()) }, enabled = !edits.isUnchanged) { Text(stringResource(R.string.edit_reset)) }
        }
        EditSlider(R.string.edit_exposure, edits.exposure) { onChange(edits.copy(exposure = it)) }
        EditSlider(R.string.edit_contrast, edits.contrast) { onChange(edits.copy(contrast = it)) }
        EditSlider(R.string.edit_saturation, edits.saturation) { onChange(edits.copy(saturation = it)) }
        EditSlider(R.string.edit_warmth, edits.warmth) { onChange(edits.copy(warmth = it)) }
    }

@Composable
private fun EditSlider(title: Int, value: Float, onChange: (Float) -> Unit) {
    val label = stringResource(title)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(96.dp), style = MaterialTheme.typography.bodyMedium)
        Slider(value, onChange, Modifier.weight(1f).semantics { contentDescription = label }, valueRange = -1f..1f)
    }
}

private fun automaticFor(photo: Bitmap): PhotoEdits {
    // A small copy has the same brightness spread and is instant to read.
    val small = Bitmap.createScaledBitmap(photo, 128, 128, true)
    val pixels = IntArray(small.width * small.height)
    small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
    return PhotoEdits.automatic(pixels)
}
