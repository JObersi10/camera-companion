package io.github.jobersi10.cameracompanion.gopro

import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.CameraLibrary
import io.github.jobersi10.cameracompanion.core.CameraSetting
import io.github.jobersi10.cameracompanion.core.CameraShot
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.CaptureResult
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import java.io.IOException
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull

/** The camera refused a request, which says nothing about the connection. */
class GoProRefusal(code: Int) : IOException("Camera answered $code")

/** Requests over the camera's own Wi-Fi. A refusal throws [GoProRefusal], and a lost connection any other [IOException]. */
interface GoProHttp {
    suspend fun get(path: String): ByteArray

    /** How large a file is, or null when the camera does not say. */
    suspend fun size(path: String): Long?

    /** Delivers a file in order, starting at byte [offset]. */
    suspend fun download(path: String, offset: Long, write: suspend (ByteArray) -> Unit)
}

/** Remote control of a GoPro. Tried with a HERO7 Black. Newer models were built from their description alone. */
class GoProSession(
    private val http: GoProHttp,
    private val language: GoProLanguage,
) : CameraLibrary {
    private val mutableStatus = MutableStateFlow(CameraStatus())
    val status = mutableStatus.asStateFlow()
    private val mutableCardChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val cardChanges = mutableCardChanges.asSharedFlow()

    @Volatile
    private var state = GoProState(emptyMap(), emptyMap())
    private val mode get() = language.modeOf(state)
    private val files = ConcurrentHashMap<Long, GoProFile>()

    suspend fun refresh() {
        val new = parseGoProState(http.get(language.statePath).decodeToString())
        val old = state
        state = new
        val offered = language.settingsOf(new).mapNotNull { setting ->
            if (setting.id in new.settings) setting.toCameraSetting(new, language.accepted(setting, new)) else null
        }.distinctBy { it.kind }
        val subMode = language.subModeOf(new)
        val modes = mode?.let { now ->
            // The kind of the mode says more, so it stands on the button.
            val current = language.optionFor(now).let { option -> subMode?.let { option.copy(short = it.current.label) } ?: option }
            CameraSetting(SettingKind.ExposureMode, current, GoProMode.entries.map(language::optionFor))
        }
        mutableStatus.value = new.toStatus(listOfNotNull(modes, subMode) + offered, isRecording())
        if (old.fact(38) != null && old.cardCount != new.cardCount) mutableCardChanges.tryEmit(Unit)
    }

    private fun isRecording() = state.isEncoding && !language.takesPhotos(state)

    suspend fun capture(): CaptureResult {
        // A time lapse goes on until the shutter is pressed again, like on the camera itself.
        if (mode == GoProMode.Series && !language.takesPhotos(state)) {
            return if (setRecording(!isRecording())) CaptureResult.Captured else CaptureResult.Rejected
        }
        if (isRecording()) return CaptureResult.Rejected
        var isSent = false
        return try {
            if (!language.takesPhotos(state)) enter(GoProMode.Photo)
            if (state.hasCardProblem) return CaptureResult.NotSaved
            isSent = true
            http.get(language.shutterPath(isOn = true))
            if (awaitIdle()) CaptureResult.Captured else CaptureResult.Uncertain
        } catch (_: GoProRefusal) {
            CaptureResult.Rejected
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            if (isSent) CaptureResult.Uncertain else CaptureResult.Rejected
        }
    }

    suspend fun setRecording(isRecording: Boolean): Boolean = accepted {
        if (isRecording && language.takesPhotos(state)) enter(GoProMode.Video)
        http.get(language.shutterPath(isRecording))
        refresh()
    }

    suspend fun change(kind: SettingKind, option: SettingOption): Boolean = accepted {
        if (kind == SettingKind.ExposureMode) {
            enter(GoProMode.entries.firstOrNull { it.option.value == option.value } ?: throw GoProRefusal(0))
        } else if (kind == SettingKind.SubMode) {
            http.get(mode?.let { language.subModePath(it, option.value) } ?: throw GoProRefusal(0))
            if (!awaitIdle { language.subModeOf(state)?.current?.value == option.value }) throw GoProRefusal(0)
        } else {
            val setting = language.settingsOf(state).firstOrNull { it.kind == kind && it.id in state.settings } ?: throw GoProRefusal(0)
            http.get(language.settingPath(setting.id, option.value))
            refresh()
        }
    }

    suspend fun setClock(now: LocalDateTime): Boolean = accepted { http.get(language.clockPath(now)) }

    private suspend fun enter(wanted: GoProMode) {
        if (mode == wanted) return
        http.get(language.modePath(wanted))
        // The camera takes a moment, and refuses everything else until then.
        if (!awaitIdle { mode == wanted }) throw GoProRefusal(0)
    }

    private suspend fun awaitIdle(isDone: () -> Boolean = { true }): Boolean = withTimeoutOrNull(IDLE_TIMEOUT_MILLIS) {
        do {
            delay(IDLE_POLL_MILLIS)
            refresh()
        } while (state.isBusy || !isDone())
        true
    } ?: false

    private suspend fun accepted(block: suspend () -> Unit): Boolean = try {
        block()
        true
    } catch (_: GoProRefusal) {
        false
    }

    override fun shots(): Flow<List<CameraShot>> = flow {
        emit(emptyList())
        val listed = parseGoProMedia(http.get(language.mediaPath).decodeToString())
        val shots = mutableListOf<CameraShot>()
        listed.forEachIndexed { index, file ->
            val size = file.size ?: sizeOf(file) ?: return@forEachIndexed
            remember(file)
            shots += file.toShot(size)
            if (index % EMIT_EVERY == 0) emit(shots.toList())
        }
        emit(shots.toList())
    }

    private suspend fun sizeOf(file: GoProFile): Long? = try {
        language.sizeOf(http, file.path)
    } catch (_: GoProRefusal) {
        null
    }

    override suspend fun thumbnail(file: CameraFile, isLarge: Boolean): ByteArray? = try {
        http.get(language.thumbnailPath(pathOf(file), isLarge)).takeIf { it.isNotEmpty() }
    } catch (_: GoProRefusal) {
        null
    }

    override suspend fun download(file: CameraFile, offset: Long, write: suspend (ByteArray) -> Unit) =
        http.download(FILES + pathOf(file), offset, write)

    private fun remember(file: GoProFile) {
        files[file.id] = file
        file.preview?.let { files[it.id] = it }
    }

    private suspend fun pathOf(file: CameraFile): String {
        // A new connection starts without the list.
        if (!files.containsKey(file.id)) parseGoProMedia(http.get(language.mediaPath).decodeToString()).forEach(::remember)
        return files[file.id]?.path ?: throw IOException("The file is no longer on the card")
    }

    private companion object {
        const val IDLE_POLL_MILLIS = 300L
        const val IDLE_TIMEOUT_MILLIS = 15_000L
        const val EMIT_EVERY = 25
    }
}
