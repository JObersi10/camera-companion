package io.github.jobersi10.cameracompanion.ui

import android.graphics.Bitmap
import android.util.LruCache
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jobersi10.cameracompanion.CameraRepository
import io.github.jobersi10.cameracompanion.ImportChoice
import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.CameraShot
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.core.MediaKind
import io.github.jobersi10.cameracompanion.media.PhotoDecoder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.io.IOException

sealed interface CardState {
    data object NotConnected : CardState
    data object Unsupported : CardState
    data object NoCard : CardState
    data object Failed : CardState
    data class Listed(val shots: List<CameraShot>, val isComplete: Boolean) : CardState
}

@OptIn(ExperimentalCoroutinesApi::class)
class ImportViewModel(private val repository: CameraRepository) : ViewModel() {
    private val client = repository.client
    private val importer = repository.importer
    private val refreshes = MutableStateFlow(0)
    private val thumbnails = LruCache<Long, Bitmap>(300)

    val progress = importer.state
    val choice = repository.preferences.importChoice.stateIn(viewModelScope, SharingStarted.Eagerly, ImportChoice.All)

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

    fun toggle(shot: CameraShot) = mutableSelection.update { if (shot.id in it) it - shot.id else it + shot.id }
    fun clearSelection() = mutableSelection.update { emptySet() }

    fun selectNew(shots: List<CameraShot>) {
        val new = shots.filterNot(::isImported).mapTo(HashSet()) { it.id }
        mutableSelection.update { new }
    }

    fun isImported(shot: CameraShot): Boolean =
        choice.value.filesOf(shot).all { (it.name to it.size) in imported.value }

    /** The files an import would copy, leaving out those already on the phone. */
    fun filesToImport(shots: List<CameraShot>, selected: Set<Long>): List<CameraFile> = shots
        .filter { it.id in selected }
        .flatMap { choice.value.filesOf(it) }
        .filterNot { (it.name to it.size) in imported.value }

    fun import(files: List<CameraFile>) {
        importer.start(client, files)
        clearSelection()
    }

    fun retry() = importer.start(client, progress.value.failed)
    fun cancelImport() = importer.cancel()
    fun dismissProgress() = importer.dismiss()
    fun refresh() = refreshes.update { it + 1 }

    fun cachedThumbnail(shot: CameraShot): Bitmap? = thumbnails.get(shot.id)

    suspend fun thumbnail(shot: CameraShot): Bitmap? {
        thumbnails.get(shot.id)?.let { return it }
        val file = shot.files.firstOrNull { it.kind == MediaKind.Jpeg } ?: shot.files.first()
        val bytes = try {
            client.thumbnail(file)
        } catch (_: IOException) {
            null
        }
        return bytes?.let { PhotoDecoder.decode(it, THUMBNAIL_SIZE) }?.also { thumbnails.put(shot.id, it) }
    }

    private companion object {
        const val THUMBNAIL_SIZE = 320
    }
}
