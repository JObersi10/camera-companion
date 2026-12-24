package io.github.jobersi10.cameracompanion.sony.protocol

import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.CameraLibrary
import io.github.jobersi10.cameracompanion.core.CameraShot
import io.github.jobersi10.cameracompanion.core.MediaKind
import io.github.jobersi10.cameracompanion.core.SeriesKind
import io.github.jobersi10.cameracompanion.core.ShotSeries
import io.github.jobersi10.cameracompanion.core.takes.ClipDetails
import io.github.jobersi10.cameracompanion.core.takes.FrameRate
import io.github.jobersi10.cameracompanion.core.takes.Timecode
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

private const val DAY_MILLIS = 86_400_000L

/** The card catalogue of cameras with a combined shooting-and-transfer session. */
internal class SonyLibrary(
    private val request: suspend (operation: Int, parameters: IntArray) -> PtpResponse,
) : CameraLibrary {
    /** Format and number of the files that videos consist of, for the log. */
    val videoFiles: MutableSet<String> = java.util.Collections.synchronizedSet(sortedSetOf())

    /** Reads one day at a time, newest day first, so recent photos appear at once. */
    override fun shots(): Flow<List<CameraShot>> = flow {
        val found = mutableListOf<CameraShot>()
        emit(emptyList())
        for (day in parseCaptureDays(data(Operation.GET_CAPTURE_DATES, SLOT))) {
            val shots = LinkedHashMap<Long, CameraShot>()
            var from = day
            var limit = PAGE
            while (true) {
                val page = parseContents(
                    data(Operation.GET_CONTENTS_LIST, from.toInt(), (from ushr 32).toInt(), limit, SLOT, LOCAL_TIME), videoFiles::add,
                )
                page.filter { it.takenAtMillis in day until day + DAY_MILLIS && it.files.isNotEmpty() }
                    .forEach { shots[it.id] = it }
                val last = page.maxOfOrNull { it.takenAtMillis } ?: break
                if (page.size < limit || last >= day + DAY_MILLIS) break
                // The next page starts at the last time seen, because a burst can share one timestamp.
                when {
                    last > from -> { from = last; limit = PAGE }
                    limit < MAX_PAGE -> limit = MAX_PAGE
                    else -> { from = last + 1; limit = PAGE }
                }
            }
            if (shots.isEmpty()) continue
            found += shots.values.sortedByDescending { it.takenAtMillis }
            emit(found.toList())
        }
    }

    override suspend fun thumbnail(file: CameraFile, isLarge: Boolean): ByteArray? {
        val reply = request(
            Operation.GET_COMPRESSED_CONTENT,
            intArrayOf(file.id.toInt(), (file.id ushr 32).toInt(), if (isLarge) SCREEN_SIZE else THUMBNAIL),
        )
        return reply.data?.takeIf { reply.isOk && it.isNotEmpty() }
    }

    override suspend fun download(file: CameraFile, offset: Long, write: suspend (ByteArray) -> Unit) {
        var position = offset
        while (position < file.size) {
            val length = minOf(CHUNK_BYTES, file.size - position).toInt()
            val bytes = data(
                Operation.GET_CONTENT_DATA,
                file.id.toInt(), (file.id ushr 32).toInt(), position.toInt(), (position ushr 32).toInt(), length,
            )
            if (bytes.size != length) throw IOException("Camera sent ${bytes.size} of $length bytes")
            write(bytes)
            position += length
        }
        // Tells the camera that this file has arrived. Without it, one that sends photos by itself stays at 100 % for ever.
        request(Operation.GET_CONTENT_DATA, intArrayOf(file.id.toInt(), (file.id ushr 32).toInt(), 0, 0, HAS_ARRIVED))
    }

    private suspend fun data(operation: Int, vararg parameters: Int): ByteArray {
        val reply = request(operation, parameters)
        if (!reply.isOk) {
            throw IOException("Operation 0x${operation.toString(16)} refused: 0x${reply.code.toString(16)}")
        }
        return reply.data ?: throw IOException("Camera sent no data")
    }

    private companion object {
        const val SLOT = 1
        const val LOCAL_TIME = 1
        const val THUMBNAIL = 1
        const val SCREEN_SIZE = 2
        const val PAGE = 200
        const val MAX_PAGE = 1000
        const val CHUNK_BYTES = 2L * 1024 * 1024
        const val HAS_ARRIVED = 0x80000001.toInt()
    }
}

/** The camera lists capture dates as local time. Returned newest first, as the start of each day. */
internal fun parseCaptureDays(data: ByteArray): List<Long> = parse(data) {
    val count = getInt()
    checkProtocol(count in 0..remaining() / 8)
    List(count) { getLong().let { it - it.mod(DAY_MILLIS) } }.distinct().sortedDescending()
}

/** [onVideo] is told the format and the number of every file that belongs to a video, to learn what cameras list. */
internal fun parseContents(data: ByteArray, onVideo: (String) -> Unit = {}): List<CameraShot> = parse(data) {
    skip(2 + 2 + 8 + 128)
    val slot = getInt()
    checkProtocol(slot in 1..2)
    val count = getInt()
    checkProtocol(count in 0..100_000)
    List(count) {
        skip(4)
        val contentId = getInt()
        skip(4 + 4)
        val seriesKind = when (getInt()) {
            1 -> SeriesKind.Burst
            2 -> SeriesKind.TimeLapse
            3 -> SeriesKind.Bracket
            else -> null
        }
        val seriesId = getInt()
        val isRepresentative = getInt() != 0
        skip(8 + 8)
        val takenAt = getLong()
        skip(8 + 4 + 4)
        val isPlaceholder = getInt() != 0
        skip(getInt())
        val fileCount = getInt()
        checkProtocol(fileCount in 0..64)
        val listed = List(fileCount) { contentFile(slot, contentId, onVideo) }.filterNotNull()
        val files = listed.filterNot { it.isPreview }.map { it.file }
        CameraShot(
            contentId.toLong() and 0xffffffffL, takenAt, if (isPlaceholder) emptyList() else files,
            seriesKind?.let { ShotSeries(it, seriesId, isRepresentative) },
            listed.firstOrNull { it.isPreview }?.file?.takeIf { files.any { file -> file.kind == MediaKind.Video } },
        )
    }
}

internal class ChosenContents(val madeAt: Long, val files: List<CameraFile>)

/** What was chosen on the camera to be sent. The numbers of the files are the same as in the catalogue. */
internal fun parseChosenContents(data: ByteArray): ChosenContents = parse(data) {
    skip(2 + 2)
    val madeAt = getLong()
    val count = getInt()
    checkProtocol(count in 0..100_000)
    List(count) {
        val slot = getInt()
        val contentId = getInt()
        val fileId = uint16()
        val pathLength = getInt()
        checkProtocol(pathLength in 0..remaining())
        val path = ByteArray(pathLength).also(::get).decodeToString().trimEnd('\u0000')
        val format = getInt()
        val size = getLong()
        skip(32 + 1)
        // Marks of single shots in a video.
        skip(getInt())
        skip(1)
        if (getInt() != 0) skip(5 * 4)
        val kind = when (format) {
            0x3801 -> MediaKind.Jpeg
            0xb101 -> MediaKind.Raw
            0xb110 -> MediaKind.Heif
            0xb982 -> MediaKind.Video
            else -> null
        }
        cameraFile(slot, fileId, contentId, path, kind, size, clip = null)
    }.let { ChosenContents(madeAt, it.filterNotNull()) }
}

private fun cameraFile(slot: Int, fileId: Int, contentId: Int, path: String, kind: MediaKind?, size: Long, clip: ClipDetails?): CameraFile? {
    val name = path.substringAfterLast('/').substringAfterLast('\\')
    if (kind == null || size <= 0 || name.isEmpty() || name.startsWith('.') || name.any { it.isISOControl() }) return null
    return CameraFile((slot.toLong() shl 56) or (fileId.toLong() shl 32) or (contentId.toLong() and 0xffffffffL), name, kind, size, clip)
}

private class ListedFile(val file: CameraFile, val isPreview: Boolean)

/** Returns null for files that are not useful on a phone, such as sidecars. */
private fun java.nio.ByteBuffer.contentFile(slot: Int, contentId: Int, onVideo: (String) -> Unit): ListedFile? {
    val fileId = uint16()
    skip(2)
    val pathLength = getInt()
    checkProtocol(pathLength in 0..remaining())
    val path = ByteArray(pathLength).also(::get).decodeToString().trimEnd('\u0000')
    val format = getInt()
    val size = getLong()
    skip(32)
    if (getInt() != 0) skip(2 * 4)
    val clip = if (getInt() != 0) clipDetails() else null
    if (getInt() != 0) skip(4 * 4)

    val kind = when {
        format == 0x3801 && fileId == 1 -> MediaKind.Jpeg
        format == 0xb101 && fileId == 2 -> MediaKind.Raw
        format == 0xb110 && fileId == 3 -> MediaKind.Heif
        format == 0xb982 -> MediaKind.Video
        else -> null
    }
    if (kind == null || kind == MediaKind.Video) onVideo("%x/%d".format(format, fileId))
    // Next to the video itself, a camera lists the proxy that it recorded.
    return cameraFile(slot, fileId, contentId, path, kind, size, clip)?.let { ListedFile(it, isPreview = kind == MediaKind.Video && fileId != 5) }
}

/** What the camera notes about a video: 19 numbers, of which the app needs the timecodes and the frame rate. */
private fun java.nio.ByteBuffer.clipDetails(): ClipDetails? {
    val numbers = IntArray(19) { getInt() }
    val start = Timecode.ofSony(numbers[0]) ?: return null
    val end = Timecode.ofSony(numbers[1]) ?: return null
    val rate = numbers[10].takeIf { it in 1_000..1_000_000 } ?: return null
    return ClipDetails(start, end, FrameRate(rate))
}
