package io.github.jobersi10.cameracompanion

import io.github.jobersi10.cameracompanion.ui.cubeOf
import io.github.jobersi10.cameracompanion.ui.exactClock
import io.github.jobersi10.cameracompanion.ui.shuttleSpeed
import io.github.jobersi10.cameracompanion.video.VideoFacts
import io.github.jobersi10.cameracompanion.video.Waveform
import io.github.jobersi10.cameracompanion.video.countedRate
import io.github.jobersi10.cameracompanion.video.findSonyNotes
import io.github.jobersi10.cameracompanion.video.meterLevel
import io.github.jobersi10.cameracompanion.video.sonyFacts
import io.github.jobersi10.cameracompanion.video.sonyStart
import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoTest {
    /** Written for this test, in the form that the cameras use. */
    private val notes = """<NonRealTimeMeta xmlns="urn"><LtcChangeTable tcFps="30" halfStep="false"><LtcChange frameCount="0" value="60144903" status="increment"/></LtcChangeTable>
        <CreationDate value="2026-01-02T03:04:05+01:00"/><Device manufacturer="Sony" modelName="ILCE-6700" serialNo="0"/><Lens modelName="E 16-50mm"/>
        <AcquisitionRecord><Group name="CameraUnitMetadataSet"><Item name="CaptureGammaEquation" value="s-log3-cine"/><Item name="Empty" value=""/></Group></AcquisitionRecord></NonRealTimeMeta>"""

    private fun box(name: String, content: ByteArray) = ByteBuffer.allocate(8 + content.size).putInt(8 + content.size).put(name.toByteArray()).put(content).array()

    @Test
    fun `what a Sony camera wrote is found at the end of the file`() {
        val file = File.createTempFile("clip", ".mp4").apply { deleteOnExit() }
        file.writeBytes(box("ftyp", ByteArray(12)) + box("mdat", ByteArray(5_000)) + box("meta", ByteArray(20) + notes.toByteArray() + ByteArray(8)))
        val found = file.inputStream().channel.use(::findSonyNotes)!!
        assertEquals("03:49:14;20", sonyStart(found).toString())
        val facts = sonyFacts(found).associate { it.name to it.value }
        assertEquals(mapOf("Camera" to "Sony ILCE-6700", "Lens" to "E 16-50mm", "Recorded" to "2026-01-02 03:04:05+01:00", "Capture Gamma Equation" to "s-log3-cine"), facts)
        file.writeBytes(box("ftyp", ByteArray(12)) + byteArrayOf(0, 0, 0, 3, 1, 1, 1, 1))
        assertNull(file.inputStream().channel.use(::findSonyNotes))
    }

    @Test
    fun `the player shows the camera's timecode`() {
        val facts = VideoFacts(3840, 2160, "H.265", 59.94f, 10_000, 100_000_000, null, null, emptyList(), sonyStart(notes))
        assertEquals("03:49:14;20", facts.timecodeAt(0).toString())
        assertEquals("03:49:15;20", facts.timecodeAt(1_001).toString())
        assertEquals(listOf(30, 30, 24, 25, 25), listOf(119.88f, 59.94f, 23.976f, 50f, 25f).map(::countedRate))
    }

    @Test
    fun `bars show the loudest moment and meters count in decibels`() {
        val wave = Waveform(floatArrayOf(0f, 0.5f, 0.1f, 0.2f), floatArrayOf(0f, 0f, 0f, 0.9f))
        assertEquals(listOf(0.5f, 0.9f), wave.bars(2).toList())
        assertEquals(0.5f to 0f, wave.levelAt(25))
        assertEquals(0f to 0f, wave.levelAt(5_000))
        assertEquals(8, wave.bars(8).size)
        assertEquals(1f, meterLevel(1f), 0f)
        assertEquals(0.9f, meterLevel(0.501f), 0.01f)
        assertEquals(0f, meterLevel(0f), 0f)
    }

    @Test
    fun `the shuttle rests in the middle and is fast at the ends`() {
        assertEquals(0f, shuttleSpeed(0.05f), 0f)
        assertEquals(8f, shuttleSpeed(1f), 0f)
        assertEquals(-8f, shuttleSpeed(-1f), 0f)
        assertTrue(shuttleSpeed(0.35f) in 0.8f..1.1f)
        assertEquals("1:05.25", exactClock(65_250))
    }

    @Test
    fun `a LUT reaches the player with red, green and blue in their places`() {
        // Swaps red and blue.
        val lines = sequenceOf("LUT_3D_SIZE 2") + (0..7).asSequence().map { "${it shr 2} ${it shr 1 and 1} ${it and 1}" }
        val cube = cubeOf(ColorTable.parse(lines)!!, 3)
        assertEquals(0xff0000ff.toInt(), cube[2][0][0])
        assertEquals(0xffff0000.toInt(), cube[0][0][2])
        assertEquals(0xff00ff00.toInt(), cube[0][2][0])
    }
}
