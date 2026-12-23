package io.github.jobersi10.cameracompanion.sony.protocol

import io.github.jobersi10.cameracompanion.core.SettingKind

internal const val MANUAL_FOCUS = 1L
internal const val DIAL_DECIDES = 0L

internal fun settingLabels(kind: SettingKind, value: Long): String? = when (kind) {
    // The upper half repeats the mode's family, such as "movie". The lower half alone names the mode.
    SettingKind.ExposureMode -> exposureModes[value and 0xffff]
    SettingKind.WhiteBalance -> whiteBalances[value]
    SettingKind.FocusMode -> focusModes[value]
    SettingKind.DriveMode -> driveModes[value]
    SettingKind.Metering -> meteringModes[value]
    SettingKind.FocusArea -> focusAreas[value]
    SettingKind.TouchFunction -> touchFunctions[value]
    SettingKind.DynamicRange -> dynamicRanges[value]
    SettingKind.PhotoSize -> photoSizes[value]
    SettingKind.VideoFormat -> videoFormats[value]
    SettingKind.VideoFrameRate -> frameRates[value]
    SettingKind.VideoQuality -> videoQualities[value]
    SettingKind.Flash -> flashModes[value]
    SettingKind.FlickerReduction -> mapOf(1L to "Off", 2L to "On")[value]
    SettingKind.WirelessFlash, SettingKind.RedEyeReduction -> mapOf(0L to "Off", 1L to "On")[value]
    SettingKind.TrackingSensitivity -> value.takeIf { it in 1..5 }?.let {
        when (it) { 1L -> "1 (locked on)"; 3L -> "3 (standard)"; 5L -> "5 (responsive)"; else -> "$it" }
    }
    SettingKind.PhotoFormat -> mapOf(1L to "RAW", 2L to "RAW + JPEG", 3L to "JPEG", 4L to "RAW + HEIF", 5L to "HEIF")[value]
    SettingKind.PhotoQuality -> mapOf(1L to "Extra fine", 2L to "Fine", 3L to "Standard", 4L to "Light")[value]
    SettingKind.RawType -> rawTypes[value]
    SettingKind.PictureProfile -> when (value) {
        0L -> "Off"
        in 1L..11L -> "PP$value"
        in 0x41L..0x44L -> "PP LUT ${value - 0x40}"
        else -> null
    }
    SettingKind.AspectRatio -> mapOf(1L to "3:2", 2L to "16:9", 3L to "4:3", 4L to "1:1")[value]
    SettingKind.LogShooting -> logModes[value]
    SettingKind.ModeControl -> mapOf(DIAL_DECIDES to "Camera’s dial", 1L to "This phone")[value]
    SettingKind.Zoom -> mapOf(
        1L to "Optical only", 2L to "Smart Zoom", 3L to "Clear Image Zoom", 4L to "Digital Zoom",
    )[value]
    SettingKind.LiveViewQuality -> mapOf(3L to "Lowest", 1L to "Low", 2L to "High")[value]
    SettingKind.ShutterSpeed, SettingKind.Aperture, SettingKind.Iso,
    SettingKind.ExposureCompensation, SettingKind.ColorTemperature, SettingKind.CreativeLook,
    SettingKind.Resolution, SettingKind.FieldOfView, SettingKind.Stabilization,
    SettingKind.LookContrast, SettingKind.LookHighlights, SettingKind.LookShadows, SettingKind.LookFade,
    SettingKind.LookSaturation, SettingKind.LookSharpness, SettingKind.LookSharpnessRange, SettingKind.LookClarity -> null
}

private val exposureModes = mapOf(
    1L to "M", 2L to "P", 3L to "A", 4L to "S", 0x8000L to "Auto", 0x8001L to "Auto+",
    0x8011L to "Sports", 0x8012L to "Sunset", 0x8013L to "Night scene", 0x8014L to "Landscape", 0x8015L to "Macro",
    0x8016L to "Hand-held twilight", 0x8017L to "Night portrait", 0x8018L to "Anti motion blur", 7L to "Portrait",
    0x8050L to "Movie P", 0x8051L to "Movie A", 0x8052L to "Movie S", 0x8053L to "Movie M", 0x8054L to "Movie Auto",
    0x8059L to "S&Q P", 0x805aL to "S&Q A", 0x805bL to "S&Q S", 0x805cL to "S&Q M", 0x805dL to "S&Q Auto",
    0x8084L to "S&Q P", 0x8085L to "S&Q A", 0x8086L to "S&Q S", 0x8087L to "S&Q M",
    0x8088L to "Movie", 0x8089L to "Photo", 0x808aL to "Movie or S&Q F",
    0x8092L to "Interval movie F", 0x8093L to "Interval movie P", 0x8094L to "Interval movie A",
    0x8095L to "Interval movie S", 0x8096L to "Interval movie M", 0x8097L to "Interval movie Auto",
    0x8080L to "High frame rate P", 0x8081L to "High frame rate A", 0x8082L to "High frame rate S",
    0x8083L to "High frame rate M", 0x8020L to "Memory recall", 0x8090L to "Movie F", 0x8091L to "S&Q F",
)

private val focusModes = mapOf(
    MANUAL_FOCUS to "MF", 2L to "AF-S", 0x8004L to "AF-C", 0x8005L to "AF-A", 0x8006L to "DMF",
)

private val focusAreas = mapOf(
    1L to "Wide", 2L to "Zone", 3L to "Centre", 0x101L to "Spot S", 0x102L to "Spot M", 0x103L to "Spot L",
    0x104L to "Expanded spot", 0x105L to "Spot", 0x201L to "Tracking: wide", 0x202L to "Tracking: zone",
    0x203L to "Tracking: centre", 0x204L to "Tracking: spot S", 0x205L to "Tracking: spot M",
    0x206L to "Tracking: spot L", 0x207L to "Tracking: expanded spot", 0x208L to "Tracking: spot",
)

private val touchFunctions = mapOf(
    1L to "Off", 2L to "Shutter", 3L to "Focus", 4L to "Tracking", 5L to "Exposure",
    6L to "Shutter, exposure on", 7L to "Shutter, exposure off", 8L to "Focus, exposure on",
    9L to "Focus, exposure off", 10L to "Tracking, exposure on", 11L to "Tracking, exposure off",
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
    295735L to "Bracket 0.3 EV, 3 shots", 296247L to "Bracket 0.3 EV, 5 shots", 296759L to "Bracket 0.3 EV, 7 shots",
    295767L to "Bracket 0.5 EV, 3 shots", 296279L to "Bracket 0.5 EV, 5 shots", 296791L to "Bracket 0.5 EV, 7 shots",
    295799L to "Bracket 0.7 EV, 3 shots",
)

private val meteringModes = mapOf(
    0x8001L to "Multi", 0x8002L to "Centre-weighted", 0x8003L to "Whole picture", 0x8004L to "Spot",
    0x8005L to "Large spot", 0x8006L to "Highlight", 1L to "Average", 2L to "Centre-weighted average",
    3L to "Multi-spot", 4L to "Centre spot",
)

private val dynamicRanges = mapOf(
    1L to "Off", 0x1fL to "DRO auto", 17L to "DRO 1", 18L to "DRO 2", 19L to "DRO 3", 20L to "DRO 4", 21L to "DRO 5",
    32L to "HDR auto", 33L to "HDR 1 EV", 34L to "HDR 2 EV", 35L to "HDR 3 EV", 36L to "HDR 4 EV",
    37L to "HDR 5 EV", 38L to "HDR 6 EV",
)

private val photoSizes = mapOf(1L to "Large", 2L to "Medium", 3L to "Small")

private val rawTypes = mapOf(
    1L to "Compressed", 2L to "Lossless, large", 3L to "Lossless, medium", 4L to "Lossless, small",
    5L to "Uncompressed", 6L to "Lossless", 7L to "Compressed HQ",
)

private val videoFormats = mapOf(
    3L to "AVCHD", 4L to "MP4", 8L to "XAVC S 4K", 9L to "XAVC S HD", 10L to "XAVC HS 8K", 11L to "XAVC HS 4K",
    12L to "XAVC S-L 4K", 13L to "XAVC S-L HD", 14L to "XAVC S-I 4K", 15L to "XAVC S-I HD", 16L to "XAVC I",
    17L to "XAVC L", 18L to "XAVC proxy", 19L to "XAVC HS HD", 20L to "XAVC S-I DCI 4K",
)

private val frameRates = mapOf(
    1L to "120p", 2L to "100p", 3L to "60p", 4L to "50p", 5L to "30p", 6L to "25p", 7L to "24p",
    8L to "23.98p", 9L to "29.97p", 10L to "59.94p", 22L to "24.00p", 23L to "119.88p",
)

private val videoQualities = mapOf(
    0x26L to "600M 4:2:2 10-bit", 0x27L to "500M 4:2:2 10-bit", 0x28L to "400M 4:2:0 10-bit",
    0x29L to "300M 4:2:2 10-bit", 0x2aL to "280M 4:2:2 10-bit", 0x2bL to "250M 4:2:2 10-bit",
    0x2cL to "240M 4:2:2 10-bit", 0x2dL to "222M 4:2:2 10-bit", 0x2eL to "200M 4:2:2 10-bit",
    0x2fL to "200M 4:2:0 10-bit", 0x30L to "200M 4:2:0 8-bit", 0x31L to "185M 4:2:2 10-bit",
    0x32L to "150M 4:2:0 10-bit", 0x33L to "150M 4:2:0 8-bit", 0x34L to "140M 4:2:2 10-bit",
    0x35L to "111M 4:2:2 10-bit", 0x36L to "100M 4:2:2 10-bit", 0x37L to "100M 4:2:0 10-bit",
    0x38L to "100M 4:2:0 8-bit", 0x39L to "93M 4:2:2 10-bit", 0x3aL to "89M 4:2:2 10-bit",
    0x3bL to "75M 4:2:0 10-bit", 0x3cL to "60M 4:2:0 8-bit", 0x3dL to "50M 4:2:2 10-bit",
    0x3eL to "50M 4:2:0 10-bit", 0x3fL to "50M 4:2:0 8-bit", 0x40L to "45M 4:2:0 10-bit",
    0x41L to "30M 4:2:0 10-bit", 0x42L to "25M 4:2:0 8-bit", 0x43L to "16M 4:2:0 8-bit",
    0x44L to "520M 4:2:2 10-bit", 0x45L to "260M 4:2:2 10-bit",
)

private val logModes = mapOf(
    1L to "Off", 0x101L to "SDR", 0x201L to "HDR", 0x301L to "Cine EI", 0x302L to "Cine EI Quick",
    0x501L to "Flexible ISO",
)

private val flashModes = mapOf(
    1L to "Auto", 2L to "Off", 3L to "Fill", 4L to "Red-eye auto", 5L to "Red-eye fill", 6L to "External sync",
    0x8001L to "Slow sync", 0x8003L to "Rear sync", 0x8004L to "Wireless", 0x8021L to "High-speed auto",
    0x8022L to "High-speed fill", 0x8024L to "High-speed wireless", 0x8031L to "Slow sync, red-eye on",
    0x8032L to "Slow sync, red-eye off", 0x8041L to "Slow sync wireless", 0x8042L to "Rear sync wireless",
)
