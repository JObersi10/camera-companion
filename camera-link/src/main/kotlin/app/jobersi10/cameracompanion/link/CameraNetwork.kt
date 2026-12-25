package app.jobersi10.cameracompanion.link

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.MacAddress
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.util.Log
import app.jobersi10.cameracompanion.core.CameraException
import app.jobersi10.cameracompanion.core.CameraFailure
import java.net.Inet4Address
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withTimeoutOrNull

/** Not a data class, so the password can never end up in a log through toString(). */
class WifiCredentials(val ssid: String, val password: String, val bssid: String?)

/** Holds the phone on the camera's Wi-Fi until closed. Mobile data stays available to other apps. */
class CameraNetwork private constructor(
    private val connectivity: ConnectivityManager,
    private val callback: ConnectivityManager.NetworkCallback,
    private val joined: StateFlow<Joined?>,
    private val current: Joined,
    private val fastWifi: WifiManager.WifiLock,
    private val wifi: WifiManager,
) : AutoCloseable {
    /** [isTemporary] while the phone joined by itself, because it remembers this Wi-Fi. Android soon puts the one that was asked for in its place. */
    private class Joined(val network: Network, val host: String, val isTemporary: Boolean = false, val lost: CompletableDeferred<Unit> = CompletableDeferred())

    val network get() = current.network
    val cameraHost get() = current.host
    val lost get() = current.lost

    /** In megahertz, or null if Android does not say. */
    val frequency: Int? get() = wifi.frequency(connectivity, network)

    /**
     * When the user joined the Wi-Fi by hand, Android soon changes to a connection of its own, and for a moment there is
     * none. Letting go then would also end the new one. Returns the new one, or null if none comes. Close only the first.
     */
    suspend fun replacement(): CameraNetwork? {
        val next = withTimeoutOrNull(REPLACEMENT_MILLIS) { joined.first { it != null && it !== current } } ?: return null
        return CameraNetwork(connectivity, callback, joined, next, fastWifi, wifi)
    }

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
            val joined = MutableStateFlow<Joined?>(null)
            val refused = CompletableDeferred<Unit>()
            val callback = object : ConnectivityManager.NetworkCallback() {
                private var remembered: Network? = null

                /** Comes before the link properties. What an app asks for is never offered as a way to the internet, what the phone remembers is. */
                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    if (joined.value?.network != network) remembered = network.takeIf { capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) }
                }

                override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) {
                    val before = joined.value
                    if (before?.network == network) return
                    joined.value = Joined(network, gateway(properties) ?: return, isTemporary = remembered == network)
                    before?.lost?.complete(Unit)
                }

                override fun onUnavailable() {
                    refused.complete(Unit)
                }

                override fun onLost(network: Network) {
                    val before = joined.value?.takeIf { it.network == network } ?: return
                    joined.value = null
                    before.lost.complete(Unit)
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
            var result: CameraNetwork? = null
            try {
                val first = withTimeoutOrNull(JOIN_TIMEOUT_MILLIS + 5_000L) {
                    merge(joined.filterNotNull(), flow<Joined?> { refused.await(); emit(null) }).first()
                }
                    ?: throw CameraException(CameraFailure.WifiJoinRejected, "Phone did not join the camera's Wi-Fi")
                // A camera switches its Wi-Fi off when the connection is changed under an open session, so nothing is opened before that.
                val settled = if (!first.isTemporary) first else {
                    Log.i("CameraNetwork", "The phone joined by itself, waiting for the own connection")
                    withTimeoutOrNull(OWN_MILLIS) { joined.first { it != null && !it.isTemporary } } ?: joined.value ?: first
                }
                // Otherwise the phone sleeps between packets to save power, and live view arrives in jerks.
                val wifi = context.getSystemService(WifiManager::class.java)
                val fastWifi = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "CameraCompanion:LiveView")
                fastWifi.acquire()
                return CameraNetwork(connectivity, callback, joined, settled, fastWifi, wifi).also { result = it }
            } finally {
                if (result == null) connectivity.unregisterNetworkCallback(callback)
            }
        }

        /** The camera runs the network, so it is the default gateway. */
        private fun gateway(properties: LinkProperties): String? = properties.routes
            .firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address && !it.gateway!!.isAnyLocalAddress }
            ?.gateway?.hostAddress
            ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) properties.dhcpServerAddress?.hostAddress else null

        @Suppress("DEPRECATION")
        private fun WifiManager.frequency(connectivity: ConnectivityManager, network: Network): Int? {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) connectivity.getNetworkCapabilities(network)?.transportInfo as? WifiInfo else connectionInfo
            return info?.frequency?.takeIf { it > 0 }
        }

        private fun unicastAddress(bssid: String?): MacAddress? = try {
            bssid?.trim('\u0000', ' ')?.let(MacAddress::fromString)
                ?.takeIf { it.addressType == MacAddress.TYPE_UNICAST && it != EMPTY_ADDRESS }
        } catch (_: IllegalArgumentException) {
            null
        }

        private val EMPTY_ADDRESS = MacAddress.fromString("00:00:00:00:00:00")
        private const val JOIN_TIMEOUT_MILLIS = 60_000

        /** It took 6 and 20 seconds. */
        private const val OWN_MILLIS = 25_000L
        private const val REPLACEMENT_MILLIS = 8_000L
    }
}
