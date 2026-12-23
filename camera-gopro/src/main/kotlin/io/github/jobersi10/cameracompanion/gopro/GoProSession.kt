package io.github.jobersi10.cameracompanion.gopro

import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.CameraLibrary
import io.github.jobersi10.cameracompanion.core.CameraShot
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.CaptureResult
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** The camera refused a request, which says nothing about the connection. */
class GoProRefusal(code: Int) : IOException("Camera answered $code")

/** Requests over the camera's own Wi-Fi. A refusal throws [GoProRefusal], and a lost connection any other [IOException]. */
interface GoProHttp {
    suspend fun get(path: String): ByteArray

    /** Delivers a file in order, starting at byte [offset]. */
    suspend fun download(path: String, offset: Long, write: suspend (ByteArray) -> Unit)
}

/**
 * Remote control of a GoPro with the published Open GoPro interface, for HERO9 and newer. Built from the
 * description alone: nobody has tried it with a camera yet.
 */
class GoProSession(
    private val http: GoProHttp,
    /** Asks over Bluetooth what the settings accept right now. Empty while unknown. */
    private val askCapabilities: suspend () -> Map<Int, List<Long>>,
) : CameraLibrary {
    private val mutableStatus = MutableStateFlow(CameraStatus())
    val status = mutableStatus.asStateFlow()
    private val mutableCardChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val cardChanges = mutableCardChanges.asSharedFlow()

    @Volatile
    private var state = GoProState(emptyMap(), emptyMap())
    private var capabilities = emptyMap<Int, List<Long>>()
    private var capabilitiesFor: Any? = null
    private val files = ConcurrentHashMap<Long, GoProFile>()

    suspend fun refresh() {
        val new = parseGoProState(http.get("/gopro/camera/state").decodeToString())
        val old = state
        state = new
        // One setting often decides what another accepts, so any change asks again.
        val situation = new.mode to new.settings
        if (situation != capabilitiesFor) {
            capabilities = askCapabilities()
            if (capabilities.isNotEmpty()) capabilitiesFor = situation
        }
        mutableStatus.value = new.toStatus(capabilities)
        if (old.fact(38) != null && old.cardCount != new.cardCount) mutableCardChanges.tryEmit(Unit)
    }


    suspend fun capture(): CaptureResult {
        if (state.isRecording) return CaptureResult.Rejected
        var isSent = false
        return try {
            enter(GoProMode.Photo)
            if (state.fact(33).let { it != null && it != 0L }) return CaptureResult.NotSaved
            isSent = true
            http.get("/gopro/camera/shutter/start")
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
        if (isRecording && state.mode == GoProMode.Photo) enter(GoProMode.Video)
        http.get("/gopro/camera/shutter/" + if (isRecording) "start" else "stop")
        refresh()
    }

    suspend fun change(kind: SettingKind, option: SettingOption): Boolean = accepted {
        if (kind == SettingKind.ExposureMode) {
            enter(GoProMode.entries.firstOrNull { it.group == option.value } ?: throw GoProRefusal(0))
        } else {
            val setting = state.mode?.settings?.firstOrNull { it.kind == kind && it.id in state.settings } ?: throw GoProRefusal(0)
            http.get("/gopro/camera/setting?setting=${setting.id}&option=${option.value}")
            refresh()
        }
    }

    private suspend fun enter(mode: GoProMode) {
        if (state.mode == mode) return
        http.get("/gopro/camera/presets/set_group?id=${mode.group}")
        // The camera takes a moment, and refuses everything else until then.
        if (!awaitIdle { state.mode == mode }) throw GoProRefusal(0)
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
        val listed = parseGoProMedia(http.get("/gopro/media/list").decodeToString())
        val shots = mutableListOf<CameraShot>()
        listed.forEachIndexed { index, file ->
            val size = file.size ?: sizeOf(file) ?: return@forEachIndexed
            files[file.id] = file
            shots += file.toShot(size)
            if (index % EMIT_EVERY == 0) emit(shots.toList())
        }
        emit(shots.toList())
    }

    private suspend fun sizeOf(file: GoProFile): Long? = try {
        JSONObject(http.get("/gopro/media/info?path=${file.path}").decodeToString()).optLong("s").takeIf { it > 0 }
    } catch (_: GoProRefusal) {
        null
    } catch (_: JSONException) {
        null
    }

    override suspend fun thumbnail(file: CameraFile, isLarge: Boolean): ByteArray? = try {
        http.get("/gopro/media/${if (isLarge) "screennail" else "thumbnail"}?path=${pathOf(file)}").takeIf { it.isNotEmpty() }
    } catch (_: GoProRefusal) {
        null
    }

    override suspend fun download(file: CameraFile, offset: Long, write: suspend (ByteArray) -> Unit) =
        http.download("/videos/DCIM/${pathOf(file)}", offset, write)

    private suspend fun pathOf(file: CameraFile): String {
        // A new connection starts without the list.
        if (!files.containsKey(file.id)) parseGoProMedia(http.get("/gopro/media/list").decodeToString()).forEach { files[it.id] = it }
        return files[file.id]?.path ?: throw IOException("The file is no longer on the card")
    }

    private companion object {
        const val IDLE_POLL_MILLIS = 300L
        const val IDLE_TIMEOUT_MILLIS = 15_000L
        const val EMIT_EVERY = 25
    }
}
