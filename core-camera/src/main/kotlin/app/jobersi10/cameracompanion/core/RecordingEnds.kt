package app.jobersi10.cameracompanion.core

/** Counts the recordings that ended although this app did not ask for it. */
class RecordingEnds {
    private var wasRecording = false

    @Volatile
    private var askedMillis: Long? = null
    private var count = 0

    /** Before the state of a new connection comes in, which says nothing about the one before. */
    fun begin() {
        wasRecording = false
    }

    fun onAskedToStop(now: Long) {
        askedMillis = now
    }

    fun update(isRecording: Boolean, now: Long): Int {
        if (wasRecording && !isRecording && askedMillis.let { it == null || now - it > ANSWER_MILLIS }) count++
        wasRecording = isRecording
        return count
    }

    private companion object {
        /** How long the camera may take to stop after it was asked. */
        const val ANSWER_MILLIS = 6_000L
    }
}
