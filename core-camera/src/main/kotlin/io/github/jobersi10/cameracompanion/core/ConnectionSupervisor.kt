package io.github.jobersi10.cameracompanion.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Runs [session] until it ends, reconnecting once after a drop and then leaving it to the user. While [isNeeded], for
 * example because files are on their way, it tries longer. A first connection that never
 * succeeded is only tried again when the camera refused, because the user is watching and can act on any other reason.
 */
class ConnectionSupervisor(
    private val maxAttempts: Int = 1,
    private val isNeeded: () -> Boolean = { false },
    private val backoffMillis: (attempt: Int) -> Long = { attempt -> minOf(1_000L shl (attempt - 1), 15_000L) },
) {
    suspend fun run(
        device: CameraDevice,
        publish: (ConnectionState) -> Unit,
        session: suspend (onConnected: (CameraCapabilities) -> Unit) -> Unit,
    ) {
        var everConnected = false
        var attempt = 0
        while (true) {
            val failure = try {
                session { capabilities ->
                    everConnected = true
                    attempt = 0
                    publish(ConnectionState.Connected(device, capabilities))
                }
                CameraFailure.ConnectionLost
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: CameraException) {
                error.failure
            }
            // A camera that still holds an earlier connection throws the phone out once, and takes it back right after.
            val isWorthAnother = everConnected || failure == CameraFailure.CameraRefused
            val most = if (everConnected && isNeeded()) maxOf(maxAttempts, NEEDED_ATTEMPTS) else maxAttempts
            if (!isWorthAnother || !failure.isRetryable || attempt >= most) {
                publish(ConnectionState.Failed(device, failure))
                return
            }
            attempt++
            publish(ConnectionState.Reconnecting(device, attempt, most))
            delay(backoffMillis(attempt))
        }
    }

    private companion object {
        /** About a minute, with the time that joining the Wi-Fi takes. */
        const val NEEDED_ATTEMPTS = 5
    }
}
