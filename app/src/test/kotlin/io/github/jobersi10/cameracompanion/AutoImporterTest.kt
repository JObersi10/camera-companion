package io.github.jobersi10.cameracompanion

import io.github.jobersi10.cameracompanion.core.CameraCapabilities
import io.github.jobersi10.cameracompanion.core.CameraClient
import io.github.jobersi10.cameracompanion.core.CameraDevice
import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.CameraShot
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.CaptureResult
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.core.LiveViewFrame
import io.github.jobersi10.cameracompanion.core.MediaKind
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AutoImporterTest {
    private val isOn = MutableStateFlow(true)
    private val client = Client()
    private val imported = mutableListOf<List<String>>()

    private fun shot(id: Long) = CameraShot(id, id, listOf(CameraFile(id, "$id.JPG", MediaKind.Jpeg, 1)))

    private inner class Client : CameraClient {
        val card = mutableListOf(shot(1))
        override val state = MutableStateFlow<ConnectionState>(
            ConnectionState.Connected(CameraDevice("id", "Camera"), CameraCapabilities(true, true, canImport = true)),
        )
        override val status = MutableStateFlow(CameraStatus(isCardReady = true))
        override val cardChanges = MutableSharedFlow<Unit>()
        override fun shots(): Flow<List<CameraShot>> = flowOf(emptyList(), card.toList())
        override fun connect(device: CameraDevice) = Unit
        override fun disconnect() = Unit
        override suspend fun capture() = CaptureResult.Captured
        override fun liveView(): Flow<LiveViewFrame> = emptyFlow()
        override suspend fun change(kind: SettingKind, option: SettingOption) = true
        override suspend fun focusAt(x: Float, y: Float) = true
        override suspend fun cancelFocus() = Unit
        override suspend fun setRecording(isRecording: Boolean) = true
        override suspend fun thumbnail(file: CameraFile, isLarge: Boolean): ByteArray? = null
        override suspend fun download(file: CameraFile, offset: Long, write: suspend (ByteArray) -> Unit) = Unit
    }

    @Test
    fun `imports only photos taken after connecting, once per burst`() = runTest {
        val importer = AutoImporter(client, isOn, flowOf(ImportChoice.All)) { files -> imported += files.map { it.name } }
        backgroundScope.launch { importer.run() }
        runCurrent()
        repeat(3) {
            client.card += shot(2L + it)
            client.cardChanges.emit(Unit)
            advanceTimeBy(300)
        }
        assertEquals(emptyList<List<String>>(), imported)
        advanceTimeBy(2_000)
        assertEquals(listOf(listOf("2.JPG", "3.JPG", "4.JPG")), imported)

        client.cardChanges.emit(Unit)
        advanceTimeBy(2_000)
        assertEquals(1, imported.size)

        isOn.value = false
        runCurrent()
        client.card += shot(9)
        client.cardChanges.emit(Unit)
        advanceTimeBy(2_000)
        assertEquals(1, imported.size)
    }
}
