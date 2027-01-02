package app.jobersi10.cameracompanion.sony

import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.SystemClock
import android.util.Log
import app.jobersi10.cameracompanion.core.CameraException
import app.jobersi10.cameracompanion.core.CameraSetup
import app.jobersi10.cameracompanion.core.SetupResult
import app.jobersi10.cameracompanion.core.WifiBand
import app.jobersi10.cameracompanion.core.WifiBands
import app.jobersi10.cameracompanion.link.GattClient
import app.jobersi10.cameracompanion.link.requireBluetoothPermissions
import app.jobersi10.cameracompanion.sony.protocol.BAND_SETTING
import app.jobersi10.cameracompanion.sony.protocol.CLOCK_SETTING
import app.jobersi10.cameracompanion.sony.protocol.bandMessage
import app.jobersi10.cameracompanion.sony.protocol.clockMessage
import app.jobersi10.cameracompanion.sony.protocol.isAnswerTo
import app.jobersi10.cameracompanion.sony.protocol.networkField
import app.jobersi10.cameracompanion.sony.protocol.parseBands
import app.jobersi10.cameracompanion.sony.protocol.parseNetworkAnswer
import app.jobersi10.cameracompanion.sony.protocol.parseSettingAnswer
import java.time.ZonedDateTime
import kotlinx.coroutines.delay

private const val TAG = "SonySetup"

private object SetupCharacteristic {
    const val RESULT = 0xcc0e
    const val CLOCK = 0xcc13
    const val BANDS = 0xccab
    const val SET_BAND = 0xccac
    const val NETWORK_RESULT = 0xcc71
    const val NETWORK_START = 0xcc72
    const val NETWORK_NAME = 0xcc73
    const val NETWORK_PASSWORD = 0xcc74
    const val NETWORK_SECURITY = 0xcc75
    const val NETWORK_ADDRESSING = 0xcc76
    const val NETWORK_PRIORITY = 0xcc77
}

internal suspend fun GattClient.setClock(): SetupResult =
    set(SetupCharacteristic.CLOCK, CLOCK_SETTING, clockMessage(ZonedDateTime.now()))

/** The phone does not find the camera at once after it changed its band, so joining is then tried again. */
internal object BandChange {
    @Volatile
    private var atMillis: Long? = null

    fun note(now: Long) {
        atMillis = now
    }

    fun isFresh(now: Long) = atMillis?.let { now - it < FRESH_MILLIS } == true

    private const val FRESH_MILLIS = 90_000L
}

private suspend fun GattClient.setBand(band: WifiBand): SetupResult =
    set(SetupCharacteristic.SET_BAND, BAND_SETTING, bandMessage(band)).also { if (it == SetupResult.Done) BandChange.note(SystemClock.elapsedRealtime()) }

/** Switches the camera to 5 GHz if it can, and is not using its Wi-Fi. Null if there was nothing to do. */
internal suspend fun GattClient.preferFastWifi(): SetupResult? {
    val bands = read(SetupCharacteristic.BANDS)?.let(::parseBands) ?: return null
    if (bands.current == WifiBand.Ghz5 || WifiBand.Ghz5 !in bands.available || !isWifiOff()) return null
    return setBand(WifiBand.Ghz5)
}

private suspend fun GattClient.set(characteristic: Int, setting: Int, message: ByteArray): SetupResult {
    if (!has(characteristic) || !has(SetupCharacteristic.RESULT)) return SetupResult.Unsupported
    return when (
        val answer = ask(SetupCharacteristic.RESULT, 10_000, { isAnswerTo(setting, it) }) { write(characteristic, message) }
    ) {
        is GattClient.Answer.Received -> parseSettingAnswer(answer.value)
        GattClient.Answer.NotSent -> SetupResult.Refused
        GattClient.Answer.None -> SetupResult.NoAnswer
    }
}

/** The link is encrypted because the camera is paired. Name and password are never logged or stored. */
internal suspend fun GattClient.addNetwork(name: String, password: String): SetupResult {
    if (!has(SetupCharacteristic.NETWORK_NAME) || !has(SetupCharacteristic.NETWORK_RESULT)) return SetupResult.Unsupported
    val fields = buildList {
        add(SetupCharacteristic.NETWORK_NAME to name.encodeToByteArray())
        if (password.isNotEmpty()) add(SetupCharacteristic.NETWORK_PASSWORD to password.encodeToByteArray())
        // Zero lets the camera work out the kind of security and get its address from the router.
        add(SetupCharacteristic.NETWORK_SECURITY to byteArrayOf(0))
        add(SetupCharacteristic.NETWORK_ADDRESSING to byteArrayOf(0))
        add(SetupCharacteristic.NETWORK_PRIORITY to byteArrayOf(1))
    }
    val answer = ask(SetupCharacteristic.NETWORK_RESULT, 60_000) {
        fields.all { (id, content) -> write(id, networkField(content)) } &&
            write(SetupCharacteristic.NETWORK_START, byteArrayOf(3, 0, 0, 0))
    }
    return when (answer) {
        is GattClient.Answer.Received -> parseNetworkAnswer(answer.value)
        GattClient.Answer.NotSent -> SetupResult.Refused
        GattClient.Answer.None -> SetupResult.NoAnswer
    }
}

/**
 * Right after a connection ended, the list of what the camera can do arrives empty now and then, as if it could do nothing. With a
 * new connection it is complete, so that is tried before believing it.
 */
internal suspend fun whileListIsEmpty(ask: suspend () -> SetupResult): SetupResult {
    repeat(MOST_EMPTY_LISTS) {
        val result = ask()
        if (result != SetupResult.Unsupported) return result
        delay(REFUSAL_PAUSE_MILLIS)
    }
    return ask()
}

private const val MOST_EMPTY_LISTS = 2

/** Right after its Wi-Fi was used, the camera says that it is off, and still refuses for a while. So it is asked again. */
internal suspend fun untilAccepted(onRefusal: (attempt: Int) -> Unit = {}, ask: suspend () -> SetupResult): SetupResult {
    repeat(MOST_REFUSALS) { attempt ->
        val result = ask()
        if (result != SetupResult.Refused) return result
        onRefusal(attempt + 1)
        delay(REFUSAL_PAUSE_MILLIS)
    }
    return ask()
}

private const val MOST_REFUSALS = 5
private const val REFUSAL_PAUSE_MILLIS = 2_000L

class SonyCameraSetup(private val context: Context) : CameraSetup {
    override suspend fun setClock(deviceId: String) = run(deviceId, "Clock") { it.setClock() }
    override suspend fun addNetwork(deviceId: String, name: String, password: String) =
        run(deviceId, "Network") { it.addNetwork(name, password) }

    override suspend fun setWifiBand(deviceId: String, band: WifiBand) =
        whileListIsEmpty { run(deviceId, "Wi-Fi band") {
            untilAccepted({ attempt -> Log.i(TAG, "The camera refused the band, attempt $attempt") }) {
                // The camera refuses this while its Wi-Fi is on or changing.
                if (it.awaitWifiOff()) it.setBand(band) else SetupResult.WifiBusy
            }
        } }

    override suspend fun wifiBands(deviceId: String): WifiBands? {
        var bands: WifiBands? = null
        run(deviceId, "Reading Wi-Fi bands") { gatt ->
            bands = gatt.read(SetupCharacteristic.BANDS)?.let(::parseBands)
            if (bands == null) SetupResult.Unsupported else SetupResult.Done
        }
        return bands
    }

    private suspend fun run(deviceId: String, what: String, block: suspend (GattClient) -> SetupResult): SetupResult {
        val result = try {
            context.requireBluetoothPermissions()
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }
                ?: return SetupResult.Unreachable
            sonyGatt(context, adapter.getRemoteDevice(deviceId)).use { gatt ->
                gatt.connect()
                block(gatt)
            }
        } catch (_: CameraException) {
            SetupResult.Unreachable
        }
        Log.i(TAG, "$what: $result")
        return result
    }
}
