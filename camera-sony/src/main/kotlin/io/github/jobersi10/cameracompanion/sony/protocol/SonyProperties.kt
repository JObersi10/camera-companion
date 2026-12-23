package io.github.jobersi10.cameracompanion.sony.protocol

import io.github.jobersi10.cameracompanion.core.CameraSetting
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.FocusState
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import java.util.Locale

internal object Property {
    const val WHITE_BALANCE = 0x5005
    const val F_NUMBER = 0x5007
    const val FOCUS_MODE = 0x500a
    const val EXPOSURE_MODE = 0x500e
    const val EXPOSURE_COMPENSATION = 0x5010
    const val DRIVE_MODE = 0x5013
    const val SHUTTER_SPEED = 0xd20d
    const val FOCUS_INDICATION = 0xd213
    const val BATTERY_PERCENT = 0xd218
    const val RECORDING_STATE = 0xd21d
    const val ISO = 0xd21e
    const val PHOTOS_LEFT = 0xd249
    const val LIVE_VIEW_URL = 0xd278
    const val TOUCH_FOCUS_AVAILABLE = 0xd284
    const val WIFI_POWER_OFF_AVAILABLE = 0xd296
    const val WIFI_DIRECT_OFF_AVAILABLE = 0xd12b
    const val CARD_LIST_AVAILABLE = 0xd1d4
}

private const val MANUAL_FOCUS = 1L
private const val NO_LIMIT = 0xffffffffL

internal val SettingKind.property
    get() = when (this) {
        SettingKind.ExposureMode -> Property.EXPOSURE_MODE
        SettingKind.ShutterSpeed -> Property.SHUTTER_SPEED
        SettingKind.Aperture -> Property.F_NUMBER
        SettingKind.Iso -> Property.ISO
        SettingKind.ExposureCompensation -> Property.EXPOSURE_COMPENSATION
        SettingKind.WhiteBalance -> Property.WHITE_BALANCE
        SettingKind.FocusMode -> Property.FOCUS_MODE
        SettingKind.DriveMode -> Property.DRIVE_MODE
    }

private fun Map<Int, SonyProperty>.number(code: Int): Long? = this[code]?.number

/** Availability flags carry their answer in the lowest byte. */
internal fun Map<Int, SonyProperty>.isAvailable(code: Int): Boolean? =
    this[code]?.let { it.isEnabled && it.number?.and(0xff) == 1L }

internal fun Map<Int, SonyProperty>.usesAutofocus(): Boolean =
    number(Property.FOCUS_MODE)?.let { it != MANUAL_FOCUS } == true

internal fun Map<Int, SonyProperty>.toStatus() = CameraStatus(
    settings = SettingKind.entries.mapNotNull { kind ->
        val property = this[kind.property] ?: return@mapNotNull null
        val value = property.number ?: return@mapNotNull null
        val label = label(kind, value) ?: return@mapNotNull null
        CameraSetting(
            kind, SettingOption(value, label),
            options = if (!property.isWritable) emptyList() else property.options.mapNotNull { option ->
                label(kind, option)?.let { SettingOption(option, it) }
            },
        )
    },
    batteryPercent = number(Property.BATTERY_PERCENT)?.toInt()?.takeIf { it in 0..100 },
    photosLeft = number(Property.PHOTOS_LEFT)?.takeIf { it in 0 until NO_LIMIT }?.toInt(),
    focus = when (number(Property.FOCUS_INDICATION)?.toInt()) {
        2, 6 -> FocusState.Focused
        3, 7 -> FocusState.Failed
        5 -> FocusState.Searching
        else -> FocusState.Idle
    },
    isRecording = number(Property.RECORDING_STATE) == 1L,
    canTouchFocus = isAvailable(Property.TOUCH_FOCUS_AVAILABLE) == true,
    isCardReady = isAvailable(Property.CARD_LIST_AVAILABLE),
)

/** Returns null for values this app cannot name, which keeps them out of the choices. */
internal fun label(kind: SettingKind, value: Long): String? = when (kind) {
    SettingKind.ExposureMode -> exposureModes[value]
    SettingKind.ShutterSpeed -> shutterSpeed(value)
    SettingKind.Aperture -> value.takeIf { it in 1 until 0xfff0 }?.let { "f/" + trimmed(it / 100.0) }
    SettingKind.Iso -> iso(value)
    SettingKind.ExposureCompensation -> String.format(Locale.US, "%+.1f", value.toShort() / 1000.0).replace("+0.0", "0")
    SettingKind.WhiteBalance -> whiteBalances[value]
    SettingKind.FocusMode -> focusModes[value]
    SettingKind.DriveMode -> driveModes[value]
}

private fun trimmed(number: Double) = String.format(Locale.US, "%.1f", number).removeSuffix(".0")

private fun shutterSpeed(value: Long): String? {
    val numerator = value ushr 16
    val denominator = value and 0xffff
    return when {
        value == 0L -> "Bulb"
        value >= NO_LIMIT || denominator == 0L -> null
        numerator == 1L && denominator > 1 -> "1/$denominator"
        else -> trimmed(numerator.toDouble() / denominator) + "″"
    }
}

private fun iso(value: Long): String? {
    val number = value and 0xffffff
    val variant = value ushr 24
    // Other variants are multi-shot noise reduction modes that only work for JPEG.
    if (variant != 0L && variant != 0x10L) return null
    return if (number == 0xffffffL) "Auto" else number.takeIf { it > 0 }?.toString()
}

private val exposureModes = mapOf(
    1L to "M", 2L to "P", 3L to "A", 4L to "S",
    0x8000L to "Auto", 0x8001L to "Auto+",
    0x8050L to "Movie P", 0x8051L to "Movie A", 0x8052L to "Movie S", 0x8053L to "Movie M",
)

private val focusModes = mapOf(
    MANUAL_FOCUS to "MF", 2L to "AF-S", 0x8004L to "AF-C", 0x8005L to "AF-A", 0x8006L to "DMF",
)

private val whiteBalances = mapOf(
    2L to "Auto", 4L to "Daylight", 0x8011L to "Shade", 0x8010L to "Cloudy", 6L to "Incandescent",
    0x8001L to "Fluorescent warm", 0x8002L to "Fluorescent cool", 0x8003L to "Fluorescent day",
    0x8004L to "Fluorescent daylight", 7L to "Flash", 0x8030L to "Underwater", 0x8012L to "Colour temperature",
    0x8020L to "Custom 1", 0x8021L to "Custom 2", 0x8022L to "Custom 3",
)

private val driveModes = mapOf(
    1L to "Single", 98322L to "Continuous low", 98325L to "Continuous mid", 65538L to "Continuous high",
    98320L to "Continuous high+", 229381L to "Timer 2 s", 229379L to "Timer 5 s", 229380L to "Timer 10 s",
)
