package io.github.jobersi10.cameracompanion.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jobersi10.cameracompanion.CameraRepository
import io.github.jobersi10.cameracompanion.LutFile
import io.github.jobersi10.cameracompanion.LutStore
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.CameraDevice
import io.github.jobersi10.cameracompanion.core.CameraSetup
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.core.LutResult
import io.github.jobersi10.cameracompanion.core.LutSlot
import io.github.jobersi10.cameracompanion.core.SettingGroup
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import io.github.jobersi10.cameracompanion.core.SetupResult
import io.github.jobersi10.cameracompanion.core.WifiBand
import io.github.jobersi10.cameracompanion.core.WifiBands
import io.github.jobersi10.cameracompanion.gopro.GOPRO_PREFIX
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What a task in the setup page is doing. [message] is a string resource. */
data class TaskState(val isRunning: Boolean = false, val message: Int? = null, val isProblem: Boolean = false)

class SetupViewModel(private val repository: CameraRepository) : ViewModel() {
    val cameras = repository.knownCameras.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val chosenId = MutableStateFlow<String?>(null)

    /** The camera that is being set up. Without a choice, it is the last used one. */
    val camera = combine(repository.knownCameras, chosenId) { known, id -> known.firstOrNull { it.id == id } ?: known.firstOrNull() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val isConnected = repository.client.state.map { it is ConnectionState.Connected }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** The settings that are made once, for cameras that offer them over an open connection. Null when this one is not connected. */
    val deviceSettings = combine(camera, repository.client.state, repository.client.status) { camera, state, status ->
        if ((state as? ConnectionState.Connected)?.device?.id != camera?.id) null
        else status.settings.filter { it.kind.group == SettingGroup.Device || it.kind == SettingKind.FlickerReduction }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun change(kind: SettingKind, option: SettingOption) {
        viewModelScope.launch { repository.client.change(kind, option) }
    }

    private val isBusyConnecting = repository.client.state.map { it is ConnectionState.Connecting || it is ConnectionState.Reconnecting }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val isClockSyncOn = repository.preferences.isClockSyncOn.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val cameraLuts = repository.client.status.map { it.luts }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val luts = repository.luts.files

    private val mutableClock = MutableStateFlow(TaskState())
    val clock = mutableClock.asStateFlow()
    private val mutableNetwork = MutableStateFlow(TaskState())
    val network = mutableNetwork.asStateFlow()
    private val mutableLut = MutableStateFlow(TaskState())
    val lut = mutableLut.asStateFlow()

    init {
        viewModelScope.launch { repository.luts.refresh() }
    }

    fun choose(camera: CameraDevice) {
        if (camera.id == chosenId.value) return
        chosenId.value = camera.id
        // Results of another camera say nothing about this one.
        mutableBands.value = null
        listOf(mutableClock, mutableNetwork, mutableBand).forEach { task -> if (!task.value.isRunning) task.value = TaskState() }
    }

    fun setClockSync(isOn: Boolean) {
        viewModelScope.launch { repository.preferences.setClockSync(isOn) }
    }

    /** A GoPro takes this over its Wi-Fi, a Sony over Bluetooth. */
    fun setClock() = run(mutableClock, R.string.clock_done) { id ->
        if (!id.startsWith(GOPRO_PREFIX)) setClock(id)
        else if (repository.client.setClock()) SetupResult.Done else SetupResult.Refused
    }
    fun addNetwork(name: String, password: String) = run(mutableNetwork, R.string.network_done) { addNetwork(it, name, password) }
    fun clearNetworkMessage() {
        if (!mutableNetwork.value.isRunning) mutableNetwork.value = TaskState()
    }

    private fun run(state: MutableStateFlow<TaskState>, done: Int, block: suspend CameraSetup.(String) -> SetupResult) {
        if (state.value.isRunning) return
        state.value = TaskState(isRunning = true)
        viewModelScope.launch {
            val device = camera.first()
            val result = if (device == null) SetupResult.Unreachable else repository.setup.block(device.id)
            state.value = TaskState(message = if (result == SetupResult.Done) done else result.text, isProblem = result != SetupResult.Done)
        }
    }

    private val mutableBands = MutableStateFlow<WifiBands?>(null)
    val bands = mutableBands.asStateFlow()
    private val mutableBand = MutableStateFlow(TaskState())
    val band = mutableBand.asStateFlow()

    private var bandCheck: Job? = null

    /** The page does this by itself when it opens. Only somebody who [isAsked] for it needs to hear that a camera is off. */
    fun loadBands(isAsked: Boolean = true) {
        if (mutableBand.value.isRunning && bandCheck?.isActive != true) return
        bandCheck?.cancel()
        mutableBand.value = TaskState(isRunning = true)
        bandCheck = viewModelScope.launch {
            // Two conversations over Bluetooth at once would slow down the one that matters.
            if (!isAsked) isBusyConnecting.first { !it }
            val found = camera.first()?.let { repository.setup.wifiBands(it.id) }
            if (found != null) mutableBands.value = found
            mutableBand.value = if (found == null && isAsked) TaskState(message = R.string.band_unknown, isProblem = true) else TaskState()
        }
    }

    /** The camera has to start its Wi-Fi anew, so an open connection is closed first and opened again afterwards. */
    fun setBand(wanted: WifiBand) {
        if (mutableBand.value.isRunning) return
        if (isBusyConnecting.value) {
            mutableBand.value = TaskState(message = R.string.band_wait, isProblem = true)
            return
        }
        mutableBand.value = TaskState(isRunning = true)
        viewModelScope.launch {
            val device = camera.first() ?: return@launch
            val wasConnected = isConnected.value && repository.lastCamera.first()?.id == device.id
            if (wasConnected) {
                repository.disconnect()
                delay(WIFI_OFF_MILLIS)
            }
            val result = repository.setup.setWifiBand(device.id, wanted)
            if (result == SetupResult.Done) mutableBands.update { it?.copy(current = wanted) }
            mutableBand.value =
                TaskState(message = if (result == SetupResult.Done) R.string.band_done else result.text, isProblem = result != SetupResult.Done)
            if (wasConnected) repository.connect(device)
        }
    }

    fun addLut(uri: Uri) {
        viewModelScope.launch {
            val added = repository.luts.add(uri)
            mutableLut.value = TaskState(
                message = when (added) {
                    LutStore.Added.Yes -> R.string.lut_added
                    LutStore.Added.NotACube -> R.string.lut_not_cube
                    LutStore.Added.TooLarge -> R.string.lut_too_large
                    LutStore.Added.Unreadable -> R.string.lut_unreadable
                },
                isProblem = added != LutStore.Added.Yes,
            )
        }
    }

    fun deleteLut(file: LutFile) {
        viewModelScope.launch { repository.luts.delete(file) }
    }

    fun sendLut(file: LutFile, index: Int) {
        if (mutableLut.value.isRunning) return
        mutableLut.value = TaskState(isRunning = true)
        viewModelScope.launch {
            val content = repository.luts.read(file)
            val result = if (content == null) null else repository.client.importLut(index, file.name, content)
            mutableLut.value = TaskState(
                message = when (result) {
                    LutResult.Done -> R.string.lut_sent
                    LutResult.BadName -> R.string.lut_bad_name
                    LutResult.Busy -> R.string.lut_busy
                    LutResult.TooLarge -> R.string.lut_too_large
                    LutResult.NoAnswer -> R.string.lut_no_answer
                    LutResult.Refused -> R.string.lut_refused
                    null -> R.string.lut_unreadable
                },
                isProblem = result != LutResult.Done,
            )
        }
    }

    fun selectLut(slot: LutSlot) {
        viewModelScope.launch {
            if (!repository.client.selectLut(slot)) mutableLut.value = TaskState(message = R.string.command_refused, isProblem = true)
        }
    }

    private companion object {
        const val WIFI_OFF_MILLIS = 2_500L
    }
}

private val SetupResult.text
    get() = when (this) {
        SetupResult.Done -> R.string.connected
        SetupResult.Unsupported -> R.string.setup_unsupported
        SetupResult.Unreachable -> R.string.setup_unreachable
        SetupResult.Refused -> R.string.command_refused
        SetupResult.WifiBusy -> R.string.band_wait
        SetupResult.NoAnswer -> R.string.setup_no_answer
        SetupResult.NetworkNotFound -> R.string.network_not_found
        SetupResult.WrongPassword -> R.string.network_wrong_password
        SetupResult.NetworkListFull -> R.string.network_list_full
    }
