package app.jobersi10.cameracompanion.ui

import app.jobersi10.cameracompanion.core.SetupResult
import android.graphics.Bitmap
import android.util.LruCache
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.jobersi10.cameracompanion.CameraRepository
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.ImportChoice
import app.jobersi10.cameracompanion.ImportSize
import app.jobersi10.cameracompanion.core.CameraFile
import app.jobersi10.cameracompanion.core.CameraShot
import app.jobersi10.cameracompanion.core.ConnectionState
import app.jobersi10.cameracompanion.core.LONGEST_BREAK
import app.jobersi10.cameracompanion.core.LookPrint
import app.jobersi10.cameracompanion.core.MediaKind
import app.jobersi10.cameracompanion.core.groupMoments
import app.jobersi10.cameracompanion.core.groupSeries
import app.jobersi10.cameracompanion.core.rankSharpness
import app.jobersi10.cameracompanion.core.sharpest
import app.jobersi10.cameracompanion.detailOf
import app.jobersi10.cameracompanion.filesOf
import app.jobersi10.cameracompanion.lookPrintOf
import app.jobersi10.cameracompanion.media.PhotoDecoder
import app.jobersi10.cameracompanion.previewName
import java.io.IOException
import app.jobersi10.cameracompanion.video.CameraVideo
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface CardState {
    data object NotConnected : CardState
    data object Unsupported : CardState
    data object NoCard : CardState
    data object Failed : CardState
    data class Listed(val shots: List<CameraShot>, val isComplete: Boolean) : CardState
}

/** What was chosen, or with [isRest] what did not arrive the last time. */
data class SlowImport(val files: List<CameraFile>, val isRest: Boolean)

@OptIn(ExperimentalCoroutinesApi::class)
class ImportViewModel(private val repository: CameraRepository) : ViewModel() {
    private val client = repository.client
    private val importer = repository.importer
    private val refreshes = MutableStateFlow(0)
    private val thumbnails = LruCache<Long, Bitmap>(300)

    val progress = importer.state
    val previews = importer.previews
    val largePreview = importer.largePreview
    val choice = repository.preferences.importChoice.stateIn(viewModelScope, SharingStarted.Eagerly, ImportChoice.All)

    val size = repository.preferences.importSize.stateIn(viewModelScope, SharingStarted.Eagerly, ImportSize.Full)

    /** Live view, and with it following, waits while the page is open. */
    fun setOpen(isOpen: Boolean) {
        repository.isCardOpen.value = isOpen
    }

    val card = combine(
        client.state.map { (it as? ConnectionState.Connected)?.capabilities?.canImport },
        client.status.map { it.isCardReady },
        refreshes,
    ) { canImport, isCardReady, refresh -> Triple(canImport, isCardReady, refresh) }
        .distinctUntilChanged()
        .flatMapLatest { (canImport, isCardReady, _) ->
            when {
                canImport == null -> flowOf(CardState.NotConnected)
                !canImport -> flowOf(CardState.Unsupported)
                isCardReady == false -> flowOf(CardState.NoCard)
                else -> readCard()
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CardState.NotConnected)

    private fun readCard(): Flow<CardState> = flow {
        thumbnails.evictAll()
        var listed = CardState.Listed(emptyList(), isComplete = false)
        try {
            client.shots().collect { shots ->
                listed = CardState.Listed(shots, isComplete = false)
                emit(listed)
            }
            emit(listed.copy(isComplete = true))
        } catch (_: IOException) {
            emit(CardState.Failed)
        }
    }

    /** Name and size of everything already on the phone. */
    val imported = repository.photos.photos
        .map { photos -> photos.mapTo(HashSet()) { it.name to it.size } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet<Pair<String, Long>>())

    private val mutableSelection = MutableStateFlow(emptySet<Long>())
    val selection = mutableSelection.asStateFlow()

    fun select(shots: Set<Long>) = mutableSelection.update { shots }
    fun toggle(shot: CameraShot) = mutableSelection.update { if (shot.id in it) it - shot.id else it + shot.id }
    /** Selects all of a burst, or none of it if all were selected already. */
    fun toggleAll(shots: List<CameraShot>) = mutableSelection.update { selected ->
        val ids = shots.map { it.id }
        if (selected.containsAll(ids)) selected - ids.toSet() else selected + ids
    }
    fun clearSelection() = mutableSelection.update { emptySet() }

    fun selectNew(shots: List<CameraShot>) {
        val new = shots.filterNot(::isImported).mapTo(HashSet()) { it.id }
        mutableSelection.update { new }
    }

    fun isImported(shot: CameraShot): Boolean = size.value.filesOf(shot, choice.value).all(::isOnPhone)

    private fun isOnPhone(file: CameraFile): Boolean =
        if (size.value == ImportSize.Full || file.kind == MediaKind.Video) (file.name to file.size) in imported.value
        else previewName(file.name).let { name -> imported.value.any { it.first == name } }

    /** The files an import would copy, leaving out those already on the phone. */
    fun filesToImport(shots: List<CameraShot>, selected: Set<Long>): List<CameraFile> = shots
        .filter { it.id in selected }
        .flatMap { size.value.filesOf(it, choice.value) }
        .filterNot(::isOnPhone)

    /** What waits for the answer whether to import over 2.4 GHz. */
    private val mutableSlow = MutableStateFlow<SlowImport?>(null)
    val slowImport = mutableSlow.asStateFlow()

    /** One answer counts until the connection ends. */
    private var isSlowFine = false

    init {
        viewModelScope.launch { client.state.collect { if (it !is ConnectionState.Connected) { isSlowFine = false; mutableSlow.value = null } } }
    }

    private fun begin(wanted: SlowImport) {
        val isSlow = (client.state.value as? ConnectionState.Connected)?.capabilities?.isSlowWifi == true
        if (isSlow && !isSlowFine && !progress.value.isRunning && wanted.files.isNotEmpty()) {
            mutableSlow.value = wanted
            return
        }
        if (wanted.isRest) viewModelScope.launch { repository.continueImport() }
        else {
            importer.add(client, wanted.files)
            clearSelection()
        }
    }

    fun import(files: List<CameraFile>) = begin(SlowImport(files, isRest = false))

    fun importSlowly() {
        val wanted = mutableSlow.value ?: return
        mutableSlow.value = null
        isSlowFine = true
        begin(wanted)
    }

    fun dismissSlowImport() { mutableSlow.value = null }

    private val mutableBand = MutableStateFlow(TaskState())

    /** The change to 5 GHz before an import. */
    val bandChange = mutableBand.asStateFlow()

    fun importOverFastWifi() {
        val wanted = mutableSlow.value ?: return
        mutableSlow.value = null
        clearSelection()
        mutableBand.value = TaskState(isRunning = true)
        viewModelScope.launch {
            val result = repository.importOverFastWifi(wanted.files)
            mutableBand.value = if (result == SetupResult.Done) TaskState() else TaskState(message = R.string.band_stayed, isProblem = true)
        }
    }

    fun retry() = importer.add(client, progress.value.failed)
    fun cancelImport() = repository.cancelImport()

    /** How many files of the connected camera did not arrive the last time. 0 while an import is shown. */
    val leftCount = combine(repository.unfinished.state, client.state, progress) { left, state, current ->
        if (current.total > 0 || left == null || (state as? ConnectionState.Connected)?.device?.id != left.cameraId) 0 else left.files.size
    }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    fun continueImport() = begin(SlowImport(repository.unfinished.state.value?.files.orEmpty(), isRest = true))
    fun dismissProgress() = importer.dismiss()
    fun refresh() = refreshes.update { it + 1 }

    val areBurstsGrouped = repository.preferences.areBurstsGrouped.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private val prints = MutableStateFlow(emptyMap<Long, LookPrint>())

    /** What the page shows as one: a photo, a burst, or everything that was taken of the same thing. */
    val tiles = combine(card.map { it as? CardState.Listed }, areBurstsGrouped, repository.preferences.areMomentsGrouped, prints) { listed, bursts, moments, looks ->
        val shots = listed?.shots.orEmpty()
        val stacks = if (bursts) groupSeries(shots) else shots.map(::listOf)
        // Together only once all looks are known. Otherwise tiles would jump about while one is looking at them.
        if (moments && listed?.isComplete == true) groupMoments(stacks, { it.takenAtMillis }, { looks[it.id] }) else stacks
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Looks at the photos that were taken shortly after another, because only those could belong together. Call it while the page is open. */
    suspend fun comparePictures(shots: List<CameraShot>) {
        if (!repository.preferences.areMomentsGrouped.first()) return
        val stacks = groupSeries(shots).map { it.first() }
        val near = stacks.zipWithNext().filter { (a, b) -> abs(a.takenAtMillis - b.takenAtMillis) <= LONGEST_BREAK }.flatMap { listOf(it.first, it.second) }.distinct()
        val found = HashMap(prints.value)
        for (shot in near) {
            if (shot.id in found || importer.state.value.isRunning) continue
            thumbnail(shot)?.let { found[shot.id] = withContext(Dispatchers.Default) { lookPrintOf(it) } }
        }
        if (found.size != prints.value.size) prints.value = found
    }

    private val mutableSharpest = MutableStateFlow(emptyMap<Long, List<Long>>())

    /** The sharpest shots of the stacks that were opened, best first, by the number of the first shot in the stack. */
    val sharpest = mutableSharpest.asStateFlow()

    /** Compares all pictures of a stack in the size of the screen. */
    suspend fun findSharpest(stack: List<CameraShot>) {
        val key = stack.first().id
        val photos = stack.filter { shot -> shot.files.none { it.kind == MediaKind.Video } }
        if (key in mutableSharpest.value || photos.size < 2) return
        val details = photos.map { shot -> load(shot, isLarge = true, SCREEN_SIZE)?.let { withContext(Dispatchers.Default) { detailOf(it) } } }
        if (details.count { it != null } < 2) return
        mutableSharpest.update { it + (key to sharpest(rankSharpness(details)).map { index -> photos[index].id }) }
    }

    val isAutoImportOn = repository.preferences.isAutoImportOn
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val isFastWifiPreferred = repository.preferences.isFastWifiPreferred.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setFastWifiPreferred(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setFastWifiPreferred(isOn) }
    }

    val returnsToOldBand = repository.preferences.returnsToOldBand.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun setReturnsToOldBand(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setReturnsToOldBand(isOn) }
    }
    val asksForOldBand = repository.asksForOldBand
    val changingBand = repository.changingBand
    fun stayOnFastBand() = repository.stayOnFastBand()

    /** Ends the connection for a moment. It comes back by itself. */
    fun returnToOldBand(isAlways: Boolean) {
        if (isAlways) setReturnsToOldBand(true)
        viewModelScope.launch {
            val result = repository.returnToOldBand()
            if (result != SetupResult.Done) mutableBand.value = TaskState(message = R.string.band_not_back, isProblem = true)
        }
    }

    fun setAutoImport(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setAutoImport(isOn) }
    }

    /** RAW files hold no preview the camera can send on its own, so another version is preferred. */
    private fun viewableFile(shot: CameraShot) =
        shot.files.firstOrNull { it.kind == MediaKind.Jpeg } ?: shot.files.firstOrNull { it.kind == MediaKind.Heif } ?: shot.files.first()

    /** The video of this shot for looking at it, small if the camera has that. Null for photos. */
    fun video(shot: CameraShot): CameraVideo? =
        shot.files.firstOrNull { it.kind == MediaKind.Video }?.let { CameraVideo(client, shot.preview ?: it) }

    suspend fun preview(shot: CameraShot): Bitmap? = load(shot, isLarge = true, SCREEN_SIZE) ?: thumbnail(shot)

    private suspend fun load(shot: CameraShot, isLarge: Boolean, maxSize: Int): Bitmap? = try {
        client.thumbnail(viewableFile(shot), isLarge)?.let { PhotoDecoder.decode(it, maxSize) }
    } catch (_: IOException) {
        null
    }

    fun cachedThumbnail(shot: CameraShot): Bitmap? = thumbnails.get(shot.id)

    suspend fun thumbnail(shot: CameraShot): Bitmap? {
        thumbnails.get(shot.id)?.let { return it }
        return load(shot, isLarge = false, THUMBNAIL_SIZE)?.also { thumbnails.put(shot.id, it) }
    }

    private companion object {
        const val THUMBNAIL_SIZE = 320
    }
}
