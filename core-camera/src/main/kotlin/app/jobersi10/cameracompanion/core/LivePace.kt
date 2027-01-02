package app.jobersi10.cameracompanion.core

/** Notices when the live view comes too slowly for some time, and says so once for each connection that lasts. */
class LivePace {
    private var begin = 0L
    private var last = 0L
    private var pictures = 0
    private var hasTold = false

    /** Call it for every picture. True once, after [WINDOW_MILLIS] with fewer than [LEAST] pictures a second. */
    fun isSlow(nowMillis: Long): Boolean {
        // After a pause, such as an import, it begins anew.
        if (nowMillis - last > PAUSE_MILLIS) {
            begin = nowMillis
            pictures = 0
        }
        last = nowMillis
        pictures++
        val passed = nowMillis - begin
        if (passed < WINDOW_MILLIS) return false
        val isSlow = pictures * 1000f / passed < LEAST
        begin = nowMillis
        pictures = 0
        return (isSlow && !hasTold).also { if (it) hasTold = true }
    }

    private companion object {
        const val WINDOW_MILLIS = 12_000L
        const val PAUSE_MILLIS = 3_000L
        const val LEAST = 12f
    }
}
