package app.jobersi10.cameracompanion.media

import com.drew.metadata.Directory
import com.drew.metadata.Metadata
import com.drew.metadata.exif.ExifIFD0Directory
import com.drew.metadata.exif.ExifSubIFDDirectory
import com.drew.metadata.exif.GpsDirectory
import com.drew.metadata.exif.makernotes.SonyType1MakernoteDirectory
import com.drew.metadata.heif.HeifDirectory
import com.drew.metadata.icc.IccDirectory
import com.drew.metadata.jpeg.JpegDirectory
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.math.roundToInt

/** Picks what matters out of hundreds of tags, and puts it into words. */
internal class FactReader(private val metadata: Metadata, private val secrets: SonySecrets? = null) {
    private class Rows {
        val facts = mutableListOf<Fact>()
        fun add(name: String, value: String?) {
            val text = value?.trim().orEmpty()
            if (text.isNotEmpty() && !text.startsWith("Unknown") && text != "n/a") facts += Fact(name, text)
        }
    }

    private fun group(title: String, place: Pair<Double, Double>? = null, fill: Rows.() -> Unit): FactGroup? =
        Rows().apply(fill).facts.takeIf { it.isNotEmpty() }?.let { FactGroup(title, it, place) }

    private fun <T : Directory> find(type: Class<T>, tag: Int): T? = metadata.getDirectoriesOfType(type).firstOrNull { it.containsTag(tag) }
    private fun main(tag: Int): String? = find(ExifIFD0Directory::class.java, tag)?.getDescription(tag)
    private fun exif(tag: Int): String? = find(ExifSubIFDDirectory::class.java, tag)?.getDescription(tag)

    /** A lens that the camera cannot talk to is written down with zeros. */
    private fun known(tag: Int): String? {
        val directory = find(ExifSubIFDDirectory::class.java, tag) ?: return null
        val numbers = directory.getRationalArray(tag)?.map { it.toDouble() } ?: listOfNotNull(directory.getDoubleObject(tag))
        return if (numbers.isNotEmpty() && numbers.none { it.isFinite() && it > 0 }) "N/A" else directory.getDescription(tag)
    }
    private fun sony(tag: Int): String? = find(SonyType1MakernoteDirectory::class.java, tag)?.getDescription(tag)

    fun camera() = group("Camera") {
        val make = main(ExifIFD0Directory.TAG_MAKE)?.trim().orEmpty()
        val model = main(ExifIFD0Directory.TAG_MODEL)?.trim().orEmpty()
        add("Camera", if (model.startsWith(make, ignoreCase = true)) model else "$make $model")
        // Often repeats the model in front of the version.
        add("Firmware", main(ExifIFD0Directory.TAG_SOFTWARE)?.removePrefix(model))
        add("Shutter count", secrets?.shutterCount?.let { "%,d (mechanical shutter)".format(Locale.ENGLISH, it) })
        add("Serial number", exif(ExifSubIFDDirectory.TAG_BODY_SERIAL_NUMBER))
        val taken = exif(ExifSubIFDDirectory.TAG_DATETIME_ORIGINAL) ?: main(ExifIFD0Directory.TAG_DATETIME)
        add("Taken", taken?.let { listOfNotNull(dateOf(it), exif(ExifSubIFDDirectory.TAG_TIME_ZONE_ORIGINAL)).joinToString(" ") })
        add("Artist", main(ExifIFD0Directory.TAG_ARTIST))
        add("Copyright", main(ExifIFD0Directory.TAG_COPYRIGHT))
        add("Comment", exif(ExifSubIFDDirectory.TAG_USER_COMMENT)?.takeIf { text -> text.any { it.isLetterOrDigit() } })
    }

    fun lens() = group("Lens") {
        val written = exif(ExifSubIFDDirectory.TAG_LENS_MODEL)?.trim()
        val full = secrets?.lens ?: written?.let(::fullLensName)
        add("Lens", full ?: written)
        if (full != null) add("Written as", written)
        add("Lens ID", secrets?.lensId?.toString() ?: sony(SonyType1MakernoteDirectory.TAG_LENS_ID)?.let { if (it == "65535") "65535 (any E-mount lens)" else it })
        add("Range", known(ExifSubIFDDirectory.TAG_LENS_SPECIFICATION))
        add("Focal length", known(ExifSubIFDDirectory.TAG_FOCAL_LENGTH))
        add("Like on full frame", known(ExifSubIFDDirectory.TAG_35MM_FILM_EQUIV_FOCAL_LENGTH))
        add("Widest aperture", exif(ExifSubIFDDirectory.TAG_MAX_APERTURE))
        add("Lens serial number", exif(ExifSubIFDDirectory.TAG_LENS_SERIAL_NUMBER))
    }

    fun exposure() = group("Exposure") {
        add("Shutter speed", exif(ExifSubIFDDirectory.TAG_EXPOSURE_TIME))
        add("Aperture", known(ExifSubIFDDirectory.TAG_FNUMBER))
        add("ISO", exif(ExifSubIFDDirectory.TAG_ISO_EQUIVALENT))
        add("Exposure compensation", exif(ExifSubIFDDirectory.TAG_EXPOSURE_BIAS))
        add("Mode", exif(ExifSubIFDDirectory.TAG_EXPOSURE_PROGRAM))
        add("Metering", exif(ExifSubIFDDirectory.TAG_METERING_MODE))
        add("White balance", exif(ExifSubIFDDirectory.TAG_WHITE_BALANCE_MODE))
        add("Light source", exif(ExifSubIFDDirectory.TAG_WHITE_BALANCE))
        add("Flash", exif(ExifSubIFDDirectory.TAG_FLASH))
        add("Flash compensation", sony(SonyType1MakernoteDirectory.TAG_FLASH_EXPOSURE_COMP))
        add("Brightness", exif(ExifSubIFDDirectory.TAG_BRIGHTNESS_VALUE))
        add("Scene", exif(ExifSubIFDDirectory.TAG_SCENE_CAPTURE_TYPE))
        add("Digital zoom", exif(ExifSubIFDDirectory.TAG_DIGITAL_ZOOM_RATIO)?.takeIf { it != "1" && it != "Digital zoom not used" })
    }

    fun picture() = group("Picture") {
        val size = numbers(ExifSubIFDDirectory::class.java, ExifSubIFDDirectory.TAG_EXIF_IMAGE_WIDTH, ExifSubIFDDirectory.TAG_EXIF_IMAGE_HEIGHT)
            ?: numbers(JpegDirectory::class.java, JpegDirectory.TAG_IMAGE_WIDTH, JpegDirectory.TAG_IMAGE_HEIGHT)
            ?: numbers(HeifDirectory::class.java, HeifDirectory.TAG_IMAGE_WIDTH, HeifDirectory.TAG_IMAGE_HEIGHT)
        size?.let { (width, height) -> add("Size", "$width × $height (${"%.1f".format(Locale.ROOT, width * height / 1e6)} megapixels)") }
        val bits = find(HeifDirectory::class.java, HeifDirectory.TAG_BITS_PER_CHANNEL)?.getDescription(HeifDirectory.TAG_BITS_PER_CHANNEL)
            ?: find(ExifSubIFDDirectory::class.java, ExifSubIFDDirectory.TAG_BITS_PER_SAMPLE)?.getDescription(ExifSubIFDDirectory.TAG_BITS_PER_SAMPLE)
        add("Bits per colour", bits?.trim()?.substringBefore(' '))
        add("Colour space", exif(ExifSubIFDDirectory.TAG_COLOR_SPACE))
        add("Colour profile", find(IccDirectory::class.java, IccDirectory.TAG_TAG_desc)?.getDescription(IccDirectory.TAG_TAG_desc)?.let { Regex("""\((.*)\)""").find(it)?.groupValues?.get(1) ?: it })
        add("Resolution", find(ExifIFD0Directory::class.java, ExifIFD0Directory.TAG_X_RESOLUTION)?.getDoubleObject(ExifIFD0Directory.TAG_X_RESOLUTION)?.let { "${it.roundToInt()} dpi" })
        add("Orientation", main(ExifIFD0Directory.TAG_ORIENTATION))
        add("Contrast", exif(ExifSubIFDDirectory.TAG_CONTRAST))
        add("Saturation", exif(ExifSubIFDDirectory.TAG_SATURATION))
        add("Sharpness", exif(ExifSubIFDDirectory.TAG_SHARPNESS))
        add("Rating", sony(SONY_RATING)?.takeIf { it != "0" }?.let { "$it of 5" })
    }

    private fun <T : Directory> numbers(type: Class<T>, width: Int, height: Int): Pair<Int, Int>? {
        val directory = metadata.getDirectoriesOfType(type).firstOrNull { it.containsTag(width) && it.containsTag(height) } ?: return null
        return (directory.getInteger(width) ?: return null) to (directory.getInteger(height) ?: return null)
    }

    /** What only Sony writes down. */
    fun sony() = group("Sony") {
        for ((tag, name) in SONY_TAGS) add(name, sony(tag)?.let { if (it == "0" || it == "0 0") (if (tag in SONY_LEVELS) "0" else "Off") else it })
    }

    fun place(): FactGroup? {
        val gps = metadata.getFirstDirectoryOfType(GpsDirectory::class.java) ?: return null
        val here = gps.geoLocation?.takeUnless { it.isZero } ?: return null
        return group("Place", here.latitude to here.longitude) {
            add("Latitude", gps.getDescription(GpsDirectory.TAG_LATITUDE))
            add("Longitude", gps.getDescription(GpsDirectory.TAG_LONGITUDE))
            add("Height", gps.getDescription(GpsDirectory.TAG_ALTITUDE))
            add("Direction", gps.getDescription(GpsDirectory.TAG_IMG_DIRECTION))
            add("Position from", gps.getDescription(GpsDirectory.TAG_TIME_STAMP))
        }
    }

    internal companion object {
        const val SONY_RATING = 0x2002
        private val SONY_TAGS = listOf(
            0x0102 to "Quality", 0xb029 to "Creative look", 0x2004 to "Contrast", 0x2005 to "Saturation", 0x2006 to "Sharpness",
            0xb025 to "Dynamic range optimiser", 0x200a to "HDR", 0x200e to "Picture effect", 0x201b to "Focus mode", 0x201e to "Focus point",
            0xb026 to "Stabilisation", 0xb021 to "Colour temperature", 0x2014 to "White balance shift", 0x2009 to "Noise reduction, high ISO",
            0x2008 to "Noise reduction, long exposure", 0x200b to "Noise reduction, several pictures", 0x200f to "Soft skin",
            0x2011 to "Corrects dark corners", 0x2012 to "Corrects colour fringes", 0x2013 to "Corrects distortion", 0x2016 to "Automatic framing",
        )

        /** Where zero is a value and not a switch. */
        private val SONY_LEVELS = setOf(0x2004, 0x2005, 0x2006, 0x2014)

        /** Tamron only writes its own short code. Names from Tamron's list of lenses for the E-mount. */
        private val TAMRON = mapOf(
            "A046" to "17-28mm F/2.8 Di III RXD", "A056" to "70-180mm F/2.8 Di III VXD", "A057" to "150-500mm F/5-6.7 Di III VC VXD",
            "A058" to "35-150mm F/2-2.8 Di III VXD", "A062" to "20-40mm F/2.8 Di III VXD", "A063" to "28-75mm F/2.8 Di III VXD G2",
            "A064" to "16-30mm F/2.8 Di III VXD G2", "A065" to "70-180mm F/2.8 Di III VC VXD G2", "A068" to "17-50mm F/4 Di III VXD",
            "A069" to "50-300mm F/4.5-6.3 Di III VC VXD", "A071" to "28-200mm F/2.8-5.6 Di III RXD", "A074" to "28-300mm F/4-7.1 Di III VC VXD",
            "B060" to "11-20mm F/2.8 Di III-A RXD", "B061" to "18-300mm F/3.5-6.3 Di III-A VC VXD", "B070" to "17-70mm F/2.8 Di III-A VC RXD",
        )

        /** Null if the name already says everything. */
        fun fullLensName(written: String): String? = TAMRON[written.substringAfterLast(' ')]?.let { "Tamron $it" }

        fun dateOf(written: String): String = try {
            LocalDateTime.parse(written.take(19), DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss", Locale.ROOT)).format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm:ss", Locale.ENGLISH))
        } catch (_: DateTimeParseException) {
            written
        }
    }
}
