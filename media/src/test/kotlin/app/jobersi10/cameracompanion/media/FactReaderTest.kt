package app.jobersi10.cameracompanion.media

import com.drew.lang.Rational
import com.drew.metadata.Metadata
import com.drew.metadata.exif.ExifIFD0Directory
import com.drew.metadata.exif.ExifSubIFDDirectory
import com.drew.metadata.exif.GpsDirectory
import com.drew.metadata.exif.makernotes.SonyType1MakernoteDirectory
import com.drew.metadata.file.FileTypeDirectory
import com.drew.metadata.xmp.XmpDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FactReaderTest {
    private val metadata = Metadata().apply {
        addDirectory(ExifIFD0Directory().apply {
            setString(ExifIFD0Directory.TAG_MAKE, "SONY")
            setString(ExifIFD0Directory.TAG_MODEL, "ILCE-1234")
            setString(ExifIFD0Directory.TAG_SOFTWARE, "ILCE-1234 v2.00")
        })
        addDirectory(ExifSubIFDDirectory().apply {
            setString(ExifSubIFDDirectory.TAG_DATETIME_ORIGINAL, "2026:01:02 03:04:05")
            setString(ExifSubIFDDirectory.TAG_TIME_ZONE_ORIGINAL, "+01:00")
            setString(ExifSubIFDDirectory.TAG_LENS_MODEL, "E 17-70mm F2.8 B070")
            setRational(ExifSubIFDDirectory.TAG_EXPOSURE_TIME, Rational(1, 200))
            setInt(ExifSubIFDDirectory.TAG_EXIF_IMAGE_WIDTH, 6000)
            setInt(ExifSubIFDDirectory.TAG_EXIF_IMAGE_HEIGHT, 4000)
        })
        addDirectory(SonyType1MakernoteDirectory().apply {
            setInt(SonyType1MakernoteDirectory.TAG_LENS_ID, 65535)
            setInt(0x200a, 0)
            setInt(0x2015, 65535)
        })
        addDirectory(FileTypeDirectory(com.drew.imaging.FileType.Heif))
        addDirectory(XmpDirectory())
    }
    private val groups = groups(metadata)
    private fun fact(group: String, name: String) = groups.first { it.title == group }.facts.firstOrNull { it.name == name }?.value

    @Test
    fun `the important things are named and put into words`() {
        assertEquals(listOf("Camera", "Lens", "Exposure", "Picture", "Sony"), groups.map { it.title })
        assertEquals("SONY ILCE-1234", fact("Camera", "Camera"))
        assertEquals("v2.00", fact("Camera", "Firmware"))
        assertEquals("2 Jan 2026, 03:04:05 +01:00", fact("Camera", "Taken"))
        assertEquals("6000 × 4000 (24.0 megapixels)", fact("Picture", "Size"))
        assertTrue("1/200" in fact("Exposure", "Shutter speed")!!)
    }

    @Test
    fun `the lens gets its full name, and its ID is explained`() {
        assertEquals("Tamron 17-70mm F/2.8 Di III-A VC RXD", fact("Lens", "Lens"))
        assertEquals("E 17-70mm F2.8 B070", fact("Lens", "Written as"))
        assertEquals("65535 (any E-mount lens)", fact("Lens", "Lens ID"))
        assertNull(FactReader.fullLensName("E PZ 16-50mm F3.5-5.6 OSS"))
    }

    @Test
    fun `hidden notes give the shutter count and the real lens`() {
        fun fact(name: String) = groups(metadata, SonySecrets(12_345, 49465)).flatMap { it.facts }.first { it.name == name }.value
        assertEquals("12,345 (mechanical shutter)", fact("Shutter count"))
        assertEquals("Tamron 17-70mm F2.8 Di III-A VC RXD", fact("Lens"))
        assertEquals("49465", fact("Lens ID"))
    }

    /** A file with nothing but the model and Sony's notes. */
    private fun fileOf(model: String, count: Int, lens: Int): ByteArray {
        fun hidden(size: Int, vararg places: Pair<Int, Int>) = ByteArray(size).also { plain -> places.forEach { (at, value) -> plain[at] = value.toByte() } }
            .map { byte -> (byte.toInt() and 0xff).let { if (it < 249) it * it * it % 249 else it }.toByte() }.toByteArray()
        val file = java.nio.ByteBuffer.allocate(1_000).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        fun list(at: Int, vararg entries: List<Int>) {
            file.position(at)
            file.putShort(entries.size.toShort())
            entries.forEach { (tag, type, size, value) -> file.putShort(tag.toShort()).putShort(type.toShort()).putInt(size).putInt(value) }
        }
        file.put("II".toByteArray()).putShort(42).putInt(8)
        list(8, listOf(0x110, 2, 10, 100), listOf(0x8769, 4, 1, 120))
        list(120, listOf(0x927c, 7, 500, 200))
        list(212, listOf(0x9050, 7, 60, 300), listOf(0x9416, 7, 90, 400))
        file.position(100); file.put(model.toByteArray())
        file.position(200); file.put("SONY DSC ".toByteArray())
        file.position(300); file.put(hidden(60, 10 to (count and 0xff), 11 to (count shr 8 and 0xff), 12 to (count shr 16)))
        file.position(400); file.put(hidden(90, 0x4a to 2, 0x4b to (lens and 0xff), 0x4c to (lens shr 8)))
        return file.array()
    }

    @Test
    fun `hidden notes are read from RAW files and from behind the word Exif`() {
        val raw = fileOf("ILCE-6700", count = 100_000, lens = 49457)
        for (file in listOf(raw, ByteArray(50) + "Exif".toByteArray() + ByteArray(2) + raw)) {
            val found = SonySecrets.find(file)!!
            assertEquals(100_000, found.shutterCount)
            assertEquals("Tamron 28-75mm F2.8 Di III RXD", found.lens)
        }
        // Where it stands is not known for others, and a wrong number is worse than none.
        assertNull(SonySecrets.find(fileOf("ILCE-9999", 5, 49457))!!.shutterCount)
        assertNull(SonySecrets.find(ByteArray(5_000)))
        assertNull(SonySecrets.find(raw.copyOf(250)))
    }

    @Test
    fun `what only programs need is left out, and nothing is called unknown`() {
        assertEquals("Off", fact("Sony", "HDR"))
        assertTrue(groups.flatMap { it.facts }.none { it.name.startsWith("Unknown") || it.value.startsWith("Unknown") })
    }

    @Test
    fun `a lens that the camera does not know has no length of zero`() {
        val unknown = Metadata().apply {
            addDirectory(ExifSubIFDDirectory().apply {
                setRational(ExifSubIFDDirectory.TAG_FOCAL_LENGTH, com.drew.lang.Rational(0, 10))
                setInt(ExifSubIFDDirectory.TAG_35MM_FILM_EQUIV_FOCAL_LENGTH, 0)
                setRational(ExifSubIFDDirectory.TAG_FNUMBER, com.drew.lang.Rational(0, 0))
                setRational(ExifSubIFDDirectory.TAG_EXPOSURE_TIME, com.drew.lang.Rational(1, 250))
            })
        }
        val facts = groups(unknown, null).flatMap { it.facts }.associate { it.name to it.value }
        assertEquals("N/A", facts["Focal length"])
        assertEquals("N/A", facts["Like on full frame"])
        assertEquals("N/A", facts["Aperture"])
    }

    @Test
    fun `a place can be shown on a map`() {
        val gps = GpsDirectory().apply {
            setString(GpsDirectory.TAG_LATITUDE_REF, "N")
            setRationalArray(GpsDirectory.TAG_LATITUDE, arrayOf(Rational(10, 1), Rational(30, 1), Rational(0, 1)))
            setString(GpsDirectory.TAG_LONGITUDE_REF, "W")
            setRationalArray(GpsDirectory.TAG_LONGITUDE, arrayOf(Rational(20, 1), Rational(15, 1), Rational(0, 1)))
        }
        val place = groups(Metadata().apply { addDirectory(gps) }).single()
        assertEquals("Place", place.title)
        assertEquals(10.5 to -20.25, place.place)
    }
}
