package io.github.jobersi10.cameracompanion.core

import io.github.jobersi10.cameracompanion.core.takes.ClipDetails
import kotlinx.coroutines.flow.Flow

enum class MediaKind(val mimeType: String) {
    Jpeg("image/jpeg"),
    Heif("image/heif"),
    Raw("image/x-sony-arw"),
    Video("video/mp4"),
}

/** [clip] is only known for videos of cameras that write a timecode. */
data class CameraFile(val id: Long, val name: String, val kind: MediaKind, val size: Long, val clip: ClipDetails? = null)

/**
 * One press of the shutter, which can produce several files such as RAW and JPEG. [preview] is a small version of a video
 * for looking at it, which cameras record next to it if they are told to. It is never imported.
 */
data class CameraShot(val id: Long, val takenAtMillis: Long, val files: List<CameraFile>, val series: ShotSeries? = null, val preview: CameraFile? = null)

enum class SeriesKind { Burst, TimeLapse, Bracket }

/** Shots with the same series were taken together. The camera marks one of them to stand for all. */
data class ShotSeries(val kind: SeriesKind, val id: Int, val isRepresentative: Boolean = false)

/** Puts the shots of each series together, where its first one is. All others stay alone. */
fun groupSeries(shots: List<CameraShot>): List<List<CameraShot>> {
    val groups = LinkedHashMap<Any, MutableList<CameraShot>>()
    // Cameras may count series anew, so only shots of the same day belong together.
    shots.forEach { shot ->
        val key: Any = shot.series?.let { Triple(it.kind, it.id, shot.takenAtMillis.floorDiv(86_400_000L)) } ?: shot.id
        groups.getOrPut(key) { mutableListOf() } += shot
    }
    return groups.values.toList()
}

/** Photos and videos on the camera's card. Nothing here ever changes or deletes them. */
interface CameraLibrary {
    /** Emits a growing list, newest first, and completes when the whole card has been read. */
    fun shots(): Flow<List<CameraShot>>

    /** Encoded image bytes, or null if the camera has none. [isLarge] asks for a screen-sized version. */
    suspend fun thumbnail(file: CameraFile, isLarge: Boolean = false): ByteArray?

    /** Delivers the original file in order, piece by piece, starting at byte [offset]. */
    suspend fun download(file: CameraFile, offset: Long, write: suspend (ByteArray) -> Unit)
}
