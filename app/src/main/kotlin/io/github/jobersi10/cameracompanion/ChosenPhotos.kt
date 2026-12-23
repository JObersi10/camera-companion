package io.github.jobersi10.cameracompanion

import io.github.jobersi10.cameracompanion.core.CameraClient
import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.ConnectionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

/** Imports what the user chose on the camera and sent from there. */
class ChosenPhotos(
    private val client: CameraClient,
    private val imports: Flow<ImportState>,
    private val add: (List<CameraFile>) -> Unit,
    private val cancel: () -> Unit,
) {
    private val mutableIsTaking = MutableStateFlow(false)

    /** Live view has to pause while the camera sends. */
    val isTaking = mutableIsTaking.asStateFlow()

    suspend fun run() {
        combine(client.state, client.status) { state, status -> status.chosenRound.takeIf { state is ConnectionState.Connected && status.hasChosenPhotos } }.distinctUntilChanged().collect { round ->
            if (round == null) return@collect
            mutableIsTaking.value = true
            try {
                client.takeChosenPhotos { files ->
                    try {
                        add(files)
                        // Whoever cancels the import leaves some of them out.
                        imports.first { !it.isRunning }.let { it.saved + it.failed.size >= it.total }
                    } catch (stopped: CancellationException) {
                        cancel()
                        throw stopped
                    }
                }
            } finally {
                mutableIsTaking.value = false
            }
        }
    }
}
