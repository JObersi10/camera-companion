package io.github.jobersi10.cameracompanion.gopro

import android.net.Network
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Every GoPro has this address on its own Wi-Fi. */
private const val CAMERA = "http://10.5.5.9"

internal class GoProWifi(private val network: Network) : GoProHttp {
    override suspend fun get(path: String): ByteArray = withContext(Dispatchers.IO) {
        request(path, 0) { it.inputStream.use(InputStream::readBytes) }
    }

    override suspend fun size(path: String): Long? = withContext(Dispatchers.IO) {
        try {
            request(path, 0, method = "HEAD") { it.contentLengthLong.takeIf { size -> size > 0 } }
                // Some answers leave the size out, but name it when only a part is wanted.
                ?: request(path, 1) { it.getHeaderField("Content-Range")?.substringAfterLast('/')?.toLongOrNull() }
        } catch (_: GoProRefusal) {
            null
        }
    }

    override suspend fun download(path: String, offset: Long, write: suspend (ByteArray) -> Unit) = withContext(Dispatchers.IO) {
        request(path, offset) { http ->
            http.inputStream.use { input ->
                // A camera that ignores the wanted start sends everything again.
                if (offset > 0 && http.responseCode != HttpURLConnection.HTTP_PARTIAL) input.skipExactly(offset)
                val buffer = ByteArray(CHUNK_BYTES)
                while (true) {
                    ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count > 0) write(buffer.copyOf(count))
                }
            }
        }
    }

    private inline fun <T> request(path: String, offset: Long, method: String = "GET", read: (HttpURLConnection) -> T): T {
        val http = network.openConnection(URL(CAMERA + path)) as HttpURLConnection
        http.requestMethod = method
        http.connectTimeout = 8_000
        http.readTimeout = 15_000
        http.instanceFollowRedirects = false
        if (offset > 0) http.setRequestProperty("Range", "bytes=$offset-")
        return try {
            if (http.responseCode !in 200..299) throw GoProRefusal(http.responseCode)
            read(http)
        } finally {
            http.disconnect()
        }
    }

    private fun InputStream.skipExactly(count: Long) {
        var left = count
        while (left > 0) {
            val skipped = skip(left)
            if (skipped > 0) left -= skipped else if (read() >= 0) left-- else throw IOException("File is shorter than before")
        }
    }

    private companion object {
        const val CHUNK_BYTES = 256 * 1024
    }
}
