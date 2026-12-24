package io.github.jobersi10.cameracompanion

import android.content.Context
import android.util.Log
import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.MediaKind
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class Unfinished(val cameraId: String, val files: List<CameraFile>)

/**
 * What was chosen for an import and has not arrived. It is written down after every file, so that an empty battery, a
 * restart or a camera that is switched off costs nothing but the time.
 */
class UnfinishedImport(context: Context) {
    private val file = File(context.filesDir, "unfinished-import.json")
    private val mutableState = MutableStateFlow<Unfinished?>(null)
    val state = mutableState.asStateFlow()
    private val writing = Mutex()

    suspend fun load() {
        val stored = withContext(Dispatchers.IO) { writing.withLock { read() } }
        // Whatever began meanwhile is newer.
        mutableState.compareAndSet(null, stored)
    }

    suspend fun set(cameraId: String, files: List<CameraFile>) {
        val new = if (files.isEmpty()) null else Unfinished(cameraId, files)
        mutableState.value = new
        withContext(Dispatchers.IO) { writing.withLock { if (new == null) file.delete() else file.writeSafely(new.toJson().toString()) } }
    }

    private fun read(): Unfinished? = try {
        if (file.exists()) unfinishedOf(JSONObject(file.readText())) else null
    } catch (error: IOException) {
        null.also { Log.w("UnfinishedImport", "Not readable", error) }
    } catch (error: JSONException) {
        null.also { Log.w("UnfinishedImport", "Not readable", error) }
    }
}

internal fun Unfinished.toJson(): JSONObject = JSONObject().put("camera", cameraId).put("files", JSONArray(files.map {
    JSONObject().put("id", it.id).put("name", it.name).put("kind", it.kind.name).put("size", it.size)
}))

internal fun unfinishedOf(json: JSONObject): Unfinished? {
    val list = json.getJSONArray("files")
    val files = List(list.length()) { list.getJSONObject(it) }.mapNotNull { entry ->
        val kind = MediaKind.entries.find { it.name == entry.getString("kind") } ?: return@mapNotNull null
        CameraFile(entry.getLong("id"), entry.getString("name"), kind, entry.getLong("size"))
    }
    return if (files.isEmpty()) null else Unfinished(json.getString("camera"), files)
}

/** Writes beside the old file first and waits until it really is on the phone, so that an empty battery never leaves half of it. */
internal fun File.writeSafely(text: String) {
    parentFile?.mkdirs()
    val fresh = File(parentFile, "$name.new")
    try {
        fresh.outputStream().use { output ->
            output.write(text.toByteArray())
            output.fd.sync()
        }
        if (!fresh.renameTo(this)) throw IOException("Cannot replace $name")
    } catch (error: IOException) {
        Log.w("SafeFile", "Not kept", error)
        fresh.delete()
    }
}
