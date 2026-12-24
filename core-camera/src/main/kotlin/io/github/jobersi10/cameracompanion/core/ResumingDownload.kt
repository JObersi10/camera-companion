package io.github.jobersi10.cameracompanion.core

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.io.IOException

/**
 * Downloads [file] and, if the connection drops, waits for it to return and continues where it
 * stopped. Gives up when the connection does, or after [maxStalls] failures in a row without progress.
 */
suspend fun CameraClient.downloadResuming(
    file: CameraFile,
    maxStalls: Int = 3,
    write: suspend (ByteArray) -> Unit,
) {
    var received = 0L
    var stalls = 0
    while (received < file.size) {
        val before = received
        try {
            download(file, received) { bytes ->
                try {
                    write(bytes)
                } catch (error: IOException) {
                    throw StorageException(error)
                }
                received += bytes.size
            }
            // A camera that says it is finished too early would otherwise be asked for ever.
            if (received == before) throw IOException("The camera sent nothing")
        } catch (error: StorageException) {
            throw error.reason
        } catch (error: IOException) {
            stalls = if (received > before) 1 else stalls + 1
            if (stalls >= maxStalls) throw error
            // A failed transfer is noticed slightly before the lost connection behind it.
            delay(SETTLE_MILLIS)
            val next = state.first { it !is ConnectionState.Connecting && it !is ConnectionState.Reconnecting }
            if (next !is ConnectionState.Connected) throw error
        }
    }
}

/** Marks problems on the phone, such as a full disk, which reconnecting cannot fix. */
private class StorageException(val reason: IOException) : Exception(reason)

private const val SETTLE_MILLIS = 1_500L
