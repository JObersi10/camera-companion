package io.github.jobersi10.cameracompanion.core

enum class SettingKind {
    ExposureMode, ShutterSpeed, Aperture, Iso, ExposureCompensation, WhiteBalance, FocusMode, DriveMode
}

data class SettingOption(val value: Long, val label: String)

/** [options] is empty when the camera does not allow a change right now. */
data class CameraSetting(val kind: SettingKind, val current: SettingOption, val options: List<SettingOption>)

enum class FocusState { Idle, Searching, Focused, Failed }

data class CameraStatus(
    val settings: List<CameraSetting> = emptyList(),
    val batteryPercent: Int? = null,
    val photosLeft: Int? = null,
    val focus: FocusState = FocusState.Idle,
    val isRecording: Boolean = false,
    val canTouchFocus: Boolean = false,
    /** Null when the camera does not say. */
    val isCardReady: Boolean? = null,
)
