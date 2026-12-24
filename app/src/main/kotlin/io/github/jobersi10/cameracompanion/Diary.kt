package io.github.jobersi10.cameracompanion

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.IOException

/**
 * Keeps what the app itself writes to Android's log for some hours, because a busy phone forgets that within minutes. It
 * stays in the app's own folder, is never sent anywhere, and holds no names, places or pictures.
 */
class Diary(private val context: Context) {
    private var writer: Process? = null

    fun begin() {
        if (writer != null || Build.FINGERPRINT == "robolectric") return
        val folder = context.getExternalFilesDir("log") ?: return
        try {
            // An app only ever gets to see its own lines. Old ones make room for new ones.
            writer = ProcessBuilder(
                listOf("logcat", "-v", "time", "-T", "1", "-f", File(folder, "diary.txt").path, "-r", "$FILE_KILOBYTES", "-n", "$OLD_FILES", "-s") + TAGS.map { "$it:I" } + "AndroidRuntime:E",
            ).redirectErrorStream(true).start().also { it.outputStream.close() }
        } catch (error: IOException) {
            Log.w("Diary", "Not kept", error)
        }
    }

    private companion object {
        const val FILE_KILOBYTES = 1024
        const val OLD_FILES = 4
        val TAGS = listOf("Follow", "Hands", "SonyCamera", "GoPro", "BackgroundCameras", "CameraNetwork", "HandFinder", "BodyFinder", "CloseFaceFinder", "SonySetup", "WatchServer")
    }
}
