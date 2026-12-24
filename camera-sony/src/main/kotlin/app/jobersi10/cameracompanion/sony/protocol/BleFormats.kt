package app.jobersi10.cameracompanion.sony.protocol

internal const val SONY_COMPANY_ID = 0x012d
internal val SONY_CAMERA_PREFIX = byteArrayOf(3, 0)

/** [wantsToSend] only tells that the camera would send photos that are chosen on it. Whether it has some says `CC03`. */
internal class CameraAdvertisement(val isReadyToPair: Boolean, val isPoweredOn: Boolean, val wantsToSend: Boolean = false)

/** [data] is the manufacturer record without its two company-ID bytes, as Android delivers it. */
internal fun parseAdvertisement(data: ByteArray): CameraAdvertisement? {
    if (data.size < 6 || data[0] != SONY_CAMERA_PREFIX[0] || data[1] != SONY_CAMERA_PREFIX[1]) return null
    var readyToPair = false
    var poweredOn = false
    var wantsToSend = false
    var offset = 6
    while (offset + 2 < data.size && data[offset].toInt() != 0) {
        val flags = data[offset + 1].toInt()
        when (data[offset].toInt()) {
            0x21 -> poweredOn = flags and 0x40 != 0
            0x22 -> readyToPair = flags and 0x40 != 0
            0x23 -> wantsToSend = flags and 0x01 != 0
        }
        offset += 3
    }
    return CameraAdvertisement(readyToPair, poweredOn, wantsToSend)
}

/**
 * Data and mask that match a camera which says that it is on. The mark can stand in any of the first places, so
 * there is one pattern for each.
 */
internal fun switchedOnPatterns() = patterns(tag = 0x21, flag = 0x40)

/** The same for a camera that would send photos which are chosen on it. */
internal fun wantsToSendPatterns() = patterns(tag = 0x23, flag = 0x01)

private fun patterns(tag: Byte, flag: Byte): List<Pair<ByteArray, ByteArray>> = (0 until MARK_PLACES).map { place ->
    val mark = 6 + 3 * place
    val data = ByteArray(mark + 2)
    val mask = ByteArray(mark + 2)
    SONY_CAMERA_PREFIX.copyInto(data)
    mask.fill(-1, 0, SONY_CAMERA_PREFIX.size)
    data[mark] = tag
    mask[mark] = -1
    data[mark + 1] = flag
    mask[mark + 1] = flag
    data to mask
}

private const val MARK_PLACES = 4

/** What a connected camera says when photos were chosen on it to be sent. Null if it is about something else. */
internal fun parseWantsToSend(data: ByteArray): Boolean? = if (data.size != 4 || data[1].toInt() != 0 || data[2].toInt() != 0) null else when (data[3].toInt()) {
    1 -> false
    2 -> true
    else -> null
}

internal enum class CameraWifiState { Off, Starting, On, Stopping }

internal class CameraWifiStatus(val state: CameraWifiState, val error: Int) {
    val hasNoMemoryCard get() = error == 5
}

/** The status characteristic holds several length-prefixed records; type 1 describes Wi-Fi. */
internal fun parseWifiStatus(data: ByteArray): CameraWifiStatus? {
    var offset = 0
    while (offset < data.size) {
        val length = data[offset].toInt() and 0xff
        if (length < 2 || offset + length >= data.size) return null
        val type = ((data[offset + 1].toInt() and 0xff) shl 8) or (data[offset + 2].toInt() and 0xff)
        if (type == 1 && length >= 4) {
            val state = CameraWifiState.entries.getOrNull(data[offset + 3].toInt()) ?: return null
            return CameraWifiStatus(state, data[offset + 4].toInt() and 0xff)
        }
        offset += length + 1
    }
    return null
}

/** Wi-Fi name and password arrive as ASCII after a three-byte header. */
internal fun parseWifiText(data: ByteArray): String? =
    data.takeIf { it.size > 3 }?.copyOfRange(3, data.size)
        ?.takeIf { bytes -> bytes.all { it in 32..126 } }?.decodeToString()

/** The battery of a connected camera in percent. Null if it does not know. A second one can be in a grip. */
internal fun parseBattery(data: ByteArray): Int? {
    if (data.size < 14 || data[3].toInt() != 2 || data[4].toInt() and 1 == 0) return null
    return data.slice(10..13).fold(0) { sum, byte -> (sum shl 8) or (byte.toInt() and 0xff) }.takeIf { it in 0..100 }
}
