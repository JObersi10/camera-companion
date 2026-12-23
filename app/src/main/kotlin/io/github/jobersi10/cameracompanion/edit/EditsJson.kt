package io.github.jobersi10.cameracompanion.edit

import io.github.jobersi10.cameracompanion.CropShape
import io.github.jobersi10.cameracompanion.PhotoEdits
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Every slider of the whole photo by its name in files. New ones can be added; the names of old ones must stay. */
private val SLIDERS: List<Triple<String, (PhotoEdits) -> Float, (PhotoEdits, Float) -> PhotoEdits>> = listOf(
    Triple("exposure", { it.exposure }, { e, v -> e.copy(exposure = v) }), Triple("contrast", { it.contrast }, { e, v -> e.copy(contrast = v) }),
    Triple("highlights", { it.highlights }, { e, v -> e.copy(highlights = v) }), Triple("shadows", { it.shadows }, { e, v -> e.copy(shadows = v) }),
    Triple("whites", { it.whites }, { e, v -> e.copy(whites = v) }), Triple("blacks", { it.blacks }, { e, v -> e.copy(blacks = v) }),
    Triple("saturation", { it.saturation }, { e, v -> e.copy(saturation = v) }), Triple("vibrance", { it.vibrance }, { e, v -> e.copy(vibrance = v) }),
    Triple("warmth", { it.warmth }, { e, v -> e.copy(warmth = v) }), Triple("tint", { it.tint }, { e, v -> e.copy(tint = v) }),
    Triple("sharpness", { it.sharpness }, { e, v -> e.copy(sharpness = v) }), Triple("vignette", { it.vignette }, { e, v -> e.copy(vignette = v) }),
    Triple("clarity", { it.clarity }, { e, v -> e.copy(clarity = v) }), Triple("dehaze", { it.dehaze }, { e, v -> e.copy(dehaze = v) }),
    Triple("noise", { it.noise }, { e, v -> e.copy(noise = v) }), Triple("colorNoise", { it.colorNoise }, { e, v -> e.copy(colorNoise = v) }),
    Triple("grain", { it.grain }, { e, v -> e.copy(grain = v) }), Triple("fringes", { it.fringes }, { e, v -> e.copy(fringes = v) }),
    Triple("angle", { it.angle }, { e, v -> e.copy(angle = v) }), Triple("vertical", { it.vertical }, { e, v -> e.copy(vertical = v) }),
    Triple("horizontal", { it.horizontal }, { e, v -> e.copy(horizontal = v) }),
)

private val LOCAL_SLIDERS: List<Triple<String, (LocalEdit) -> Float, (LocalEdit, Float) -> LocalEdit>> = listOf(
    Triple("exposure", { it.exposure }, { e, v -> e.copy(exposure = v) }), Triple("contrast", { it.contrast }, { e, v -> e.copy(contrast = v) }),
    Triple("highlights", { it.highlights }, { e, v -> e.copy(highlights = v) }), Triple("shadows", { it.shadows }, { e, v -> e.copy(shadows = v) }),
    Triple("whites", { it.whites }, { e, v -> e.copy(whites = v) }), Triple("blacks", { it.blacks }, { e, v -> e.copy(blacks = v) }),
    Triple("warmth", { it.warmth }, { e, v -> e.copy(warmth = v) }), Triple("tint", { it.tint }, { e, v -> e.copy(tint = v) }),
    Triple("saturation", { it.saturation }, { e, v -> e.copy(saturation = v) }), Triple("clarity", { it.clarity }, { e, v -> e.copy(clarity = v) }),
    Triple("dehaze", { it.dehaze }, { e, v -> e.copy(dehaze = v) }), Triple("sharpness", { it.sharpness }, { e, v -> e.copy(sharpness = v) }),
    Triple("blur", { it.blur }, { e, v -> e.copy(blur = v) }),
)

private fun Curve.toJson() = JSONArray(points.map { floats(it.first, it.second) })
private fun curveOf(json: JSONArray?) = Curve(json?.let { list -> List(list.length()) { list.getJSONArray(it).floats().let { (x, y) -> x to y } } }.orEmpty())

/** Only what differs from an untouched photo is written, so that presets stay short and readable. */
fun PhotoEdits.toJson(): JSONObject = JSONObject().also { json ->
    SLIDERS.forEach { (name, read, _) -> read(this).let { if (it != 0f) json.put(name, it.toDouble()) } }
    listOf("all" to curves.all, "red" to curves.red, "green" to curves.green, "blue" to curves.blue).filterNot { it.second.isStraight }
        .takeIf { it.isNotEmpty() }?.let { used -> json.put("curves", JSONObject().also { all -> used.forEach { (name, curve) -> all.put(name, curve.toJson()) } }) }
    mixer.filterValues { !it.isNothing }.takeIf { it.isNotEmpty() }?.let { used ->
        json.put("mixer", JSONObject().also { all -> used.forEach { (index, change) -> all.put("$index", floats(change.hue, change.saturation, change.light)) } })
    }
    if (!grade.isNothing) json.put("grade", JSONArray(listOf(grade.shadows, grade.middle, grade.highlights).map { floats(it.hue, it.amount) }))
    lut?.let { json.put("lut", it).put("lutStrength", lutStrength.toDouble()) }
    if (turns != 0) json.put("turns", turns)
    if (isMirrored) json.put("mirrored", true)
    if (isUpsideDown) json.put("upsideDown", true)
    crop?.let { json.put("crop", it.name) }
    frame?.let { json.put("frame", floats(it.left, it.top, it.right, it.bottom)) }
    if (locals.isNotEmpty()) json.put("locals", JSONArray(locals.map { local ->
        JSONObject().put("id", local.id).put("shape", local.shape.toJson()).also { part ->
            local.touchUp?.let { part.put("touchUp", it.toJson()) }
            if (local.isInverted) part.put("inverted", true)
            LOCAL_SLIDERS.forEach { (name, read, _) -> read(local).let { if (it != 0f) part.put(name, it.toDouble()) } }
        }
    }))
}

/** Null if the file is damaged or something else. */
fun editsOfJson(json: JSONObject): PhotoEdits? = try {
    val grade = json.optJSONArray("grade")?.let { list -> List(3) { list.getJSONArray(it).floats().let { (hue, amount) -> Tone(hue, amount) } } }
    val curves = json.optJSONObject("curves")
    val sliders = SLIDERS.fold(PhotoEdits()) { edits, (name, _, write) ->
        if (json.has(name)) write(edits, json.getDouble(name).toFloat().takeIf { it.isFinite() } ?: 0f) else edits
    }
    sliders.copy(
        curves = ChannelCurves(
            curveOf(curves?.optJSONArray("all")), curveOf(curves?.optJSONArray("red")), curveOf(curves?.optJSONArray("green")), curveOf(curves?.optJSONArray("blue")),
        ),
        mixer = json.optJSONObject("mixer")?.let { all ->
            all.keys().asSequence().associate { key -> key.toInt() to all.getJSONArray(key).floats().let { (hue, saturation, light) -> HueChange(hue, saturation, light) } }
        }.orEmpty(),
        grade = grade?.let { (dark, middle, bright) -> ColorGrade(dark, middle, bright) } ?: ColorGrade(),
        lut = json.optString("lut").ifEmpty { null },
        lutStrength = json.optDouble("lutStrength", 1.0).toFloat(),
        turns = json.optInt("turns"), isMirrored = json.optBoolean("mirrored"), isUpsideDown = json.optBoolean("upsideDown"),
        crop = json.optString("crop").let { name -> CropShape.entries.find { it.name == name } },
        frame = json.optJSONArray("frame")?.floats()?.let { (left, top, right, bottom) -> CropFrame(left, top, right, bottom) },
        locals = json.optJSONArray("locals")?.let { list -> List(list.length()) { list.getJSONObject(it) } }.orEmpty().mapNotNull { part ->
            val shape = maskOfJson(part.getJSONObject("shape")) ?: return@mapNotNull null
            LOCAL_SLIDERS.fold(
                LocalEdit(part.getString("id"), shape, part.optJSONObject("touchUp")?.let(::maskOfJson) as? MaskShape.Brush, part.optBoolean("inverted")),
            ) { local, (name, _, write) -> if (part.has(name)) write(local, part.getDouble(name).toFloat()) else local }
        },
    )
} catch (_: JSONException) {
    null
} catch (_: RuntimeException) {
    // Lists that are too short, or numbers that are none.
    null
}

/** Part of the way from here to [other]: 0 stays, 1 arrives. Shape and parts stay as they are, except for the angle. */
fun PhotoEdits.towards(other: PhotoEdits, amount: Float): PhotoEdits {
    fun mix(from: Float, until: Float) = from + (until - from) * amount
    fun tone(from: Tone, until: Tone) = Tone(if (until.amount > 0) until.hue else from.hue, mix(from.amount, until.amount))
    fun curve(from: Curve, until: Curve): Curve {
        if (from == until) return from
        // Both lines are read at the places where either of them bends.
        val old = from.table(101)
        val new = until.table(101)
        return Curve((listOf(0f, 1f) + from.points.map { it.first } + until.points.map { it.first }).distinct().sorted().map { x -> (x * 100).toInt().coerceIn(0, 100).let { x to mix(old[it], new[it]) } })
    }
    val sliders = SLIDERS.fold(this) { edits, (name, read, write) -> if (name == "vertical" || name == "horizontal") edits else write(edits, mix(read(this), read(other))) }
    return sliders.copy(
        curves = ChannelCurves(curve(curves.all, other.curves.all), curve(curves.red, other.curves.red), curve(curves.green, other.curves.green), curve(curves.blue, other.curves.blue)),
        mixer = (mixer.keys + other.mixer.keys).associateWith { index ->
            val old = mixer[index] ?: HueChange()
            val new = other.mixer[index] ?: HueChange()
            HueChange(mix(old.hue, new.hue), mix(old.saturation, new.saturation), mix(old.light, new.light))
        }.filterValues { !it.isNothing },
        grade = ColorGrade(tone(grade.shadows, other.grade.shadows), tone(grade.middle, other.grade.middle), tone(grade.highlights, other.grade.highlights)),
        lut = other.lut, lutStrength = if (other.lut == lut) mix(lutStrength, other.lutStrength) else other.lutStrength * amount,
    )
}
