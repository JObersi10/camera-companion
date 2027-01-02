package app.jobersi10.cameracompanion.edit

import app.jobersi10.cameracompanion.PhotoEdits

/**
 * Reads a preset that was made for Lightroom: an XMP file, or the older kind that ends with lrtemplate. Both only name numbers. Its sliders
 * are not quite the same as ours, so the result is close, but not equal. Masks and camera profiles are left out. Null if there is nothing in it.
 */
internal fun lightroomPreset(text: String, fileName: String): Preset? {
    val isOld = text.trimStart().startsWith("s = {")
    if (!isOld && "crs:" !in text) return null
    val numbers = HashMap<String, String>()
    if (isOld) OLD_VALUE.findAll(text).forEach { numbers[it.groupValues[1]] = it.groupValues[2] }
    else {
        // What belongs to a mask has the same names, but must not be taken for the whole photo.
        val whole = text.replace(MASKS, "")
        ATTRIBUTE.findAll(whole).forEach { numbers[it.groupValues[1]] = it.groupValues[2] }
        ELEMENT.findAll(whole).forEach { numbers[it.groupValues[1]] = it.groupValues[2] }
    }
    fun number(name: String) = numbers[name]?.trim()?.removePrefix("+")?.toFloatOrNull()?.takeIf { it.isFinite() }
    fun share(vararg names: String, factor: Float = 1f) = ((names.firstNotNullOfOrNull(::number) ?: 0f) / 100 * factor).coerceIn(-1f, 1f)
    fun tone(hue: String, strength: String) = Tone((number(hue) ?: 0f).mod(360f), share(strength, factor = 0.7f).coerceAtLeast(0f))
    fun curve(name: String): Curve {
        val content = if (isOld) Regex("""\b$name = \{([^}]*)}""").find(text)?.groupValues?.get(1)?.split(',')?.mapNotNull { it.trim().toFloatOrNull() }?.chunked(2)
        else Regex("<crs:$name>(.*?)</crs:$name>", RegexOption.DOT_MATCHES_ALL).find(text)?.groupValues?.get(1)?.let { list -> POINT.findAll(list).map { it.groupValues.drop(1).map(String::toFloat) }.toList() }
        val points = content.orEmpty().filter { it.size == 2 }.map { (x, y) -> (x / 255).coerceIn(0f, 1f) to (y / 255).coerceIn(0f, 1f) }.distinctBy { it.first }.sortedBy { it.first }
        return Curve(if (points.all { (x, y) -> x == y }) emptyList() else points.take(MOST_POINTS))
    }
    val mixer = COLOURS.mapIndexed { index, colour ->
        index to HueChange(share("HueAdjustment$colour"), share("SaturationAdjustment$colour"), share("LuminanceAdjustment$colour"))
    }.toMap().filterValues { !it.isNothing }
    val edits = PhotoEdits(
        exposure = ((number("Exposure2012") ?: number("Exposure") ?: 0f) / PhotoEdits.MAX_STOPS).coerceIn(-1f, 1f),
        contrast = share("Contrast2012"), highlights = share("Highlights2012"), shadows = share("Shadows2012"), whites = share("Whites2012"), blacks = share("Blacks2012"),
        saturation = if (numbers["ConvertToGrayscale"].toBoolean()) -1f else share("Saturation"), vibrance = share("Vibrance"),
        warmth = share("IncrementalTemperature", factor = 0.6f), tint = share("IncrementalTint", factor = 0.6f),
        sharpness = share("Sharpness", factor = 0.5f).coerceAtLeast(0f), vignette = 0f - share("PostCropVignetteAmount"),
        clarity = share("Clarity2012"), dehaze = share("Dehaze"), noise = share("LuminanceSmoothing").coerceAtLeast(0f), colorNoise = share("ColorNoiseReduction").coerceAtLeast(0f),
        grain = share("GrainAmount").coerceAtLeast(0f),
        curves = ChannelCurves(curve("ToneCurvePV2012"), curve("ToneCurvePV2012Red"), curve("ToneCurvePV2012Green"), curve("ToneCurvePV2012Blue")),
        mixer = mixer,
        grade = ColorGrade(
            tone("SplitToningShadowHue", "SplitToningShadowSaturation"), tone("ColorGradeMidtoneHue", "ColorGradeMidtoneSat"), tone("SplitToningHighlightHue", "SplitToningHighlightSaturation"),
        ),
    )
    if (edits.isUnchanged) return null
    val name = (if (isOld) OLD_NAME else NAME).find(text)?.groupValues?.get(1)?.replace("&amp;", "&")?.replace("&#39;", "’")?.trim().orEmpty()
    return Preset(name.ifEmpty { fileName.ifEmpty { "Lightroom" } }.take(60), edits)
}

/** In the order of [HUES]. */
private val COLOURS = listOf("Red", "Orange", "Yellow", "Green", "Aqua", "Blue", "Purple", "Magenta")
private val ATTRIBUTE = Regex("""crs:(\w+)\s*=\s*"([^"]*)"""")
private val ELEMENT = Regex("""<crs:(\w+)>([^<]+)</crs:""")
private val OLD_VALUE = Regex("""\b(\w+) = "?([-+.\w]+)"?,""")
private val POINT = Regex("""<rdf:li>\s*([\d.]+)\s*,\s*([\d.]+)\s*</rdf:li>""")
private val NAME = Regex("""<crs:Name>\s*<rdf:Alt>\s*<rdf:li[^>]*>([^<]*)</rdf:li>""")
private val OLD_NAME = Regex("""\btitle = "([^"]*)"""")
private val MASKS = Regex("<crs:(MaskGroupBasedCorrections|GradientBasedCorrections|CircularGradientBasedCorrections|PaintBasedCorrections)>.*?</crs:\\1>", RegexOption.DOT_MATCHES_ALL)
private const val MOST_POINTS = 12
