package io.github.jobersi10.cameracompanion.core.takes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TakeExportsTest {
    private val dropFrame = ClipDetails(Timecode(3, 49, 14, 20, true), Timecode(3, 49, 20, 4, true), FrameRate(29_970))
    private fun take(number: Int, clip: String?, details: ClipDetails?, vararg markers: RecordingMarker) = RecordingSession(
        "$number", "a", "ILCE-6700", number * 100_000L, StartSource.Seen, details?.durationMillis ?: 5_000, scene = "4B", take = number, clip = clip, details = details, markers = markers.toList(),
    )

    private val exports = TakeExports(
        listOf(
            take(2, "C0002.MP4", dropFrame, RecordingMarker("c", 1_000, MarkerKind.Bad, "=plane, \"loud\""), RecordingMarker("d", 1_000, MarkerKind.Note)),
            take(1, "C0001.MP4", dropFrame, RecordingMarker("a", 2_002, MarkerKind.Good, "smile"), RecordingMarker("b", 99_000, MarkerKind.Favourite)),
            take(3, null, null, RecordingMarker("e", 500, MarkerKind.Review)),
        ),
        "Day 1", { it.name },
    )

    @Test
    fun `the clips follow each other in the order they were filmed`() {
        val lines = exports.clipList().split("\r\n")
        assertEquals("TITLE: Day 1", lines[0])
        assertEquals("FCM: DROP FRAME", lines[1])
        // The end is the first picture that is not part of the clip any more.
        assertEquals("001  C0001    V     C        03:49:14;20 03:49:20;05 01:00:00;00 01:00:05;15", lines[3])
        assertEquals("* FROM CLIP NAME: C0001.MP4", lines[4])
        assertEquals("* COMMENT: Scene 4B Take 1", lines[5])
        assertEquals("002  C0002    V     C        03:49:14;20 03:49:20;05 01:00:05;15 01:00:11;00", lines[7])
    }

    @Test
    fun `markers have their colour, and never share a picture`() {
        val lines = exports.markerList().split("\r\n")
        assertEquals("001  001      V     C        01:00:02;00 01:00:02;01 01:00:02;00 01:00:02;01  ", lines[3])
        assertEquals("Good, smile, Scene 4B Take 1 |C:ResolveColorGreen |M:Good |D:1", lines[4])
        // A mark after the end belongs to the last picture.
        assertTrue(lines[6].startsWith("002  001      V     C        01:00:05;14 "))
        assertTrue(lines[9].contains(" 01:00:06;15 ") && lines[12].contains(" 01:00:06;16 "))
        assertTrue(lines[10].contains("ResolveColorRed") && lines[13].contains("ResolveColorBlue"))
    }

    @Test
    fun `tables survive commas, quotes and formulas`() {
        val metadata = exports.metadata().trim().split("\r\n")
        assertEquals("C0001.MP4,03:49:14;20,03:49:20;04,4B,1,true,Yellow,\"Good,Favourite\",smile", metadata[1])
        assertEquals("C0002.MP4,03:49:14;20,03:49:20;04,4B,2,,Orange,\"Bad,Note\",\"'=plane, \"\"loud\"\"\"", metadata[2])
        assertEquals(3, metadata.size)
        val notes = exports.notes().trim().split("\r\n")
        assertEquals("C0001.MP4,ILCE-6700,4B,1,0:02.0,03:49:16;20,Good,smile", notes[1])
        assertEquals(",ILCE-6700,4B,3,0:00.5,,Review,", notes.last())
    }

    @Test
    fun `subtitles and Final Cut files hold the notes`() {
        assertTrue(exports.subtitles().startsWith("1\r\n00:00:02,002 --> 00:00:05,"))
        val xml = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(exports.finalCut().replace("<!DOCTYPE fcpxml>", "").byteInputStream())
        val clips = xml.getElementsByTagName("asset-clip")
        assertEquals(2, clips.length)
        assertEquals(clips.item(0).attributes.getNamedItem("ref").nodeValue, "r1")
        assertEquals(4, xml.getElementsByTagName("marker").length)
        assertEquals("Good: smile", xml.getElementsByTagName("marker").item(0).attributes.getNamedItem("value").nodeValue)
    }

    @Test
    fun `without known clips there are notes but no timeline`() {
        val without = TakeExports(listOf(take(3, null, null, RecordingMarker("e", 500, MarkerKind.Review))), "Day 2", { it.name })
        assertFalse(without.hasTimeline)
        assertEquals(listOf("Day 2 metadata.csv", "Day 2 notes.csv"), without.all().map { it.name })
        assertEquals(6, exports.all().size)
    }

    @Test
    fun `sixty pictures a second still count to thirty`() {
        val fast = ClipDetails(Timecode(1, 0, 0, 0), Timecode(1, 0, 9, 29), FrameRate(59_940))
        val list = TakeExports(listOf(take(1, "C1.MP4", fast)), "X", { it.name }).clipList()
        assertTrue(list, list.contains("01:00:00:00 01:00:10:00 01:00:00:00 01:00:10:00"))
    }
}
