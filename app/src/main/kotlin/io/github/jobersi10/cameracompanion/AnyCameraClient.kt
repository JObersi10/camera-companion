package io.github.jobersi10.cameracompanion

import io.github.jobersi10.cameracompanion.core.CameraClient
import io.github.jobersi10.cameracompanion.core.CameraDevice
import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.core.LutSlot
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

/**
 * Makes cameras of different brands look like one to the rest of the app. [choose] tells which client
 * speaks a camera's language. Only one is connected at a time.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AnyCameraClient(
    scope: CoroutineScope,
    first: CameraClient,
    private val choose: (CameraDevice) -> CameraClient,
) : CameraClient {
    private val active = MutableStateFlow(first)
    override val state = active.flatMapLatest { it.state }.stateIn(scope, SharingStarted.Eagerly, ConnectionState.Disconnected)
    override val status = active.flatMapLatest { it.status }.stateIn(scope, SharingStarted.Eagerly, CameraStatus())
    override val cardChanges = active.flatMapLatest { it.cardChanges }

    override fun connect(device: CameraDevice) {
        val next = choose(device)
        if (next !== active.value) {
            active.value.disconnect()
            active.value = next
        }
        next.connect(device)
    }

    override fun disconnect() = active.value.disconnect()
    override suspend fun capture() = active.value.capture()
    override suspend fun captureHeld(isBurst: Boolean, awaitRelease: suspend () -> Boolean) =
        active.value.captureHeld(isBurst, awaitRelease)

    override fun liveView() = active.value.liveView()
    override suspend fun setClock() = active.value.setClock()
    override suspend fun change(kind: SettingKind, option: SettingOption) = active.value.change(kind, option)
    override suspend fun focusAt(x: Float, y: Float) = active.value.focusAt(x, y)
    override suspend fun cancelFocus() = active.value.cancelFocus()
    override suspend fun turnFocus(step: Int) = active.value.turnFocus(step)
    override suspend fun zoom(direction: Int) = active.value.zoom(direction)
    override suspend fun setRecording(isRecording: Boolean) = active.value.setRecording(isRecording)
    override suspend fun importLut(index: Int, fileName: String, content: ByteArray) = active.value.importLut(index, fileName, content)
    override suspend fun selectLut(slot: LutSlot) = active.value.selectLut(slot)
    override suspend fun takeChosenPhotos(receive: suspend (List<CameraFile>) -> Boolean) = active.value.takeChosenPhotos(receive)
    override fun shots() = active.value.shots()
    override suspend fun thumbnail(file: CameraFile, isLarge: Boolean) = active.value.thumbnail(file, isLarge)
    override suspend fun download(file: CameraFile, offset: Long, write: suspend (ByteArray) -> Unit) =
        active.value.download(file, offset, write)
}
