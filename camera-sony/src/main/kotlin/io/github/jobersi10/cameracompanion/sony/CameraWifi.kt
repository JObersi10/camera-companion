package io.github.jobersi10.cameracompanion.sony

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.MacAddress
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import io.github.jobersi10.cameracompanion.core.CameraException
import io.github.jobersi10.cameracompanion.core.CameraFailure
import io.github.jobersi10.cameracompanion.sony.protocol.CameraWifiState
import io.github.jobersi10.cameracompanion.sony.protocol.parseWifiStatus
import io.github.jobersi10.cameracompanion.sony.protocol.parseWifiText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address

/** Not a data class, so the password can never end up in a log through toString(). */
internal class WifiCredentials(val ssid: String, val password: String, val bssid: String?)

private object WifiCharacteristic {
    const val SSID = 0xcc06
    const val PASSWORD = 0xcc07
    const val TURN_ON = 0xcc08
    const val STATUS = 0xcc09
    const val BSSID = 0xcc0c
}

internal suspend fun GattClient.startCameraWifi(): WifiCredentials = withTimeoutOrNull(45_000) {
    while (wifiStatus()?.state == CameraWifiState.Stopping) delay(STATUS_POLL_MILLIS)
    if (!write(WifiCharacteristic.TURN_ON, byteArrayOf(1))) {
        throw CameraException(CameraFailure.WifiStartFailed, "Camera did not accept the Wi-Fi command")
    }
    while (true) {
        // Some cameras do not report a status. Their credentials are readable regardless.
        val status = wifiStatus() ?: break
        if (status.state == CameraWifiState.On) break
        if (status.state == CameraWifiState.Off && status.hasNoMemoryCard) {
            throw CameraException(CameraFailure.NoMemoryCard, "Camera has no memory card")
        }
        if (status.state == CameraWifiState.Off && status.error > 1) {
            throw CameraException(CameraFailure.WifiStartFailed, "Camera Wi-Fi error ${status.error}")
        }
        delay(STATUS_POLL_MILLIS)
    }
    val ssid = read(WifiCharacteristic.SSID)?.let(::parseWifiText)
    val password = read(WifiCharacteristic.PASSWORD)?.let(::parseWifiText)
    if (ssid == null || password == null || password.length !in 8..63) {
        throw CameraException(CameraFailure.WifiStartFailed, "Camera sent no usable Wi-Fi details")
    }
    WifiCredentials(ssid, password, read(WifiCharacteristic.BSSID)?.decodeToString())
} ?: throw CameraException(CameraFailure.WifiStartFailed, "Camera Wi-Fi did not start in time")

/** True once the camera's Wi-Fi is off. Cameras that do not report it are assumed to be ready. */
internal suspend fun GattClient.awaitWifiOff(): Boolean = withTimeoutOrNull(WIFI_OFF_TIMEOUT_MILLIS) {
    while (wifiStatus().let { it != null && it.state != CameraWifiState.Off }) delay(STATUS_POLL_MILLIS)
    true
} ?: false

private const val WIFI_OFF_TIMEOUT_MILLIS = 15_000L

private suspend fun GattClient.wifiStatus() = read(WifiCharacteristic.STATUS)?.let(::parseWifiStatus)

/** Holds the phone on the camera's Wi-Fi until closed. Mobile data stays available to other apps. */
internal class CameraNetwork private constructor(
    private val connectivity: ConnectivityManager,
    private val callback: ConnectivityManager.NetworkCallback,
    val network: Network,
    val cameraHost: String,
    val lost: CompletableDeferred<Unit>,
) : AutoCloseable {
    override fun close() = connectivity.unregisterNetworkCallback(callback)

    companion object {
        suspend fun join(context: Context, credentials: WifiCredentials): CameraNetwork {
            if (!context.getSystemService(WifiManager::class.java).isWifiEnabled) {
                throw CameraException(CameraFailure.WifiOff, "Wi-Fi is off")
            }
            val connectivity = context.getSystemService(ConnectivityManager::class.java)
            val ready = CompletableDeferred<Pair<Network, String>?>()
            val lost = CompletableDeferred<Unit>()
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) {
                    gateway(properties)?.let { ready.complete(network to it) }
                }

                override fun onUnavailable() {
                    ready.complete(null)
                }

                override fun onLost(network: Network) {
                    ready.complete(null)
                    lost.complete(Unit)
                }
            }
            val specifier = WifiNetworkSpecifier.Builder()
                .setSsid(credentials.ssid)
                .setWpa2Passphrase(credentials.password)
                .apply { unicastAddress(credentials.bssid)?.let(::setBssid) }
                .build()
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(specifier)
                .build()
            connectivity.requestNetwork(request, callback, JOIN_TIMEOUT_MILLIS)
            var joined: CameraNetwork? = null
            try {
                val (network, host) = withTimeoutOrNull(JOIN_TIMEOUT_MILLIS + 5_000L) { ready.await() }
                    ?: throw CameraException(CameraFailure.WifiJoinRejected, "Phone did not join the camera's Wi-Fi")
                return CameraNetwork(connectivity, callback, network, host, lost).also { joined = it }
            } finally {
                if (joined == null) connectivity.unregisterNetworkCallback(callback)
            }
        }

        /** The camera runs the network, so it is the default gateway. */
        private fun gateway(properties: LinkProperties): String? = properties.routes
            .firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address && !it.gateway!!.isAnyLocalAddress }
            ?.gateway?.hostAddress
            ?: properties.dhcpServerAddress?.hostAddress

        private fun unicastAddress(bssid: String?): MacAddress? = try {
            bssid?.trim('\u0000', ' ')?.let(MacAddress::fromString)
                ?.takeIf { it.addressType == MacAddress.TYPE_UNICAST && it != EMPTY_ADDRESS }
        } catch (_: IllegalArgumentException) {
            null
        }

        private val EMPTY_ADDRESS = MacAddress.fromString("00:00:00:00:00:00")
        private const val JOIN_TIMEOUT_MILLIS = 60_000
    }
}

private const val STATUS_POLL_MILLIS = 500L
