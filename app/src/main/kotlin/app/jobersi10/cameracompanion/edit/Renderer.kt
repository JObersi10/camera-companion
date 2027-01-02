package app.jobersi10.cameracompanion.edit

import android.graphics.Bitmap
import app.jobersi10.cameracompanion.ColorTable
import app.jobersi10.cameracompanion.PhotoEdits
import app.jobersi10.cameracompanion.media.DeepPhoto
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking

/** A photo as numbers. Colours run from 0 to 255 with everything in between. */
internal interface PixelSource {
    val width: Int
    val height: Int

    /** Brings red, green and blue of one pixel into [into] at [at]. */
    fun read(x: Int, y: Int, into: FloatArray, at: Int)
}

internal fun bitmapSource(photo: Bitmap): PixelSource = object : PixelSource {
    override val width = photo.width
    override val height = photo.height
    private val colors = IntArray(width * height).also { photo.getPixels(it, 0, width, 0, 0, width, height) }
    override fun read(x: Int, y: Int, into: FloatArray, at: Int) {
        val color = colors[y * width + x]
        into[at] = (color shr 16 and 0xff).toFloat()
        into[at + 1] = (color shr 8 and 0xff).toFloat()
        into[at + 2] = (color and 0xff).toFloat()
    }
}

internal fun deepSource(photo: DeepPhoto): PixelSource = object : PixelSource {
    override val width = photo.width
    override val height = photo.height
    private val pixels = photo.pixels
    override fun read(x: Int, y: Int, into: FloatArray, at: Int) {
        val index = (y * width + x) * 3
        for (color in 0..2) into[at + color] = (pixels.get(index + color).toInt() and 0xffff) * (255f / 65535f)
    }
}

/** Where every pixel of the result comes from: turned, mirrored, straightened and cropped. */
internal class Geometry(private val edits: PhotoEdits, private val sourceWidth: Int, private val sourceHeight: Int) {
    private val isSideways = edits.turns.mod(2) != 0
    private val uprightWidth = if (isSideways) sourceHeight else sourceWidth
    private val uprightHeight = if (isSideways) sourceWidth else sourceHeight
    private val frame = edits.frame ?: edits.crop?.let { CropFrame.centered(it.ratio, uprightWidth / uprightHeight.toFloat()) }
    val width = max(1, ((frame?.width ?: 1f) * uprightWidth).roundToInt())
    val height = max(1, ((frame?.height ?: 1f) * uprightHeight).roundToInt())
    private val shiftX = frame?.let { ((it.left + it.right) / 2 - 0.5f) * uprightWidth } ?: 0f
    private val shiftY = frame?.let { ((it.top + it.bottom) / 2 - 0.5f) * uprightHeight } ?: 0f
    private val leanX = edits.horizontal * MAX_LEAN
    private val leanY = edits.vertical * MAX_LEAN
    private val radians = Math.toRadians(edits.angle.toDouble())
    private val cosine = cos(radians).toFloat()
    private val sine = sin(radians).toFloat()

    /** Pixels are only blended when they have to be, so that plain turning loses nothing. */
    val isExact = edits.angle == 0f && leanX == 0f && leanY == 0f

    /**
     * How much the photo has to be enlarged so that no corner stays empty. A frame chosen by hand was drawn on
     * the whole photo without empty corners, so that is what counts then.
     */
    private val scale: Float = if (isExact) 1f else listOf(-1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f).maxOf { (x, y) ->
        val (u, v) = if (edits.frame != null) lean(x * uprightWidth / 2f, y * uprightHeight / 2f) else lean(shiftX + x * width / 2, shiftY + y * height / 2)
        max(abs(u * cosine + v * sine) / (uprightWidth / 2f), abs(v * cosine - u * sine) / (uprightHeight / 2f))
    }.coerceAtLeast(1f)

    private fun lean(x: Float, y: Float): Pair<Float, Float> {
        val depth = 1 + leanX * x / (uprightWidth / 2f) + leanY * y / (uprightHeight / 2f)
        return x / depth to y / depth
    }

    /** Writes the place in the original, in pixels, for the middle of a pixel of the result. */
    fun map(column: Int, row: Int, into: FloatArray) {
        var x = column + 0.5f - width / 2f + shiftX
        var y = row + 0.5f - height / 2f + shiftY
        if (!isExact) {
            val depth = 1 + leanX * x / (uprightWidth / 2f) + leanY * y / (uprightHeight / 2f)
            val u = x / depth / scale
            val v = y / depth / scale
            x = u * cosine + v * sine
            y = v * cosine - u * sine
        }
        val turnedX: Float
        val turnedY: Float
        when (edits.turns.mod(4)) {
            1 -> { turnedX = y; turnedY = -x }
            2 -> { turnedX = -x; turnedY = -y }
            3 -> { turnedX = -y; turnedY = x }
            else -> { turnedX = x; turnedY = y }
        }
        into[0] = (if (edits.isMirrored) -turnedX else turnedX) + sourceWidth / 2f - 0.5f
        into[1] = (if (edits.isUpsideDown) -turnedY else turnedY) + sourceHeight / 2f - 0.5f
    }

    /** The reverse of [map]: where a pixel of the original ends up in the result. */
    fun find(sourceX: Float, sourceY: Float, into: FloatArray) {
        val turnedX = (sourceX - sourceWidth / 2f + 0.5f).let { if (edits.isMirrored) -it else it }
        val turnedY = (sourceY - sourceHeight / 2f + 0.5f).let { if (edits.isUpsideDown) -it else it }
        var x = turnedX
        var y = turnedY
        when (edits.turns.mod(4)) {
            1 -> { x = -turnedY; y = turnedX }
            2 -> { x = -turnedX; y = -turnedY }
            3 -> { x = turnedY; y = -turnedX }
        }
        if (!isExact) {
            val u = (x * cosine - y * sine) * scale
            val v = (x * sine + y * cosine) * scale
            val depth = 1 / (1 - leanX * u / (uprightWidth / 2f) - leanY * v / (uprightHeight / 2f)).coerceAtLeast(0.05f)
            x = u * depth
            y = v * depth
        }
        into[0] = x - shiftX + width / 2f - 0.5f
        into[1] = y - shiftY + height / 2f - 0.5f
    }

    private companion object {
        const val MAX_LEAN = 0.35f
    }
}

/** What a small, blurred copy of the photo tells about the surroundings of a pixel. */
internal class Surroundings(source: PixelSource) {
    private val scale = max(1f, max(source.width, source.height) / GRID.toFloat())
    private val width = max(2, (source.width / scale).roundToInt())
    private val height = max(2, (source.height / scale).roundToInt())

    /** Brightness around a pixel, for clarity. */
    private val light = FloatArray(width * height)

    /** The darkest colour around it. In clear air something is always dark, so this is the haze. */
    private val haze = FloatArray(width * height)

    /** The brightness of the haze itself. */
    val air: Float

    init {
        val color = FloatArray(3)
        val dark = FloatArray(width * height)
        for (row in 0 until height) for (column in 0 until width) {
            var sum = 0f
            var least = 0f
            // A few samples of each place are enough, because everything is blurred afterwards.
            for (part in 0..3) {
                val x = ((column + 0.25f + part % 2 * 0.5f) * source.width / width).toInt().coerceIn(0, source.width - 1)
                val y = ((row + 0.25f + part / 2 * 0.5f) * source.height / height).toInt().coerceIn(0, source.height - 1)
                source.read(x, y, color, 0)
                sum += luma(color[0], color[1], color[2])
                least += min(color[0], min(color[1], color[2]))
            }
            light[row * width + column] = sum / 4
            dark[row * width + column] = least / 4
        }
        // The brightest five percent of the haze, but not single lamps.
        air = dark.sortedArray()[(dark.size * 0.95f).toInt().coerceAtMost(dark.size - 1)].coerceAtLeast(60f)
        blur(light, 7)
        val smallest = FloatArray(dark.size) { index -> smallestAround(dark, index % width, index / width) }
        smallest.copyInto(haze)
        blur(haze, 9)
    }

    private fun smallestAround(values: FloatArray, x: Int, y: Int): Float {
        var least = Float.MAX_VALUE
        for (row in max(0, y - 3)..min(height - 1, y + 3)) for (column in max(0, x - 3)..min(width - 1, x + 3)) least = min(least, values[row * width + column])
        return least
    }

    /** Three quick averages look like one soft blur. */
    private fun blur(values: FloatArray, radius: Int) = repeat(3) {
        val line = FloatArray(max(width, height))
        for (row in 0 until height) average(values, row * width, 1, width, radius, line)
        for (column in 0 until width) average(values, column, width, height, radius, line)
    }

    private fun average(values: FloatArray, start: Int, step: Int, count: Int, radius: Int, line: FloatArray) {
        var sum = 0f
        for (index in -radius..radius) sum += values[start + index.coerceIn(0, count - 1) * step]
        for (index in 0 until count) {
            line[index] = sum / (2 * radius + 1)
            sum += values[start + min(index + radius + 1, count - 1) * step] - values[start + max(index - radius, 0) * step]
        }
        for (index in 0 until count) values[start + index * step] = line[index]
    }

    /** [x] and [y] are pixels of the original. */
    fun lightAt(x: Float, y: Float) = sample(light, x, y)
    fun hazeAt(x: Float, y: Float) = sample(haze, x, y)

    private fun sample(values: FloatArray, x: Float, y: Float): Float {
        val placeX = (x / scale).coerceIn(0f, width - 1.001f)
        val placeY = (y / scale).coerceIn(0f, height - 1.001f)
        val left = placeX.toInt()
        val top = placeY.toInt()
        val u = placeX - left
        val v = placeY - top
        val index = top * width + left
        return (values[index] * (1 - u) + values[index + 1] * u) * (1 - v) + (values[index + width] * (1 - u) + values[index + width + 1] * u) * v
    }

    private companion object {
        const val GRID = 360
    }
}

internal fun luma(r: Float, g: Float, b: Float) = r * 0.2126f + g * 0.7152f + b * 0.0722f

/** Changes light and colour of single pixels, for the whole photo or for a part of it. */
private class Look(private val edits: PhotoEdits, private val table: ColorTable?, private val surroundings: Surroundings?) {
    private val tone = FloatArray(TONES + 1) { edits.tone(it / TONES.toFloat()) }.let { light ->
        if (edits.curves.all.isStraight) FloatArray(TONES + 1) { light[it] * 255f }
        else edits.curves.all.table(TONES + 1).let { curve -> FloatArray(TONES + 1) { curve[(light[it] * TONES).roundToInt()] * 255f } }
    }
    private val channels = edits.curves.run { listOf(red, green, blue) }.let { curves ->
        if (curves.all { it.isStraight }) null else curves.map { curve -> curve.table(TONES + 1).also { for (i in it.indices) it[i] *= 255f } }
    }
    private val balance = balance(edits.warmth, edits.tint)
    private val mixer = if (edits.mixer.values.all { it.isNothing }) null else HUES.indices.map { edits.mixer[it] ?: HueChange() }
    private val grade = edits.grade.takeUnless { it.isNothing }?.run { listOf(shadows, middle, highlights).map(::colorOf) }
    val changesNothing = edits.copy(sharpness = 0f) == PhotoEdits()

    /** Light mixed in with this colour, without making the photo brighter. */
    private fun colorOf(tone: Tone): FloatArray {
        val color = FloatArray(3)
        fromHue(tone.hue, 1f, 0.5f, color)
        val light = luma(color[0], color[1], color[2])
        return FloatArray(3) { (color[it] - light) * tone.amount * 90f }
    }

    /** Changes the pixel at [at]. [x] and [y] are its place in the original. */
    fun change(pixels: FloatArray, at: Int, x: Float, y: Float) {
        var r = pixels[at]
        var g = pixels[at + 1]
        var b = pixels[at + 2]
        if (edits.dehaze != 0f && surroundings != null) {
            val haze = surroundings.hazeAt(x, y) / surroundings.air
            if (edits.dehaze > 0) {
                val clear = (1 - 0.9f * edits.dehaze * haze).coerceAtLeast(0.15f)
                r = (r - surroundings.air) / clear + surroundings.air
                g = (g - surroundings.air) / clear + surroundings.air
                b = (b - surroundings.air) / clear + surroundings.air
            } else {
                val fog = -edits.dehaze * 0.6f
                r += (surroundings.air - r) * fog
                g += (surroundings.air - g) * fog
                b += (surroundings.air - b) * fog
            }
        }
        // What is burnt to white was white in any light, so it keeps no colour of its own.
        val white = if (edits.warmth == 0f && edits.tint == 0f) 1f else 1 - soft((min(r, min(g, b)) - 215f) / 40f)
        r = (r * (1 + (balance[0] - 1) * white)).coerceAtLeast(0f)
        g = (g * (1 + (balance[1] - 1) * white)).coerceAtLeast(0f)
        b = (b * (1 + (balance[2] - 1) * white)).coerceAtLeast(0f)
        if (edits.clarity != 0f && surroundings != null) {
            val light = luma(r, g, b)
            val middle = 1 - abs(light / 127.5f - 1).coerceAtMost(1f)
            val detail = (light - surroundings.lightAt(x, y)).coerceIn(-60f, 60f) * edits.clarity * 0.7f * middle
            val gain = if (light > 1f) ((light + detail) / light).coerceIn(0.4f, 2f) else 1f
            r *= gain
            g *= gain
            b *= gain
        }
        val light = luma(r, g, b).coerceIn(0f, 255f)
        val gain = if (light < 0.25f) 1f else toneAt(tone, light) / light
        val lift = if (light < 0.25f) tone[0] else 0f
        r = r * gain + lift
        g = g * gain + lift
        b = b * gain + lift
        if (channels != null) {
            r = toneAt(channels[0], r)
            g = toneAt(channels[1], g)
            b = toneAt(channels[2], b)
        }
        // Brightened shadows would also show their colours, and mostly their noise, much stronger.
        val calm = if (gain > 1.4f) 1 - ((gain - 1.4f) * 0.14f).coerceAtMost(0.3f) else 1f
        if (edits.saturation != 0f || edits.vibrance != 0f || calm != 1f) {
            val after = luma(r, g, b)
            val high = max(r, max(g, b))
            val spread = if (high <= 0f) 0f else (high - min(r, min(g, b))) / high
            // Vibrance helps dull colours most and leaves strong ones alone, and also skin, which soon looks sunburnt.
            val isSkin = if (r > g && g > b && spread in 0.12f..0.68f) 1 - (abs((g - b) / (r - b) - 0.42f) / 0.3f).coerceAtMost(1f) else 0f
            val strength = (1 + edits.saturation) * (1 + edits.vibrance * (1 - spread.coerceIn(0f, 1f)) * 0.9f * (1 - 0.6f * isSkin)) * calm
            r = after + (r - after) * strength
            g = after + (g - after) * strength
            b = after + (b - after) * strength
        }
        // A colour that is too strong for the screen gets paler. Cutting off its brightest part would change its hue.
        val even = luma(r, g, b).coerceIn(0f, 255f)
        val most = max(r, max(g, b))
        val least = min(r, min(g, b))
        val fit = min(if (most > 255f) (255f - even) / (most - even) else 1f, if (least < 0f) even / (even - least) else 1f)
        if (fit < 1f) {
            r = even + (r - even) * fit
            g = even + (g - even) * fit
            b = even + (b - even) * fit
        }
        pixels[at] = r
        pixels[at + 1] = g
        pixels[at + 2] = b
        if (mixer != null) mix(pixels, at)
        if (grade != null) blend(pixels, at)
        if (table != null) lookUp(pixels, at)
    }

    private fun toneAt(tones: FloatArray, light: Float): Float {
        val place = light.coerceIn(0f, 255f) * (TONES / 255f)
        val below = place.toInt().coerceIn(0, TONES - 1)
        return tones[below] + (tones[below + 1] - tones[below]) * (place - below)
    }

    private fun mix(pixels: FloatArray, at: Int) {
        val r = pixels[at].coerceIn(0f, 255f) / 255f
        val g = pixels[at + 1].coerceIn(0f, 255f) / 255f
        val b = pixels[at + 2].coerceIn(0f, 255f) / 255f
        val high = max(r, max(g, b))
        val low = min(r, min(g, b))
        val spread = high - low
        if (spread < 0.004f) return
        val hue = when (high) {
            r -> ((g - b) / spread).mod(6f)
            g -> (b - r) / spread + 2
            else -> (r - g) / spread + 4
        } * 60
        var turn = 0f
        var strength = 0f
        var light = 0f
        for (index in HUES.indices) {
            val share = hueShare(hue, index)
            if (share == 0f) continue
            turn += mixer!![index].hue * share
            strength += mixer[index].saturation * share
            light += mixer[index].light * share
        }
        // Greys have no colour of their own and stay out of this.
        val colorful = soft(spread / 0.15f)
        val before = luma(r, g, b)
        val middle = (high + low) / 2
        val saturation = spread / (1 - abs(2 * middle - 1)).coerceAtLeast(0.001f)
        fromHue((hue + turn * 30 * colorful).mod(360f), (saturation * (1 + strength * colorful)).coerceIn(0f, 1f), middle, scratch.get()!!)
        val color = scratch.get()!!
        // Turning a colour changes how bright it looks, which is put right again.
        val wanted = before * (1 + light * 0.6f * colorful)
        val now = luma(color[0], color[1], color[2]).coerceAtLeast(0.001f)
        for (index in 0..2) pixels[at + index] = color[index] * (wanted / now) * 255f
    }

    private fun blend(pixels: FloatArray, at: Int) {
        val light = (luma(pixels[at], pixels[at + 1], pixels[at + 2]) / 255f).coerceIn(0f, 1f)
        val dark = (1 - light).pow(3)
        val bright = light.pow(3)
        val middle = (1 - dark - bright).coerceAtLeast(0f)
        // Pure black and white stay clean.
        val room = min(1f, min(light, 1 - light) * 8)
        for (index in 0..2) {
            pixels[at + index] += (grade!![0][index] * dark + grade[1][index] * middle + grade[2][index] * bright) * room
        }
    }

    private fun lookUp(pixels: FloatArray, at: Int) {
        val color = scratch.get()!!
        table!!.look(pixels[at], pixels[at + 1], pixels[at + 2], color)
        for (index in 0..2) pixels[at + index] += (color[index] - pixels[at + index]) * edits.lutStrength
    }

    private companion object {
        const val TONES = 1024
        val scratch: ThreadLocal<FloatArray> = ThreadLocal.withInitial { FloatArray(3) }
    }
}

/** Colour, strength and brightness to red, green and blue, all from 0 to 1. */
internal fun fromHue(hue: Float, saturation: Float, light: Float, into: FloatArray) {
    val reach = saturation * min(light, 1 - light)
    for ((index, shift) in intArrayOf(0, 8, 4).withIndex()) {
        val k = (shift + hue / 30).mod(12f)
        into[index] = light - reach * max(-1f, min(min(k - 3, 9 - k), 1f))
    }
}

/**
 * Threads that only draw strips and never wait. With the shared ones, several photos drawn at once would take
 * all threads to wait for strips that then have none left to run on.
 */
private val drawing by lazy {
    Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors().coerceIn(2, 8)) { Thread(it, "photo-edits").apply { isDaemon = true } }.asCoroutineDispatcher()
}

/** Works in all edits. Goes through the photo in strips, so that full-size photos fit into memory. */
internal fun render(source: PixelSource, wanted: PhotoEdits, table: ColorTable?): Bitmap {
    val edits = wanted.heavier()
    val geometry = Geometry(edits, source.width, source.height)
    val width = geometry.width
    val height = geometry.height
    val needsSurroundings = edits.clarity != 0f || edits.dehaze != 0f || edits.locals.any { it.clarity != 0f || it.dehaze != 0f }
    val surroundings = if (needsSurroundings) Surroundings(source) else null
    val strip = Strip(source, edits, geometry, Look(edits, table, surroundings), edits.locals.map { Part(it, Look(it.asEdits, null, surroundings), if (it.blur > 0) SoftCopy(source, it) else null) })
    val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    runBlocking {
        coroutineScope {
            // As many strips at once as there are processor cores.
            for (group in (0 until height step STRIP_ROWS).chunked(Runtime.getRuntime().availableProcessors().coerceIn(2, 8))) {
                group.map { top -> async(drawing) { top to strip.render(top, min(STRIP_ROWS, height - top)) } }
                    .awaitAll().forEach { (top, colors) -> result.setPixels(colors, 0, width, 0, top, width, colors.size / width) }
            }
        }
    }
    return result
}

private class Part(val edit: LocalEdit, val look: Look, val soft: SoftCopy?)

/**
 * A small, strongly blurred copy of the part that [local] selects. What is not selected does not bleed into it,
 * so that a sharp person gets no glow of their own colours in front of a blurred background.
 */
private class SoftCopy(source: PixelSource, local: LocalEdit) {
    private val scale = max(1f, max(source.width, source.height) / 640f)
    private val width = max(2, (source.width / scale).roundToInt())
    private val height = max(2, (source.height / scale).roundToInt())
    private val colors = FloatArray(width * height * 4)

    init {
        val color = FloatArray(3)
        for (row in 0 until height) for (column in 0 until width) {
            val x = ((column + 0.5f) * source.width / width).toInt().coerceAtMost(source.width - 1)
            val y = ((row + 0.5f) * source.height / height).toInt().coerceAtMost(source.height - 1)
            source.read(x, y, color, 0)
            val weight = local.strength((column + 0.5f) / width, (row + 0.5f) / height, color[0], color[1], color[2]).let { it * it } + 0.0005f
            val index = (row * width + column) * 4
            for (part in 0..2) colors[index + part] = color[part] * weight
            colors[index + 3] = weight
        }
        val radius = (local.blur * 14).roundToInt().coerceAtLeast(1)
        val line = FloatArray(max(width, height))
        repeat(3) {
            for (part in 0..3) {
                for (row in 0 until height) average(row * width * 4 + part, 4, width, radius, line)
                for (column in 0 until width) average(column * 4 + part, width * 4, height, radius, line)
            }
        }
    }

    private fun average(start: Int, step: Int, count: Int, radius: Int, line: FloatArray) {
        var sum = 0f
        for (index in -radius..radius) sum += colors[start + index.coerceIn(0, count - 1) * step]
        for (index in 0 until count) {
            line[index] = sum / (2 * radius + 1)
            sum += colors[start + min(index + radius + 1, count - 1) * step] - colors[start + max(index - radius, 0) * step]
        }
        for (index in 0 until count) colors[start + index * step] = line[index]
    }

    /** [x] and [y] are pixels of the original. Moves the pixel at [at] towards the blurred one. */
    fun mix(pixels: FloatArray, at: Int, x: Float, y: Float, amount: Float) {
        val placeX = (x / scale - 0.5f).coerceIn(0f, width - 1.001f)
        val placeY = (y / scale - 0.5f).coerceIn(0f, height - 1.001f)
        val left = placeX.toInt()
        val top = placeY.toInt()
        val u = placeX - left
        val v = placeY - top
        val index = (top * width + left) * 4
        fun value(part: Int) = (colors[index + part] * (1 - u) + colors[index + 4 + part] * u) * (1 - v) +
            (colors[index + width * 4 + part] * (1 - u) + colors[index + width * 4 + 4 + part] * u) * v
        val weight = value(3)
        for (part in 0..2) pixels[at + part] += (value(part) / weight - pixels[at + part]) * amount
    }
}

private class Strip(
    private val source: PixelSource, private val edits: PhotoEdits, private val geometry: Geometry, private val look: Look, private val locals: List<Part>,
) {
    private val width = geometry.width
    private val height = geometry.height

    /** Distances in the original count for less when the photo is shown small, so that the preview shows what will be saved. */
    private val detail = max(1, (max(width, height) / 3000f).roundToInt())
    private val needsAround = edits.noise > 0 || edits.colorNoise > 0 || edits.fringes > 0 || edits.sharpness > 0 || locals.any { it.edit.sharpness != 0f }
    private val border = if (needsAround) AROUND * detail else 0

    fun render(top: Int, rows: Int): IntArray {
        val from = max(0, top - border)
        val until = min(height, top + rows + border)
        val input = FloatArray(width * (until - from) * 3)
        val places = FloatArray(width * (until - from) * 2)
        read(from, until, input, places)
        val clean = if (needsAround) FloatArray(width * rows * 3) else input
        if (needsAround) for (row in 0 until rows) for (column in 0 until width) {
            polish(input, column, top + row - from, until - from, places, clean, (row * width + column) * 3)
        }
        val output = IntArray(width * rows)
        for (row in 0 until rows) for (column in 0 until width) {
            val index = row * width + column
            val place = (row + top - from) * width + column
            output[index] = finish(clean, index * 3, places[place * 2], places[place * 2 + 1], column, top + row)
        }
        return output
    }

    private fun read(from: Int, until: Int, input: FloatArray, places: FloatArray) {
        val place = FloatArray(2)
        val corners = FloatArray(12)
        var index = 0
        for (row in from until until) for (column in 0 until width) {
            geometry.map(column, row, place)
            val x = place[0].coerceIn(0f, source.width - 1f)
            val y = place[1].coerceIn(0f, source.height - 1f)
            places[index * 2] = x
            places[index * 2 + 1] = y
            if (geometry.isExact) source.read(x.roundToInt(), y.roundToInt(), input, index * 3)
            else {
                val left = x.toInt()
                val above = y.toInt()
                val right = min(left + 1, source.width - 1)
                val below = min(above + 1, source.height - 1)
                source.read(left, above, corners, 0)
                source.read(right, above, corners, 3)
                source.read(left, below, corners, 6)
                source.read(right, below, corners, 9)
                val u = x - left
                val v = y - above
                for (color in 0..2) {
                    input[index * 3 + color] = (corners[color] * (1 - u) + corners[3 + color] * u) * (1 - v) +
                        (corners[6 + color] * (1 - u) + corners[9 + color] * u) * v
                }
            }
            index++
        }
    }

    /** Removes noise and sharpens, which both look at the pixels around. */
    private fun polish(input: FloatArray, column: Int, row: Int, rows: Int, places: FloatArray, into: FloatArray, at: Int) {
        val middle = (row * width + column) * 3
        val r = input[middle]
        val g = input[middle + 1]
        val b = input[middle + 2]
        val light = luma(r, g, b)
        var sharpness = edits.sharpness
        for (part in locals) if (part.edit.sharpness != 0f) {
            val local = part.edit
            val place = middle / 3 * 2
            val strength = local.strength(places[place] / source.width, places[place + 1] / source.height, r, g, b)
            sharpness += local.sharpness * strength
        }
        var weights = 0f
        var smooth = 0f
        var plain = 0f
        var near = 0f
        var red = 0f
        var blue = 0f
        for (down in -AROUND..AROUND) for (across in -AROUND..AROUND) {
            val x = (column + across * detail).coerceIn(0, width - 1)
            val y = (row + down * detail).coerceIn(0, rows - 1)
            val other = (y * width + x) * 3
            val otherLight = luma(input[other], input[other + 1], input[other + 2])
            val difference = (otherLight - light) / (6f + 40f * edits.noise)
            val weight = KERNEL[(down + AROUND) * (2 * AROUND + 1) + across + AROUND] * exp(-difference * difference)
            weights += weight
            smooth += otherLight * weight
            plain += otherLight
            red += input[other] - otherLight
            blue += input[other + 2] - otherLight
            if (abs(down) + abs(across) == 1) near += otherLight
        }
        val count = (2 * AROUND + 1) * (2 * AROUND + 1)
        var newLight = light + (smooth / weights - light) * edits.noise
        // Limited, so that hard edges get no glowing outlines.
        if (sharpness > 0) newLight += ((light - near / 4) * sharpness * 1.2f).coerceIn(-24f, 24f)
        val blur = (-sharpness).coerceIn(0f, 1f)
        newLight += (plain / count - newLight) * blur
        // Coloured specks go by taking the colour from around, while the brightness stays sharp.
        val redness = (r - light) + (red / count - (r - light)) * max(edits.colorNoise, blur)
        val blueness = (b - light) + (blue / count - (b - light)) * max(edits.colorNoise, blur)
        var newRed = newLight + redness
        var newBlue = newLight + blueness
        var newGreen = (newLight - newRed * 0.2126f - newBlue * 0.0722f) / 0.7152f
        if (edits.fringes > 0) {
            // Purple and green lines only appear where bright meets dark.
            val edge = soft(abs(plain / count - light) / 40f) * edits.fringes
            val purple = min(newRed, newBlue) - newGreen
            val strange = if (abs(purple) > 8) edge else 0f
            newRed += (newLight - newRed) * strange
            newBlue += (newLight - newBlue) * strange
            newGreen += (newLight - newGreen) * strange
        }
        into[at] = newRed
        into[at + 1] = newGreen
        into[at + 2] = newBlue
    }

    private fun finish(pixels: FloatArray, at: Int, x: Float, y: Float, column: Int, row: Int): Int {
        // Parts come first, so that a dark sky keeps the shades that brightening the whole photo would lose.
        for (part in locals) {
            val local = part.edit
            if (part.look.changesNothing && part.soft == null) continue
            val r = pixels[at]
            val g = pixels[at + 1]
            val b = pixels[at + 2]
            val strength = local.strength(x / source.width, y / source.height, r, g, b)
            if (strength < 0.004f) continue
            part.soft?.mix(pixels, at, x, y, min(1f, local.blur * 4))
            if (!part.look.changesNothing) part.look.change(pixels, at, x, y)
            pixels[at] = r + (pixels[at] - r) * strength
            pixels[at + 1] = g + (pixels[at + 1] - g) * strength
            pixels[at + 2] = b + (pixels[at + 2] - b) * strength
        }
        if (!look.changesNothing) look.change(pixels, at, x, y)
        var shade = 1f
        if (edits.vignette != 0f) {
            val across = (column - width / 2f) / (width / 2f)
            val down = (row - height / 2f) / (height / 2f)
            val distance = (across * across * width * width + down * down * height * height) / (width.toFloat() * width + height.toFloat() * height)
            shade = 1 - edits.vignette * 0.75f * distance * distance
        }
        var grain = 0f
        if (edits.grain > 0) {
            val light = luma(pixels[at], pixels[at + 1], pixels[at + 2]) / 255f
            // Film shows its grain most in the middle tones. It belongs to the photo, so it does not move when that is changed.
            grain = noiseAt((x / source.width * 3000).toInt(), (y / source.height * 3000).toInt()) * edits.grain * 34f * sqrt((light * (1 - light)).coerceIn(0f, 0.25f)) * 2
        }
        return 0xff000000.toInt() or (byte(pixels[at] * shade + grain) shl 16) or (byte(pixels[at + 1] * shade + grain) shl 8) or byte(pixels[at + 2] * shade + grain)
    }

    private fun byte(value: Float) = value.roundToInt().coerceIn(0, 255)

    /** Looks random, but is always the same at the same place. From -1 to 1. */
    private fun noiseAt(x: Int, y: Int): Float {
        var hash = x * 374761393 + y * 668265263
        hash = (hash xor (hash ushr 13)) * 1274126177
        return ((hash xor (hash ushr 16)) and 0xffff) / 32768f - 1
    }

    private companion object {
        const val AROUND = 2
        val KERNEL = FloatArray(25) { index ->
            val across = index % 5 - 2
            val down = index / 5 - 2
            exp(-(across * across + down * down) / 4f)
        }
    }
}

private const val STRIP_ROWS = 128

/**
 * Paints what [local] selects in red over the edited photo, about [size] pixels large. Everything else is
 * transparent. [photo] is the original.
 */
internal fun maskOverlay(photo: Bitmap, edits: PhotoEdits, local: LocalEdit, size: Int = 720): Bitmap {
    val scale = min(1f, size / max(photo.width, photo.height).toFloat())
    val small = if (scale >= 1) photo else Bitmap.createScaledBitmap(photo, max(2, (photo.width * scale).roundToInt()), max(2, (photo.height * scale).roundToInt()), true)
    val source = bitmapSource(small)
    val geometry = Geometry(edits, small.width, small.height)
    val place = FloatArray(2)
    val color = FloatArray(3)
    val marks = IntArray(geometry.width * geometry.height)
    for (row in 0 until geometry.height) for (column in 0 until geometry.width) {
        geometry.map(column, row, place)
        val x = place[0].coerceIn(0f, small.width - 1f)
        val y = place[1].coerceIn(0f, small.height - 1f)
        source.read(x.roundToInt(), y.roundToInt(), color, 0)
        val strength = local.strength((x + 0.5f) / small.width, (y + 0.5f) / small.height, color[0], color[1], color[2])
        marks[row * geometry.width + column] = ((strength * 150).roundToInt() shl 24) or 0xff2d55
    }
    return Bitmap.createBitmap(marks, geometry.width, geometry.height, Bitmap.Config.ARGB_8888)
}

/** Translates between places in the original and in the edited photo, both from 0 to 1. */
internal class PlaceMap(edits: PhotoEdits, private val width: Int, private val height: Int) {
    private val geometry = Geometry(edits, width, height)
    private val place = FloatArray(2)

    fun toOriginal(x: Float, y: Float): Pair<Float, Float> {
        // Works on whole pixels, which is exact enough for a finger.
        geometry.map((x * geometry.width).roundToInt(), (y * geometry.height).roundToInt(), place)
        return (place[0] + 0.5f) / width to (place[1] + 0.5f) / height
    }

    fun toResult(x: Float, y: Float): Pair<Float, Float> {
        geometry.find(x * width - 0.5f, y * height - 0.5f, place)
        return (place[0] + 0.5f) / geometry.width to (place[1] + 0.5f) / geometry.height
    }
}

/** What [local] selects, on a transparent background, and enlarged if it is small. [photo] is the original. */
internal fun cutOut(photo: Bitmap, local: LocalEdit): Bitmap {
    val width = photo.width
    val height = photo.height
    val colors = IntArray(width * height).also { photo.getPixels(it, 0, width, 0, 0, width, height) }
    var left = width
    var top = height
    var right = -1
    var bottom = -1
    for (index in colors.indices) {
        val color = colors[index]
        val x = index % width
        val y = index / width
        val strength = local.strength((x + 0.5f) / width, (y + 0.5f) / height, (color shr 16 and 0xff).toFloat(), (color shr 8 and 0xff).toFloat(), (color and 0xff).toFloat())
        if (strength > 0.5f) {
            left = min(left, x)
            right = max(right, x)
            top = min(top, y)
            bottom = max(bottom, y)
        }
        // A trace of the rest stays, so that one sees where the part is.
        colors[index] = (color and 0xffffff) or ((strength * 215 + 40).roundToInt() shl 24)
    }
    val whole = Bitmap.createBitmap(colors, width, height, Bitmap.Config.ARGB_8888)
    if (right < left) return whole
    val side = (max(right - left, bottom - top) * 1.25f).roundToInt().coerceIn(24, min(width, height))
    return Bitmap.createBitmap(
        whole, ((left + right - side) / 2).coerceIn(0, width - side), ((top + bottom - side) / 2).coerceIn(0, height - side), side, side,
    )
}
