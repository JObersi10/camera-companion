package io.github.jobersi10.cameracompanion.core

enum class SettingGroup { Exposure, Focus, Look, Photo, Video, Flash, Remote }

/** The parts of a creative look that are numbers. */
val lookNumbers = listOf(
    SettingKind.LookContrast, SettingKind.LookHighlights, SettingKind.LookShadows, SettingKind.LookFade,
    SettingKind.LookSaturation, SettingKind.LookSharpness, SettingKind.LookSharpnessRange, SettingKind.LookClarity,
)

/** [isQuick] marks what photographers change between shots, and [isActionCamera] what only those cameras have. */
enum class SettingKind(val group: SettingGroup, val isQuick: Boolean = false, val isActionCamera: Boolean = false) {
    ExposureMode(SettingGroup.Exposure, isQuick = true),
    ShutterSpeed(SettingGroup.Exposure, isQuick = true),
    Aperture(SettingGroup.Exposure, isQuick = true),
    Iso(SettingGroup.Exposure, isQuick = true),
    ExposureCompensation(SettingGroup.Exposure, isQuick = true),
    WhiteBalance(SettingGroup.Photo, isQuick = true),
    FocusMode(SettingGroup.Focus, isQuick = true),
    DriveMode(SettingGroup.Photo, isQuick = true),
    Metering(SettingGroup.Exposure),
    FlickerReduction(SettingGroup.Exposure),
    FocusArea(SettingGroup.Focus),
    TouchFunction(SettingGroup.Focus),
    TrackingSensitivity(SettingGroup.Focus),
    ColorTemperature(SettingGroup.Photo),
    DynamicRange(SettingGroup.Photo),
    PictureProfile(SettingGroup.Look),
    CreativeLook(SettingGroup.Look),
    LookContrast(SettingGroup.Look),
    LookHighlights(SettingGroup.Look),
    LookShadows(SettingGroup.Look),
    LookFade(SettingGroup.Look),
    LookSaturation(SettingGroup.Look),
    LookSharpness(SettingGroup.Look),
    LookSharpnessRange(SettingGroup.Look),
    LookClarity(SettingGroup.Look),
    PhotoFormat(SettingGroup.Photo),
    PhotoQuality(SettingGroup.Photo),
    RawType(SettingGroup.Photo),
    PhotoSize(SettingGroup.Photo),
    AspectRatio(SettingGroup.Photo),
    Resolution(SettingGroup.Video, isActionCamera = true),
    FieldOfView(SettingGroup.Video, isActionCamera = true),
    Stabilization(SettingGroup.Video, isActionCamera = true),
    VideoFormat(SettingGroup.Video),
    VideoFrameRate(SettingGroup.Video),
    VideoQuality(SettingGroup.Video),
    LogShooting(SettingGroup.Video),
    Flash(SettingGroup.Flash),
    WirelessFlash(SettingGroup.Flash),
    RedEyeReduction(SettingGroup.Flash),
    /** Whether the camera's mode dial or this phone decides the exposure mode. */
    ModeControl(SettingGroup.Remote),
    Zoom(SettingGroup.Remote),
    LiveViewQuality(SettingGroup.Remote),
}

/** What an option shows at a glance. The app draws a picture for each. */
enum class OptionSymbol {
    Single, Burst, Timer, Bracket,
    AutoWhite, Daylight, Shade, Cloudy, Bulb, Fluorescent, Flash, Underwater, Kelvin, Custom,
    Movie, SlowMotion, Interval, Scene,
}

/** [short] fits on a small button, next to [symbol] if there is one. */
data class SettingOption(
    val value: Long,
    val label: String,
    val short: String = label,
    val symbol: OptionSymbol? = null,
)

/** [options] is empty when the camera does not allow a change right now. */
data class CameraSetting(val kind: SettingKind, val current: SettingOption, val options: List<SettingOption>)

enum class FocusState { Idle, Searching, Focused, Failed }

data class CameraStatus(
    val settings: List<CameraSetting> = emptyList(),
    val batteryPercent: Int? = null,
    val photosLeft: Int? = null,
    val videoSecondsLeft: Int? = null,
    val focus: FocusState = FocusState.Idle,
    val isRecording: Boolean = false,
    val canTouchFocus: Boolean = false,
    /** Null when the camera does not say. */
    val isCardReady: Boolean? = null,
    val luts: LutStatus? = null,
    /** What to keep at hand for this camera, if that differs from [SettingKind.isQuick]. */
    val quickKinds: Set<SettingKind>? = null,
)
