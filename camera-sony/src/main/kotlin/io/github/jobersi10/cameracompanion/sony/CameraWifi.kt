package io.github.jobersi10.cameracompanion.sony

import io.github.jobersi10.cameracompanion.core.CameraException
import io.github.jobersi10.cameracompanion.core.CameraFailure
import io.github.jobersi10.cameracompanion.link.GattClient
import io.github.jobersi10.cameracompanion.link.WifiCredentials
import io.github.jobersi10.cameracompanion.sony.protocol.CameraWifiState
import io.github.jobersi10.cameracompanion.sony.protocol.parseWifiStatus
import io.github.jobersi10.cameracompanion.sony.protocol.parseWifiText
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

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
    val since = System.nanoTime()
    while (true) {
        // Some cameras do not report a status. Their credentials are readable regardless.
        val status = wifiStatus() ?: break
        if (status.state == CameraWifiState.On) break
        // At first it can still tell about the time before.
        val isFresh = System.nanoTime() - since > OLD_ERROR_NANOS
        if (isFresh && status.state == CameraWifiState.Off && status.hasNoMemoryCard) {
            throw CameraException(CameraFailure.NoMemoryCard, "Camera has no memory card")
        }
        if (isFresh && status.state == CameraWifiState.Off && status.error > 1) {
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

internal suspend fun GattClient.isWifiOff() = wifiStatus()?.state == CameraWifiState.Off

/** True once the camera's Wi-Fi is off. Cameras that do not report it are assumed to be ready. */
internal suspend fun GattClient.awaitWifiOff(): Boolean = withTimeoutOrNull(WIFI_OFF_TIMEOUT_MILLIS) {
    while (wifiStatus().let { it != null && it.state != CameraWifiState.Off }) delay(STATUS_POLL_MILLIS)
    true
} ?: false

private const val WIFI_OFF_TIMEOUT_MILLIS = 15_000L

private suspend fun GattClient.wifiStatus() = read(WifiCharacteristic.STATUS)?.let(::parseWifiStatus)

private const val STATUS_POLL_MILLIS = 500L
private const val OLD_ERROR_NANOS = 2_000_000_000L
