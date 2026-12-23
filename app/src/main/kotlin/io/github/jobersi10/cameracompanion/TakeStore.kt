package io.github.jobersi10.cameracompanion

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import io.github.jobersi10.cameracompanion.core.takes.ClipDetails
import io.github.jobersi10.cameracompanion.core.takes.ExportFile
import io.github.jobersi10.cameracompanion.core.takes.FrameRate
import io.github.jobersi10.cameracompanion.core.takes.MarkerKind
import io.github.jobersi10.cameracompanion.core.takes.RecordingMarker
import io.github.jobersi10.cameracompanion.core.takes.RecordingSession
import io.github.jobersi10.cameracompanion.core.takes.SessionStore
import io.github.jobersi10.cameracompanion.core.takes.StartSource
import io.github.jobersi10.cameracompanion.core.takes.Timecode
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** One small file for each take, in the app's own folder. Nothing of it leaves the phone unless the user exports it. */
class TakeStore(context: Context) : SessionStore {
    private val folder = File(context.filesDir, "takes")

    override suspend fun load(): List<RecordingSession> = withContext(Dispatchers.IO) {
        folder.listFiles { file -> file.extension == "json" }.orEmpty().mapNotNull { file ->
            try {
                sessionOf(JSONObject(file.readText()))
            } catch (error: IOException) {
                skip(file, error)
            } catch (error: JSONException) {
                skip(file, error)
            } catch (error: IllegalArgumentException) {
                skip(file, error)
            }
        }
    }

    private fun skip(file: File, error: Exception): RecordingSession? {
        Log.w("TakeStore", "Skipped ${file.name}", error)
        return null
    }

    override suspend fun save(session: RecordingSession) = withContext(Dispatchers.IO) {
        try {
            folder.mkdirs()
            val fresh = File(folder, session.id + ".new")
            fresh.writeText(jsonOf(session).toString())
            if (!fresh.renameTo(File(folder, session.id + ".json"))) throw IOException("Cannot replace the file")
        } catch (error: IOException) {
            Log.w("TakeStore", "Take not kept", error)
        }
        Unit
    }

    override suspend fun delete(session: RecordingSession) = withContext(Dispatchers.IO) {
        File(folder, session.id + ".json").delete()
        Unit
    }
}

internal fun jsonOf(session: RecordingSession): JSONObject = JSONObject().put("id", session.id).put("cameraId", session.cameraId).put("camera", session.camera)
    .put("startedAt", session.startedAtMillis).put("startSource", session.startSource.name).put("duration", session.durationMillis)
    .put("scene", session.scene).put("take", session.take).put("clip", session.clip)
    .put("details", session.details?.let { JSONObject().put("start", it.start.toString()).put("end", it.end.toString()).put("rate", it.rate.perThousandSeconds) })
    .put("settings", JSONObject(session.settings))
    .put("markers", JSONArray(session.markers.map { JSONObject().put("id", it.id).put("at", it.atMillis).put("kind", it.kind.name).put("note", it.note) }))

internal fun sessionOf(json: JSONObject) = RecordingSession(
    json.getString("id"), json.optString("cameraId").ifEmpty { null }, json.getString("camera"), json.getLong("startedAt"), StartSource.valueOf(json.getString("startSource")),
    if (json.has("duration")) json.getLong("duration") else null, json.getString("scene"), json.getInt("take"), json.optString("clip").ifEmpty { null },
    json.optJSONObject("details")?.let { ClipDetails(timecodeOf(it.getString("start")), timecodeOf(it.getString("end")), FrameRate(it.getInt("rate"))) },
    json.optJSONObject("settings")?.let { all -> all.keys().asSequence().associateWith { all.getString(it) } }.orEmpty(),
    json.optJSONArray("markers")?.let { list -> List(list.length()) { list.getJSONObject(it) } }.orEmpty()
        .map { RecordingMarker(it.getString("id"), it.getLong("at"), MarkerKind.valueOf(it.getString("kind")), it.optString("note")) },
)

private fun timecodeOf(text: String): Timecode {
    val (hours, minutes, seconds, frames) = text.split(':', ';').map { it.toInt() }
    return Timecode(hours, minutes, seconds, frames, ';' in text)
}

fun writeZip(files: List<ExportFile>, output: OutputStream) = ZipOutputStream(output).use { zip ->
    files.forEach {
        zip.putNextEntry(ZipEntry(it.name))
        zip.write(it.content.toByteArray())
        zip.closeEntry()
    }
}

suspend fun saveZip(context: Context, target: Uri, files: List<ExportFile>): Boolean = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openOutputStream(target, "wt")?.use { writeZip(files, it) } != null
    } catch (error: IOException) {
        Log.w("TakeStore", "Export failed", error)
        false
    } catch (error: SecurityException) {
        Log.w("TakeStore", "Export not allowed", error)
        false
    }
}

/** Puts the files where other apps may read them. Only the latest ones are kept. */
suspend fun shareFiles(context: Context, files: List<ExportFile>): List<Uri> = withContext(Dispatchers.IO) {
    try {
        val folder = File(context.cacheDir, "shared").apply { deleteRecursively(); mkdirs() }
        files.map { file ->
            FileProvider.getUriForFile(context, "${context.packageName}.shared", File(folder, file.name).apply { writeText(file.content) })
        }
    } catch (error: IOException) {
        Log.w("TakeStore", "Export failed", error)
        emptyList()
    }
}
