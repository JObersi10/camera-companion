package io.github.jobersi10.cameracompanion.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import android.util.Size
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.jobersi10.cameracompanion.BackgroundMode
import io.github.jobersi10.cameracompanion.CompanionApplication
import io.github.jobersi10.cameracompanion.ImportChoice
import io.github.jobersi10.cameracompanion.ImportSize
import io.github.jobersi10.cameracompanion.Rating
import io.github.jobersi10.cameracompanion.SavedPhoto
import io.github.jobersi10.cameracompanion.ShutterMode
import io.github.jobersi10.cameracompanion.Theme
import io.github.jobersi10.cameracompanion.media.PhotoDecoder
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as CompanionApplication).cameras
    private val thumbnails = LruCache<Uri, Bitmap>(300)

    /** Null until the first look at the gallery has finished. */
    val photos = repository.photos.photos.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val importChoice = repository.preferences.importChoice
        .stateIn(viewModelScope, SharingStarted.Eagerly, ImportChoice.All)

    val theme = repository.preferences.theme.stateIn(viewModelScope, SharingStarted.Eagerly, Theme.System)

    fun setTheme(theme: Theme) {
        viewModelScope.launch { repository.preferences.setTheme(theme) }
    }

    val backgroundMode = repository.preferences.backgroundMode.stateIn(viewModelScope, SharingStarted.Eagerly, BackgroundMode.Dynamic)
    fun setBackgroundMode(mode: BackgroundMode) {
        viewModelScope.launch {
            repository.preferences.setBackgroundMode(mode)
            repository.resumeLocationTagging()
        }
    }

    val isBackgroundImportOn = repository.preferences.isBackgroundImportOn.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun setBackgroundImport(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setBackgroundImport(isOn) }
    }

    val wantsLocation = repository.preferences.locationCameras.map { it.isNotEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val importSize = repository.preferences.importSize.stateIn(viewModelScope, SharingStarted.Eagerly, ImportSize.Full)
    fun setImportSize(size: ImportSize) {
        viewModelScope.launch { repository.preferences.setImportSize(size) }
    }

    val shutterMode = repository.preferences.shutterMode.stateIn(viewModelScope, SharingStarted.Eagerly, ShutterMode.Click)
    fun setShutterMode(mode: ShutterMode) {
        viewModelScope.launch { repository.preferences.setShutterMode(mode) }
    }

    fun setImportChoice(choice: ImportChoice) {
        viewModelScope.launch { repository.preferences.setImportChoice(choice) }
    }

    private val mutableHasMoveFailed = MutableStateFlow(false)
    val areBurstsGrouped = repository.preferences.areBurstsGrouped.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    fun setBurstsGrouped(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setBurstsGrouped(isOn) }
    }

    val hasMoveFailed = mutableHasMoveFailed.asStateFlow()

    fun hideOlder(photos: List<SavedPhoto>) {
        viewModelScope.launch { mutableHasMoveFailed.value = repository.photos.hideOlder(photos) > 0 }
    }

    val edits = repository.edits
    private val mutableViewer = MutableStateFlow<OpenViewer?>(null)

    /** Kept here, so that turning the phone does not close it. */
    val viewer = mutableViewer.asStateFlow()
    fun open(viewer: OpenViewer?) {
        mutableViewer.value = viewer
    }

    val ratings = repository.preferences.all.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    fun rate(uri: Uri, rating: Rating?) {
        viewModelScope.launch { repository.preferences.rate(uri, rating) }
    }

    fun delete(photo: SavedPhoto) {
        viewModelScope.launch { if (repository.photos.delete(photo)) repository.preferences.rate(photo.uri, null) }
    }

    fun cachedThumbnail(uri: Uri): Bitmap? = thumbnails.get(uri)

    suspend fun thumbnail(uri: Uri, isVideo: Boolean): Bitmap? {
        thumbnails.get(uri)?.let { return it }
        val bitmap = if (isVideo) videoThumbnail(uri) else PhotoDecoder.decode(getApplication(), uri, THUMBNAIL_SIZE)
        return bitmap?.also { thumbnails.put(uri, it) }
    }

    private suspend fun videoThumbnail(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            getApplication<Application>().contentResolver.loadThumbnail(uri, Size(512, 512), null)
        } catch (_: IOException) {
            null
        }
    }

    private companion object {
        const val THUMBNAIL_SIZE = 320
    }
}
