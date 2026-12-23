package io.github.jobersi10.cameracompanion.gopro

import io.github.jobersi10.cameracompanion.core.CameraSetting
import io.github.jobersi10.cameracompanion.core.OptionSymbol
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import java.io.IOException
import java.time.LocalDateTime
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * GoPros understand one of two sets of addresses. Paths start with the port, unless it is the usual one.
 * The way over Bluetooth, the numbers of the most important facts and the media list are the same.
 */
interface GoProLanguage {
    val statePath: String
    val mediaPath: String
    fun shutterPath(isOn: Boolean): String
    fun modePath(mode: GoProMode): String

    /** What makes the camera switch between the kinds of one mode, or null if it has none. */
    fun subModePath(mode: GoProMode, value: Long): String? = null
    fun clockPath(now: LocalDateTime): String
    fun settingPath(id: Int, value: Long): String
    fun thumbnailPath(file: String, isLarge: Boolean): String
    fun previewPath(isOn: Boolean): String
    fun modeOf(state: GoProState): GoProMode?

    /** Whether one press takes photos and is then done. Otherwise it starts something that has to be stopped. */
    fun takesPhotos(state: GoProState): Boolean

    fun settingsOf(state: GoProState): List<GoProSetting>
    fun subModeOf(state: GoProState): CameraSetting? = null

    /** What GoPro calls this camera, if it says so. */
    val model: String? get() = null
    fun optionFor(mode: GoProMode): SettingOption = mode.option

    /** What [setting] accepts right now. */
    suspend fun accepted(setting: GoProSetting, state: GoProState): List<Long>
    suspend fun sizeOf(http: GoProHttp, file: String): Long?
}

const val FILES = ":8080/videos/DCIM/"

/** The published Open GoPro interface of HERO9 and newer. */
class ModernGoPro(private val askCapabilities: suspend () -> Map<Int, List<Long>>) : GoProLanguage {
    private var capabilities = emptyMap<Int, List<Long>>()
    private var capabilitiesFor: Map<Int, Long>? = null

    override val statePath = ":8080/gopro/camera/state"
    override val mediaPath = ":8080/gopro/media/list"
    override fun shutterPath(isOn: Boolean) = ":8080/gopro/camera/shutter/" + if (isOn) "start" else "stop"
    override fun modePath(mode: GoProMode) = ":8080/gopro/camera/presets/set_group?id=${1000 + mode.ordinal}"
    override fun clockPath(now: LocalDateTime) = now.run {
        ":8080/gopro/camera/set_date_time?date=${year}_${monthValue}_$dayOfMonth&time=${hour}_${minute}_$second"
    }
    override fun settingPath(id: Int, value: Long) = ":8080/gopro/camera/setting?setting=$id&option=$value"
    override fun thumbnailPath(file: String, isLarge: Boolean) =
        ":8080/gopro/media/${if (isLarge) "screennail" else "thumbnail"}?path=$file"

    override fun previewPath(isOn: Boolean) =
        ":8080/gopro/camera/stream/" + if (isOn) "start?port=$PREVIEW_PORT" else "stop"

    override fun modeOf(state: GoProState) = state.fact(96)?.let { GoProMode.entries.getOrNull((it - 1000).toInt()) }
    override fun takesPhotos(state: GoProState) = modeOf(state) == GoProMode.Photo
    override fun settingsOf(state: GoProState) = modeOf(state).modernSettings()

    override suspend fun accepted(setting: GoProSetting, state: GoProState): List<Long> {
        // One setting often decides what another accepts, so any change asks again.
        if (state.settings != capabilitiesFor) {
            capabilities = askCapabilities()
            if (capabilities.isNotEmpty()) capabilitiesFor = state.settings
        }
        return capabilities[setting.id].orEmpty()
    }

    override suspend fun sizeOf(http: GoProHttp, file: String): Long? = try {
        JSONObject(http.get(":8080/gopro/media/info?path=$file").decodeToString()).optLong("s").takeIf { it > 0 }
    } catch (_: JSONException) {
        null
    }
}

/**
 * The interface of HERO5 to HERO8. These cameras describe all their settings themselves, with names and
 * with the combinations that are not possible, so nothing about a single model is known here.
 */
class ClassicGoPro(description: String) : GoProLanguage {
    /** [isFact] tells whether [id] counts the facts of the camera or its settings. */
    private class Condition(val id: Int, val values: Set<Long>, val isFact: Boolean) {
        fun holds(state: GoProState) = (if (isFact) state.fact(id) else state.settings[id]) in values
    }
    private class Exclusion(val conditions: List<Condition>, val excluded: Condition)

    /** [subModes] are the kinds of its mode that use this setting, or null when all do. */
    private class Offer(val setting: GoProSetting, val subModes: Set<Long>?)

    private val settings: Map<GoProMode, List<Offer>>
    private val everywhere: List<Offer>
    private val subModes: Map<GoProMode, GoProSetting>
    override val model: String?

    /** The kind that a mode starts with. Some that the camera describes can only be read. */
    private val firstKinds: Map<GoProMode, Long>
    private val exclusions: List<Exclusion>

    init {
        try {
            val root = JSONObject(description)
            model = root.optJSONObject("info")?.optString("model_name")?.ifEmpty { null }
            val described = root.getJSONArray("modes").objects().associate { it.getString("path_segment") to it.getJSONArray("settings").objects() }
            fun offers(segment: String, kinds: Map<String, Use>) = described[segment].orEmpty().mapNotNull { setting ->
                kinds[setting.getString("path_segment")]?.let { Offer(read(setting, it.kind), it.subModes) }
            }
            firstKinds = root.optJSONArray("camera_mode_map")?.objects().orEmpty()
                .filter { it.optString("mapping_type") == "read_write" }
                .mapNotNull { entry -> GoProMode.entries.getOrNull(entry.optInt("mode_value", -1))?.let { it to entry.optLong("sub_mode_value") } }
                .groupBy({ it.first }, { it.second }).mapValues { (_, kinds) -> kinds.min() }
            settings = kindsOf.mapValues { (mode, kinds) -> offers(mode.segment, kinds) }
            everywhere = offers("audio", audioKinds) + offers("setup", deviceKinds)
            subModes = kindsOf.keys.mapNotNull { mode ->
                described[mode.segment].orEmpty().firstOrNull { it.getString("path_segment") == "current_sub_mode" }
                    ?.let { mode to read(it, SettingKind.SubMode) }
            }.toMap()
            exclusions = root.optJSONArray("filters")?.objects().orEmpty().mapNotNull { filter ->
                try {
                    Exclusion(filter.getJSONArray("activated_by").objects().map(::condition), condition(filter.getJSONObject("blacklist")))
                } catch (_: JSONException) {
                    // Without one rule, the app offers a choice that the camera then refuses. That is no reason to fail.
                    null
                }
            }
        } catch (error: JSONException) {
            throw IOException("Unreadable camera description", error)
        }
    }

    override val statePath = "/gp/gpControl/status"
    override val mediaPath = "/gp/gpMediaList"
    override fun shutterPath(isOn: Boolean) = "/gp/gpControl/command/shutter?p=" + if (isOn) 1 else 0
    /**
     * Always names the kind as well. Asked only for its burst mode, a HERO7 switches to a TimeWarp video.
     */
    override fun modePath(mode: GoProMode) = subModePath(mode, firstKinds[mode] ?: 0)
    override fun subModePath(mode: GoProMode, value: Long) = "/gp/gpControl/command/sub_mode?mode=${mode.ordinal}&sub_mode=$value"
    override fun clockPath(now: LocalDateTime) = "/gp/gpControl/command/setup/date_time?p=" +
        now.run { listOf(year % 100, monthValue, dayOfMonth, hour, minute, second) }.joinToString("") { "%%%02x".format(it) }
    override fun settingPath(id: Int, value: Long) = "/gp/gpControl/setting/$id/$value"

    /** There is only one small size. For a large view of a photo, the photo itself has to do. */
    override fun thumbnailPath(file: String, isLarge: Boolean) =
        if (isLarge && file.endsWith(".JPG")) FILES + file else "/gp/gpMediaMetadata?p=$file"

    override fun previewPath(isOn: Boolean) = "/gp/gpControl/execute?p1=gpStream&a1=proto_v2&c1=" + if (isOn) "restart" else "stop"

    override fun modeOf(state: GoProState) = state.fact(43)?.let { GoProMode.entries.getOrNull(it.toInt()) }
    override fun takesPhotos(state: GoProState) =
        modeOf(state) == GoProMode.Photo || (modeOf(state) == GoProMode.Series && (state.fact(SUB_MODE) ?: 0) == 0L)

    override fun settingsOf(state: GoProState): List<GoProSetting> {
        val subMode = state.fact(SUB_MODE) ?: 0
        return (settings[modeOf(state)].orEmpty() + everywhere).filter { it.subModes == null || subMode in it.subModes }.map { it.setting }
    }

    /** The camera keeps this among its facts, and changes it with a command of its own. */
    override fun subModeOf(state: GoProState): CameraSetting? {
        val setting = subModes[modeOf(state)] ?: return null
        val options = setting.labels.map { (value, label) -> SettingOption(value, label) }
        val current = options.firstOrNull { it.value == state.fact(SUB_MODE) } ?: return null
        return CameraSetting(SettingKind.SubMode, current, options)
    }
    override fun optionFor(mode: GoProMode) =
        if (mode == GoProMode.Series) SettingOption(2, "Burst and time lapse", "Multi", OptionSymbol.Burst) else mode.option

    override suspend fun accepted(setting: GoProSetting, state: GoProState): List<Long> {
        val excluded = exclusions.filter { exclusion ->
            !exclusion.excluded.isFact && exclusion.excluded.id == setting.id && exclusion.conditions.all { it.holds(state) }
        }.flatMap { it.excluded.values }.toSet()
        return setting.labels.keys.filter { it !in excluded }
    }

    override suspend fun sizeOf(http: GoProHttp, file: String) = http.size(FILES + file)

    /** Cameras write these in three ways: many values or a single one of a setting, or the values of a fact. */
    private fun condition(json: JSONObject): Condition {
        val isFact = json.has("status_id")
        val values = json.optJSONArray("values")?.let { list -> List(list.length()) { list.getLong(it) } } ?: listOf(json.getLong("setting_value"))
        return Condition(json.getInt(if (isFact) "status_id" else "setting_id"), values.toSet(), isFact)
    }

    private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

    private fun read(setting: JSONObject, kind: SettingKind) = GoProSetting(
        setting.getInt("id"), kind,
        setting.getJSONArray("options").objects().associate { it.getLong("value") to nameOf(kind, it.getString("display_name")) },
    )

    private class Use(val kind: SettingKind, val subModes: Set<Long>? = null)

    private companion object {
        const val SUB_MODE = 44
        const val VIDEO = 0L
        const val TIME_LAPSE_VIDEO = 1L
        const val LOOPING = 3L
        const val TIME_WARP = 4L
        const val NIGHT = 2L
        const val BURST = 0L
        const val TIME_LAPSE = 1L

        private fun SettingKind.only(vararg subModes: Long) = Use(this, subModes.toSet())

        private val protune = mapOf(
            "protune" to Use(SettingKind.Protune), "protune_white_balance" to Use(SettingKind.WhiteBalance),
            "protune_color" to Use(SettingKind.PictureProfile), "protune_iso" to Use(SettingKind.Iso),
            "protune_iso_min" to Use(SettingKind.IsoMinimum), "protune_ev" to Use(SettingKind.ExposureCompensation),
            "protune_sharpness" to Use(SettingKind.Sharpness),
        )

        /** Which of the camera's names stand for something this app has a place for, and in which kinds of the mode. */
        val kindsOf = mapOf(
            GoProMode.Video to protune + mapOf(
                "aspect_ratio" to Use(SettingKind.AspectRatio), "resolution" to Use(SettingKind.Resolution),
                "fps" to Use(SettingKind.VideoFrameRate), "fov" to Use(SettingKind.FieldOfView),
                "eis" to Use(SettingKind.Stabilization), "low_light" to Use(SettingKind.LowLight),
                "exposure_time" to Use(SettingKind.ShutterSpeed),
                "timelapse_rate" to SettingKind.Interval.only(TIME_LAPSE_VIDEO),
                "timewarp_speed" to SettingKind.Interval.only(TIME_WARP),
                "looping" to SettingKind.Interval.only(LOOPING),
                "short_clip_length" to SettingKind.ClipLength.only(VIDEO),
            ),
            GoProMode.Photo to protune + mapOf(
                "resolution" to Use(SettingKind.FieldOfView), "protune_exposure_time" to SettingKind.ShutterSpeed.only(0, 1),
                "exposure_time" to SettingKind.ShutterSpeed.only(NIGHT), "single_super_photo" to Use(SettingKind.DynamicRange),
                "single_raw" to SettingKind.PhotoFormat.only(0, 1), "night_raw" to SettingKind.PhotoFormat.only(NIGHT),
                "capture_delay" to Use(SettingKind.PhotoTimer),
            ),
            GoProMode.Series to protune + mapOf(
                "resolution" to Use(SettingKind.FieldOfView), "burst_rate" to SettingKind.DriveMode.only(BURST),
                "timelapse_rate" to SettingKind.Interval.only(TIME_LAPSE), "nightlapse_rate" to SettingKind.Interval.only(NIGHT),
                "exposure_time" to SettingKind.ShutterSpeed.only(NIGHT), "timelapse_raw" to SettingKind.PhotoFormat.only(TIME_LAPSE),
                "nightlapse_raw" to SettingKind.PhotoFormat.only(NIGHT), "capture_delay" to Use(SettingKind.PhotoTimer),
            ),
        )

        val audioKinds = mapOf("protune_option" to Use(SettingKind.RawAudio), "option" to Use(SettingKind.WindReduction))
        val deviceKinds = mapOf(
            "video_format" to Use(SettingKind.FlickerReduction), "video_compression" to Use(SettingKind.Compression),
            "gps" to Use(SettingKind.LocationInVideos), "beep_volume_v2" to Use(SettingKind.Beeps), "led_v2" to Use(SettingKind.StatusLights),
            "local_voice_control" to Use(SettingKind.VoiceControl), "lcd_brightness_v2" to Use(SettingKind.ScreenBrightness),
            "auto_power_down" to Use(SettingKind.AutoOff),
        )

        val GoProMode.segment get() = when (this) {
            GoProMode.Video -> "video"
            GoProMode.Photo -> "photo"
            GoProMode.Series -> "multi_shot"
        }

        /** The camera shouts some of its names. */
        fun nameOf(kind: SettingKind, name: String) = when {
            kind == SettingKind.PhotoFormat -> if (name.equals("ON", ignoreCase = true)) "RAW + JPEG" else "JPEG"
            kind == SettingKind.VideoFrameRate -> name + "p"
            name == "ON" -> "On"
            name == "OFF" -> "Off"
            name == "NEVER" -> "Never"
            name == "None" -> "Off"
            name.endsWith(" MIN") -> name.removeSuffix(" MIN") + " min"
            kind == SettingKind.Interval -> name.removePrefix("1 Photo / ").replace(" Sec", " s").replace(Regex(" s(ond)?s?$"), " s")
                .replace(Regex(" Minutes?$"), " min")
            else -> name
        }
    }
}

/** Asks the camera which language it speaks. Throws [IOException] when it answers neither. */
suspend fun detectGoPro(http: GoProHttp, askCapabilities: suspend () -> Map<Int, List<Long>>): GoProLanguage {
    val isModern = try {
        http.get(":8080/gopro/version")
        true
    } catch (_: GoProRefusal) {
        false
    }
    if (isModern) return ModernGoPro(askCapabilities)
    // Until it hears this, a HERO7 lets every other question about its settings wait forever.
    http.get("/gp/gpControl/command/wireless/pair/complete?success=1&deviceName=phone")
    return ClassicGoPro(http.get("/gp/gpControl").decodeToString())
}
