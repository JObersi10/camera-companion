package io.github.jobersi10.cameracompanion

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Process
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

private val OWN_TAGS = listOf(
    "SonyCamera", "SonySetup", "SonyLocation", "DjiGimbal", "Importer", "AutoImporter", "HeifDecoder", "JpegExport", "AndroidRuntime",
)

/** Collects this app's own log lines for a bug report. They hold no names, addresses, passwords or places. */
suspend fun writeLogFile(context: Context, cameraName: String?): File? = withContext(Dispatchers.IO) {
    try {
        val filters = OWN_TAGS.map { "$it:V" } + "*:S"
        val log = ProcessBuilder(listOf("logcat", "-d", "-v", "time", "--pid=${Process.myPid()}") + filters)
            .redirectErrorStream(true).start().inputStream.bufferedReader().use { it.readText() }
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        val folder = File(context.cacheDir, "shared").apply { mkdirs() }
        File(folder, "camera-companion-log.txt").apply {
            writeText(
                "Camera Companion $version\nAndroid ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}\n" +
                    "Camera: ${cameraName ?: "not connected"}\n\n" + log,
            )
        }
    } catch (_: IOException) {
        null
    }
}

fun shareableUri(context: Context, file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.shared", file)
