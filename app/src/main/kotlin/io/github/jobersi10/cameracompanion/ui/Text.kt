package io.github.jobersi10.cameracompanion.ui

import android.content.res.Resources
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.CameraFailure
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.core.ConnectionStep
import io.github.jobersi10.cameracompanion.core.OptionSymbol
import io.github.jobersi10.cameracompanion.core.SettingGroup
import io.github.jobersi10.cameracompanion.core.SettingKind

fun ConnectionState.describe(resources: Resources): String = when (this) {
    ConnectionState.Disconnected -> resources.getString(R.string.failed_title)
    is ConnectionState.Connecting -> resources.getString(step.text)
    is ConnectionState.Connected -> resources.getString(R.string.connected)
    is ConnectionState.Reconnecting -> resources.getString(R.string.reconnecting)
    is ConnectionState.Failed -> resources.getString(failure.text)
}

@get:StringRes
private val ConnectionStep.text
    get() = when (this) {
        ConnectionStep.FindingCamera -> R.string.step_finding
        ConnectionStep.Pairing -> R.string.step_pairing
        ConnectionStep.StartingWifi -> R.string.step_starting_wifi
        ConnectionStep.JoiningWifi -> R.string.step_joining_wifi
        ConnectionStep.OpeningSession -> R.string.step_opening
    }

@get:StringRes
val CameraFailure.text
    get() = when (this) {
        CameraFailure.MissingPermission -> R.string.failure_permission
        CameraFailure.BluetoothOff -> R.string.failure_bluetooth_off
        CameraFailure.WifiOff -> R.string.failure_wifi_off
        CameraFailure.CameraNotFound -> R.string.failure_not_found
        CameraFailure.PairingRejected -> R.string.failure_pairing
        CameraFailure.NoMemoryCard -> R.string.failure_no_card
        CameraFailure.WifiStartFailed -> R.string.failure_wifi_start
        CameraFailure.WifiJoinRejected -> R.string.failure_wifi_join
        CameraFailure.CameraRefused -> R.string.failure_refused
        CameraFailure.ConnectionLost -> R.string.failure_lost
        CameraFailure.Unsupported -> R.string.failure_unsupported
    }

@get:StringRes
val SettingKind.title
    get() = when (this) {
        SettingKind.ExposureMode -> R.string.setting_mode
        SettingKind.SubMode -> R.string.setting_sub_mode
        SettingKind.Protune -> R.string.setting_protune
        SettingKind.IsoMinimum -> R.string.setting_iso_minimum
        SettingKind.Sharpness -> R.string.look_sharpness
        SettingKind.RawAudio -> R.string.setting_raw_audio
        SettingKind.PhotoTimer -> R.string.setting_photo_timer
        SettingKind.Interval -> R.string.setting_interval
        SettingKind.ClipLength -> R.string.setting_clip_length
        SettingKind.LowLight -> R.string.setting_low_light
        SettingKind.Compression -> R.string.setting_compression
        SettingKind.WindReduction -> R.string.setting_wind
        SettingKind.LocationInVideos -> R.string.setting_location_videos
        SettingKind.Beeps -> R.string.setting_beeps
        SettingKind.StatusLights -> R.string.setting_lights
        SettingKind.VoiceControl -> R.string.setting_voice
        SettingKind.ScreenBrightness -> R.string.setting_brightness
        SettingKind.AutoOff -> R.string.setting_auto_off
        SettingKind.ShutterSpeed -> R.string.setting_shutter
        SettingKind.Aperture -> R.string.setting_aperture
        SettingKind.Iso -> R.string.setting_iso
        SettingKind.ExposureCompensation -> R.string.setting_compensation
        SettingKind.WhiteBalance -> R.string.setting_white_balance
        SettingKind.FocusMode -> R.string.setting_focus
        SettingKind.DriveMode -> R.string.setting_drive
        SettingKind.Metering -> R.string.setting_metering
        SettingKind.FlickerReduction -> R.string.setting_flicker
        SettingKind.FocusArea -> R.string.setting_focus_area
        SettingKind.TouchFunction -> R.string.setting_touch
        SettingKind.TrackingSensitivity -> R.string.setting_tracking
        SettingKind.ColorTemperature -> R.string.setting_kelvin
        SettingKind.DynamicRange -> R.string.setting_dro
        SettingKind.PictureProfile -> R.string.setting_picture_profile
        SettingKind.CreativeLook -> R.string.setting_creative_look
        SettingKind.LookContrast -> R.string.look_contrast
        SettingKind.LookHighlights -> R.string.look_highlights
        SettingKind.LookShadows -> R.string.look_shadows
        SettingKind.LookFade -> R.string.look_fade
        SettingKind.LookSaturation -> R.string.look_saturation
        SettingKind.LookSharpness -> R.string.look_sharpness
        SettingKind.LookSharpnessRange -> R.string.look_sharpness_range
        SettingKind.LookClarity -> R.string.look_clarity
        SettingKind.PhotoFormat -> R.string.setting_photo_format
        SettingKind.PhotoQuality -> R.string.setting_photo_quality
        SettingKind.RawType -> R.string.setting_raw_type
        SettingKind.PhotoSize -> R.string.setting_photo_size
        SettingKind.AspectRatio -> R.string.setting_aspect
        SettingKind.Resolution -> R.string.setting_resolution
        SettingKind.FieldOfView -> R.string.setting_view
        SettingKind.Stabilization -> R.string.setting_stabilization
        SettingKind.VideoFormat -> R.string.setting_video_format
        SettingKind.VideoFrameRate -> R.string.setting_frame_rate
        SettingKind.VideoQuality -> R.string.setting_video_quality
        SettingKind.LogShooting -> R.string.setting_log
        SettingKind.Flash -> R.string.setting_flash
        SettingKind.WirelessFlash -> R.string.setting_wireless_flash
        SettingKind.RedEyeReduction -> R.string.setting_red_eye
        SettingKind.ModeControl -> R.string.setting_mode_control
        SettingKind.Zoom -> R.string.setting_zoom
        SettingKind.LiveViewQuality -> R.string.setting_live_quality
    }

@get:StringRes
val SettingGroup.title
    get() = when (this) {
        SettingGroup.Exposure -> R.string.group_exposure
        SettingGroup.Focus -> R.string.group_focus
        SettingGroup.Look -> R.string.group_look
        SettingGroup.Photo -> R.string.group_photo
        SettingGroup.Video -> R.string.group_video
        SettingGroup.Flash -> R.string.group_flash
        SettingGroup.Remote -> R.string.group_remote
        SettingGroup.Protune -> R.string.setting_protune
        SettingGroup.Device -> R.string.group_device
    }

/** Null for settings that only appear in the full list. */
@get:DrawableRes
val SettingKind.icon
    get() = when (this) {
        SettingKind.ExposureMode -> R.drawable.ic_mode
        SettingKind.ShutterSpeed -> R.drawable.ic_shutter_speed
        SettingKind.Aperture -> R.drawable.ic_aperture
        SettingKind.Iso -> R.drawable.ic_iso
        SettingKind.ExposureCompensation -> R.drawable.ic_exposure
        SettingKind.WhiteBalance -> R.drawable.ic_white_balance
        SettingKind.FocusMode -> R.drawable.ic_focus
        SettingKind.DriveMode -> R.drawable.ic_drive
        SettingKind.Resolution, SettingKind.VideoFrameRate -> R.drawable.ic_video
        SettingKind.FieldOfView -> R.drawable.ic_focus
        SettingKind.Stabilization -> R.drawable.ic_gimbal
        SettingKind.PhotoFormat -> R.drawable.ic_library
        SettingKind.Protune -> R.drawable.ic_custom
        SettingKind.Interval -> R.drawable.ic_interval
        SettingKind.PhotoTimer -> R.drawable.ic_timer
        else -> null
    }

@get:DrawableRes
val OptionSymbol.icon
    get() = when (this) {
        OptionSymbol.Single -> R.drawable.ic_single
        OptionSymbol.Burst -> R.drawable.ic_burst
        OptionSymbol.Timer -> R.drawable.ic_timer
        OptionSymbol.Bracket -> R.drawable.ic_bracket
        OptionSymbol.AutoWhite -> R.drawable.ic_white_auto
        OptionSymbol.Daylight -> R.drawable.ic_white_balance
        OptionSymbol.Shade -> R.drawable.ic_shade
        OptionSymbol.Cloudy -> R.drawable.ic_cloudy
        OptionSymbol.Bulb -> R.drawable.ic_bulb
        OptionSymbol.Fluorescent -> R.drawable.ic_fluorescent
        OptionSymbol.Flash -> R.drawable.ic_flash
        OptionSymbol.Underwater -> R.drawable.ic_underwater
        OptionSymbol.Kelvin -> R.drawable.ic_kelvin
        OptionSymbol.Custom -> R.drawable.ic_custom
        OptionSymbol.Movie -> R.drawable.ic_video
        OptionSymbol.SlowMotion -> R.drawable.ic_slow_motion
        OptionSymbol.Interval -> R.drawable.ic_interval
        OptionSymbol.Scene -> R.drawable.ic_scene
    }

@get:DrawableRes
val SettingGroup.icon
    get() = when (this) {
        SettingGroup.Exposure -> R.drawable.ic_exposure
        SettingGroup.Focus -> R.drawable.ic_focus
        SettingGroup.Look -> R.drawable.ic_look
        SettingGroup.Photo -> R.drawable.ic_camera
        SettingGroup.Video -> R.drawable.ic_video
        SettingGroup.Flash -> R.drawable.ic_flash
        SettingGroup.Remote -> R.drawable.ic_mode
        SettingGroup.Protune -> R.drawable.ic_custom
        SettingGroup.Device -> R.drawable.ic_accessories
    }
