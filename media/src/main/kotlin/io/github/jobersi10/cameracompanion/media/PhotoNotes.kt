package io.github.jobersi10.cameracompanion.media

import android.content.Context
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.text.Normalizer
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What people write about a photo. [takenAt] looks like 2026-05-31 18:30:00. */
data class PhotoNotes(val title: String = "", val author: String = "", val copyright: String = "", val takenAt: String = "", val removesPlace: Boolean = false) {
    val isTimeRight get() = takenAt.isBlank() || timeOf(takenAt) != null

    companion object {
        internal val SHOWN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
        internal val EXIF = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss", Locale.ROOT)
        internal fun timeOf(text: String): LocalDateTime? = try {
            LocalDateTime.parse(text.trim(), SHOWN)
        } catch (_: DateTimeParseException) {
            null
        }
    }
}

suspend fun readPhotoNotes(context: Context, uri: Uri): PhotoNotes = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
            val exif = ExifInterface(FileInputStream(descriptor.fileDescriptor))
            fun text(tag: String) = exif.getAttribute(tag)?.trim { it.isWhitespace() || it == '\u0000' }.orEmpty()
            // The old fields only know plain English letters, so the newer ones come first.
            val newer = exif.getAttributeBytes(ExifInterface.TAG_XMP)?.decodeToString().orEmpty()
            fun xmp(part: String) = Regex("<dc:$part>.*?<rdf:li[^>]*>(.*?)</rdf:li>", RegexOption.DOT_MATCHES_ALL).find(newer)?.groupValues?.get(1)?.let(::fromXml)
            val taken = text(ExifInterface.TAG_DATETIME_ORIGINAL)
            PhotoNotes(
                xmp("description") ?: text(ExifInterface.TAG_IMAGE_DESCRIPTION), xmp("creator") ?: text(ExifInterface.TAG_ARTIST), xmp("rights") ?: text(ExifInterface.TAG_COPYRIGHT),
                try { LocalDateTime.parse(taken, PhotoNotes.EXIF).format(PhotoNotes.SHOWN) } catch (_: DateTimeParseException) { "" },
            )
        }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    } ?: PhotoNotes()
}

/** Writes into [file], which has to be a copy: a JPEG, PNG or WebP. The picture in it is not touched. */
fun writePhotoNotes(file: File, notes: PhotoNotes) {
    val exif = ExifInterface(file)
    exif.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, notes.title.plain())
    exif.setAttribute(ExifInterface.TAG_ARTIST, notes.author.plain())
    exif.setAttribute(ExifInterface.TAG_COPYRIGHT, notes.copyright.plain())
    exif.setAttribute(ExifInterface.TAG_XMP, notes.toXmp())
    PhotoNotes.timeOf(notes.takenAt)?.format(PhotoNotes.EXIF)?.let {
        exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, it)
        exif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, it)
    }
    if (notes.removesPlace) PLACE_TAGS.forEach { exif.setAttribute(it, null) }
    exif.saveAttributes()
}

/** As close as the old fields get. */
private fun String.plain(): String? = Normalizer.normalize(trim().replace("©", "(c)"), Normalizer.Form.NFD).filter { it.code in 32..126 }.ifEmpty { null }

private fun fromXml(text: String) = Regex("&#(\\d+);").replace(text) { String(Character.toChars(it.groupValues[1].toInt())) }
    .replace("&quot;", "\"").replace("&gt;", ">").replace("&lt;", "<").replace("&amp;", "&")

private val PLACE_TAGS = listOf(
    ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
    ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
    ExifInterface.TAG_GPS_AREA_INFORMATION, ExifInterface.TAG_GPS_PROCESSING_METHOD, ExifInterface.TAG_GPS_IMG_DIRECTION, ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
    ExifInterface.TAG_GPS_SPEED, ExifInterface.TAG_GPS_SPEED_REF, ExifInterface.TAG_GPS_TRACK, ExifInterface.TAG_GPS_TRACK_REF, ExifInterface.TAG_GPS_MAP_DATUM,
    ExifInterface.TAG_GPS_DEST_LATITUDE, ExifInterface.TAG_GPS_DEST_LATITUDE_REF, ExifInterface.TAG_GPS_DEST_LONGITUDE, ExifInterface.TAG_GPS_DEST_LONGITUDE_REF,
)

/** The same for a file next to a RAW or HIF photo, which Lightroom, Capture One and others read if it has the name of the photo. */
fun PhotoNotes.toXmp(): String {
    fun String.xml() = trim().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        // As numbers, because the way into a photo only lets plain letters through.
        .let { text -> buildString { text.codePoints().forEach { if (it < 128) appendCodePoint(it) else append("&#$it;") } } }
    val parts = buildString {
        if (title.isNotBlank()) append("   <dc:description><rdf:Alt><rdf:li xml:lang=\"x-default\">${title.xml()}</rdf:li></rdf:Alt></dc:description>\n")
        if (author.isNotBlank()) append("   <dc:creator><rdf:Seq><rdf:li>${author.xml()}</rdf:li></rdf:Seq></dc:creator>\n")
        if (copyright.isNotBlank()) append("   <dc:rights><rdf:Alt><rdf:li xml:lang=\"x-default\">${copyright.xml()}</rdf:li></rdf:Alt></dc:rights>\n")
        PhotoNotes.timeOf(takenAt)?.let { append("   <exif:DateTimeOriginal>${it.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)}</exif:DateTimeOriginal>\n") }
    }
    return """<?xpacket begin="" id="W5M0MpCehiHzreSzNTczkc9d"?>
<x:xmpmeta xmlns:x="adobe:ns:meta/">
 <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
  <rdf:Description rdf:about="" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:exif="http://ns.adobe.com/exif/1.0/">
$parts  </rdf:Description>
 </rdf:RDF>
</x:xmpmeta>
<?xpacket end="w"?>
"""
}
