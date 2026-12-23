package io.github.jobersi10.cameracompanion

import android.util.Log
import io.github.jobersi10.cameracompanion.core.CameraClient
import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.downloadResuming
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

data class ImportState(
    val total: Int = 0,
    val saved: Int = 0,
    val current: CameraFile? = null,
    val currentBytes: Long = 0,
    /** Files that did not arrive, kept so that the user can try them again. */
    val failed: List<CameraFile> = emptyList(),
) {
    val isRunning get() = current != null
}

/** Copies files one after another. It outlives the screen that started it. */
class Importer(private val scope: CoroutineScope, private val store: PhotoStore) {
    private val mutableState = MutableStateFlow(ImportState())
    val state = mutableState.asStateFlow()
    private val queue = ArrayDeque<CameraFile>()
    private var job: Job? = null

    /** Adds to a running import, or starts a new one. Call from the main thread. */
    fun add(client: CameraClient, files: List<CameraFile>) {
        val new = files.filter { it !in queue && it != state.value.current }
        if (new.isEmpty()) return
        queue += new
        if (state.value.isRunning) {
            mutableState.update { it.copy(total = it.total + new.size) }
            return
        }
        mutableState.value = ImportState(total = new.size, current = queue.first())
        job = scope.launch {
            try {
                while (true) copy(client, queue.removeFirstOrNull() ?: break)
            } finally {
                queue.clear()
                mutableState.update { it.copy(current = null) }
            }
        }
    }

    private suspend fun copy(client: CameraClient, file: CameraFile) {
        mutableState.update { it.copy(current = file, currentBytes = 0) }
        try {
            store.save(file) { write ->
                client.downloadResuming(file) { bytes ->
                    write(bytes)
                    mutableState.update { it.copy(currentBytes = it.currentBytes + bytes.size) }
                }
            }
            mutableState.update { it.copy(saved = it.saved + 1) }
        } catch (error: IOException) {
            Log.w("Importer", "File not imported", error)
            mutableState.update { it.copy(failed = it.failed + file) }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    fun dismiss() {
        if (!state.value.isRunning) mutableState.value = ImportState()
    }
}
