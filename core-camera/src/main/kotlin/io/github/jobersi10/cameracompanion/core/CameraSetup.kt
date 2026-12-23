package io.github.jobersi10.cameracompanion.core

enum class SetupResult {
    Done, Unsupported, Unreachable, Refused,

    /** The camera's Wi-Fi has to be off for this, and did not turn off in time. */
    WifiBusy,

    /** The camera took the message but never said whether it worked. */
    NoAnswer,
    NetworkNotFound, WrongPassword, NetworkListFull,
}

enum class WifiBand { Ghz24, Ghz5 }

/** [current] is null when the camera does not say. */
data class WifiBands(val current: WifiBand?, val available: Set<WifiBand>)

/** Changes in the camera's own menu that work over Bluetooth, without the remote control connection. */
interface CameraSetup {
    /** Sets the date, time, time zone and daylight saving to those of this phone. */
    suspend fun setClock(deviceId: String): SetupResult

    /** Saves a Wi-Fi network in the camera. An empty [password] means an open network. */
    suspend fun addNetwork(deviceId: String, name: String, password: String): SetupResult

    /** The radio band of the camera's own Wi-Fi. Null when the camera does not offer the choice or is out of reach. */
    suspend fun wifiBands(deviceId: String): WifiBands? = null
    suspend fun setWifiBand(deviceId: String, band: WifiBand): SetupResult = SetupResult.Unsupported
}

/** A place in the camera for a look. Only user slots can be filled. [value] is null while a slot is not selectable. */
data class LutSlot(val index: Int, val isUser: Boolean, val name: String?, val value: Long?)

/** Null in the status when the camera does not offer its LUTs to apps. */
data class LutStatus(val slots: List<LutSlot>, val current: Long?, val canImport: Boolean, val canSelect: Boolean)

enum class LutResult { Done, Refused, BadName, Busy, TooLarge, NoAnswer }
