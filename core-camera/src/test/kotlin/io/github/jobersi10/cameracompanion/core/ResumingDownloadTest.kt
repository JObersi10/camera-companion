package io.github.jobersi10.cameracompanion.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class ResumingDownloadTest {
    private val camera = CameraDevice("id", "Camera")
    private val connected = ConnectionState.Connected(camera, CameraCapabilities(true, true))
    private val content = ByteArray(100) { it.toByte() }
    private val file = CameraFile(1, "A.JPG", MediaKind.Jpeg, 100)
    private val offsets = mutableListOf<Long>()

    /** Sends ten bytes at a time and fails whenever [failAt] holds the current position. */
    private inner class Client(val failAt: MutableList<Long>) : CameraClient {
        override val state = MutableStateFlow<ConnectionState>(connected)
        override val status = MutableStateFlow(CameraStatus())
        override val cardChanges = emptyFlow<Unit>()
        override suspend fun download(file: CameraFile, offset: Long, write: suspend (ByteArray) -> Unit) {
            offsets += offset
            var position = offset
            while (position < file.size) {
                if (failAt.remove(position)) throw IOException("dropped")
                write(content.copyOfRange(position.toInt(), position.toInt() + 10))
                position += 10
            }
        }

        override fun connect(device: CameraDevice) = Unit
        override fun disconnect() = Unit
        override suspend fun capture() = CaptureResult.Rejected
        override fun liveView(): Flow<LiveViewFrame> = emptyFlow()
        override suspend fun change(kind: SettingKind, option: SettingOption) = false
        override suspend fun focusAt(x: Float, y: Float) = false
        override suspend fun cancelFocus() = Unit
        override suspend fun setRecording(isRecording: Boolean) = false
        override fun shots(): Flow<List<CameraShot>> = emptyFlow()
        override suspend fun thumbnail(file: CameraFile, isLarge: Boolean): ByteArray? = null
    }

    @Test
    fun `continues from the last byte once the camera is back`() = runTest {
        val client = Client(mutableListOf(30L))
        val output = ByteArrayOutputStream()
        launch {
            delay(500)
            client.state.value = ConnectionState.Reconnecting(camera, 1, 6)
            delay(20_000)
            client.state.value = connected
        }
        client.downloadResuming(file) { output.write(it) }
        assertArrayEquals(content, output.toByteArray())
        assertEquals(listOf(0L, 30L), offsets)
        assertTrue(currentTime >= 20_000)
    }

    @Test
    fun `gives up when the connection is gone for good`() = runTest {
        val client = Client(mutableListOf(30L))
        client.state.value = ConnectionState.Failed(camera, CameraFailure.ConnectionLost)
        expectFailure("dropped") { client.downloadResuming(file) { } }
        assertEquals(1, offsets.size)
    }

    @Test
    fun `gives up when a file never makes progress`() = runTest {
        val client = Client(MutableList(10) { 0L })
        expectFailure("dropped") { client.downloadResuming(file) { } }
        assertEquals(3, offsets.size)
    }

    @Test
    fun `a full phone is not retried`() = runTest {
        expectFailure("disk full") { Client(mutableListOf()).downloadResuming(file) { throw IOException("disk full") } }
        assertEquals(1, offsets.size)
    }

    private suspend fun expectFailure(message: String, block: suspend () -> Unit) {
        try {
            block()
            fail("Expected a failure")
        } catch (error: IOException) {
            assertEquals(message, error.message)
        }
    }

    @Test
    fun `a camera that says it is finished without sending anything is not asked for ever`() = runTest {
        val larger = file.copy(size = 200)
        val client = Client(mutableListOf())
        val silent = object : CameraClient by client {
            override suspend fun download(file: CameraFile, offset: Long, write: suspend (ByteArray) -> Unit) {
                offsets += offset
                if (offset == 0L) write(content)
            }
        }
        try {
            silent.downloadResuming(larger) { }
            fail("Half a file counts as a whole one")
        } catch (_: IOException) {
            assertEquals(listOf(0L, 100L, 100L, 100L), offsets)
        }
    }
}
