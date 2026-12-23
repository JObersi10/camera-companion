package io.github.jobersi10.cameracompanion.media

import android.content.Context
import android.net.Uri
import android.util.Log
import com.drew.imaging.ImageMetadataReader
import com.drew.imaging.ImageProcessingException
import com.drew.metadata.Metadata
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One thing that a file says about itself. */
data class Fact(val name: String, val value: String)

/** Facts that belong together, such as everything about the lens. [place] is latitude and longitude, if they tell where it was taken. */
data class FactGroup(val title: String, val facts: List<Fact>, val place: Pair<Double, Double>? = null)

/** What a photo or video says about itself, as far as it means something to people. Empty if nothing can be read. */
suspend fun readAllFacts(context: Context, uri: Uri): List<FactGroup> = withContext(Dispatchers.IO) {
    try {
        val secrets = context.contentResolver.openInputStream(uri)?.use(SonySecrets::read)
        context.contentResolver.openInputStream(uri)?.buffered()?.use { allFacts(it, secrets) }.orEmpty()
    } catch (_: IOException) {
        emptyList()
    } catch (_: SecurityException) {
        emptyList()
    }
}

internal fun allFacts(file: InputStream, secrets: SonySecrets? = null): List<FactGroup> = try {
    groups(ImageMetadataReader.readMetadata(file), secrets)
} catch (_: ImageProcessingException) {
    emptyList()
} catch (error: RuntimeException) {
    // Files from anywhere can hold anything. Not knowing the details is no reason to end the app.
    Log.w("FileFacts", "Details cannot be read", error)
    emptyList()
}

/** The parts that only programs need, or that say the same again. */
private val technical = listOf("XMP", "File Type", "HEIF", "JFIF", "Huffman", "ICC", "Interoperability", "PrintIM", "Thumbnail", "Adobe", "Ducky", "Photoshop", "JPEG", "Exif", "GPS", "Sony", "Error")

internal fun groups(metadata: Metadata, secrets: SonySecrets? = null): List<FactGroup> {
    val read = FactReader(metadata, secrets)
    val known = listOfNotNull(read.camera(), read.lens(), read.exposure(), read.picture(), read.sony(), read.place())
    val others = metadata.directories.filter { directory -> technical.none { directory.name.contains(it, ignoreCase = true) } }.mapNotNull { directory ->
        val facts = directory.tags.mapNotNull { tag ->
            // Long lists of numbers are tables for the maker's programs, and tags without a name mean nothing to anybody.
            val value = tag.description?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_LENGTH } ?: return@mapNotNull null
            if (tag.tagName.startsWith("Unknown") || value.startsWith("Unknown") || tag.tagName in programsOnly) null else Fact(tag.tagName, value)
        }
        if (facts.isEmpty()) null else FactGroup(directory.name, facts)
    }.groupBy { it.title }.map { (title, parts) -> FactGroup(title, parts.flatMap { it.facts }.distinct()) }
    return known + others
}

private val programsOnly = setOf("Major Brand", "Minor Version", "Compatible Brands", "Media Time Scale", "Preferred Rate", "Transformation Matrix", "Next Track ID")
private const val MAX_LENGTH = 80
