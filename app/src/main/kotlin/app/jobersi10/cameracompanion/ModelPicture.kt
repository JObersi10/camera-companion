package app.jobersi10.cameracompanion

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

private val MODEL = Regex("""\b(?:ILCE|ILME|ILCA|ZV|DSC|PXW|SLT)-[A-Z0-9]{1,12}\b""")

/** Sony names its cameras like this over Bluetooth. Null for anything else, such as a name the user gave. */
internal fun modelIn(name: String): String? = MODEL.find(name.uppercase())?.value

/** The square picture without background from Sony's reply. */
internal fun picturePath(reply: String, model: String): String? = try {
    val images = JSONObject(reply).getJSONObject("camera_images").getJSONObject("medium").getJSONObject("square").getJSONArray("images")
    List(images.length()) { images.getJSONObject(it).getString("path") }
        .firstOrNull { it.startsWith("/clients/device/v2/camera/models/$model/") && it.endsWith(".png") }
} catch (_: JSONException) {
    null
}

/**
 * Sony's product picture of a camera. It belongs to Sony, so it is not part of this app: the phone gets it
 * from Sony's open catalogue once, and keeps it. Only the model name is sent. Null while it is unavailable.
 */
suspend fun modelPicture(context: Context, cameraName: String): File? = withContext(Dispatchers.IO) {
    val model = modelIn(cameraName) ?: return@withContext null
    val file = File(context.filesDir, "model-$model.png")
    if (file.exists()) return@withContext file
    try {
        val reply = fetch("$CATALOGUE/clients/device/v2/camera/models/$model/images/camera_image.json").decodeToString()
        val path = picturePath(reply, model) ?: return@withContext null
        val part = File(context.filesDir, "model-$model.part")
        part.writeBytes(fetch(CATALOGUE + path))
        file.takeIf { part.renameTo(it) }
    } catch (error: IOException) {
        Log.i("ModelPicture", "No picture of this camera: ${error.javaClass.simpleName}")
        null
    }
}

/** Whether the internet is reachable. Often it is not while the phone is on a camera's Wi-Fi. */
fun internet(context: Context): Flow<Boolean> = callbackFlow {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            trySend(capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
        }

        override fun onLost(network: Network) {
            trySend(false)
        }
    }
    trySend(false)
    connectivity.registerDefaultNetworkCallback(callback)
    awaitClose { connectivity.unregisterNetworkCallback(callback) }
}.distinctUntilChanged()

private fun fetch(address: String): ByteArray = fetchOrNull(address) ?: throw IOException("Not there")

/** Null if there is nothing at this address. */
internal fun fetchOrNull(address: String): ByteArray? {
    val connection = URL(address).openConnection() as HttpURLConnection
    connection.connectTimeout = 10_000
    connection.readTimeout = 15_000
    // Android would name the model of this phone and its version here, which is nobody's business.
    connection.setRequestProperty("User-Agent", "CameraCompanion")
    return try {
        if (connection.responseCode == 404) return null
        if (connection.responseCode != 200) throw IOException("Answer ${connection.responseCode}")
        connection.inputStream.use { it.readBytes(MAX_BYTES) }
    } finally {
        connection.disconnect()
    }
}

private fun InputStream.readBytes(limit: Int): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(16_384)
    while (true) {
        val count = read(buffer)
        if (count < 0) return output.toByteArray()
        output.write(buffer, 0, count)
        if (output.size() > limit) throw IOException("Too large")
    }
}

private const val CATALOGUE = "https://ws.imagingedge.sony.net"
private const val MAX_BYTES = 4_000_000
