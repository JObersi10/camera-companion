package io.github.jobersi10.cameracompanion.core.takes

import io.github.jobersi10.cameracompanion.core.CameraCapabilities
import io.github.jobersi10.cameracompanion.core.CameraDevice
import io.github.jobersi10.cameracompanion.core.CameraSetting
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TakesTest {
    /** As an α6700 wrote it for a clip of 165 pictures. */
    private val clip = ClipDetails(Timecode.ofSony(0x60144903)!!, Timecode.ofSony(0x44204903)!!, FrameRate(29_970))

    @Test
    fun `reads the timecode of a real clip`() {
        assertEquals("03:49:14;20", clip.start.toString())
        assertEquals("03:49:20;04", clip.end.toString())
        assertEquals(5_506, clip.durationMillis)
        assertEquals("29.97", clip.rate.label)
    }

    @Test
    fun `drop-frame leaves out two numbers a minute, except every tenth`() {
        val before = Timecode(0, 0, 59, 29, isDropFrame = true).toFrames(30)
        assertEquals("00:01:00;02", Timecode.of(before + 1, 30, true).toString())
        assertEquals("00:10:00;00", Timecode.of(Timecode(0, 9, 59, 29, true).toFrames(30) + 1, 30, true).toString())
        for (frames in 0L until 200_000L step 977) assertEquals(frames, Timecode.of(frames, 30, true).toFrames(30))
    }

    private val states = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    private val statuses = MutableStateFlow(CameraStatus())
    private val saved = mutableMapOf<String, RecordingSession>()
    private val store = object : SessionStore {
        override suspend fun load() = saved.values.toList()
        override suspend fun save(session: RecordingSession) { saved[session.id] = session }
        override suspend fun delete(session: RecordingSession) { saved.remove(session.id) }
    }

    private fun TestScope.logger() = TakeLogger(backgroundScope, store, { currentTime }, { 1_000_000 + currentTime }).also {
        backgroundScope.launch { it.run(states, statuses) }
        runCurrent()
    }

    private fun TestScope.camera(isRecording: Boolean, seconds: Int? = null) {
        states.value = ConnectionState.Connected(CameraDevice("a", "Camera"), CameraCapabilities(canCapture = true, canLiveView = true, model = "ILCE-6700"))
        val setting = SettingOption(1, "4K").let { CameraSetting(SettingKind.Resolution, it, listOf(it)) }
        statuses.value = CameraStatus(listOf(setting), isRecording = isRecording, recordingSeconds = seconds)
        runCurrent()
    }

    @Test
    fun `a take is noted from start to stop, with what was marked`() = runTest {
        val logger = logger()
        camera(isRecording = false)
        advanceTimeBy(5_000)
        camera(isRecording = true)
        advanceTimeBy(3_000)
        logger.mark(MarkerKind.Good)
        advanceTimeBy(2_000)
        camera(isRecording = false)
        val take = logger.sessions.value.single()
        assertEquals(5_000L, take.durationMillis)
        assertEquals(StartSource.Seen, take.startSource)
        assertEquals(3_000L, take.markers.single().atMillis)
        assertEquals("1" to 2, logger.next.value)
        // Afterwards, a verdict still belongs to the take that just ended.
        logger.mark(MarkerKind.Bad)
        assertEquals(MarkerKind.Bad, logger.sessions.value.single().verdict)
        runCurrent()
        assertEquals(2, saved.values.single().markers.size)
    }

    @Test
    fun `connecting late, the camera's own seconds tell when it began`() = runTest {
        val logger = logger()
        advanceTimeBy(20_000)
        camera(isRecording = true, seconds = 12)
        assertEquals(StartSource.Counted, logger.sessions.value.single().startSource)
        advanceTimeBy(300)
        camera(isRecording = true, seconds = 13)
        assertEquals(13_000f, logger.elapsed()!!.toFloat(), 400f)
    }

    @Test
    fun `videos on the card are matched by time, or by length when the clock is wrong`() {
        fun session(id: String, start: Long, length: Long) = RecordingSession(id, "a", "Camera", start, StartSource.Seen, durationMillis = length)
        val sessions = listOf(session("late", 500_000, 5_600), session("early", 100_000, 30_000))
        val onTime = matchClips(sessions, listOf(CardClip("C2.MP4", 501_000, clip), CardClip("C1.MP4", 100_500, null)), { it })
        assertEquals("C2.MP4", onTime["late"]!!.name)
        assertEquals("C1.MP4", onTime["early"]!!.name)
        val wrongClock = matchClips(sessions, listOf(CardClip("X.MP4", 9_000_000, clip)), { it })
        assertEquals("X.MP4", wrongClock["late"]!!.name)
        assertNull(wrongClock["early"])
    }

    @Test
    fun `a marker has the camera's timecode once the clip is known`() {
        val session = RecordingSession("1", "a", "Camera", 0, StartSource.Seen, durationMillis = 5_505)
        assertNull(session.timecodeAt(2_000))
        assertEquals("03:49:16;20", session.copy(details = clip).timecodeAt(2_002).toString())
    }
}
