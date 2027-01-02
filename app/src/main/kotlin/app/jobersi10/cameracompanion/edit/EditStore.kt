package app.jobersi10.cameracompanion.edit

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.jobersi10.cameracompanion.ExportOptions
import app.jobersi10.cameracompanion.PhotoEdits
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.writeSafely
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** One way of editing a photo. A photo can have several, without being copied. */
data class EditVersion(val name: String, val edits: PhotoEdits)

data class PhotoRecord(val versions: List<EditVersion>, val current: Int = 0)

/** A look to use again. [name] is what the user called it. */
data class Preset(val name: String, val edits: PhotoEdits)

/** Remembers how photos were edited, presets and export settings. All of it stays in the app's own folder on this phone. */
class EditStore(private val context: Context) {
    private val photos = File(context.filesDir, "edits")
    private val presetFile = File(context.filesDir, "presets.json")
    private val exportFile = File(context.filesDir, "exports.json")
    private val mutablePresets = MutableStateFlow(emptyList<Preset>())
    val presets = mutablePresets.asStateFlow()
    private val mutableExport = MutableStateFlow(ExportOptions())

    /** What was used for the last export. */
    val export = mutableExport.asStateFlow()

    private val mutableCopied = MutableStateFlow<PhotoEdits?>(null)

    /** Edits that were copied from a photo, until the app is closed. */
    val copied = mutableCopied.asStateFlow()

    fun copy(edits: PhotoEdits) {
        mutableCopied.value = edits
    }

    suspend fun load() = withContext(Dispatchers.IO) {
        mutablePresets.value = presetFile.read()?.let(::presetsOf).orEmpty()
        exportFile.read()?.let { mutableExport.value = ExportOptions.ofJson(it) }
    }

    /** Waits for what is still being saved, or a photo that is opened again at once would show older edits. */
    suspend fun record(photo: Uri): PhotoRecord? = withContext(saving) {
        val json = fileOf(photo).read() ?: return@withContext null
        val versions = json.optJSONArray("versions")?.objects().orEmpty()
            .mapNotNull { version -> editsOfJson(version.getJSONObject("edits"))?.let { EditVersion(version.optString("name"), it) } }
        if (versions.isEmpty()) null else PhotoRecord(versions, json.optInt("current").coerceIn(versions.indices))
    }

    /** One after the other, so that an older state never overwrites a newer one. */
    private val saving = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + saving)

    /** For when nobody can wait for it, such as when the screen closes. */
    fun saveSoon(photo: Uri, record: PhotoRecord) {
        scope.launch { save(photo, record) }
    }

    suspend fun save(photo: Uri, record: PhotoRecord) = withContext(saving) {
        val file = fileOf(photo)
        if (record.versions.all { it.edits.isUnchanged }) file.delete()
        else file.write(JSONObject().put("current", record.current).put("versions", JSONArray(record.versions.map {
            JSONObject().put("name", it.name).put("edits", it.edits.toJson())
        })))
    }

    /** For a photo that has a new address. */
    suspend fun move(from: Uri, to: Uri) = withContext(saving) {
        val file = fileOf(from)
        if (file.exists()) file.renameTo(fileOf(to))
    }

    suspend fun addPreset(name: String, edits: PhotoEdits) = changePresets { list -> list.filterNot { it.name == name } + Preset(name, edits.lookOnly) }
    suspend fun deletePreset(name: String) = changePresets { list -> list.filterNot { it.name == name } }

    /** Returns how many were found, or null if there are none in the file. [onLut] is asked to keep a file that holds a LUT. */
    suspend fun importPresets(from: Uri, onLut: suspend (Uri) -> Boolean = { false }): Int? {
        val (bytes, name) = withContext(Dispatchers.IO) {
            try {
                val name = context.contentResolver.query(from, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                context.contentResolver.openInputStream(from)?.use { it.readAtMost(MOST_BYTES) } to (name ?: from.lastPathSegment.orEmpty())
            } catch (_: IOException) {
                null to ""
            } catch (_: SecurityException) {
                null to ""
            }
        }
        if (bytes == null) return null
        if (bytes.size < MAX_LUT && "LUT_3D_SIZE" in bytes.decodeToString(0, minOf(bytes.size, 4_096))) return if (onLut(from)) 1 else null
        val found = withContext(Dispatchers.Default) { presetsFrom(bytes, name) }.ifEmpty { return null }
        changePresets { list -> list.filterNot { old -> found.any { it.name == old.name } } + found.distinctBy { it.name } }
        return found.size
    }

    suspend fun exportPresets(to: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openOutputStream(to, "wt")?.use { it.write(jsonOf(presets.value).toString(2).toByteArray()) } != null
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    suspend fun setExport(options: ExportOptions) {
        mutableExport.value = options
        withContext(Dispatchers.IO) { exportFile.write(options.toJson()) }
    }

    private suspend fun changePresets(change: (List<Preset>) -> List<Preset>) {
        val changed = change(presets.value)
        mutablePresets.value = changed
        withContext(Dispatchers.IO) { presetFile.write(jsonOf(changed)) }
    }

    private fun jsonOf(presets: List<Preset>) =
        JSONObject().put("presets", JSONArray(presets.map { JSONObject().put("name", it.name).put("edits", it.edits.toJson()) }))


    private fun fileOf(photo: Uri): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(photo.toString().toByteArray()).take(12).joinToString("") { "%02x".format(it) }
        return File(photos, "$hash.json")
    }

    private fun File.read(): JSONObject? = try {
        if (exists()) JSONObject(readText()) else null
    } catch (_: IOException) {
        null
    } catch (_: JSONException) {
        null
    }

    private fun File.write(json: JSONObject) = writeSafely(json.toString())

    private companion object {
        /** A photo that carries a preset can be large. */
        const val MOST_BYTES = 120 * 1024 * 1024
        const val MAX_LUT = 20 * 1024 * 1024
    }
}

/** Looks that come with the app. Written for this project. */
val BUILT_IN_PRESETS: List<Pair<Int, PhotoEdits>> by lazy {
    fun curve(vararg points: Pair<Float, Float>) = ChannelCurves(all = Curve(points.toList()))
    listOf(
        R.string.preset_clean to PhotoEdits(contrast = 0.12f, highlights = -0.25f, shadows = 0.2f, vibrance = 0.18f, clarity = 0.1f),
        R.string.preset_punchy to PhotoEdits(contrast = 0.32f, blacks = -0.25f, whites = 0.2f, vibrance = 0.35f, clarity = 0.3f),
        R.string.preset_golden to PhotoEdits(
            warmth = 0.17f, shadows = 0.15f, highlights = -0.2f, vibrance = 0.15f, grade = ColorGrade(Tone(265f, 0.12f), Tone(35f, 0.08f), Tone(42f, 0.25f)),
        ),
        R.string.preset_teal to PhotoEdits(
            contrast = 0.15f, grade = ColorGrade(Tone(195f, 0.3f), Tone(30f, 0.06f), Tone(35f, 0.22f)), mixer = mapOf(1 to HueChange(saturation = 0.15f), 3 to HueChange(saturation = -0.3f)),
        ),
        R.string.preset_film to PhotoEdits(
            saturation = -0.12f, warmth = 0.05f, grain = 0.35f, curves = curve(0f to 0.06f, 0.25f to 0.24f, 0.75f to 0.78f, 1f to 0.95f), grade = ColorGrade(shadows = Tone(200f, 0.1f)),
        ),
        R.string.preset_soft to PhotoEdits(contrast = -0.2f, clarity = -0.25f, shadows = 0.3f, highlights = -0.3f, saturation = -0.08f, exposure = 0.06f),
        R.string.preset_night to PhotoEdits(
            exposure = 0.12f, shadows = 0.3f, highlights = -0.5f, noise = 0.5f, colorNoise = 0.6f, warmth = -0.07f, dehaze = 0.15f,
        ),
        R.string.preset_mono to PhotoEdits(saturation = -1f, contrast = 0.2f, clarity = 0.2f),
        R.string.preset_mono_hard to PhotoEdits(saturation = -1f, contrast = 0.55f, blacks = -0.4f, clarity = 0.45f, grain = 0.4f),
    )
}

/** Null if this is no list of presets. */
internal fun presetsOf(json: JSONObject): List<Preset>? = json.optJSONArray("presets")?.objects()?.mapNotNull { preset ->
    val name = preset.optString("name").trim().take(60)
    val edits = preset.optJSONObject("edits")?.let(::editsOfJson)?.lookOnly
    if (name.isEmpty() || edits == null) null else Preset(name, edits)
}

private fun JSONArray.objects() = List(length()) { optJSONObject(it) }.filterNotNull()
