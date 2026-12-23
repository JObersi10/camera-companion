package io.github.jobersi10.cameracompanion.ui

import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.OptionSymbol
import io.github.jobersi10.cameracompanion.core.SettingGroup
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption

/** What probably keeps a setting locked. The camera does not say, so this is a guess from its other settings. */
fun likelyLockReason(kind: SettingKind, status: CameraStatus): Int {
    fun current(other: SettingKind) = status.settings.firstOrNull { it.kind == other }?.current
    val mode = current(SettingKind.ExposureMode)
    val isMovie = mode?.symbol in listOf(OptionSymbol.Movie, OptionSymbol.SlowMotion, OptionSymbol.Interval)
    val focus = current(SettingKind.FocusMode)?.label.orEmpty()
    if (protuneToTurnOn(kind, status) != null) return R.string.lock_protune
    return when {
        status.isRecording -> R.string.lock_recording
        kind == SettingKind.ExposureMode -> R.string.lock_dial
        kind.group == SettingGroup.Video && mode != null && !isMovie -> R.string.lock_not_movie
        kind == SettingKind.Aperture && mode?.short in listOf("A", "M") -> R.string.lock_lens
        kind in listOf(SettingKind.ShutterSpeed, SettingKind.Aperture, SettingKind.Iso) -> R.string.lock_automatic
        kind == SettingKind.ExposureCompensation -> R.string.lock_manual_exposure
        kind == SettingKind.ColorTemperature -> R.string.lock_white_balance
        kind.group == SettingGroup.Focus && focus.startsWith("MF") -> R.string.lock_manual_focus
        kind == SettingKind.FocusMode -> R.string.lock_lens
        kind.group == SettingGroup.Look -> R.string.lock_look
        kind.group == SettingGroup.Flash -> R.string.lock_flash
        kind.group == SettingGroup.Photo && isMovie -> R.string.lock_movie
        kind == SettingKind.WhiteBalance || kind == SettingKind.DynamicRange -> R.string.lock_look
        kind == SettingKind.PhotoQuality || kind == SettingKind.RawType || kind == SettingKind.PhotoSize -> R.string.lock_format
        else -> R.string.lock_mode
    }
}

private val protuneKinds = setOf(
    SettingKind.ShutterSpeed, SettingKind.Iso, SettingKind.IsoMinimum, SettingKind.ExposureCompensation, SettingKind.WhiteBalance,
    SettingKind.PictureProfile, SettingKind.Sharpness, SettingKind.RawAudio,
)

/** The choice that unlocks [kind] on a GoPro, or null when something else keeps it locked. */
fun protuneToTurnOn(kind: SettingKind, status: CameraStatus): SettingOption? {
    val protune = status.settings.firstOrNull { it.kind == SettingKind.Protune } ?: return null
    return if (kind in protuneKinds && protune.current.value == 0L) protune.options.firstOrNull { it.value == 1L } else null
}
