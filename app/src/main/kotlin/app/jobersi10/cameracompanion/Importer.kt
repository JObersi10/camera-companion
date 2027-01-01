package app.jobersi10.cameracompanion

import android.graphics.Bitmap
import android.util.Log
import app.jobersi10.cameracompanion.core.CameraClient
import app.jobersi10.cameracompanion.core.CameraFile
import app.jobersi10.cameracompanion.core.CameraShot
import app.jobersi10.cameracompanion.core.MediaKind
import app.jobersi10.cameracompanion.core.downloadResuming
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ImportState(
    val total: Int = 0,
    val saved: Int = 0,
    val current: CameraFile? = null,
    val currentBytes: Long = 0,
    /** Files that did not arrive, kept so that the user can try them again. */
    val failed: List<CameraFile> = emptyList(),
    /** Everything of this import, in the order it arrives. */
    val files: List<CameraFile> = emptyList(),
    /** Chosen on the camera, and not in this app. */
    val isFromCamera: Boolean = false,
    val bytesPerSecond: Long = 0,
    /** The rest did not fit on the phone. */
    val isPhoneFull: Boolean = false,
) {
    val isRunning get() = current != null

    /** Everything arrived. An import that was stopped has fewer files, although none of them failed. */
    val isComplete get() = !isRunning && saved == total
}

/**
 * Copies files one after another. It outlives the screen that started it. [makePreview] turns what the camera sends for
 * viewing into a JPEG. [save] keeps a file on the phone, and [finish] does what else has to be done with it while the next one arrives. [freeBytes] says how much still fits on the phone. [onLeft] hears what is still missing after every file.
 */
class Importer(
    private val scope: CoroutineScope,
    private val save: suspend (CameraFile, suspend (write: suspend (ByteArray) -> Unit) -> Unit) -> Any,
    private val importSize: Flow<ImportSize> = flowOf(ImportSize.Full),
    private val decode: suspend (ByteArray, maxSize: Int) -> Bitmap? = { _, _ -> null },
    private val makePreview: suspend (ByteArray) -> ByteArray? = { it },
    private val freeBytes: () -> Long = { Long.MAX_VALUE },
    private val onLeft: suspend (List<CameraFile>) -> Unit = {},
    private val finish: suspend (CameraFile, all: List<CameraFile>) -> Unit = { _, _ -> },
) {
    private val mutableState = MutableStateFlow(ImportState())
    val state = mutableState.asStateFlow()
    private val queue = ArrayDeque<CameraFile>()
    private var job: Job? = null
    private val mutablePreviews = MutableStateFlow(emptyMap<Long, Bitmap>())

    /** Small pictures of what is being imported, by the numbers of the files. */
    val previews = mutablePreviews.asStateFlow()
    private val mutableLargePreview = MutableStateFlow<Bitmap?>(null)

    /** A larger picture of the photo that is on its way. */
    val largePreview = mutableLargePreview.asStateFlow()

    /** Adds to a running import, or starts a new one. Call from the main thread. */
    fun add(client: CameraClient, files: List<CameraFile>, isFromCamera: Boolean = false) {
        val new = files.filter { it !in queue && it != state.value.current }
        if (new.isEmpty()) return
        queue += new
        if (state.value.isRunning) {
            mutableState.update { it.copy(total = it.total + new.size, files = it.files + new, isFromCamera = it.isFromCamera || isFromCamera) }
            return
        }
        mutableState.value = ImportState(total = new.size, current = queue.first(), files = new, isFromCamera = isFromCamera)
        mutablePreviews.value = emptyMap()
        job = scope.launch {
            try {
                onLeft(queue.toList())
                queue.take(FIRST_PREVIEWS).forEach { loadPreview(client, it) }
                coroutineScope {
                    var finishing: Job? = null
                    while (true) {
                        val file = queue.removeFirstOrNull()
                        if (file == null) {
                            finishing?.join()
                            // More may have been chosen meanwhile.
                            if (queue.isEmpty()) break else continue
                        }
                        if (copy(client, file)) {
                            finishing?.join()
                            finishing = launch { finishSafely(file) }
                        }
                        onLeft(state.value.failed + queue)
                    }
                }
            } finally {
                queue.clear()
                mutableLargePreview.value = null
                mutableState.update { it.copy(current = null) }
            }
        }
    }

    /** The file itself is safe already, so a mistake here must not stop the others. */
    private suspend fun finishSafely(file: CameraFile) {
        try {
            finish(file, state.value.files)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w("Importer", "Imported, but not finished", error)
        }
    }

    /** Returns whether the whole file arrived. */
    private suspend fun copy(client: CameraClient, file: CameraFile): Boolean {
        mutableState.update { it.copy(current = file, currentBytes = 0) }
        loadPreview(client, file)
        // Only a look at it, so the import does not depend on it.
        mutableLargePreview.value = if (file.kind.isPhoto && state.value.isFromCamera) picture(client, file, isLarge = true, LARGE_PREVIEW) else null
        val since = System.nanoTime()
        try {
            if (file.kind.isPhoto && importSize.first() == ImportSize.Preview) {
                savePreview(client, file)
                mutableState.update { it.copy(saved = it.saved + 1) }
                return false
            }
            if (freeBytes() < file.size + SPARE_BYTES) {
                mutableState.update { it.copy(isPhoneFull = true) }
                throw IOException("The phone is full")
            }
            save(file) { write ->
                client.downloadResuming(file) { bytes ->
                    write(bytes)
                    mutableState.update {
                        val now = it.currentBytes + bytes.size
                        it.copy(currentBytes = now, bytesPerSecond = now * 1_000_000_000 / (System.nanoTime() - since).coerceAtLeast(1))
                    }
                }
            }
            mutableState.update { it.copy(saved = it.saved + 1) }
            return true
        } catch (error: IOException) {
            fail(file, error)
        } catch (error: CancellationException) {
            throw error
        } catch (error: RuntimeException) {
            // Android's storage throws these too, for example when it is asked for a card that was taken out. The other files may still work.
            fail(file, error)
        }
        return false
    }

    private fun fail(file: CameraFile, error: Exception) {
        Log.w("Importer", "File not imported", error)
        mutableState.update { it.copy(failed = it.failed + file) }
    }

    private suspend fun loadPreview(client: CameraClient, file: CameraFile) {
        if (file.id in previews.value) return
        val picture = picture(client, file, isLarge = false, SMALL_PREVIEW) ?: return
        mutablePreviews.update { it + (file.id to picture) }
    }

    private suspend fun picture(client: CameraClient, file: CameraFile, isLarge: Boolean, maxSize: Int): Bitmap? = try {
        client.thumbnail(file, isLarge)?.let { decode(it, maxSize) }
    } catch (error: IOException) {
        Log.i("Importer", "No preview", error)
        null
    }

    private suspend fun savePreview(client: CameraClient, file: CameraFile) {
        val jpeg = client.thumbnail(file, isLarge = true)?.let { makePreview(it) } ?: throw IOException("No preview of ${file.kind}")
        save(CameraFile(file.id, previewName(file.name), MediaKind.Jpeg, jpeg.size.toLong())) { write -> write(jpeg) }
    }

    fun cancel() {
        job?.cancel()
    }

    fun dismiss() {
        if (state.value.isRunning) return
        mutableState.value = ImportState()
        mutablePreviews.value = emptyMap()
    }

    private companion object {
        /** So many are shown at once, before the first photo begins. */
        const val FIRST_PREVIEWS = 6

        /** Phones misbehave when nothing at all is left. */
        const val SPARE_BYTES = 100L * 1024 * 1024
        const val SMALL_PREVIEW = 240
        const val LARGE_PREVIEW = 1080
    }
}

private val MediaKind.isPhoto get() = this != MediaKind.Video

/** Different from the name of the full file, so that both can be on the phone. */
fun previewName(name: String) = name.substringBeforeLast('.') + "-preview.JPG"

/** With previews, one file per shot is enough, and the camera has none for a RAW on its own. */
fun ImportSize.filesOf(shot: CameraShot, choice: ImportChoice): List<CameraFile> = when (this) {
    ImportSize.Full -> choice.filesOf(shot)
    ImportSize.Preview -> listOfNotNull(
        shot.files.firstOrNull { it.kind == MediaKind.Jpeg } ?: shot.files.firstOrNull { it.kind == MediaKind.Heif } ?: shot.files.firstOrNull(),
    )
}
