package io.github.jobersi10.cameracompanion.ui

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.jobersi10.cameracompanion.CompanionApplication
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.media.PhotoNotes
import io.github.jobersi10.cameracompanion.media.readPhotoNotes
import io.github.jobersi10.cameracompanion.savePhotoNotes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Title, author, rights, time and place of a photo. The photo itself stays as it is. */
@Composable
fun NotesSheet(uri: Uri, name: String?, type: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preferences = remember { (context.applicationContext as CompanionApplication).cameras.preferences }
    var notes by remember { mutableStateOf<PhotoNotes?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    LaunchedEffect(uri) {
        val found = readPhotoNotes(context, uri)
        // Whoever took the last photo most likely took this one too.
        val (author, copyright) = preferences.authorship.first()
        notes = found.copy(author = found.author.ifEmpty { author }, copyright = found.copyright.ifEmpty { copyright })
    }
    Sheet(R.string.notes, onClose) {
        val now = notes
        if (now == null || isSaving) return@Sheet CircularProgressIndicator()
        @Composable
        fun field(title: Int, value: String, isWrong: Boolean = false, change: (String) -> PhotoNotes) =
            TextField(value, { notes = change(it.take(400)) }, Modifier.fillMaxWidth(), label = { Text(stringResource(title)) }, singleLine = title != R.string.notes_title, isError = isWrong)
        field(R.string.notes_title, now.title) { now.copy(title = it) }
        field(R.string.notes_author, now.author) { now.copy(author = it) }
        field(R.string.notes_copyright, now.copyright) { now.copy(copyright = it) }
        field(R.string.notes_time, now.takenAt, !now.isTimeRight) { now.copy(takenAt = it) }
        val isCopy = type in setOf("image/jpeg", "image/png", "image/webp")
        if (isCopy) Toggle(R.string.notes_remove_place, now.removesPlace) { notes = now.copy(removesPlace = it) }
        Text(stringResource(if (isCopy) R.string.notes_copy else R.string.notes_beside), style = MaterialTheme.typography.bodySmall)
        Button({
            isSaving = true
            scope.launch {
                val isSaved = savePhotoNotes(context, uri, name, type, now)
                if (isSaved) preferences.setAuthorship(now.author.trim(), now.copyright.trim())
                Toast.makeText(context, if (isSaved) (if (isCopy) R.string.notes_saved else R.string.notes_saved_beside) else R.string.edit_failed, Toast.LENGTH_LONG).show()
                onClose()
            }
        }, enabled = now.isTimeRight) { Text(stringResource(R.string.save)) }
    }
}
