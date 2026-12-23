package io.github.jobersi10.cameracompanion.core.takes

enum class MarkerKind { Good, Bad, Favourite, Review, Note }

/** A moment in a recording. [atMillis] counts from the start of that recording, never from a clock. */
data class RecordingMarker(val id: String, val atMillis: Long, val kind: MarkerKind, val note: String = "")

/** Something that was said, between two moments of the recording. */
data class TranscriptPart(val fromMillis: Long, val untilMillis: Long, val text: String)

/** Sound that the phone recorded. [atMillis] is where it begins in the recording, which may be before its start. */
data class VoiceRecording(val fileName: String, val atMillis: Long, val durationMillis: Long, val isTranscribed: Boolean = false)

/** How well this phone knows when the recording began. */
enum class StartSource {
    /** The camera reported it, within a fraction of a second. */
    Seen,

    /** Worked out from the seconds that the camera counts, because the app connected later. */
    Counted,

    /** The camera was already recording, and does not say since when. */
    Unknown,

    /** The user pressed a button, for cameras that are not connected. */
    ByHand,
}

/**
 * One video, from pressing record to stopping. [startedAtMillis] is this phone's clock. [clip] is the file in the
 * camera, once it is known, and [details] its real timecode, if the camera tells.
 */
data class RecordingSession(
    val id: String,
    val cameraId: String?,
    val camera: String,
    val startedAtMillis: Long,
    val startSource: StartSource,
    val durationMillis: Long? = null,
    val scene: String = "1",
    val take: Int = 1,
    val clip: String? = null,
    val details: ClipDetails? = null,
    /** What the camera was set to when the recording began, by the name of the setting. */
    val settings: Map<String, String> = emptyMap(),
    val markers: List<RecordingMarker> = emptyList(),
    val transcript: List<TranscriptPart> = emptyList(),
    val voices: List<VoiceRecording> = emptyList(),
) {
    val isRunning get() = durationMillis == null
    val length get() = details?.durationMillis ?: durationMillis ?: 0

    /** The last word on this take. */
    val verdict get() = markers.lastOrNull { it.kind == MarkerKind.Good || it.kind == MarkerKind.Bad }?.kind

    /** The camera's own time at a moment of the recording. Null unless the camera really told it. */
    fun timecodeAt(millis: Long): Timecode? = details?.run {
        val frames = FrameRate(if (rate.denominator == 1001) timecodeRate * 1000 - timecodeRate else timecodeRate * 1000).framesIn(millis)
        Timecode.of(start.toFrames(timecodeRate) + frames, timecodeRate, start.isDropFrame)
    }
}

/**
 * Finds out when a recording began from the whole seconds that a camera counts. Each new number narrows it
 * down, because a camera that shows 7 has been recording for between 7 and 8 seconds.
 */
class StartFinder(private var start: Long, private val isSeen: Boolean) {
    private var earliest = Long.MIN_VALUE
    private var latest = Long.MAX_VALUE

    fun update(seconds: Int, now: Long): Long {
        val from = now - seconds * 1000L - 1000 - SLACK_MILLIS
        val until = now - seconds * 1000L
        // A camera that counts something else, such as a loop that began anew, must not move the start.
        if (maxOf(earliest, from) > minOf(latest, until)) return start
        earliest = maxOf(earliest, from)
        latest = minOf(latest, until)
        if (!isSeen || start !in earliest..latest) start = if (isSeen) start.coerceIn(earliest, latest) else (earliest + SLACK_MILLIS + latest) / 2
        return start
    }

    private companion object {
        /** The number takes a moment to arrive. */
        const val SLACK_MILLIS = 400L
    }
}

/** A video on the camera's card, with the time from the camera's clock. */
data class CardClip(val name: String, val takenAtMillis: Long, val details: ClipDetails?)

/**
 * Says which video on the card belongs to which finished recording. Both are given newest first. Nothing is
 * guessed: a recording without a video that fits gets none.
 */
fun matchClips(sessions: List<RecordingSession>, clips: List<CardClip>, localTime: (Long) -> Long): Map<String, CardClip> {
    val free = clips.toMutableList()
    val result = mutableMapOf<String, CardClip>()
    fun fitsLength(session: RecordingSession, clip: CardClip): Boolean {
        val length = session.durationMillis ?: return false
        val own = clip.details?.durationMillis ?: return true
        // Without having seen the start, the recording may only be longer than what the app knows.
        return if (session.startSource == StartSource.Unknown) own >= length - LENGTH_SLACK_MILLIS
        else kotlin.math.abs(own - length) <= LENGTH_SLACK_MILLIS
    }
    for (session in sessions) {
        val began = localTime(session.startedAtMillis)
        val byClock = free.filter { fitsLength(session, it) && kotlin.math.abs(it.takenAtMillis - began) <= CLOCK_SLACK_MILLIS }
            .minByOrNull { kotlin.math.abs(it.takenAtMillis - began) }
        // A camera whose clock is wrong still lists its videos in order, and their lengths tell them apart.
        val clip = byClock ?: free.firstOrNull { it.details != null && fitsLength(session, it) } ?: continue
        result[session.id] = clip
        // Older recordings cannot belong to newer videos.
        free.subList(0, free.indexOf(clip) + 1).clear()
    }
    return result
}

private const val LENGTH_SLACK_MILLIS = 1_500L
private const val CLOCK_SLACK_MILLIS = 15_000L
