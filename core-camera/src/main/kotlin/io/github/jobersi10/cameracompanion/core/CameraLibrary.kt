package io.github.jobersi10.cameracompanion.core

import kotlinx.coroutines.flow.Flow

enum class MediaKind(val mimeType: String) {
    Jpeg("image/jpeg"),
    Heif("image/heif"),
    Raw("image/x-sony-arw"),
    Video("video/mp4"),
}

data class CameraFile(val id: Long, val name: String, val kind: MediaKind, val size: Long)

/** One press of the shutter, which can produce several files such as RAW and JPEG. */
data class CameraShot(val id: Long, val takenAtMillis: Long, val files: List<CameraFile>)

/** Photos and videos on the camera's card. Nothing here ever changes or deletes them. */
interface CameraLibrary {
    /** Emits a growing list, newest first, and completes when the whole card has been read. */
    fun shots(): Flow<List<CameraShot>>

    /** Encoded image bytes, or null if the camera has none. [isLarge] asks for a screen-sized version. */
    suspend fun thumbnail(file: CameraFile, isLarge: Boolean = false): ByteArray?

    /** Delivers the original file in order, piece by piece, starting at byte [offset]. */
    suspend fun download(file: CameraFile, offset: Long, write: suspend (ByteArray) -> Unit)
}
