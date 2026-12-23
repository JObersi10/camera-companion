package io.github.jobersi10.cameracompanion.ui

import android.content.res.Resources
import androidx.annotation.StringRes
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.CameraFailure
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.core.ConnectionStep
import io.github.jobersi10.cameracompanion.core.SettingKind

fun ConnectionState.describe(resources: Resources): String = when (this) {
    ConnectionState.Disconnected -> resources.getString(R.string.failed_title)
    is ConnectionState.Connecting -> resources.getString(step.text)
    is ConnectionState.Connected -> resources.getString(R.string.connected)
    is ConnectionState.Reconnecting -> resources.getString(R.string.reconnecting, attempt, maxAttempts)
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
        SettingKind.ShutterSpeed -> R.string.setting_shutter
        SettingKind.Aperture -> R.string.setting_aperture
        SettingKind.Iso -> R.string.setting_iso
        SettingKind.ExposureCompensation -> R.string.setting_compensation
        SettingKind.WhiteBalance -> R.string.setting_white_balance
        SettingKind.FocusMode -> R.string.setting_focus
        SettingKind.DriveMode -> R.string.setting_drive
    }
