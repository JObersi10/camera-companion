package io.github.jobersi10.cameracompanion

import android.util.Log
import io.github.jobersi10.cameracompanion.core.CameraClient
import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.CameraShot
import io.github.jobersi10.cameracompanion.core.ConnectionState
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import java.io.IOException

/** Imports photos taken while the camera is connected. Older photos are left alone. */
class AutoImporter(
    private val client: CameraClient,
    private val isOn: Flow<Boolean>,
    private val choice: Flow<ImportChoice>,
    private val import: (List<CameraFile>) -> Unit,
) {
    private val mutableIsReading = MutableStateFlow(false)

    /** Live view has to pause while the card is read. */
    val isReading = mutableIsReading.asStateFlow()

    suspend fun run() {
        combine(isOn, client.state, client.status) { on, state, status ->
            val canImport = (state as? ConnectionState.Connected)?.capabilities?.canImport == true
            on && canImport && status.isCardReady == true
        }.distinctUntilChanged().collectLatest { isActive -> if (isActive) watch() }
    }

    @OptIn(FlowPreview::class)
    private suspend fun watch() {
        val known = (newestDay() ?: return).mapTo(HashSet()) { it.id }
        // A burst reports many changes, so wait until the camera has gone quiet.
        client.cardChanges.debounce(QUIET_MILLIS).collect {
            val fresh = newestDay().orEmpty().filter { known.add(it.id) }
            val wanted = choice.firstOrNull() ?: ImportChoice.All
            if (fresh.isNotEmpty()) import(fresh.sortedBy { it.takenAtMillis }.flatMap(wanted::filesOf))
        }
    }

    private suspend fun newestDay(): List<CameraShot>? {
        mutableIsReading.value = true
        return try {
            client.shots().firstOrNull { it.isNotEmpty() }.orEmpty()
        } catch (error: IOException) {
            Log.w("AutoImporter", "Card not read", error)
            null
        } finally {
            mutableIsReading.value = false
        }
    }

    private companion object {
        const val QUIET_MILLIS = 1_500L
    }
}
