package app.jobersi10.cameracompanion.core

/** Something that will soon end a shoot. The most urgent ones come first. */
enum class Warning(val isUrgent: Boolean) {
    CameraTooHot(true), CameraBatteryEmpty(true), CardFull(true), GimbalBatteryEmpty(true), PhoneTooHot(true), NoCard(true),
    CardAlmostFull(false), CameraBatteryLow(false), GimbalBatteryLow(false), PhoneBatteryLow(false), CameraWarm(false),
}

fun warningsOf(camera: CameraStatus, isMovie: Boolean, gimbalPercent: Int?, phonePercent: Int?, isPhoneHot: Boolean): List<Warning> = buildList {
    if (camera.heat == Heat.TooHot) add(Warning.CameraTooHot) else if (camera.heat == Heat.Warm) add(Warning.CameraWarm)
    camera.batteryPercent?.let { if (it <= 5) add(Warning.CameraBatteryEmpty) else if (it <= 15) add(Warning.CameraBatteryLow) }
    gimbalPercent?.let { if (it <= 5) add(Warning.GimbalBatteryEmpty) else if (it <= 15) add(Warning.GimbalBatteryLow) }
    phonePercent?.let { if (it <= 10) add(Warning.PhoneBatteryLow) }
    if (isPhoneHot) add(Warning.PhoneTooHot)
    if (camera.isCardReady == false) add(Warning.NoCard)
    // Only what counts in this mode. A card without room for photos can be fine for videos of another card.
    // While it records, a camera often counts no photos at all, and nobody could record to a full card.
    else if (isMovie || camera.isRecording) camera.videoSecondsLeft?.takeIf { it > 0 || !camera.isRecording }?.let { if (it < 60) add(Warning.CardFull) else if (it < 300) add(Warning.CardAlmostFull) }
    else camera.photosLeft?.let { if (it < 5) add(Warning.CardFull) else if (it < 30) add(Warning.CardAlmostFull) }
}.sorted()
