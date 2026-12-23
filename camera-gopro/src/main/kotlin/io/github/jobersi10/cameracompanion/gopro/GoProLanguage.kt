package io.github.jobersi10.cameracompanion.gopro

import io.github.jobersi10.cameracompanion.core.CameraSetting
import io.github.jobersi10.cameracompanion.core.OptionSymbol
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.core.SettingOption
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

/**
 * GoPros understand one of two sets of addresses. Paths start with the port, unless it is the usual one.
 * The way over Bluetooth, the numbers of the most important facts and the media list are the same.
 */
interface GoProLanguage {
    val statePath: String
    val mediaPath: String
    fun shutterPath(isOn: Boolean): String
    fun modePath(mode: GoProMode): String
    fun settingPath(id: Int, value: Long): String
    fun thumbnailPath(file: String, isLarge: Boolean): String
    fun previewPath(isOn: Boolean): String
    fun modeOf(state: GoProState): GoProMode?

    /** Whether one press takes photos in this mode, so that the app need not switch to another. */
    fun takesPhotos(mode: GoProMode?): Boolean

    fun settingsOf(mode: GoProMode?): List<GoProSetting>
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
    override fun settingPath(id: Int, value: Long) = ":8080/gopro/camera/setting?setting=$id&option=$value"
    override fun thumbnailPath(file: String, isLarge: Boolean) =
        ":8080/gopro/media/${if (isLarge) "screennail" else "thumbnail"}?path=$file"

    override fun previewPath(isOn: Boolean) =
        ":8080/gopro/camera/stream/" + if (isOn) "start?port=$PREVIEW_PORT" else "stop"

    override fun modeOf(state: GoProState) = state.fact(96)?.let { GoProMode.entries.getOrNull((it - 1000).toInt()) }
    override fun takesPhotos(mode: GoProMode?) = mode == GoProMode.Photo
    override fun settingsOf(mode: GoProMode?) = mode.modernSettings()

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

    private val settings: Map<GoProMode, List<GoProSetting>>
    private val exclusions: List<Exclusion>

    init {
        try {
            val root = JSONObject(description)
            settings = root.getJSONArray("modes").objects().mapNotNull { mode ->
                val kinds = kindsOf[mode.getString("path_segment")] ?: return@mapNotNull null
                val known = mode.getJSONArray("settings").objects().mapNotNull { setting ->
                    val kind = kinds.second[setting.getString("path_segment")] ?: return@mapNotNull null
                    GoProSetting(setting.getInt("id"), kind, setting.getJSONArray("options").objects().associate { it.getLong("value") to nameOf(kind, it.getString("display_name")) })
                }
                kinds.first to known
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
    override fun modePath(mode: GoProMode) = "/gp/gpControl/command/mode?p=${mode.ordinal}"
    override fun settingPath(id: Int, value: Long) = "/gp/gpControl/setting/$id/$value"

    /** There is only one small size. For a large view of a photo, the photo itself has to do. */
    override fun thumbnailPath(file: String, isLarge: Boolean) =
        if (isLarge && file.endsWith(".JPG")) FILES + file else "/gp/gpMediaMetadata?p=$file"

    override fun previewPath(isOn: Boolean) = "/gp/gpControl/execute?p1=gpStream&a1=proto_v2&c1=" + if (isOn) "restart" else "stop"

    override fun modeOf(state: GoProState) = state.fact(43)?.let { GoProMode.entries.getOrNull(it.toInt()) }
    override fun takesPhotos(mode: GoProMode?) = mode == GoProMode.Photo || mode == GoProMode.Series
    override fun settingsOf(mode: GoProMode?) = settings[mode].orEmpty()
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

    private companion object {
        private val shared = mapOf(
            "protune_white_balance" to SettingKind.WhiteBalance, "protune_color" to SettingKind.PictureProfile,
            "protune_iso" to SettingKind.Iso, "protune_ev" to SettingKind.ExposureCompensation,
        )

        /** Which of the camera's names stand for something this app has a place for. */
        val kindsOf = mapOf(
            "video" to (GoProMode.Video to shared + mapOf(
                "resolution" to SettingKind.Resolution, "fps" to SettingKind.VideoFrameRate, "fov" to SettingKind.FieldOfView,
                "eis" to SettingKind.Stabilization, "exposure_time" to SettingKind.ShutterSpeed,
            )),
            "photo" to (GoProMode.Photo to shared + mapOf(
                "resolution" to SettingKind.FieldOfView, "protune_exposure_time" to SettingKind.ShutterSpeed,
                "single_super_photo" to SettingKind.DynamicRange, "single_raw" to SettingKind.PhotoFormat,
            )),
            "multi_shot" to (GoProMode.Series to shared + mapOf("resolution" to SettingKind.FieldOfView, "burst_rate" to SettingKind.DriveMode)),
        )

        fun nameOf(kind: SettingKind, name: String) = when {
            kind == SettingKind.PhotoFormat -> if (name.equals("ON", ignoreCase = true)) "RAW + JPEG" else "JPEG"
            kind == SettingKind.VideoFrameRate -> name + "p"
            name == "ON" -> "On"
            name == "OFF" -> "Off"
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
