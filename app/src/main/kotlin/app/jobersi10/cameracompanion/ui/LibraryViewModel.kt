package app.jobersi10.cameracompanion.ui

import android.app.Application
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import android.util.Size
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.jobersi10.cameracompanion.BackgroundMode
import app.jobersi10.cameracompanion.CompanionApplication
import app.jobersi10.cameracompanion.ImportChoice
import app.jobersi10.cameracompanion.GalleryMode
import app.jobersi10.cameracompanion.ImportSize
import app.jobersi10.cameracompanion.Rating
import app.jobersi10.cameracompanion.SavedPhoto
import app.jobersi10.cameracompanion.ShutterMode
import app.jobersi10.cameracompanion.Theme
import app.jobersi10.cameracompanion.core.LONGEST_BREAK
import app.jobersi10.cameracompanion.core.LookPrint
import app.jobersi10.cameracompanion.core.groupMoments
import app.jobersi10.cameracompanion.core.rankSharpness
import app.jobersi10.cameracompanion.core.sharpest
import app.jobersi10.cameracompanion.detailOf
import app.jobersi10.cameracompanion.lookPrintOf
import app.jobersi10.cameracompanion.media.PhotoDecoder
import app.jobersi10.cameracompanion.media.readTakenMillis
import java.io.IOException
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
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

    val update = repository.updates.state
    val looksForUpdates = repository.preferences.looksForUpdates.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun lookForUpdate() {
        viewModelScope.launch { repository.updates.look() }
    }

    val wantsBetas = repository.preferences.wantsBetas.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun setWantsBetas(isOn: Boolean) {
        viewModelScope.launch {
            repository.preferences.setWantsBetas(isOn)
            if (isOn) repository.updates.look() else repository.updates.dismiss()
        }
    }
    fun setLooksForUpdates(isOn: Boolean) {
        viewModelScope.launch {
            repository.preferences.setLooksForUpdates(isOn)
            if (isOn) repository.updates.look()
        }
    }

    val backgroundMode = repository.preferences.backgroundMode.stateIn(viewModelScope, SharingStarted.Eagerly, BackgroundMode.Dynamic)
    fun setBackgroundMode(mode: BackgroundMode) {
        viewModelScope.launch {
            repository.preferences.setBackgroundMode(mode)
            repository.resumeLocationTagging()
        }
    }

    val isFastWifiPreferred = repository.preferences.isFastWifiPreferred.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun setFastWifiPreferred(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setFastWifiPreferred(isOn) }
    }

    val returnsToOldBand = repository.preferences.returnsToOldBand.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun setReturnsToOldBand(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setReturnsToOldBand(isOn) }
    }

    val isAutoImportOn = repository.preferences.isAutoImportOn.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun setAutoImport(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setAutoImport(isOn) }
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

    /** Null for a moment, until it is known. Whoever used the app before needs no welcome. */
    val needsWelcome = combine(repository.preferences.isWelcomed, repository.knownCameras) { isWelcomed, cameras -> !isWelcomed && cameras.isEmpty() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    fun endWelcome() {
        viewModelScope.launch { repository.preferences.setWelcomed(true) }
    }

    val verifiesImports = repository.preferences.verifiesImports.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun setVerifiesImports(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setVerifiesImports(isOn) }
    }

    val areMomentsGrouped = repository.preferences.areMomentsGrouped.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    fun setMomentsGrouped(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setMomentsGrouped(isOn) }
    }

    /** When each photo was taken, by the clock of the camera, and what it looks like. Known only after [comparePictures]. */
    private val known = MutableStateFlow(emptyMap<Uri, Pair<Long, LookPrint?>>())

    /** The photos as the page shows them: alone, or stacked with others of the same thing. Null until the gallery was read. */
    val stacks = combine(photos, areMomentsGrouped, known) { all, isOn, facts ->
        if (all == null || !isOn) all?.map(::listOf)
        else {
            // Together with what was taken right before, and then back in the order of the page. What just arrived stands alone for a moment.
            val (ready, new) = all.partition { it.uri in facts }
            val byTime = ready.sortedByDescending { facts.getValue(it.uri).first }
            val order = all.withIndex().associate { it.value.uri to it.index }
            groupMoments(byTime.map(::listOf), { facts.getValue(it.uri).first }, { facts.getValue(it.uri).second }).plus(new.map(::listOf)).sortedBy { group -> group.minOf { order.getValue(it.uri) } }
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Finds out what [stacks] needs. Only photos that were taken shortly after another are looked at. Call it while the page is open. */
    suspend fun comparePictures(all: List<SavedPhoto>) {
        if (!areMomentsGrouped.value) return
        val times = all.associate { photo ->
            // Android counts in real time and cameras in their own, so both must not be mixed.
            photo.uri to (known.value[photo.uri]?.first ?: (if (photo.isVideo) null else readTakenMillis(getApplication(), photo.uri)) ?: photo.takenAtMillis?.let { it + TimeZone.getDefault().getOffset(it) } ?: (photo.addedAtSeconds * 1000))
        }
        val order = all.sortedByDescending { times.getValue(it.uri) }
        val near = order.zipWithNext().filter { (a, b) -> times.getValue(a.uri) - times.getValue(b.uri) <= LONGEST_BREAK }.flatMapTo(HashSet()) { listOf(it.first.uri, it.second.uri) }
        val facts = all.associate { photo ->
            val before = known.value[photo.uri]?.second
            photo.uri to (times.getValue(photo.uri) to (before ?: if (photo.uri in near) thumbnail(photo.uri, photo.isVideo)?.let { withContext(Dispatchers.Default) { lookPrintOf(it) } } else null))
        }
        known.value = facts
    }

    private val mutableSharpest = MutableStateFlow(emptyMap<Uri, List<Uri>>())

    /** The sharpest photos of the stacks that were opened, best first, by the first photo in the stack. */
    val sharpest = mutableSharpest.asStateFlow()
    suspend fun findSharpest(stack: List<SavedPhoto>): List<Uri> {
        mutableSharpest.value[stack.first().uri]?.let { return it }
        val photos = stack.filterNot { it.isVideo }
        if (photos.size < 2) return emptyList()
        val details = photos.map { photo -> PhotoDecoder.decode(getApplication(), photo.uri, SCREEN_SIZE)?.let { withContext(Dispatchers.Default) { detailOf(it) } } }
        // A RAW and its JPEG differ in sharpening alone, so sizes that do not fit are left out.
        if (details.count { it != null } < 2) return emptyList()
        return sharpest(rankSharpness(details)).map { photos[it].uri }.also { best -> mutableSharpest.update { it + (stack.first().uri to best) } }
    }

    val hasMoveFailed = mutableHasMoveFailed.asStateFlow()

    val galleryMode = repository.preferences.galleryMode.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    fun setGalleryMode(mode: GalleryMode) {
        viewModelScope.launch { repository.preferences.setGalleryMode(mode) }
    }

    fun hideFromGallery(photos: List<SavedPhoto>) {
        viewModelScope.launch { mutableHasMoveFailed.value = repository.hideFromGallery(photos) > 0 }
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
            // Android makes none for some files in hidden folders.
            firstPicture(uri)
        }
    }

    private fun firstPicture(uri: Uri): Bitmap? {
        val reader = MediaMetadataRetriever()
        return try {
            reader.setDataSource(getApplication(), uri)
            reader.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 512, 512)
        } catch (_: RuntimeException) {
            null
        } finally {
            reader.release()
        }
    }

    private companion object {
        const val THUMBNAIL_SIZE = 320
    }
}
