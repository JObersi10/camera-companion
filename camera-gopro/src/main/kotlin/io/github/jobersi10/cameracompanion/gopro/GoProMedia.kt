package io.github.jobersi10.cameracompanion.gopro

import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.CameraShot
import io.github.jobersi10.cameracompanion.core.MediaKind
import io.github.jobersi10.cameracompanion.core.SeriesKind
import io.github.jobersi10.cameracompanion.core.ShotSeries
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

/** A photo or video on the card. The camera only tells the [size] of photos in a series when asked for each. */
class GoProFile(val path: String, val size: Long?, val takenAtSeconds: Long, val series: ShotSeries?, val preview: GoProFile? = null) {
    val name get() = path.substringAfterLast('/')
}

private val folderName = Regex("""\d{3}GOPRO""")
private val fileName = Regex("""[A-Z0-9_]{1,16}\.(JPG|MP4)""")

/** Newest first. Only names that look like the camera's own are used, because they become part of addresses. */
fun parseGoProMedia(json: String): List<GoProFile> = try {
    val folders = JSONObject(json).getJSONArray("media")
    (0 until folders.length()).flatMap { index ->
        val folder = folders.getJSONObject(index)
        val name = folder.getString("d")
        val files = folder.getJSONArray("fs")
        if (!folderName.matches(name)) emptyList()
        else (0 until files.length()).flatMap { entries(name, files.getJSONObject(it)) }
    }.sortedWith(compareByDescending(GoProFile::takenAtSeconds).thenByDescending(GoProFile::path))
} catch (error: JSONException) {
    throw IOException("Unreadable media list", error)
}

private fun entries(folder: String, entry: JSONObject): List<GoProFile> {
    val name = entry.getString("n")
    if (!fileName.matches(name)) return emptyList()
    val time = entry.optLong("cre")
    val first = entry.optInt("b", -1)
    val last = entry.optInt("l", -1)
    // Next to every video lies a small one for looking at it, whose name begins with GL on newer cameras.
    val preview = entry.optLong("glrv").takeIf { it > 0 && name.endsWith(".MP4") }?.let { size ->
        val stem = name.substringBefore('.').let { if (it.startsWith("GH") || it.startsWith("GX")) "GL" + it.drop(2) else it }
        GoProFile("$folder/$stem.LRV", size, time, null)
    }
    val single = listOf(GoProFile("$folder/$name", entry.optLong("s").takeIf { it > 0 }, time, null, preview))
    if (!entry.has("g") || first < 0 || last < first || last - first > MAX_SERIES) return single
    val kind = if (entry.optString("t") in listOf("t", "n")) SeriesKind.TimeLapse else SeriesKind.Burst
    val missing = entry.optJSONArray("m")?.let { list -> List(list.length()) { list.optInt(it, -1) } }.orEmpty().toSet()
    // The members are called like the first, apart from the last four digits.
    val stem = name.substringBefore('.').dropLast(4)
    return (last downTo first).filter { it !in missing }.map { number ->
        GoProFile(
            "$folder/$stem${number.toString().padStart(4, '0')}.${name.substringAfter('.')}", null, time,
            ShotSeries(kind, entry.optInt("g"), isRepresentative = number == first),
        )
    }
}

/** Asking for the size of thousands of photos would take minutes, so longer series show only their first. */
private const val MAX_SERIES = 100

fun GoProFile.toShot(size: Long): CameraShot {
    val kind = if (name.endsWith(".MP4")) MediaKind.Video else MediaKind.Jpeg
    return CameraShot(id, takenAtSeconds * 1000, listOf(CameraFile(id, name, kind, size)), series, preview?.run { CameraFile(id, name, MediaKind.Video, this.size ?: 0) })
}

/** The same file keeps its number after reconnecting, so that an interrupted import can go on. */
val GoProFile.id: Long get() = path.fold(1_125_899_906_842_597L) { hash, char -> hash * 31 + char.code } and Long.MAX_VALUE
