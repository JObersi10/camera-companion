package app.jobersi10.cameracompanion.media

import com.drew.imaging.tiff.TiffMetadataReader
import com.drew.metadata.exif.ExifIFD0Directory
import com.drew.metadata.exif.ExifSubIFDDirectory
import com.drew.metadata.exif.GpsDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class RawFileTest {
    private fun head(text: String) = text.toByteArray(Charsets.ISO_8859_1).copyOf(16)

    @Test
    fun `RAW files of all makers are told apart from usual pictures`() {
        val raw = listOf("II*\u0000", "MM\u0000*", "\u0000\u0000\u0000\u0018ftypcrx ", "FUJIFILMCCD-RAW ", "IIU\u0000", "IIRO", "IIRS", "MMOR", "\u0000MRM", "II\u001a\u0000\u0000\u0000HEAPCCDR")
        raw.forEach { assertTrue(it, mayBeRaw(head(it))) }
        val others = listOf("\u00ff\u00d8\u00ff\u00e1", "\u0089PNG", "RIFF", "GIF89a", "\u0000\u0000\u0000\u0018ftypheix", "\u0000\u0000\u0000\u0018ftypmp42")
        others.forEach { assertFalse(it, mayBeRaw(head(it))) }
    }

    @Test
    fun `previews are sorted, and those outside the file are left out`() {
        val found = previewsOf(longArrayOf(5, 6000, 500, 300, 100, 50, 900, 200, 0, 10), fileSize = 1000)
        assertEquals(listOf(EmbeddedJpeg(100, 50), EmbeddedJpeg(500, 300)), found.jpegs)
        assertEquals(8, found.orientation)
        assertFalse(found.isSony)
        assertEquals(1, previewsOf(longArrayOf(0, 6000), 1000).orientation)
    }

    @Test
    fun `a picture that is on its side already is not turned again`() {
        assertTrue(needsTurn(6000, 4000, 6))
        assertFalse(needsTurn(4000, 6000, 8))
        assertTrue(needsTurn(6000, 4000, 3))
    }

    private fun tiff(vararg entries: Pair<Int, Any>): ByteArray {
        val out = ByteBuffer.allocate(400).order(ByteOrder.LITTLE_ENDIAN)
        out.put("II".toByteArray()).putShort(42).putInt(8).putShort(entries.size.toShort())
        var place = 200
        entries.forEach { (tag, value) ->
            out.putShort(tag.toShort())
            when (value) {
                is Int -> out.putShort(3).putInt(1).putInt(value)
                is String -> {
                    val text = value.toByteArray() + 0
                    out.putShort(2).putInt(text.size)
                    if (text.size <= 4) out.put(text.copyOf(4)) else out.putInt(place)
                    if (text.size > 4) text.forEach { out.put(place++, it) }
                }
                is Pair<*, *> -> {
                    out.putShort(5).putInt(1).putInt(place)
                    out.putInt(place, value.first as Int).putInt(place + 4, value.second as Int)
                    place += 8
                }
            }
        }
        return out.array()
    }

    private fun box(type: String, vararg parts: ByteArray): ByteArray {
        val content = parts.fold(ByteArray(0)) { all, part -> all + part }
        return ByteBuffer.allocate(8).putInt(8 + content.size).put(type.toByteArray()).array() + content
    }

    private val canon = "85c0b687820f11e08111f4ce462b6a48".chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun cr3(vararg parts: ByteArray) =
        box("ftyp", "crx ".toByteArray(), ByteArray(12)) + box("moov", box("uuid", canon, box("CNCV", ByteArray(30)), *parts), box("mvhd", ByteArray(20))) + box("mdat", ByteArray(50))

    private fun find(file: ByteArray) = findCr3Exif(file.size.toLong()) { offset, length -> file.copyOfRange(offset.toInt(), offset.toInt() + length) }

    @Test
    fun `the parts of a CR3 become one list of details`() {
        val exif = find(cr3(
            box("CMT1", tiff(0x010f to "Canon", 0x0110 to "Canon EOS R0", 0x0112 to 6)),
            box("CMT2", tiff(0x829a to (1 to 250), 0x8827 to 800, 0x927c to "secret", 0x9003 to "2026:01:02 03:04:05")),
            box("CMT4", tiff(0x0001 to "N")),
        ))!!
        val read = TiffMetadataReader.readMetadata(exif.inputStream())
        val main = read.getFirstDirectoryOfType(ExifIFD0Directory::class.java)
        assertEquals("Canon EOS R0", main.getString(ExifIFD0Directory.TAG_MODEL))
        assertEquals(6, main.getInteger(ExifIFD0Directory.TAG_ORIENTATION))
        val details = read.getFirstDirectoryOfType(ExifSubIFDDirectory::class.java)
        assertEquals(1 / 250.0, details.getDouble(ExifSubIFDDirectory.TAG_EXPOSURE_TIME), 1e-9)
        assertEquals("2026:01:02 03:04:05", details.getString(ExifSubIFDDirectory.TAG_DATETIME_ORIGINAL))
        assertFalse(details.containsTag(ExifSubIFDDirectory.TAG_MAKERNOTE))
        assertEquals("N", read.getFirstDirectoryOfType(GpsDirectory::class.java).getString(GpsDirectory.TAG_LATITUDE_REF))
    }

    @Test
    fun `broken and other files have no details of a CR3`() {
        assertNull(find(ByteArray(100)))
        assertNull(find(cr3()))
        val whole = cr3(box("CMT1", tiff(0x0110 to "Canon EOS R0")))
        // Wherever a file ends too early, or says something wrong, nothing may crash.
        for (length in 0 until whole.size step 7) runCatching { find(whole.copyOf(length)) }.exceptionOrNull()?.let { throw AssertionError("cut at $length", it) }
        for (at in 12 until whole.size) runCatching { find(whole.copyOf().also { it[at] = -1 }) }.exceptionOrNull()?.let { throw AssertionError("changed at $at", it) }
    }
}
