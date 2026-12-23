package io.github.jobersi10.cameracompanion.sony.protocol

import io.github.jobersi10.cameracompanion.core.OptionSymbol
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption

/** Adds a picture and a few letters to the options whose names are too long for a button. */
internal fun settingOption(kind: SettingKind, value: Long, label: String): SettingOption {
    val (symbol, short) = when (kind) {
        SettingKind.DriveMode -> driveSymbol(label)
        SettingKind.WhiteBalance -> whiteBalanceSymbols[value]
        SettingKind.ExposureMode -> modeSymbol(label)
        else -> null
    } ?: return SettingOption(value, label)
    return SettingOption(value, label, short, symbol)
}

private fun driveSymbol(label: String): Pair<OptionSymbol, String>? {
    val bracket = Regex("""Bracket ([0-9.]+) EV, (\d) shots""").matchEntire(label)?.groupValues
    return when {
        label == "Single" -> OptionSymbol.Single to "Single"
        label.startsWith("Continuous ") -> OptionSymbol.Burst to when (label.substringAfter(' ')) {
            "low" -> "Lo"
            "mid" -> "Mid"
            "high" -> "Hi"
            else -> "Hi+"
        }
        label.startsWith("Timer ") -> OptionSymbol.Timer to label.substringAfter(' ')
        bracket != null -> OptionSymbol.Bracket to "${bracket[2]}×${bracket[1]}"
        else -> null
    }
}

private val movieFamilies = listOf(
    "Interval movie" to OptionSymbol.Interval, "High frame rate" to OptionSymbol.SlowMotion,
    "S&Q" to OptionSymbol.SlowMotion, "Movie" to OptionSymbol.Movie,
)

/** M, A, S, P and Auto are already short and known by heart. */
private fun modeSymbol(label: String): Pair<OptionSymbol, String>? {
    if (label.length <= 5 && label != "Movie" && !label.startsWith("S&Q") && label != "Macro") return null
    for ((family, symbol) in movieFamilies) {
        if (label == family) return symbol to family
        if (label.startsWith("$family ") && !label.contains(" or ")) return symbol to label.removePrefix("$family ")
    }
    return OptionSymbol.Scene to label.substringBefore(' ')
}

private val whiteBalanceSymbols = mapOf(
    2L to (OptionSymbol.AutoWhite to "Auto"), 4L to (OptionSymbol.Daylight to "Sun"),
    0x8011L to (OptionSymbol.Shade to "Shade"), 0x8010L to (OptionSymbol.Cloudy to "Cloudy"),
    6L to (OptionSymbol.Bulb to "Bulb"), 0x8001L to (OptionSymbol.Fluorescent to "Warm"),
    0x8002L to (OptionSymbol.Fluorescent to "Cool"), 0x8003L to (OptionSymbol.Fluorescent to "Day"),
    0x8004L to (OptionSymbol.Fluorescent to "Bright"), 7L to (OptionSymbol.Flash to "Flash"),
    0x8030L to (OptionSymbol.Underwater to "Water"), 0x8012L to (OptionSymbol.Kelvin to "Kelvin"),
    0x8020L to (OptionSymbol.Custom to "1"), 0x8021L to (OptionSymbol.Custom to "2"), 0x8022L to (OptionSymbol.Custom to "3"),
)
