package io.github.jobersi10.cameracompanion.gopro

import io.github.jobersi10.cameracompanion.core.CameraSetting
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.Heat
import io.github.jobersi10.cameracompanion.core.OptionSymbol
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import java.io.IOException
import org.json.JSONException
import org.json.JSONObject

/** What the camera answers when asked for its state: numbered facts, and numbered settings. */
class GoProState(private val facts: Map<Int, Long>, val settings: Map<Int, Long>) {
    fun fact(id: Int): Long? = facts[id]

    val isBusy get() = facts[8] == 1L || facts[10] == 1L
    val isEncoding get() = facts[10] == 1L
    val hasCardProblem get() = facts[33].let { it != null && it != 0L }

    /** Changes when something was added to or removed from the card. */
    val cardCount get() = (facts[38] ?: 0) to (facts[39] ?: 0)

    /** The numbers of these facts have been the same since HERO5. */
    fun toStatus(settings: List<CameraSetting>, isRecording: Boolean): CameraStatus = CameraStatus(
        settings = settings,
        // On a cable without a battery, the camera would report it as empty.
        batteryPercent = facts[70]?.toInt()?.takeIf { it in 0..100 && facts[1] != 0L },
        photosLeft = facts[34]?.toInt()?.takeIf { it >= 0 },
        videoSecondsLeft = facts[35]?.toInt()?.takeIf { it >= 0 },
        heat = facts[6]?.let { if (it == 0L) Heat.Fine else Heat.TooHot },
        isRecording = isRecording,
        recordingSeconds = facts[13]?.toInt()?.takeIf { isRecording },
        isCardReady = facts[33]?.let { it == 0L },
        quickKinds = quickKinds(settings),
    )

    /** Without Protune the camera decides exposure itself, so there is no point in keeping that at hand. */
    private fun quickKinds(settings: List<CameraSetting>): Set<SettingKind> {
        val protune = settings.firstOrNull { it.kind == SettingKind.Protune }
        val isAutomatic = protune != null && protune.current.value == 0L
        val hasInterval = settings.any { it.kind == SettingKind.Interval }
        return setOfNotNull(
            SettingKind.ExposureMode, SettingKind.Resolution, SettingKind.VideoFrameRate, SettingKind.FieldOfView.takeUnless { hasInterval },
            SettingKind.Interval, SettingKind.PhotoFormat, SettingKind.DriveMode, SettingKind.Protune,
        ) + when {
            isAutomatic -> setOf(SettingKind.Stabilization, SettingKind.PhotoTimer)
            protune != null -> setOf(SettingKind.ShutterSpeed, SettingKind.Iso, SettingKind.ExposureCompensation)
            else -> setOf(SettingKind.Stabilization, SettingKind.ShutterSpeed, SettingKind.Iso, SettingKind.ExposureCompensation)
        }
    }
}

fun parseGoProState(json: String): GoProState = try {
    val root = JSONObject(json)
    fun numbers(name: String): Map<Int, Long> {
        val part = root.getJSONObject(name)
        // Some facts are texts, such as the network's name. They are not needed, and one is private.
        return part.keys().asSequence().mapNotNull { key -> (part.get(key) as? Number)?.let { key.toInt() to it.toLong() } }.toMap()
    }
    GoProState(numbers("status"), numbers("settings"))
} catch (error: JSONException) {
    throw IOException("Unreadable camera state", error)
} catch (error: NumberFormatException) {
    throw IOException("Unreadable camera state", error)
}

/** A setting by GoPro's number, and what its values are called. */
class GoProSetting(val id: Int, val kind: SettingKind, val labels: Map<Long, String>) {
    /** Null when the camera does not report it, or something this app cannot name. */
    fun toCameraSetting(state: GoProState, accepted: List<Long>): CameraSetting? {
        val value = state.settings[id] ?: return null
        val label = labels[value] ?: return null
        return CameraSetting(kind, SettingOption(value, label), accepted.mapNotNull { option -> labels[option]?.let { SettingOption(option, it) } })
    }
}

private val videoSettings = listOf(
    GoProSetting(2, SettingKind.Resolution, mapOf(
        1L to "4K", 4L to "2.7K", 6L to "2.7K 4:3", 7L to "1440", 9L to "1080", 12L to "720", 18L to "4K 4:3", 21L to "5.6K",
        24L to "5K", 25L to "5K 4:3", 26L to "5.3K 8:7", 27L to "5.3K 4:3", 28L to "4K 8:7", 31L to "8K", 35L to "5.3K 21:9",
        36L to "4K 21:9", 37L to "4K 1:1", 38L to "900", 100L to "5.3K", 107L to "5.3K 8:7", 108L to "4K 8:7", 109L to "4K 9:16",
        110L to "1080 9:16", 111L to "2.7K 4:3", 112L to "4K 4:3", 113L to "5.3K 4:3",
    )),
    frameRate(234), frameRate(3),
    GoProSetting(121, SettingKind.FieldOfView, mapOf(
        0L to "Wide", 2L to "Narrow", 3L to "SuperView", 4L to "Linear", 7L to "Max SuperView", 8L to "Linear + level",
        9L to "HyperView", 10L to "Linear + lock", 11L to "Max HyperView", 12L to "Ultra SuperView", 13L to "Ultra Wide",
        14L to "Ultra Linear", 104L to "Ultra HyperView",
    )),
    GoProSetting(135, SettingKind.Stabilization, mapOf(
        0L to "Off", 1L to "Low", 2L to "High", 3L to "Boost", 4L to "Auto Boost", 100L to "Standard",
    )),
    GoProSetting(184, SettingKind.PictureProfile, mapOf(0L to "Standard", 1L to "HDR", 2L to "Log", 101L to "HLG HDR")),
    GoProSetting(134, SettingKind.FlickerReduction, mapOf(0L to "NTSC", 1L to "PAL", 2L to "60 Hz", 3L to "50 Hz")),
)

/** Newer models have a second number for this, which replaces the first. */
private fun frameRate(id: Int) = GoProSetting(id, SettingKind.VideoFrameRate, mapOf(
    0L to "240p", 1L to "120p", 2L to "100p", 3L to "90p", 5L to "60p", 6L to "50p", 8L to "30p", 9L to "25p", 10L to "24p",
    13L to "200p", 15L to "400p", 16L to "360p", 17L to "300p",
))

private val photoSettings = listOf(
    GoProSetting(122, SettingKind.FieldOfView, mapOf(
        0L to "Wide 12 MP", 10L to "Linear 12 MP", 15L to "Wide 9 MP", 19L to "Narrow", 27L to "Wide 23 MP", 28L to "Linear 23 MP",
        31L to "Wide 27 MP", 32L to "Linear 27 MP", 37L to "Linear 9 MP", 38L to "Linear 13 MP", 39L to "Wide 13 MP",
        40L to "Ultra Wide 13 MP", 41L to "Ultra Wide 12 MP", 44L to "Ultra Linear 13 MP", 100L to "Max SuperView", 101L to "Wide", 102L to "Linear",
    )),
    GoProSetting(125, SettingKind.PhotoFormat, mapOf(0L to "Standard", 1L to "RAW", 2L to "HDR", 3L to "SuperPhoto")),
)

enum class GoProMode(val option: SettingOption) {
    Video(SettingOption(0, "Video", symbol = OptionSymbol.Movie)),
    Photo(SettingOption(1, "Photo", symbol = OptionSymbol.Single)),
    Series(SettingOption(2, "Time lapse", "Lapse", OptionSymbol.Interval)),
}

/** The settings of HERO9 and newer that belong to a mode. */
internal fun GoProMode?.modernSettings() = when (this) {
    GoProMode.Video -> videoSettings
    GoProMode.Photo -> photoSettings
    else -> emptyList()
}

/** Every setting this app can name, for asking what they accept. */
val goProSettingIds = (videoSettings + photoSettings).map { it.id }
