package io.github.jobersi10.cameracompanion.sony.protocol

import io.github.jobersi10.cameracompanion.core.CameraSetting
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.FocusState
import io.github.jobersi10.cameracompanion.core.Heat
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import io.github.jobersi10.cameracompanion.core.lookNumbers
import java.util.Locale

internal object Property {
    const val WHITE_BALANCE = 0x5005
    const val F_NUMBER = 0x5007
    const val FOCUS_MODE = 0x500a
    const val EXPOSURE_MODE = 0x500e
    const val EXPOSURE_COMPENSATION = 0x5010
    const val DRIVE_MODE = 0x5013
    const val SHUTTER_SPEED = 0xd20d
    const val MODE_CONTROL = 0xd25a
    const val FOCUS_INDICATION = 0xd213
    const val BATTERY_PERCENT = 0xd218
    const val RECORDING_STATE = 0xd21d
    const val HEAT = 0xd251
    const val RECORDING_SECONDS = 0xd261
    const val ISO = 0xd21e
    const val ZOOM_AVAILABLE = 0xd25b
    const val ZOOM_PLACE = 0xd25d
    const val FOCAL_LENGTH = 0xd00b
    const val CHOSEN_LIST_READY = 0xd1d8
    const val CHOSEN_TRANSFER_STATE = 0xd1d9
    const val ZOOM_SCALE = 0xd25c
    val ABOUT_LENS = listOf(FOCAL_LENGTH, 0xd029, 0xd193, 0xd214, ZOOM_AVAILABLE, ZOOM_SCALE, ZOOM_PLACE, 0xd25f, 0xd260, 0xe040, 0xe041)
    const val PHOTOS_LEFT = 0xd249
    const val VIDEO_SECONDS_LEFT = 0xd24a
    const val LIVE_VIEW_URL = 0xd278
    const val TOUCH_FOCUS_AVAILABLE = 0xd284
    const val WIFI_POWER_OFF_AVAILABLE = 0xd296
    const val WIFI_DIRECT_OFF_AVAILABLE = 0xd12b
    const val CARD_LIST_AVAILABLE = 0xd1d4
    const val CARD_UPDATE_TIME = 0xd1d6
    const val LOOK = 0xd03c
    const val CREATIVE_LOOK = 0xd0fa
    const val LOOK_IMPORT_VERSION = 0xd059
    const val MAX_UPLOAD_BYTES = 0xd0c1
}

private const val NO_LIMIT = 0xffffffffL

/** Null for settings that Sony cameras do not have. */
internal val SettingKind.property: Int?
    get() = when (this) {
        SettingKind.ExposureMode -> Property.EXPOSURE_MODE
        SettingKind.ShutterSpeed -> Property.SHUTTER_SPEED
        SettingKind.Aperture -> Property.F_NUMBER
        SettingKind.Iso -> Property.ISO
        SettingKind.ExposureCompensation -> Property.EXPOSURE_COMPENSATION
        SettingKind.WhiteBalance -> Property.WHITE_BALANCE
        SettingKind.FocusMode -> Property.FOCUS_MODE
        SettingKind.DriveMode -> Property.DRIVE_MODE
        SettingKind.ModeControl -> Property.MODE_CONTROL
        SettingKind.Metering -> 0x500b
        SettingKind.PictureProfile -> 0xd23f
        SettingKind.CreativeLook -> Property.CREATIVE_LOOK
        SettingKind.LookContrast -> 0xd0fb
        SettingKind.LookHighlights -> 0xd0fc
        SettingKind.LookShadows -> 0xd0fd
        SettingKind.LookFade -> 0xd0fe
        SettingKind.LookSaturation -> 0xd0ff
        SettingKind.LookSharpness -> 0xd100
        SettingKind.LookSharpnessRange -> 0xd101
        SettingKind.LookClarity -> 0xd102
        SettingKind.FlickerReduction -> 0xd133
        SettingKind.FocusArea -> 0xd22c
        SettingKind.TouchFunction -> 0xd283
        SettingKind.TrackingSensitivity -> 0xd255
        SettingKind.ColorTemperature -> 0xd20f
        SettingKind.DynamicRange -> 0xd201
        SettingKind.PhotoFormat -> 0xd253
        SettingKind.PhotoQuality -> 0xd252
        SettingKind.RawType -> 0xd288
        SettingKind.PhotoSize -> 0xd203
        SettingKind.AspectRatio -> 0xd211
        SettingKind.VideoFormat -> 0xd241
        SettingKind.VideoFrameRate -> 0xd286
        SettingKind.VideoQuality -> 0xd242
        SettingKind.LogShooting -> 0xe000
        SettingKind.Flash -> 0x500c
        SettingKind.WirelessFlash -> 0xd262
        SettingKind.RedEyeReduction -> 0xd263
        SettingKind.Zoom -> 0xd25f
        // Listed by libgphoto2. Sony's own phone app does not use it, so not every camera may offer it.
        SettingKind.Stabilization -> 0xd0d9
        SettingKind.LiveViewQuality -> 0xd26a
        else -> null
    }

private fun Map<Int, SonyProperty>.number(code: Int): Long? = this[code]?.number

/** Availability flags carry their answer in the lowest byte. */
internal fun Map<Int, SonyProperty>.isAvailable(code: Int): Boolean? =
    this[code]?.let { it.isEnabled && it.number?.and(0xff) == 1L }

internal fun Map<Int, SonyProperty>.usesAutofocus(): Boolean =
    number(Property.FOCUS_MODE)?.let { it != MANUAL_FOCUS } == true

/** [lookNames] are what the camera itself calls its creative looks. */
internal fun Map<Int, SonyProperty>.toStatus(lookNames: Map<Long, String> = emptyMap()) = CameraStatus(
    settings = SettingKind.entries.mapNotNull { kind ->
        val property = this[kind.property] ?: return@mapNotNull null
        val value = property.number ?: return@mapNotNull null
        fun label(value: Long) = if (kind == SettingKind.CreativeLook) lookNames[value] ?: "Look $value" else label(kind, value)
        val label = label(value) ?: return@mapNotNull null
        CameraSetting(
            kind, settingOption(kind, value, label),
            options = if (!property.isWritable) emptyList() else property.options.mapNotNull { option ->
                label(option)?.let { settingOption(kind, option, it) }
            },
        )
    },
    batteryPercent = number(Property.BATTERY_PERCENT)?.toInt()?.takeIf { it in 0..100 },
    photosLeft = number(Property.PHOTOS_LEFT)?.takeIf { it in 0 until NO_LIMIT }?.toInt(),
    videoSecondsLeft = number(Property.VIDEO_SECONDS_LEFT)?.takeIf { it in 0 until NO_LIMIT }?.toInt(),
    focus = when (number(Property.FOCUS_INDICATION)?.toInt()) {
        2, 6 -> FocusState.Focused
        3, 7 -> FocusState.Failed
        5 -> FocusState.Searching
        else -> FocusState.Idle
    },
    heat = number(Property.HEAT)?.let { Heat.entries.getOrNull((it and 0xff).toInt()) },
    isRecording = number(Property.RECORDING_STATE) == 1L,
    recordingSeconds = number(Property.RECORDING_SECONDS)?.takeIf { number(Property.RECORDING_STATE) == 1L && it in 0 until NO_LIMIT }?.toInt(),
    canTouchFocus = isAvailable(Property.TOUCH_FOCUS_AVAILABLE) == true,
    isCardReady = isAvailable(Property.CARD_LIST_AVAILABLE),
    zoom = if (isAvailable(Property.ZOOM_AVAILABLE) == true) number(Property.ZOOM_PLACE)?.let(::zoomPlace) else null,
    // In thousandths of a millimetre. Small numbers are percent, which some lenses are set to.
    focalLength = number(Property.FOCAL_LENGTH)?.takeIf { it in 3_000..2_000_000 }?.let { it / 1000f },
    zoomScale = number(Property.ZOOM_SCALE)?.takeIf { it in 1_000..64_000 }?.let { it / 1000f },
    hasChosenPhotos = number(Property.CHOSEN_LIST_READY) == 1L,
)

/**
 * The zoom consists of parts, first the lens and then what the camera adds to it. The number holds how many
 * there are, which one it is in, and how far it got there in percent.
 */
internal fun zoomPlace(value: Long): Float? {
    val parts = (value ushr 24 and 0xff).toInt()
    val part = (value ushr 16 and 0xff).toInt()
    val percent = (value and 0xffff).toInt()
    return if (parts == 0 || percent > 100) null else ((part + percent / 100f) / parts).coerceIn(0f, 1f)
}

/** Returns null for values this app cannot name, which keeps them out of the choices. */
internal fun label(kind: SettingKind, value: Long): String? = when (kind) {
    SettingKind.ShutterSpeed -> shutterSpeed(value)
    SettingKind.Aperture -> value.takeIf { it in 1 until 0xfff0 }?.let { "f/" + trimmed(it / 100.0) }
    SettingKind.Iso -> iso(value)
    SettingKind.ExposureCompensation -> String.format(Locale.US, "%+.1f", value.toShort() / 1000.0).replace("+0.0", "0")
    SettingKind.ColorTemperature -> value.takeIf { it in 1000..20_000 }?.let { "$it K" }
    in lookNumbers -> value.toByte().toInt().let { if (it > 0) "+$it" else "$it" }
    else -> settingLabels(kind, value)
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
