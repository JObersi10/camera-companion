package io.github.jobersi10.cameracompanion.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.jobersi10.cameracompanion.ExportFormat
import io.github.jobersi10.cameracompanion.ExportOptions
import io.github.jobersi10.cameracompanion.PhotoEdits
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.edit.BUILT_IN_PRESETS
import io.github.jobersi10.cameracompanion.edit.EditStore
import io.github.jobersi10.cameracompanion.edit.EditVersion
import io.github.jobersi10.cameracompanion.edit.PhotoRecord
import io.github.jobersi10.cameracompanion.exportCopy
import io.github.jobersi10.cameracompanion.media.PhotoDecoder
import io.github.jobersi10.cameracompanion.saveCopyTo
import io.github.jobersi10.cameracompanion.saveEditedCopy
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Every step since the photo was opened. Tapping one goes back to it, and later steps stay until something else is changed. */
@Composable
fun HistorySheet(state: EditorState, onClose: () -> Unit) = Sheet(R.string.edit_history, onClose) {
    state.steps.forEachIndexed { index, step ->
        val isHere = index == state.place
        Text(
            "${index + 1}   " + stringResource(step.title), Modifier.fillMaxWidth().clickable { state.goTo(index) }.padding(vertical = 10.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = when { isHere -> MaterialTheme.colorScheme.primary; index > state.place -> MaterialTheme.colorScheme.outline; else -> MaterialTheme.colorScheme.onSurface },
        )
    }
}

private val SIZES = listOf(null, 4096, 2048, 1350, 1080)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportChoices(options: ExportOptions, onChange: (ExportOptions) -> Unit) {
    Chips(R.string.export_format, ExportFormat.entries, options.format, { onChange(options.copy(format = it)) }) { it.label }
    if (options.format == ExportFormat.Jpeg) {
        EditSlider(R.string.export_quality, options.quality / 100f, 0.5f..1f, neutral = 0.95f) { onChange(options.copy(quality = (it * 100).roundToInt())) }
    }
    Chips(R.string.export_size, SIZES, options.maxSize, { onChange(options.copy(maxSize = it)) }) { size -> size?.let { "$it px" } ?: stringResource(R.string.export_full) }
    if (options.format == ExportFormat.Tiff) Quiet(stringResource(R.string.export_tiff_hint))
    else {
        Toggle(R.string.export_details, options.keepsDetails) { onChange(options.copy(keepsDetails = it)) }
        Toggle(R.string.export_place, options.keepsDetails && options.keepsPlace, options.keepsDetails) { onChange(options.copy(keepsPlace = it)) }
    }
}

@Composable
internal fun Toggle(title: Int, isOn: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(enabled) { onChange(!isOn) }, Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(isOn, null, enabled = enabled)
    }

/** The choices are remembered, and the save button of the editor uses them too. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportSheet(uri: Uri, name: String?, edits: () -> PhotoEdits, store: EditStore, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val options by store.export.collectAsState()
    var isWorking by remember { mutableStateOf(false) }
    fun run(done: Int?, work: suspend () -> Boolean) {
        isWorking = true
        scope.launch {
            val isDone = work()
            isWorking = false
            if (!isDone) Toast.makeText(context, R.string.edit_failed, Toast.LENGTH_LONG).show()
            else {
                if (done != null) Toast.makeText(context, done, Toast.LENGTH_LONG).show()
                onClose()
            }
        }
    }
    val picker = rememberLauncherForActivityResult(CreateDocument(options.format.mimeType)) { target ->
        if (target != null) run(R.string.saved_there) { saveCopyTo(context, uri, target, edits(), options) }
    }
    Sheet(R.string.edit_export, onClose) {
        ExportChoices(options) { store.scoped(scope) { setExport(it) } }
        if (isWorking) CircularProgressIndicator()
        else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ run(R.string.saved_gallery_copy) { saveEditedCopy(context, uri, name, edits(), options) } }) { Text(stringResource(R.string.export_gallery)) }
            FilledTonalButton({ picker.launch((name?.substringBeforeLast('.') ?: "photo") + "-edited." + options.format.ending) }) { Text(stringResource(R.string.save_as)) }
            FilledTonalButton({
                run(null) {
                    exportCopy(context, uri, name, edits(), options)?.let {
                        val send = Intent(Intent.ACTION_SEND).setType(options.format.mimeType).putExtra(Intent.EXTRA_STREAM, it).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(Intent.createChooser(send, null))
                    } != null
                }
            }) { Text(stringResource(R.string.share)) }
        }
    }
}

private sealed interface BatchLook {
    data object Auto : BatchLook
    data object Saved : BatchLook
    data class Of(val edits: PhotoEdits) : BatchLook
}

/** The same change for many photos at once, each saved as a copy if wanted. [photos] holds their names too. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatchSheet(photos: List<Pair<Uri, String>>, store: EditStore, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val options by store.export.collectAsState()
    val own by store.presets.collectAsState()
    val copied by store.copied.collectAsState()
    val resources = LocalResources.current
    var look by remember { mutableStateOf<BatchLook>(BatchLook.Auto) }
    var savesCopies by remember { mutableStateOf(true) }
    var done by remember { mutableIntStateOf(0) }
    var isRunning by remember { mutableStateOf(false) }

    suspend fun editsFor(uri: Uri): PhotoEdits {
        val before = store.record(uri)?.let { it.versions[it.current].edits } ?: PhotoEdits()
        return when (val wanted = look) {
            BatchLook.Saved -> before
            is BatchLook.Of -> before.withLookOf(wanted.edits)
            BatchLook.Auto -> PhotoDecoder.decode(context, uri, 640)?.let { small -> withContext(Dispatchers.Default) { oneTap(small, before) } } ?: before
        }
    }
    fun start() {
        isRunning = true
        scope.launch {
            var failed = 0
            for ((uri, name) in photos) {
                if (!isActive) break
                val edits = editsFor(uri)
                val record = store.record(uri) ?: PhotoRecord(listOf(EditVersion("", PhotoEdits())))
                store.save(uri, record.copy(versions = record.versions.mapIndexed { index, version -> if (index == record.current) version.copy(edits = edits) else version }))
                if (savesCopies && !saveEditedCopy(context, uri, name, edits, options)) failed++
                done++
            }
            isRunning = false
            val message = if (failed == 0) resources.getQuantityString(R.plurals.batch_done, photos.size, photos.size)
            else resources.getQuantityString(R.plurals.batch_failed, failed, failed)
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            onClose()
        }
    }
    Sheet(R.string.batch_title, { if (!isRunning) onClose() }) {
        Quiet(pluralStringResource(R.plurals.batch_count, photos.size, photos.size))
        if (isRunning) {
            LinearProgressIndicator({ done / photos.size.toFloat() }, Modifier.fillMaxWidth())
            Quiet("$done / ${photos.size}")
            return@Sheet
        }
        Text(stringResource(R.string.batch_look), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(look == BatchLook.Auto, { look = BatchLook.Auto }, { Text(stringResource(R.string.edit_auto)) })
            FilterChip(look == BatchLook.Saved, { look = BatchLook.Saved }, { Text(stringResource(R.string.batch_saved)) })
            copied?.let { FilterChip(look == BatchLook.Of(it), { look = BatchLook.Of(it) }, { Text(stringResource(R.string.batch_copied)) }) }
            own.forEach { FilterChip(look == BatchLook.Of(it.edits), { look = BatchLook.Of(it.edits) }, { Text(it.name) }) }
            BUILT_IN_PRESETS.forEach { (name, edits) -> FilterChip(look == BatchLook.Of(edits), { look = BatchLook.Of(edits) }, { Text(stringResource(name)) }) }
        }
        Toggle(R.string.batch_copies, savesCopies) { savesCopies = it }
        if (savesCopies) ExportChoices(options) { store.scoped(scope) { setExport(it) } }
        Button(::start) { Text(stringResource(R.string.batch_start)) }
    }
}
