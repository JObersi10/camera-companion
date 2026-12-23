package io.github.jobersi10.cameracompanion.media

import android.content.Context
import android.net.Uri
import com.drew.imaging.ImageMetadataReader
import com.drew.imaging.ImageProcessingException
import com.drew.metadata.Metadata
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One thing that a file says about itself. */
data class Fact(val name: String, val value: String)

/** Facts that belong together, such as everything about the lens. */
data class FactGroup(val title: String, val facts: List<Fact>)

/** Everything that is written in a photo or video, including the maker's own notes. Empty if nothing can be read. */
suspend fun readAllFacts(context: Context, uri: Uri): List<FactGroup> = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openInputStream(uri)?.buffered()?.use(::allFacts).orEmpty()
    } catch (_: IOException) {
        emptyList()
    } catch (_: SecurityException) {
        emptyList()
    }
}

internal fun allFacts(file: InputStream): List<FactGroup> = try {
    groups(ImageMetadataReader.readMetadata(file))
} catch (_: ImageProcessingException) {
    emptyList()
}

private fun groups(metadata: Metadata) = metadata.directories.mapNotNull { directory ->
    val facts = directory.tags.mapNotNull { tag ->
        // Long lists of numbers are tables for the maker's programs and mean nothing to people.
        val value = tag.description?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_LENGTH } ?: return@mapNotNull null
        Fact(tag.tagName, value)
    }
    if (facts.isEmpty()) null else FactGroup(directory.name, facts)
}.groupBy { it.title }.map { (title, parts) -> FactGroup(title, parts.flatMap { it.facts }.distinct()) }

private const val MAX_LENGTH = 300
