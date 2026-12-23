package io.github.jobersi10.cameracompanion.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.media.FactGroup
import io.github.jobersi10.cameracompanion.media.PhotoDetails
import io.github.jobersi10.cameracompanion.media.readAllFacts
import io.github.jobersi10.cameracompanion.media.readPhotoDetails

/** What matters first, and below it everything that is written in the file. [extra] comes from elsewhere, such as a video's own data. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FactsSheet(uri: Uri, title: String?, extra: List<FactGroup> = emptyList(), onClose: () -> Unit) {
    val context = LocalContext.current
    val details by produceState<PhotoDetails?>(null, uri) { value = readPhotoDetails(context, uri) }
    val groups by produceState<List<FactGroup>?>(null, uri) { value = readAllFacts(context, uri) }
    var search by remember { mutableStateOf("") }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)) {
        SelectionContainer {
            LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 32.dp)) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(title ?: stringResource(R.string.details), style = MaterialTheme.typography.titleLarge)
                        details?.let { listOfNotNull(it.exposure, it.camera, it.lens, it.takenAt) }.orEmpty()
                            .forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
                        if (title?.endsWith(".ARW", ignoreCase = true) == true) {
                            Text(stringResource(R.string.photo_raw_note), style = MaterialTheme.typography.bodySmall)
                        }
                        TextField(
                            search, { search = it }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true,
                            label = { Text(stringResource(R.string.facts_search)) },
                        )
                    }
                }
                val all = groups
                if (all == null) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 24.dp)) }
                val shown = (extra + all.orEmpty()).map { group ->
                    if (search.isBlank()) group
                    else group.copy(facts = group.facts.filter { it.name.contains(search, ignoreCase = true) || it.value.contains(search, ignoreCase = true) })
                }.filter { it.facts.isNotEmpty() }
                if (all != null && shown.isEmpty()) item { Text(stringResource(R.string.no_details), Modifier.padding(vertical = 16.dp)) }
                shown.forEach { group ->
                    item {
                        Text(
                            group.title, Modifier.padding(top = 20.dp, bottom = 4.dp).semantics { heading() },
                            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    group.place?.let { (latitude, longitude) ->
                        item {
                            // The place only leaves the app when somebody asks for it, and goes to the maps app of the phone.
                            QuietButton({
                                val map = Intent(Intent.ACTION_VIEW, "geo:$latitude,$longitude?q=$latitude,$longitude".toUri())
                                try {
                                    context.startActivity(map)
                                } catch (_: ActivityNotFoundException) {
                                    Toast.makeText(context, R.string.facts_no_map, Toast.LENGTH_LONG).show()
                                }
                            }) { Text(stringResource(R.string.facts_map)) }
                        }
                    }
                    items(group.facts) { fact ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), Arrangement.spacedBy(12.dp)) {
                            Text(fact.name, Modifier.weight(0.45f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(fact.value, Modifier.weight(0.55f), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}
