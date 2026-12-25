package app.jobersi10.cameracompanion.core

enum class SettingGroup { Exposure, Protune, Focus, Look, Photo, Video, Flash, Remote, Device }

/** The parts of a creative look that are numbers. */
val lookNumbers = listOf(
    SettingKind.LookContrast, SettingKind.LookHighlights, SettingKind.LookShadows, SettingKind.LookFade,
    SettingKind.LookSaturation, SettingKind.LookSharpness, SettingKind.LookSharpnessRange, SettingKind.LookClarity,
)

/** [isQuick] marks what photographers change between shots, and [isActionCamera] what only those cameras have. */
enum class SettingKind(val group: SettingGroup, val isQuick: Boolean = false, val isActionCamera: Boolean = false) {
    ExposureMode(SettingGroup.Exposure, isQuick = true),
    /** What exactly the mode does, such as looping or a time lapse video. */
    SubMode(SettingGroup.Exposure, isActionCamera = true),
    ShutterSpeed(SettingGroup.Exposure, isQuick = true),
    Aperture(SettingGroup.Exposure, isQuick = true),
    Iso(SettingGroup.Exposure, isQuick = true),
    ExposureCompensation(SettingGroup.Exposure, isQuick = true),
    /** GoPro's manual settings. While it is off, the camera decides exposure and colour. */
    Protune(SettingGroup.Protune, isActionCamera = true),
    IsoMinimum(SettingGroup.Protune, isActionCamera = true),
    Sharpness(SettingGroup.Protune, isActionCamera = true),
    RawAudio(SettingGroup.Protune, isActionCamera = true),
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
    PhotoTimer(SettingGroup.Photo, isActionCamera = true),
    Resolution(SettingGroup.Video, isActionCamera = true),
    FieldOfView(SettingGroup.Video, isActionCamera = true),
    Stabilization(SettingGroup.Video, isActionCamera = true),
    /** Time between photos, how much a time lapse video is sped up, or how long a loop is. */
    Interval(SettingGroup.Video, isActionCamera = true),
    ClipLength(SettingGroup.Video, isActionCamera = true),
    LowLight(SettingGroup.Video, isActionCamera = true),
    Compression(SettingGroup.Video, isActionCamera = true),
    WindReduction(SettingGroup.Video, isActionCamera = true),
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
    LocationInVideos(SettingGroup.Device, isActionCamera = true),
    Beeps(SettingGroup.Device, isActionCamera = true),
    StatusLights(SettingGroup.Device, isActionCamera = true),
    VoiceControl(SettingGroup.Device, isActionCamera = true),
    ScreenBrightness(SettingGroup.Device, isActionCamera = true),
    AutoOff(SettingGroup.Device, isActionCamera = true),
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

/** Cameras warn about heat, but do not tell degrees. When they are too hot, they switch off. */
enum class Heat { Fine, Warm, TooHot }

data class CameraStatus(
    val settings: List<CameraSetting> = emptyList(),
    val batteryPercent: Int? = null,
    val photosLeft: Int? = null,
    val videoSecondsLeft: Int? = null,
    val focus: FocusState = FocusState.Idle,
    val isRecording: Boolean = false,
    /** How long the recording has been going on, if the camera says so. */
    val recordingSeconds: Int? = null,
    /** Null when the camera does not say. */
    val heat: Heat? = null,
    val canTouchFocus: Boolean = false,
    /** Whether the lens can be focused from here by hand, which needs manual focus. */
    val canTurnFocus: Boolean = false,
    /** Null when the camera does not say. */
    val isCardReady: Boolean? = null,
    val luts: LutStatus? = null,
    /** What to keep at hand for this camera, if that differs from [SettingKind.isQuick]. */
    val quickKinds: Set<SettingKind>? = null,
    /** From 0 for wide to 1 for tele. Null while the camera cannot zoom from here, for example with most lenses in optical only. */
    val zoom: Float? = null,
    /** In millimetres, as written on the lens. Null when the camera does not say. */
    val focalLength: Float? = null,
    /** How much larger the camera makes the picture by itself, beyond what the lens does. 1 for not at all, null when it does not say. */
    val zoomScale: Float? = null,
    /** Whether photos were chosen on the camera that wait to be sent to this phone. */
    val hasChosenPhotos: Boolean = false,
    /** Goes up when photos are sent on the camera again. */
    val chosenRound: Int = 0,
    /** Goes up when a recording ended without this app asking for it, for example because the card is full. */
    val endedByCamera: Int = 0,
)
