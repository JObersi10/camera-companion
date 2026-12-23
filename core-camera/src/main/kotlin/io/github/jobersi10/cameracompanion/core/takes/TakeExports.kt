package io.github.jobersi10.cameracompanion.core.takes

import java.util.Locale

/** A name and what is in it, ready to be written to a file. */
data class ExportFile(val name: String, val content: String)

/**
 * Turns takes into files that DaVinci Resolve and other editors read. The clips lie one after the other on a
 * timeline that starts at 01:00:00:00, and the marks lie on the same timeline, so that both files belong together.
 *
 * [names] says how each kind of marker is called. Takes without a known clip are left out of the timeline,
 * because no editor could find them.
 */
class TakeExports(sessions: List<RecordingSession>, private val title: String, private val names: (MarkerKind) -> String) {
    private val takes = sessions.filterNot { it.isRunning }.sortedBy { it.startedAtMillis }
    private val placed = takes.filter { it.clip != null && it.details != null }
    private val rate = placed.firstOrNull()?.details?.rate ?: FrameRate(25_000)
    private val perSecond = placed.firstOrNull()?.details?.timecodeRate ?: rate.nominal
    private val isDropFrame = placed.firstOrNull()?.details?.start?.isDropFrame ?: false

    /** Pictures of the timeline for this long. Videos with 60 pictures a second still count to 30. */
    private val timelineRate = FrameRate(if (rate.denominator == 1001) perSecond * 1000 - perSecond else perSecond * 1000)
    private val zero = Timecode(1, 0, 0, 0, isDropFrame).toFrames(perSecond)

    private class Placed(val take: RecordingSession, val details: ClipDetails, val start: Long, val frames: Long)

    private val timeline: List<Placed> = buildList {
        var at = zero
        for (take in placed) {
            val details = take.details!!
            val frames = timelineRate.framesIn(details.durationMillis).coerceAtLeast(1)
            add(Placed(take, details, at, frames))
            at += frames
        }
    }

    val hasTimeline get() = timeline.isNotEmpty()

    /** Everything at once, for sending it to the computer. */
    fun all(): List<ExportFile> = listOfNotNull(
        ExportFile("$title.edl", clipList()).takeIf { hasTimeline },
        ExportFile("$title markers.edl", markerList()).takeIf { hasTimeline },
        ExportFile("$title.fcpxml", finalCut()).takeIf { hasTimeline },
        ExportFile("$title metadata.csv", metadata()),
        ExportFile("$title notes.csv", notes()),
        ExportFile("$title notes.srt", subtitles()).takeIf { hasTimeline },
    )

    private fun time(frames: Long) = Timecode.of(frames, perSecond, isDropFrame).toString()
    private val header get() = "TITLE: ${title.plain()}\r\nFCM: ${if (isDropFrame) "DROP FRAME" else "NON-DROP FRAME"}\r\n\r\n"

    /** The clips in the order they were filmed. Editors find them by their name and timecode. */
    fun clipList(): String = buildString {
        append(header)
        timeline.forEachIndexed { index, clip ->
            val counted = clip.details.timecodeRate
            val from = clip.details.start.toFrames(counted)
            val length = (clip.details.end.toFrames(counted) - from).let { if (it < 0) it + 86_400L * counted else it } + 1
            val until = Timecode.of(from + length, counted, clip.details.start.isDropFrame)
            append("%03d  %-8s V     C        ".format(Locale.US, index + 1, reel(clip.take)))
            append("${clip.details.start} $until ${time(clip.start)} ${time(clip.start + clip.frames)}\r\n")
            append("* FROM CLIP NAME: ${clip.take.clip}\r\n")
            append("* COMMENT: ${label(clip.take)}\r\n\r\n")
        }
    }

    /** Old programs allow eight letters and digits here. */
    private fun reel(take: RecordingSession) = take.clip!!.substringBeforeLast('.').filter { it.isLetterOrDigit() }.takeLast(8).ifEmpty { "AX" }

    /** In the form that Resolve itself writes, with one colour for each kind of marker. */
    fun markerList(): String = buildString {
        append(header)
        var number = 0
        for ((at, marker, take) in timelineMarkers()) {
            number++
            append("%03d  001      V     C        ".format(Locale.US, number))
            append("${time(at)} ${time(at + 1)} ${time(at)} ${time(at + 1)}  \r\n")
            val text = listOf(names(marker.kind), marker.note, label(take)).filter { it.isNotEmpty() }.joinToString(", ").plain()
            append("${text.replace('|', '/')} |C:${colorOf(marker.kind)} |M:${names(marker.kind).replace('|', '/')} |D:1\r\n\r\n")
        }
    }

    private data class TimelineMarker(val at: Long, val marker: RecordingMarker, val take: RecordingSession)

    /** Two markers cannot share one picture in Resolve, so later ones move on by one. */
    private fun timelineMarkers(): List<TimelineMarker> {
        val taken = HashSet<Long>()
        return timeline.flatMap { clip ->
            clip.take.markers.map { marker ->
                var at = clip.start + timelineRate.framesIn(marker.atMillis).coerceIn(0, clip.frames - 1)
                while (!taken.add(at)) at++
                TimelineMarker(at, marker, clip.take)
            }
        }.sortedBy { it.at }
    }

    private fun label(take: RecordingSession) = "Scene ${take.scene} Take ${take.take}"

    /** Read by Resolve's media pool, which finds the clips by name and timecode. The titles are those of its own fields. */
    fun metadata(): String = table(
        listOf("File Name", "Start TC", "End TC", "Scene", "Take", "Good Take", "Clip Color", "Keywords", "Comments"),
        takes.filter { it.clip != null }.map { take ->
            val kinds = take.markers.map { it.kind }.distinct()
            listOf(
                take.clip!!, take.details?.start?.toString().orEmpty(), take.details?.end?.toString().orEmpty(), take.scene, take.take.toString(),
                if (take.verdict == MarkerKind.Good) "true" else "", clipColor(take),
                kinds.joinToString(",") { names(it) }, take.markers.map { it.note }.filter { it.isNotEmpty() }.joinToString("; "),
            )
        },
    )

    /** One line for every marker, for reading and for spreadsheets. */
    fun notes(): String = table(
        listOf("Clip", "Camera", "Scene", "Take", "Into the clip", "Timecode", "Mark", "Note"),
        takes.flatMap { take ->
            take.markers.ifEmpty { listOf(null) }.map { marker ->
                listOf(
                    take.clip.orEmpty(), take.camera, take.scene, take.take.toString(), marker?.let { clock(it.atMillis) }.orEmpty(),
                    marker?.let { take.timecodeAt(it.atMillis)?.toString() }.orEmpty(), marker?.let { names(it.kind) }.orEmpty(), marker?.note.orEmpty(),
                )
            }
        },
    )

    /** The notes as subtitles, each shown for three seconds. */
    fun subtitles(): String = buildString {
        val shown = timelineMarkers().map { (at, marker, _) -> timelineRate.millisOf(at - zero) to listOf(names(marker.kind), marker.note).filter { it.isNotEmpty() }.joinToString(": ") }
        shown.forEachIndexed { index, (from, text) ->
            val until = minOf(from + 3_000, shown.getOrNull(index + 1)?.first ?: Long.MAX_VALUE).coerceAtLeast(from + 100)
            append("${index + 1}\r\n${subtitleTime(from)} --> ${subtitleTime(until)}\r\n$text\r\n\r\n")
        }
    }

    /** For Final Cut Pro, and for Resolve if the EDL files are not enough. It has to be shown once where the clips are. */
    fun finalCut(): String = buildString {
        fun span(frames: Long) = "${frames * timelineRate.denominator}/${timelineRate.numerator}s"
        val format = if (isDropFrame) "DF" else "NDF"
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<!DOCTYPE fcpxml>\n<fcpxml version=\"1.9\">\n  <resources>\n")
        append("    <format id=\"r0\" frameDuration=\"${span(1)}\"/>\n")
        fun startOf(clip: Placed) = timelineRate.framesIn(0) + clip.details.start.toFrames(clip.details.timecodeRate) * perSecond / clip.details.timecodeRate
        timeline.forEachIndexed { index, clip ->
            append("    <asset id=\"r${index + 1}\" name=\"${clip.take.clip!!.xml()}\" start=\"${span(startOf(clip))}\" duration=\"${span(clip.frames)}\" hasVideo=\"1\" hasAudio=\"1\" format=\"r0\">\n")
            append("      <media-rep kind=\"original-media\" src=\"./${clip.take.clip.xml()}\"/>\n    </asset>\n")
        }
        append("  </resources>\n  <library>\n    <event name=\"${title.xml()}\">\n      <project name=\"${title.xml()}\">\n")
        append("        <sequence format=\"r0\" tcStart=\"${span(zero)}\" tcFormat=\"$format\" duration=\"${span(timeline.sumOf { it.frames })}\">\n          <spine>\n")
        timeline.forEachIndexed { index, clip ->
            append("            <asset-clip ref=\"r${index + 1}\" name=\"${"${label(clip.take)} ${clip.take.clip}".xml()}\" offset=\"${span(clip.start)}\" start=\"${span(startOf(clip))}\" duration=\"${span(clip.frames)}\" tcFormat=\"$format\">\n")
            clip.take.markers.forEach { marker ->
                val at = startOf(clip) + timelineRate.framesIn(marker.atMillis).coerceIn(0, clip.frames - 1)
                append("              <marker start=\"${span(at)}\" duration=\"${span(1)}\" value=\"${listOf(names(marker.kind), marker.note).filter { it.isNotEmpty() }.joinToString(": ").xml()}\"/>\n")
            }
            append("            </asset-clip>\n")
        }
        append("          </spine>\n        </sequence>\n      </project>\n    </event>\n  </library>\n</fcpxml>\n")
    }

    companion object {
        /** Names of marker colours in Resolve. */
        fun colorOf(kind: MarkerKind) = when (kind) {
            MarkerKind.Good -> "ResolveColorGreen"
            MarkerKind.Bad -> "ResolveColorRed"
            MarkerKind.Favourite -> "ResolveColorYellow"
            MarkerKind.Review -> "ResolveColorPurple"
            MarkerKind.Note -> "ResolveColorBlue"
        }

        /** Names of clip colours in Resolve. There is no plain red for clips. */
        fun clipColor(take: RecordingSession) = when {
            take.verdict == MarkerKind.Bad -> "Orange"
            take.markers.any { it.kind == MarkerKind.Favourite } -> "Yellow"
            take.verdict == MarkerKind.Good -> "Green"
            take.markers.any { it.kind == MarkerKind.Review } -> "Purple"
            else -> ""
        }

        private fun String.plain() = replace(Regex("[\\r\\n]+"), " ").trim()
        private fun String.xml() = plain().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        private fun clock(millis: Long) = "%d:%02d.%d".format(Locale.US, millis / 60_000, millis / 1000 % 60, millis / 100 % 10)
        private fun subtitleTime(millis: Long) = "%02d:%02d:%02d,%03d".format(Locale.US, millis / 3_600_000, millis / 60_000 % 60, millis / 1000 % 60, millis % 1000)

        private fun table(titles: List<String>, rows: List<List<String>>) = (listOf(titles) + rows).joinToString("") { row -> row.joinToString(",", postfix = "\r\n") { cell(it) } }

        /** Spreadsheets would run a note that begins like a formula. */
        private fun cell(text: String): String {
            val safe = text.plain().let { if (it.firstOrNull() in setOf('=', '+', '-', '@')) "'$it" else it }
            return if (safe.any { it == ',' || it == '"' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
        }
    }
}
