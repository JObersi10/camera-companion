package io.github.jobersi10.cameracompanion.link

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.MacAddress
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import io.github.jobersi10.cameracompanion.core.CameraException
import io.github.jobersi10.cameracompanion.core.CameraFailure
import java.net.Inet4Address
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Not a data class, so the password can never end up in a log through toString(). */
class WifiCredentials(val ssid: String, val password: String, val bssid: String?)

/** Holds the phone on the camera's Wi-Fi until closed. Mobile data stays available to other apps. */
class CameraNetwork private constructor(
    private val connectivity: ConnectivityManager,
    private val callback: ConnectivityManager.NetworkCallback,
    val network: Network,
    val cameraHost: String,
    val lost: CompletableDeferred<Unit>,
    private val fastWifi: WifiManager.WifiLock,
) : AutoCloseable {
    override fun close() {
        if (fastWifi.isHeld) fastWifi.release()
        connectivity.unregisterNetworkCallback(callback)
    }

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
                // Otherwise the phone sleeps between packets to save power, and live view arrives in jerks.
                val fastWifi = context.getSystemService(WifiManager::class.java)
                    .createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "CameraCompanion:LiveView")
                fastWifi.acquire()
                return CameraNetwork(connectivity, callback, network, host, lost, fastWifi).also { joined = it }
            } finally {
                if (joined == null) connectivity.unregisterNetworkCallback(callback)
            }
        }

        /** The camera runs the network, so it is the default gateway. */
        private fun gateway(properties: LinkProperties): String? = properties.routes
            .firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address && !it.gateway!!.isAnyLocalAddress }
            ?.gateway?.hostAddress
            ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) properties.dhcpServerAddress?.hostAddress else null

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
