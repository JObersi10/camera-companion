package io.github.jobersi10.cameracompanion.core

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionSupervisorTest {
    private val camera = CameraDevice("id", "Camera")
    private val capabilities = CameraCapabilities(canCapture = true, canLiveView = true)
    private val states = mutableListOf<ConnectionState>()

    @Test
    fun `first connection failure is reported without retrying`() = runTest {
        var calls = 0
        ConnectionSupervisor().run(camera, states::add) {
            calls++
            throw CameraException(CameraFailure.CameraNotFound, "gone")
        }
        assertEquals(1, calls)
        assertEquals(listOf(ConnectionState.Failed(camera, CameraFailure.CameraNotFound)), states)
    }

    @Test
    fun `a camera that throws the phone out at first is tried once more`() = runTest {
        var calls = 0
        ConnectionSupervisor().run(camera, states::add) {
            calls++
            throw CameraException(CameraFailure.CameraRefused, "still busy")
        }
        assertEquals(2, calls)
        assertEquals(ConnectionState.Failed(camera, CameraFailure.CameraRefused), states.last())
    }

    @Test
    fun `dropped connection reconnects and resets the attempt count`() = runTest {
        var calls = 0
        ConnectionSupervisor(maxAttempts = 2).run(camera, states::add) { onConnected ->
            calls++
            when (calls) {
                1, 3 -> onConnected(capabilities)
                5 -> throw CameraException(CameraFailure.WifiOff, "off")
                else -> throw CameraException(CameraFailure.CameraNotFound, "gone")
            }
        }
        assertEquals(5, calls)
        val attempts = states.filterIsInstance<ConnectionState.Reconnecting>().map { it.attempt }
        assertEquals(listOf(1, 2, 1, 2), attempts)
        assertEquals(ConnectionState.Failed(camera, CameraFailure.WifiOff), states.last())
    }

    @Test
    fun `gives up after the maximum number of attempts`() = runTest {
        var calls = 0
        ConnectionSupervisor(maxAttempts = 3).run(camera, states::add) { onConnected ->
            if (++calls == 1) onConnected(capabilities)
            else throw CameraException(CameraFailure.CameraNotFound, "gone")
        }
        assertEquals(4, calls)
        assertTrue(states.last() is ConnectionState.Failed)
    }

    @Test
    fun `while files are on their way it tries longer, but not for a camera that was never there`() = runTest {
        var calls = 0
        ConnectionSupervisor(isNeeded = { true }).run(camera, states::add) { onConnected ->
            if (++calls == 1) onConnected(capabilities)
            else throw CameraException(CameraFailure.CameraNotFound, "gone")
        }
        assertEquals(6, calls)
        calls = 0
        ConnectionSupervisor(isNeeded = { true }).run(camera, states::add) { calls++; throw CameraException(CameraFailure.CameraNotFound, "gone") }
        assertEquals(1, calls)
    }
}
