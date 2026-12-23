package io.github.jobersi10.cameracompanion.blackmagic

import io.github.jobersi10.cameracompanion.core.CameraSetting
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow

/**
 * Collects what the camera tells about itself, which it does by sending the same messages that change it.
 * Only what the camera has told is shown, because models differ in what they can do.
 */
internal class BlackmagicState {
    private val known = HashMap<Pair<Int, Int>, BlackmagicMessage>()

    fun update(message: BlackmagicMessage) {
        if (!message.isOffset && message.numbers.isNotEmpty()) known[message.group to message.parameter] = message
    }

    private fun number(name: Pair<Int, Int>, index: Int = 0) = known[name]?.numbers?.getOrNull(index)

    /** First byte: 0 shows the picture, 1 plays, 2 records. */
    val isRecording get() = number(TRANSPORT) == 2L

    val status: CameraStatus
        get() = CameraStatus(
            settings = listOfNotNull(shutter(), aperture(), iso(), temperature(), range(), codec(), size(), rate()),
            isRecording = isRecording,
            quickKinds = setOf(SettingKind.ShutterSpeed, SettingKind.Aperture, SettingKind.Iso, SettingKind.ColorTemperature, SettingKind.DynamicRange),
        )

    private fun setting(kind: SettingKind, current: SettingOption, options: List<SettingOption>): CameraSetting {
        val all = if (options.isEmpty() || options.any { it.value == current.value }) options else (options + current).sortedBy { it.value }
        return CameraSetting(kind, current, all)
    }

    /** Cinema cameras count in degrees, and the others in fractions of a second. */
    private fun shutter(): CameraSetting? {
        number(SHUTTER_ANGLE)?.takeIf { it > 0 }?.let { return setting(SettingKind.ShutterSpeed, angle(it), ANGLES.map(::angle)) }
        return number(SHUTTER_SPEED)?.takeIf { it > 0 }?.let { setting(SettingKind.ShutterSpeed, speed(it), SPEEDS.map(::speed)) }
    }

    private fun angle(value: Long) = SettingOption(value, String.format(Locale.US, "%.2f", value / 100f).trimEnd('0').trimEnd('.') + "°")
    private fun speed(value: Long) = SettingOption(value, "1/$value")

    private fun aperture(): CameraSetting? {
        val now = number(APERTURE) ?: return null
        // Lenses rarely stop exactly at the numbers on their ring.
        val options = STOPS.map(::stop)
        val nearest = options.minBy { abs(it.value - now) }
        return setting(SettingKind.Aperture, if (abs(nearest.value - now) < 150) nearest else stopOf(now), options)
    }

    private fun stop(number: Float) = SettingOption(BlackmagicMessage.fixed(2 * kotlin.math.log2(number)), "f/" + String.format(Locale.US, "%.1f", number).removeSuffix(".0"))

    /** The camera sends the aperture as a logarithm: each whole number halves the light. */
    private fun stopOf(value: Long) = SettingOption(value, "f/" + String.format(Locale.US, "%.1f", 2f.pow(value / 2048f / 2)).removeSuffix(".0"))
    private fun iso() = number(ISO)?.takeIf { it > 0 }?.let { now -> setting(SettingKind.Iso, SettingOption(now, "$now"), ISOS.map { SettingOption(it, "$it") }) }
    private fun temperature() = number(WHITE)?.takeIf { it > 0 }?.let { now -> setting(SettingKind.ColorTemperature, kelvin(now), TEMPERATURES.map(::kelvin)) }
    private fun kelvin(value: Long) = SettingOption(value, "$value K")
    private fun range() = number(RANGE)?.let { now -> RANGES.getOrNull(now.toInt())?.let { name -> setting(SettingKind.DynamicRange, SettingOption(now, name), RANGES.mapIndexed { index, it -> SettingOption(index.toLong(), it) }) } }

    /** Shown but not changed from here, because each camera only takes certain combinations. */
    private fun codec(): CameraSetting? {
        val variants = CODECS.getOrNull(number(CODEC)?.toInt() ?: return null) ?: return null
        val variant = number(CODEC, 1)?.toInt()?.let { variants.second[it] }
        return setting(SettingKind.VideoFormat, SettingOption(number(CODEC)!!, listOfNotNull(variants.first, variant).joinToString(" ")), emptyList())
    }

    private fun size(): CameraSetting? {
        val width = number(FORMAT, 2)?.takeIf { it > 0 } ?: return null
        val height = number(FORMAT, 3)?.takeIf { it > 0 } ?: return null
        return setting(SettingKind.Resolution, SettingOption(width, "$width × $height"), emptyList())
    }

    private fun rate(): CameraSetting? {
        val whole = number(FORMAT, 0)?.takeIf { it > 0 } ?: return null
        // 24 with this mark means 23.976.
        val isFractional = (number(FORMAT, 4) ?: 0) and 1L != 0L
        val label = if (isFractional) String.format(Locale.US, "%.2f", whole * 1000 / 1001f) else "$whole"
        return setting(SettingKind.VideoFrameRate, SettingOption(whole, "$label fps"), emptyList())
    }

    /** The message that changes a setting, or null if this one cannot be changed. */
    fun change(kind: SettingKind, option: SettingOption): BlackmagicMessage? = when (kind) {
        SettingKind.ShutterSpeed ->
            if (number(SHUTTER_ANGLE)?.let { it > 0 } == true) message(SHUTTER_ANGLE, NumberKind.Int32, option.value) else message(SHUTTER_SPEED, NumberKind.Int32, option.value)
        SettingKind.Aperture -> message(APERTURE, NumberKind.Fixed16, option.value)
        SettingKind.Iso -> message(ISO, NumberKind.Int32, option.value)
        // The tint goes along, because both are one setting for the camera.
        SettingKind.ColorTemperature -> message(WHITE, NumberKind.Int16, option.value, number(WHITE, 1) ?: 0)
        SettingKind.DynamicRange -> message(RANGE, NumberKind.Int8, option.value)
        else -> null
    }

    companion object {
        private val APERTURE = 0 to 2
        private val WHITE = 1 to 2
        private val RANGE = 1 to 7
        private val FORMAT = 1 to 9
        private val SHUTTER_ANGLE = 1 to 11
        private val SHUTTER_SPEED = 1 to 12
        private val ISO = 1 to 14
        private val CODEC = 10 to 0
        private val TRANSPORT = 10 to 1
        private val ANGLES = listOf(1100L, 1500, 2250, 3000, 3750, 4500, 6000, 7200, 7500, 9000, 10800, 12000, 14400, 15000, 17280, 18000, 21600, 27000, 32400, 36000)
        private val SPEEDS = listOf(24L, 25, 30, 48, 50, 60, 96, 100, 120, 125, 200, 250, 500, 1000, 2000)
        private val STOPS = listOf(1.2f, 1.4f, 1.8f, 2f, 2.8f, 4f, 5.6f, 8f, 11f, 16f, 22f)
        private val ISOS = listOf(100L, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500, 3200, 4000, 5000, 6400, 8000, 10_000, 12_800, 16_000, 20_000, 25_600)
        private val TEMPERATURES = (2_500L..10_000L step 100).toList()
        private val RANGES = listOf("Film", "Video", "Extended Video")
        private val CODECS = listOf(
            "CinemaDNG" to mapOf(0 to "Uncompressed", 1 to "3:1", 2 to "4:1"), "DNxHD" to emptyMap(), "ProRes" to mapOf(0 to "HQ", 1 to "422", 2 to "LT", 3 to "Proxy", 4 to "444", 5 to "444 XQ"),
            "Blackmagic RAW" to mapOf(0 to "Q0", 7 to "Q1", 8 to "Q3", 1 to "Q5", 2 to "3:1", 3 to "5:1", 4 to "8:1", 5 to "12:1"),
        )

        private fun message(name: Pair<Int, Int>, kind: NumberKind, vararg numbers: Long) = BlackmagicMessage(name.first, name.second, kind, numbers.toList())
        fun record(isOn: Boolean) = message(TRANSPORT, NumberKind.Int8, if (isOn) 2 else 0)
        val AUTOFOCUS = BlackmagicMessage(0, 1, NumberKind.Nothing)
    }
}
