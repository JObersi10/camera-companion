package io.github.jobersi10.cameracompanion.sony.protocol

import io.github.jobersi10.cameracompanion.core.SetupResult
import io.github.jobersi10.cameracompanion.core.WifiBand
import io.github.jobersi10.cameracompanion.core.WifiBands
import java.time.ZonedDateTime

/** Date, time and time zone in the camera's order. The offset leaves out daylight saving, which has a flag of its own. */
internal fun clockMessage(now: ZonedDateTime): ByteArray {
    val rules = now.zone.rules
    val offsetMinutes = rules.getStandardOffset(now.toInstant()).totalSeconds / 60
    return byteArrayOf(
        12, 0, 0,
        (now.year shr 8).toByte(), now.year.toByte(), now.monthValue.toByte(), now.dayOfMonth.toByte(),
        now.hour.toByte(), now.minute.toByte(), now.second.toByte(),
        if (rules.isDaylightSavings(now.toInstant())) 1 else 0,
        (offsetMinutes / 60).toByte(), kotlin.math.abs(offsetMinutes % 60).toByte(),
    )
}

/** Answers to settings share one channel, so the second and third byte say which setting is meant. */
internal fun isAnswerTo(setting: Int, answer: ByteArray) =
    answer.size >= 4 && answer[1].toInt() == 0 && answer[2].toInt() == setting
internal const val CLOCK_SETTING = 4
internal const val BAND_SETTING = 16

internal fun parseSettingAnswer(answer: ByteArray) = if (answer[3].toInt() == 1) SetupResult.Done else SetupResult.Refused

/** A length of two bytes, two empty bytes, and the content. The length counts everything after itself. */
internal fun networkField(content: ByteArray): ByteArray {
    val size = content.size + 2
    return byteArrayOf((size shr 8).toByte(), size.toByte(), 0, 0) + content
}

internal fun parseNetworkAnswer(answer: ByteArray): SetupResult {
    val result = answer.getOrNull(3)?.toInt() ?: return SetupResult.Refused
    // Outcome 2 lists the wrong fields as bits, outcome 3 gives a single reason.
    val detail = answer.drop(4).take(4).fold(0) { sum, byte -> (sum shl 8) or (byte.toInt() and 0xff) }
    return when {
        result == 0 -> SetupResult.Done
        result == 2 && detail and 2 != 0 -> SetupResult.WrongPassword
        result != 3 -> SetupResult.Refused
        detail == 2 || detail == 3 -> SetupResult.NetworkNotFound
        detail == 4 -> SetupResult.NetworkListFull
        detail in listOf(6, 7, 8, 9, 10) -> SetupResult.WrongPassword
        else -> SetupResult.Refused
    }
}

internal fun bandMessage(band: WifiBand) = byteArrayOf(3, 0, 0, if (band == WifiBand.Ghz5) 1 else 0)

internal fun parseBands(value: ByteArray): WifiBands? {
    if (value.size < 5 || value[1].toInt() != 0 || value[2].toInt() != 0) return null
    val current = when (value[3].toInt()) {
        1 -> WifiBand.Ghz24
        2 -> WifiBand.Ghz5
        else -> null
    }
    val choices = value[4].toInt()
    return WifiBands(current, setOfNotNull(WifiBand.Ghz24.takeIf { choices and 1 != 0 }, WifiBand.Ghz5.takeIf { choices and 2 != 0 }))
}
