package app.jobersi10.cameracompanion.edit

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import org.json.JSONArray
import org.json.JSONObject

/** How strongly a place is selected, from 0 to 255, on a small grid over the whole original photo. */
class MaskGrid(val width: Int, val height: Int, val values: ByteArray) {
    /** Blends between the places of the grid. [x] and [y] run from 0 to 1. The result does too. */
    fun at(x: Float, y: Float): Float {
        val placeX = (x * width - 0.5f).coerceIn(0f, width - 1f)
        val placeY = (y * height - 0.5f).coerceIn(0f, height - 1f)
        val left = min(placeX.toInt(), max(width - 2, 0))
        val top = min(placeY.toInt(), max(height - 2, 0))
        val u = placeX - left
        val v = placeY - top
        val right = min(left + 1, width - 1)
        val below = min(top + 1, height - 1)
        fun value(column: Int, row: Int) = (values[row * width + column].toInt() and 0xff) / 255f
        return (value(left, top) * (1 - u) + value(right, top) * u) * (1 - v) + (value(left, below) * (1 - u) + value(right, below) * u) * v
    }

    /** The share of the photo that is selected. */
    val coverage by lazy { values.sumOf { (it.toInt() and 0xff).toLong() } / 255f / values.size }

    fun toText(): String {
        val packed = ByteArrayOutputStream()
        DeflaterOutputStream(packed).use { it.write(values) }
        return "$width,$height," + Base64.encodeToString(packed.toByteArray(), Base64.NO_WRAP)
    }

    companion object {
        fun ofText(text: String): MaskGrid? = try {
            val (width, height, data) = text.split(',', limit = 3)
            val values = InflaterInputStream(Base64.decode(data, Base64.NO_WRAP).inputStream()).readBytes()
            MaskGrid(width.toInt(), height.toInt(), values).takeIf { it.width > 0 && it.height > 0 && values.size == it.width * it.height }
        } catch (_: RuntimeException) {
            null
        } catch (_: java.io.IOException) {
            null
        }
    }
}

/** One line of the brush. [radius] is a part of the photo's longer side, and [points] holds x and y in turn, from 0 to 1. */
data class Stroke(val points: List<Float>, val radius: Float, val isErasing: Boolean = false)

/** Which part of a photo is meant. All places are parts of the original photo, so that turning and cropping change nothing. */
sealed interface MaskShape {
    /** How much a pixel is selected. [r], [g] and [b] run from 0 to 255. */
    fun at(x: Float, y: Float, r: Float, g: Float, b: Float): Float

    /** Full on the side of the first point, nothing beyond the second one. */
    data class Linear(val x1: Float, val y1: Float, val x2: Float, val y2: Float) : MaskShape {
        override fun at(x: Float, y: Float, r: Float, g: Float, b: Float): Float {
            val dx = x2 - x1
            val dy = y2 - y1
            val length = dx * dx + dy * dy
            if (length < 1e-6f) return 0f
            return soft(1 - ((x - x1) * dx + (y - y1) * dy) / length)
        }
    }

    /** An ellipse with a soft edge. [feather] is the part of its size over which it fades. */
    data class Radial(val x: Float, val y: Float, val width: Float, val height: Float, val feather: Float = 0.5f) : MaskShape {
        override fun at(x: Float, y: Float, r: Float, g: Float, b: Float): Float {
            val distance = hypot((x - this.x) / max(width, 0.01f), (y - this.y) / max(height, 0.01f))
            return soft((1 - distance) / max(feather, 0.02f))
        }
    }

    /** What the user painted. [aspect] is the width of the photo divided by its height, which keeps the brush round. */
    data class Brush(val strokes: List<Stroke>, val aspect: Float) : MaskShape {
        private val grid by lazy { paint(strokes, aspect) }
        override fun at(x: Float, y: Float, r: Float, g: Float, b: Float) = grid.at(x, y)
    }

    /** Found by a neural network, such as the subject. */
    class Found(val kind: FoundKind, val grid: MaskGrid) : MaskShape {
        override fun at(x: Float, y: Float, r: Float, g: Float, b: Float) = grid.at(x, y)
    }

    data class ColorRange(val red: Int, val green: Int, val blue: Int, val reach: Float = 0.3f) : MaskShape {
        private val wanted = colorPlace(red.toFloat(), green.toFloat(), blue.toFloat())
        override fun at(x: Float, y: Float, r: Float, g: Float, b: Float): Float {
            val place = colorPlace(r, g, b)
            // Colour counts more than brightness, so that light and shadow on one thing stay together.
            val distance = hypot(hypot(place[0] - wanted[0], place[1] - wanted[1]) * 2.2f, (place[2] - wanted[2]) * 0.45f)
            return soft((reach - distance) / (reach * 0.5f) + 0.5f)
        }
    }

    /** Things of one colour around a point, fading out with the distance. [aspect] keeps the area round. */
    data class Point(val x: Float, val y: Float, val size: Float, val red: Int, val green: Int, val blue: Int, val aspect: Float) : MaskShape {
        private val color = ColorRange(red, green, blue, 0.32f)
        override fun at(x: Float, y: Float, r: Float, g: Float, b: Float): Float {
            // [size] is a part of the longer side.
            val across = (x - this.x) * min(1f, aspect)
            val down = (y - this.y) * min(1f, 1 / aspect)
            val near = soft((1 - hypot(across, down) / max(size, 0.01f)) * 1.6f)
            return if (near == 0f) 0f else near * color.at(x, y, r, g, b)
        }
    }

    /** Everything between two levels of brightness, from 0 to 1. */
    data class LightRange(val from: Float, val until: Float, val fade: Float = 0.12f) : MaskShape {
        override fun at(x: Float, y: Float, r: Float, g: Float, b: Float): Float {
            val light = (r * 0.2126f + g * 0.7152f + b * 0.0722f) / 255f
            val low = if (from <= 0f) 1f else soft((light - from) / fade + 1)
            val high = if (until >= 1f) 1f else soft((until - light) / fade + 1)
            return min(low, high)
        }
    }
}

enum class FoundKind { Subject, Sky, Object }

/** Runs from 0 to 1 without a visible beginning or end. */
internal fun soft(value: Float): Float {
    val x = value.coerceIn(0f, 1f)
    return x * x * (3 - 2 * x)
}

/** Two numbers for the colour and one for the brightness, each about as large as the difference one sees. */
private fun colorPlace(r: Float, g: Float, b: Float) = floatArrayOf(
    (-0.1146f * r - 0.3854f * g + 0.5f * b) / 255f, (0.5f * r - 0.4542f * g - 0.0458f * b) / 255f, (r * 0.2126f + g * 0.7152f + b * 0.0722f) / 255f,
)

private fun paint(strokes: List<Stroke>, aspect: Float): MaskGrid {
    val width = if (aspect >= 1) BRUSH_GRID else (BRUSH_GRID * aspect).toInt().coerceAtLeast(1)
    val height = if (aspect >= 1) (BRUSH_GRID / aspect).toInt().coerceAtLeast(1) else BRUSH_GRID
    val values = FloatArray(width * height)
    for (stroke in strokes) {
        val radius = max(stroke.radius * BRUSH_GRID, 1f)
        val painted = FloatArray(values.size)
        val count = stroke.points.size / 2
        for (index in 0 until count) {
            val x1 = stroke.points[index * 2] * width
            val y1 = stroke.points[index * 2 + 1] * height
            val next = min(index + 1, count - 1)
            val x2 = stroke.points[next * 2] * width
            val y2 = stroke.points[next * 2 + 1] * height
            val left = floor(min(x1, x2) - radius).toInt().coerceIn(0, width - 1)
            val right = ceil(max(x1, x2) + radius).toInt().coerceIn(0, width - 1)
            val top = floor(min(y1, y2) - radius).toInt().coerceIn(0, height - 1)
            val bottom = ceil(max(y1, y2) + radius).toInt().coerceIn(0, height - 1)
            val dx = x2 - x1
            val dy = y2 - y1
            val length = dx * dx + dy * dy
            for (row in top..bottom) for (column in left..right) {
                val part = if (length < 1e-3f) 0f else (((column + 0.5f - x1) * dx + (row + 0.5f - y1) * dy) / length).coerceIn(0f, 1f)
                val distance = hypot(column + 0.5f - x1 - part * dx, row + 0.5f - y1 - part * dy)
                val strength = soft((1 - distance / radius) * 2.5f)
                val place = row * width + column
                if (strength > painted[place]) painted[place] = strength
            }
        }
        for (place in values.indices) if (painted[place] > 0) {
            values[place] = if (stroke.isErasing) values[place] * (1 - painted[place]) else max(values[place], painted[place])
        }
    }
    return MaskGrid(width, height, ByteArray(values.size) { (values[it] * 255).toInt().toByte() })
}

private const val BRUSH_GRID = 640

/**
 * Changes for a part of the photo only. More brush strokes can be added to any shape, for example to help
 * the network at a place it missed.
 */
data class LocalEdit(
    val id: String,
    val shape: MaskShape,
    val touchUp: MaskShape.Brush? = null,
    val isInverted: Boolean = false,
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val whites: Float = 0f,
    val blacks: Float = 0f,
    val warmth: Float = 0f,
    val tint: Float = 0f,
    val saturation: Float = 0f,
    val clarity: Float = 0f,
    val dehaze: Float = 0f,
    val sharpness: Float = 0f,
    val blur: Float = 0f,
) {
    /** Something is selected, but nothing was done with it yet. */
    val isUntouched get() = this == LocalEdit(id, shape, touchUp, isInverted)

    fun strength(x: Float, y: Float, r: Float, g: Float, b: Float): Float {
        var value = shape.at(x, y, r, g, b)
        touchUp?.let { value = value.coerceAtLeast(it.at(x, y, r, g, b)) - eraserAt(x, y) }
        value = value.coerceIn(0f, 1f)
        return if (isInverted) 1 - value else value
    }

    private val eraser by lazy {
        val erasing = touchUp?.strokes.orEmpty().filter { it.isErasing }
        if (erasing.isEmpty()) null else MaskShape.Brush(erasing.map { it.copy(isErasing = false) }, touchUp!!.aspect)
    }

    private fun eraserAt(x: Float, y: Float) = eraser?.at(x, y, 0f, 0f, 0f) ?: 0f

    /** The same sliders as for the whole photo, so that both are worked out in one place. */
    val asEdits get() = PhotoEditsOf(this)
}

internal fun MaskShape.toJson(): JSONObject = JSONObject().also { json ->
    when (this) {
        is MaskShape.Linear -> json.put("type", "linear").put("at", floats(x1, y1, x2, y2))
        is MaskShape.Radial -> json.put("type", "radial").put("at", floats(x, y, width, height, feather))
        is MaskShape.Brush -> json.put("type", "brush").put("aspect", aspect.toDouble()).put("strokes", JSONArray(strokes.map { stroke ->
            JSONObject().put("radius", stroke.radius.toDouble()).put("erase", stroke.isErasing).put("points", floats(*stroke.points.toFloatArray()))
        }))
        is MaskShape.Found -> json.put("type", "found").put("kind", kind.name).put("grid", grid.toText())
        is MaskShape.ColorRange -> json.put("type", "color").put("rgb", JSONArray(listOf(red, green, blue))).put("reach", reach.toDouble())
        is MaskShape.Point -> json.put("type", "point").put("at", floats(x, y, size, aspect)).put("rgb", JSONArray(listOf(red, green, blue)))
        is MaskShape.LightRange -> json.put("type", "light").put("at", floats(from, until, fade))
    }
}

internal fun maskOfJson(json: JSONObject): MaskShape? {
    fun at() = json.getJSONArray("at").floats()
    return when (json.optString("type")) {
        "linear" -> at().let { MaskShape.Linear(it[0], it[1], it[2], it[3]) }
        "radial" -> at().let { MaskShape.Radial(it[0], it[1], it[2], it[3], it[4]) }
        "brush" -> MaskShape.Brush(
            json.getJSONArray("strokes").let { list -> List(list.length()) { list.getJSONObject(it) } }.map {
                Stroke(it.getJSONArray("points").floats(), it.getDouble("radius").toFloat(), it.optBoolean("erase"))
            },
            json.getDouble("aspect").toFloat(),
        )
        "found" -> MaskGrid.ofText(json.getString("grid"))?.let { MaskShape.Found(FoundKind.valueOf(json.getString("kind")), it) }
        "color" -> json.getJSONArray("rgb").let { MaskShape.ColorRange(it.getInt(0), it.getInt(1), it.getInt(2), json.getDouble("reach").toFloat()) }
        "point" -> json.getJSONArray("rgb").let { MaskShape.Point(at()[0], at()[1], at()[2], it.getInt(0), it.getInt(1), it.getInt(2), at()[3]) }
        "light" -> at().let { MaskShape.LightRange(it[0], it[1], it[2]) }
        else -> null
    }
}

internal fun floats(vararg values: Float) = JSONArray(values.map { (it * 10_000).toInt() / 10_000.0 })
internal fun JSONArray.floats() = List(length()) { getDouble(it).toFloat() }
