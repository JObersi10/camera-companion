package io.github.jobersi10.cameracompanion

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** [gridSize] is the number of steps per colour, such as 33. */
data class LutFile(val file: File, val gridSize: Int?) {
    val name: String get() = file.name
}

/** The grid size of a .cube file, or null if [text] is not one. */
fun cubeGridSize(text: Sequence<String>): Int? = text.map { it.trim() }.take(200)
    .firstOrNull { it.startsWith("LUT_3D_SIZE") || it.startsWith("LUT_1D_SIZE") }
    ?.split(Regex("""\s+"""))?.getOrNull(1)?.toIntOrNull()?.takeIf { it in 2..65_536 }

/** LUTs kept in the app, ready to be sent to the camera. */
class LutStore(private val context: Context) {
    enum class Added { Yes, NotACube, TooLarge, Unreadable }

    private val folder = File(context.filesDir, "luts")
    private val mutableFiles = MutableStateFlow(emptyList<LutFile>())
    val files = mutableFiles.asStateFlow()

    suspend fun refresh() = withContext(Dispatchers.IO) {
        mutableFiles.value = folder.listFiles().orEmpty().sortedBy { it.name.lowercase() }
            .map { file -> LutFile(file, file.useLines(block = ::cubeGridSize)) }
    }

    suspend fun add(uri: Uri): Added = withContext(Dispatchers.IO) {
        try {
            val content = context.contentResolver.openInputStream(uri)?.use { it.readAtMost(MAX_BYTES + 1) }
                ?: return@withContext Added.Unreadable
            if (content.size > MAX_BYTES) return@withContext Added.TooLarge
            if (cubeGridSize(content.decodeToString().lineSequence()) == null) return@withContext Added.NotACube
            folder.mkdirs()
            File(folder, safeName(displayName(uri))).writeBytes(content)
            refresh()
            Added.Yes
        } catch (_: IOException) {
            Added.Unreadable
        } catch (_: SecurityException) {
            Added.Unreadable
        }
    }

    suspend fun delete(lut: LutFile) = withContext(Dispatchers.IO) {
        lut.file.delete()
        refresh()
    }

    suspend fun read(lut: LutFile): ByteArray? = withContext(Dispatchers.IO) {
        try {
            lut.file.readBytes()
        } catch (_: IOException) {
            null
        }
    }

    /** The LUT ready for the live view, or null if it cannot be used there. */
    suspend fun table(name: String): ColorTable? = withContext(Dispatchers.IO) {
        try {
            File(folder, name).takeIf { it.isFile }?.useLines(block = ColorTable::parse)
        } catch (_: IOException) {
            null
        }
    }

    private fun java.io.InputStream.readAtMost(limit: Int): ByteArray {
        val buffer = ByteArray(limit)
        var size = 0
        while (size < limit) {
            val count = read(buffer, size, limit - size)
            if (count < 0) break
            size += count
        }
        return buffer.copyOf(size)
    }

    private fun displayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment

    companion object {
        /** Sony's limits: 2 MB, and 63 characters including the ending. */
        private const val MAX_BYTES = 2 * 1024 * 1024
        private const val MAX_NAME = 63

        fun safeName(name: String?): String {
            val base = name.orEmpty().substringAfterLast('/').replace(Regex("""\.cube$""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("[^A-Za-z0-9 _.()+-]"), "_").trim(' ', '.').ifEmpty { "LUT" }
            return base.take(MAX_NAME - ".cube".length) + ".cube"
        }
    }
}
