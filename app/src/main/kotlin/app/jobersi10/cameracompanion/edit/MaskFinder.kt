package app.jobersi10.cameracompanion.edit

import android.content.Context
import android.graphics.Bitmap
import app.jobersi10.cameracompanion.core.Body
import app.jobersi10.cameracompanion.core.BoxKind
import app.jobersi10.cameracompanion.core.FocusBox
import app.jobersi10.cameracompanion.gestures.BodyFinder
import app.jobersi10.cameracompanion.gestures.CloseFaceFinder
import app.jobersi10.cameracompanion.gestures.PersonCutter
import app.jobersi10.cameracompanion.gestures.ThingFinder
import app.jobersi10.cameracompanion.gestures.ThingMask
import app.jobersi10.cameracompanion.tracking.CutKind
import app.jobersi10.cameracompanion.tracking.SubjectMasker
import java.util.PriorityQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Finds parts of a photo by itself. Everything runs on this phone, and nothing leaves it. */
interface PartFinder : AutoCloseable {
    /** All of these are null when nothing was found or this phone cannot do it. */
    suspend fun subject(photo: Bitmap): MaskGrid?
    suspend fun sky(photo: Bitmap): MaskGrid?

    /** [x] and [y] are parts of the photo, from 0 to 1. */
    suspend fun thing(photo: Bitmap, x: Float, y: Float): MaskGrid?

    /** Like [thing] for somebody who zoomed in, so that only these parts of the [width] and [height] of the photo are on the screen. They mean something smaller. */
    suspend fun detail(photo: Bitmap, x: Float, y: Float, width: Float, height: Float): MaskGrid? = thing(photo, x, y)
}

class MaskFinder(context: Context) : PartFinder {
    private val things = ThingFinder(context)
    private val bodies = BodyFinder(context)
    private val faces = CloseFaceFinder(context)
    private val persons = PersonCutter(context)
    private val subjects = SubjectMasker(context, CutKind.Subject)
    private val skies = SubjectMasker(context, CutKind.Sky)
    private val oneAtATime = Mutex()

    /** People first, because photos with people are about them. Else what stands out, or what is in focus. */
    override suspend fun subject(photo: Bitmap): MaskGrid? {
        val people = work { people(photo) }
        if (people != null && people.grid != null) return people.grid
        val found = find(photo, CutKind.Subject, subjects)
        return work {
            val focus = Focus.of(photo)
            focus.insteadOf(found)?.let { refine(photo, it, focus.width, focus.height) }?.takeIf { it.coverage > LEAST }
        } ?: found
    }

    /**
     * The network for subjects cuts people out best, with their hair and what they hold. So it is asked first, and only if it left out
     * somebody, each of them is selected like with a tap on the head and the chest.
     */
    private fun people(photo: Bitmap): Found? {
        val small = photo.forNetwork()
        val seen = bodies.find(small).orEmpty()
        val near = faces.find(small).filter { face -> seen.none { it.isAt(face.centerX, face.centerY) } }.map(Body::ofFace)
        val all = (seen + near).filter { it.head.height > SMALLEST_HEAD }.sortedByDescending { it.head.height }.take(MOST_PEOPLE)
        if (all.isEmpty()) return null
        fun MaskGrid.holds(body: Body) = at(body.head.centerX, body.head.centerY) > 0.5f
        val usual = subjects.cut(photo.pixels(CutKind.Subject.side, CutKind.Subject.side))?.takeIf(::isSure)?.let { refine(photo, it, CutKind.Subject.side, CutKind.Subject.side) }
        if (usual != null && all.all { usual.holds(it) }) return Found(usual)
        cutOut(photo, small, all)?.let { return Found(it) }
        var sum: FloatArray? = null
        var width = 0
        var height = 0
        for (body in all) {
            val chest = things.at(small, body.chest.centerX.coerceIn(0f, 1f), (body.chest.centerY + body.chest.height / 4).coerceIn(0f, 1f)) ?: return null
            val head = things.at(small, body.head.centerX.coerceIn(0f, 1f), body.head.centerY.coerceIn(0f, 1f)) ?: return null
            val both = FloatArray(chest.values.size) { max(chest.values[it], head.values[it]) }
            // A tree or a coat that was taken for somebody has no outline like this.
            if (both.count { it > 0.5f } > both.size * MOST_OF_A_PHOTO) continue
            width = chest.width
            height = chest.height
            sum = sum?.let { before -> FloatArray(both.size) { max(before[it], both[it]) } } ?: both
        }
        return Found(sum?.let { refine(photo, it, width, height) }?.takeIf { it.coverage > LEAST })
    }

    /** Everybody at once, each with their own outline. Null if one of them was not found this way. */
    private fun cutOut(photo: Bitmap, small: Bitmap, all: List<Body>): MaskGrid? {
        val masks = persons.masks(small)?.takeIf { it.isNotEmpty() } ?: return null
        val theirs = all.map { body ->
            val x = body.chest.centerX.coerceIn(0f, 1f)
            val y = (body.chest.centerY + body.chest.height / 4).coerceIn(0f, 1f)
            val mine = masks.maxBy { it.at(x, y) }.takeIf { it.at(x, y) > ON_SOMEBODY } ?: return null
            onlyThem(mine, emptyList(), things.at(small, x, y))
        }
        val sum = FloatArray(theirs.first().size) { at -> theirs.maxOf { it[at] } }
        return refine(photo, sum, masks.first().width, masks.first().height).takeIf { it.coverage > LEAST }
    }

    private class Found(val grid: MaskGrid?)

    override suspend fun sky(photo: Bitmap): MaskGrid? = find(photo, CutKind.Sky, skies)

    private suspend fun find(photo: Bitmap, kind: CutKind, masker: SubjectMasker) = work {
        masker.cut(photo.pixels(kind.side, kind.side))?.takeIf { kind != CutKind.Subject || isSure(it) }?.let { refine(photo, it, kind.side, kind.side) }?.takeIf { it.coverage > LEAST }
    }

    /**
     * The one person under the finger, and nobody beside or behind them. In the whole photo, somebody small is only a few places large
     * for the network, so it looks closer as long as all of them still fits.
     */
    private fun person(photo: Bitmap, x: Float, y: Float): MaskGrid? {
        var best: FloatArray? = null
        val grid = gridOf(photo)
        for (share in CLOSER) {
            val part = PhotoPart.around(x, y, share)
            val picture = part.of(photo).forNetwork()
            val (insideX, insideY) = part.inside(x, y)
            val everybody = persons.masks(picture) ?: return null
            val mine = everybody.maxByOrNull { it.at(insideX, insideY) }?.takeIf { it.at(insideX, insideY) > ON_SOMEBODY } ?: continue
            if (best != null && part.cutsOff(mine)) break
            val answer = onlyThem(mine, everybody - mine, things.at(picture, insideX, insideY))
            best = part.spread(answer, mine.width, grid.first, grid.second)
            if (answer.count { it > 0.5f } > answer.size * LARGE_ENOUGH) break
        }
        return best?.let { refine(photo, it, grid.first, grid.second) }?.takeIf { it.coverage > LEAST / 20 }
    }

    /** Only what is on the screen counts. Somebody who does not fit there was not meant as a whole, but their shirt or their hand. */
    override suspend fun detail(photo: Bitmap, x: Float, y: Float, width: Float, height: Float): MaskGrid? = work {
        val part = PhotoPart.around(x, y, width, height)
        val picture = part.of(photo).forNetwork()
        val (insideX, insideY) = part.inside(x, y)
        val grid = gridOf(photo, FINE_MASK)
        fun finish(answer: FloatArray, answerWidth: Int) = refine(photo, part.spread(answer, answerWidth, grid.first, grid.second), grid.first, grid.second, FINE_MASK)
        val everybody = persons.masks(picture).orEmpty()
        val mine = everybody.maxByOrNull { it.at(insideX, insideY) }?.takeIf { it.at(insideX, insideY) > ON_SOMEBODY && !part.cutsOff(it) }
        val seen = things.at(picture, insideX, insideY)
        if (mine != null) return@work finish(onlyThem(mine, everybody - mine, seen), mine.width)
        val thing = seen?.let { ThingMask(it.width, it.height, connectedWith(withoutSurroundings(picture, certain(it.values), it.width, insideX, insideY), it.width, insideX, insideY)) }
        val holds = thing != null && thing.at(insideX, insideY) > 0.3f
        if (holds && !part.cutsOff(thing)) return@work finish(thing.values, thing.width)
        // It goes on beyond the screen, so it is only the place around the finger, up to the next edge.
        val zone = zoneAround(picture, insideX, insideY)
        val answer = FloatArray(zone.width * zone.height) { at ->
            val column = (at % zone.width + 0.5f) / zone.width
            val row = (at / zone.width + 0.5f) / zone.height
            zone.at(column, row) * if (holds) thing.at(column, row) else 1f
        }
        finish(answer, zone.width)
    }

    override suspend fun thing(photo: Bitmap, x: Float, y: Float): MaskGrid? = work {
        person(photo, x, y)?.let { return@work it }
        val found = things.at(photo.forNetwork(), x, y)?.let { refine(photo, connectedWith(withoutSurroundings(photo, certain(it.values), it.width, x, y), it.width, x, y), it.width, it.height) }
        found?.takeIf { it.coverage > LEAST / 20 && it.at(x, y) > 0.3f } ?: zoneAround(photo, x, y)
    }

    @Volatile
    private var isClosed = false

    private suspend fun <T> work(block: () -> T?): T? = withContext(Dispatchers.Default) { oneAtATime.withLock { if (isClosed) null else block() } }

    /** A network that is still at work cannot be interrupted. Taking it away from under itself would crash the app, so this waits for it. */
    override fun close() {
        isClosed = true
        CoroutineScope(Dispatchers.Default).launch {
            oneAtATime.withLock {
                things.close()
                bodies.close()
                faces.close()
                persons.close()
                subjects.close()
                skies.close()
            }
        }
    }

    private companion object {
        /** Less than this part of a photo is no subject and no sky. */
        const val LEAST = 0.004f

        /** Smaller people, as parts of the height of the photo, only walk through it. */
        const val SMALLEST_HEAD = 0.035f
        const val MOST_PEOPLE = 3

        /** Parts of the longer side of the photo. */
        val CLOSER = listOf(1f, 0.6f, 0.35f)
        const val ON_SOMEBODY = 0.5f

        /** Somebody who fills this much of the picture is not found any better by looking closer. */
        const val LARGE_ENOUGH = 0.18f
        const val MOST_OF_A_PHOTO = 0.85f
    }
}

/** A cut-out of a photo, in parts of it from 0 to 1. */
internal class PhotoPart(private val left: Float, private val top: Float, private val width: Float, private val height: Float) {
    fun inside(x: Float, y: Float) = ((x - left) / width).coerceIn(0f, 1f) to ((y - top) / height).coerceIn(0f, 1f)

    fun of(photo: Bitmap): Bitmap {
        if (width == 1f && height == 1f) return photo
        val x = (left * photo.width).toInt()
        val y = (top * photo.height).toInt()
        return Bitmap.createBitmap(photo, x, y, (width * photo.width).toInt().coerceIn(1, photo.width - x), (height * photo.height).toInt().coerceIn(1, photo.height - y))
    }

    /** Whether somebody goes on beyond an edge of this part, where the photo itself does not end. */
    fun cutsOff(mask: ThingMask): Boolean {
        fun isOver(count: Int, place: (Int) -> Int) = (0 until count).count { mask.values[place(it)] > 0.5f } > count * 0.02f
        return left > 0f && isOver(mask.height) { it * mask.width } || left + width < 0.999f && isOver(mask.height) { it * mask.width + mask.width - 1 } ||
            top > 0f && isOver(mask.width) { it } || top + height < 0.999f && isOver(mask.width) { (mask.height - 1) * mask.width + it }
    }

    /** Puts an [answer] for this part where it belongs in the whole photo. */
    fun spread(answer: FloatArray, answerWidth: Int, gridWidth: Int, gridHeight: Int): FloatArray {
        val answerHeight = answer.size / answerWidth
        return FloatArray(gridWidth * gridHeight) { at ->
            val x = ((at % gridWidth + 0.5f) / gridWidth - left) / width
            val y = ((at / gridWidth + 0.5f) / gridHeight - top) / height
            if (x !in 0f..1f || y !in 0f..1f) 0f else answer[(y * answerHeight).toInt().coerceAtMost(answerHeight - 1) * answerWidth + (x * answerWidth).toInt().coerceAtMost(answerWidth - 1)]
        }
    }

    companion object {
        /** A part of this size, with this place as close to its middle as the edges allow. */
        fun around(x: Float, y: Float, width: Float, height: Float = width) = PhotoPart((x - width / 2).coerceIn(0f, 1 - width), (y - height / 2).coerceIn(0f, 1 - height), width, height)
    }
}

private fun gridOf(photo: Bitmap, size: Float = MASK_SIZE): Pair<Int, Int> {
    val scale = min(1f, size / max(photo.width, photo.height))
    return max(2, (photo.width * scale).roundToInt()) to max(2, (photo.height * scale).roundToInt())
}

/**
 * One person, from two opinions: [mine] knows whose arm it is, but is rough at the edges. [thing] is exact there, but takes somebody
 * else's trousers along if they look alike. Places that belong to one of the [others] rather than to them are left out.
 */
internal fun onlyThem(mine: ThingMask, others: List<ThingMask>, thing: ThingMask?) = FloatArray(mine.values.size) { at ->
    val x = (at % mine.width + 0.5f) / mine.width
    val y = (at / mine.width + 0.5f) / mine.height
    val own = mine.values[at]
    if (others.any { it.at(x, y) > own }) 0f
    else ((own * 0.65f + (thing?.at(x, y) ?: own) * 0.35f - 0.4f) / 0.2f).coerceIn(0f, 1f)
}

internal fun Bitmap.pixels(width: Int, height: Int): IntArray {
    val small = Bitmap.createScaledBitmap(this, width, height, true)
    return IntArray(width * height).also { small.getPixels(it, 0, width, 0, 0, width, height) }
}

/**
 * A zone around this place, for walls, trees, sky and everything else that is no single thing. It spreads evenly, and every edge
 * on its way makes it end earlier, as does everything that has another colour than where it began. So a building ends at the grass, also
 * where one fades into the other.
 */
internal fun zoneAround(photo: Bitmap, x: Float, y: Float): MaskGrid {
    val scale = min(1f, ZONE_GRID / max(photo.width, photo.height))
    val width = max(2, (photo.width * scale).roundToInt())
    val height = max(2, (photo.height * scale).roundToInt())
    val colors = photo.pixels(width, height)
    val planes = List(3) { plane -> FloatArray(colors.size) { (colors[it] shr (16 - 8 * plane) and 0xff) / 255f }.averaged(width, height, 2) }
    val step = 1f / max(width, height)
    val strange = strangeness(planes, width, height, x, y)
    val ways = FloatArray(colors.size) { Float.MAX_VALUE }
    val start = (y * height).toInt().coerceIn(0, height - 1) * width + (x * width).toInt().coerceIn(0, width - 1)
    ways[start] = 0f
    val waiting = PriorityQueue<Pair<Float, Int>>(64, compareBy { it.first })
    waiting.add(0f to start)
    while (true) {
        val (way, at) = waiting.poll() ?: break
        if (way > ways[at]) continue
        for (down in -1..1) for (right in -1..1) {
            val column = at % width + right
            val row = at / width + down
            if (right == 0 && down == 0 || column !in 0 until width || row !in 0 until height) continue
            val next = row * width + column
            val length = if (right != 0 && down != 0) 1.414f else 1f
            val change = planes.maxOf { abs(it[next] - it[at]) }
            val longer = way + length * step + EDGES_COUNT * max(0f, change - CALM * length) + STRANGERS_COUNT * strange[next] * length
            if (longer < ways[next] && longer < ZONE) {
                ways[next] = longer
                waiting.add(longer to next)
            }
        }
    }
    return refine(photo, FloatArray(ways.size) { ((ZONE - ways[it]) / (ZONE * 0.2f)).coerceIn(0f, 1f) }, width, height)
}

/** How much the colour of each place differs from everything right beside this one. Brightness counts less, because shadows fall on everything. */
private fun strangeness(planes: List<FloatArray>, width: Int, height: Int, x: Float, y: Float): FloatArray {
    val (red, green, blue) = planes
    val light = FloatArray(red.size) { (red[it] + green[it] + blue[it]) / 3 * LIGHT_COUNTS }
    val warm = FloatArray(red.size) { red[it] - green[it] }
    val cold = FloatArray(red.size) { blue[it] - green[it] }
    val column = (x * width).toInt().coerceIn(0, width - 1)
    val row = (y * height).toInt().coerceIn(0, height - 1)
    val near = (max(0, row - NEAR)..min(height - 1, row + NEAR)).flatMap { r -> (max(0, column - NEAR)..min(width - 1, column + NEAR)).map { r * width + it } }
    return FloatArray(red.size) { at ->
        val least = near.minOf { abs(light[at] - light[it]) + abs(warm[at] - warm[it]) + abs(cold[at] - cold[it]) }
        max(0f, least - ALIKE)
    }
}

private const val NEAR = 3
private const val LIGHT_COUNTS = 0.35f
private const val ALIKE = 0.05f

/** More than this leaves holes in grass and leaves. Compared on sixteen places in public photos. */
private const val STRANGERS_COUNT = 0.25f

private const val ZONE_GRID = 256f

/** How far a zone reaches where there are no edges, as a part of the longer side of the photo. */
private const val ZONE = 0.17f
private const val EDGES_COUNT = 0.55f
private const val CALM = 0.012f

/** Leaves out what the network is not fairly sure about. That is mostly what stands right beside the thing, such as the hedge in front of a house. */
internal fun certain(answer: FloatArray) = FloatArray(answer.size) { ((answer[it] - DOUBTFUL) / (CERTAIN - DOUBTFUL)).coerceIn(0f, 1f) }

private const val DOUBTFUL = 0.4f
private const val CERTAIN = 0.8f

/**
 * Leaves out parts that look like what lies around the thing, and unlike the rest of it, such as grass below a hedge. A network can be
 * certain of those and wrong. What is near the tap says most about how the thing looks.
 */
internal fun withoutSurroundings(photo: Bitmap, answer: FloatArray, answerWidth: Int, x: Float, y: Float): FloatArray {
    val answerHeight = answer.size / answerWidth
    val scale = min(1f, COLOUR_GRID / max(photo.width, photo.height))
    val width = max(2, (photo.width * scale).roundToInt())
    val height = max(2, (photo.height * scale).roundToInt())
    val colors = photo.pixels(width, height)
    val (red, green, blue) = List(3) { plane -> FloatArray(colors.size) { (colors[it] shr (16 - 8 * plane) and 0xff) / 255f }.averaged(width, height, 1) }
    val mask = FloatArray(colors.size) { at ->
        val column = ((at % width + 0.5f) / width * answerWidth).toInt().coerceIn(0, answerWidth - 1)
        val row = ((at / width + 0.5f) / height * answerHeight).toInt().coerceIn(0, answerHeight - 1)
        if (answer[row * answerWidth + column] > 0.5f) 1f else 0f
    }
    val area = mask.sum()
    val wide = mask.averaged(width, height, (max(width, height) * AROUND).roundToInt())
    val close = mask.averaged(width, height, 2)
    val around = FloatArray(mask.size) { if (wide[it] > 0.001f && close[it] < 0.001f) 1f else 0f }
    if (area < 1 || around.sum() < mask.size * 0.005f) return answer
    val reach = 0.6f * sqrt(area / PI.toFloat())
    val inside = FloatArray(mask.size) { at ->
        val right = (at % width - x * width) / reach
        val down = (at / width - y * height) / reach
        mask[at] * max(0.1f, exp(-(right * right + down * down)))
    }
    val shades = IntArray(mask.size) { at ->
        fun step(difference: Float) = ((difference + 1) * COLOUR_STEPS / 2).toInt().coerceIn(0, COLOUR_STEPS - 1)
        val light = ((red[at] + green[at] + blue[at]) / 6 * LIGHT_STEPS).toInt().coerceIn(0, LIGHT_STEPS - 1)
        (light * COLOUR_STEPS + step(red[at] - green[at])) * COLOUR_STEPS + step(blue[at] - green[at])
    }
    val within = shares(shades, inside)
    val beside = shares(shades, around)
    // A colour that is neither here nor there says nothing.
    val belongs = FloatArray(mask.size) { (within[shades[it]] + 1e-5f) / (within[shades[it]] + beside[shades[it]] + 2e-5f) }.averaged(width, height, 3)
    return FloatArray(answer.size) { at ->
        val column = ((at % answerWidth + 0.5f) / answerWidth * width).toInt().coerceIn(0, width - 1)
        val row = ((at / answerWidth + 0.5f) / answerHeight * height).toInt().coerceIn(0, height - 1)
        answer[at] * ((belongs[row * width + column] - 0.3f) / 0.1f).coerceIn(0f, 1f)
    }
}

/** How much of all the [weights] falls on each shade and, a little, on those next to it. */
private fun shares(shades: IntArray, weights: FloatArray): FloatArray {
    var counts = FloatArray(LIGHT_STEPS * COLOUR_STEPS * COLOUR_STEPS)
    for (at in shades.indices) counts[shades[at]] += weights[at]
    for ((step, size) in listOf(1 to COLOUR_STEPS, COLOUR_STEPS to COLOUR_STEPS, COLOUR_STEPS * COLOUR_STEPS to LIGHT_STEPS)) {
        val before = counts
        counts = FloatArray(before.size) { at ->
            val place = at / step % size
            (2 * before[at] + (if (place > 0) before[at - step] else before[at]) + (if (place < size - 1) before[at + step] else before[at])) / 4
        }
    }
    val sum = weights.sum()
    return FloatArray(counts.size) { counts[it] / sum }
}

private const val COLOUR_GRID = 384f
private const val COLOUR_STEPS = 64
private const val LIGHT_STEPS = 6

/** How far the surroundings reach, as a part of the longer side of the photo. */
private const val AROUND = 0.07f

/** Only what is connected with this place. A network also picks up things elsewhere that look alike. */
internal fun connectedWith(answer: FloatArray, width: Int, x: Float, y: Float): FloatArray {
    val height = answer.size / width
    val start = (y * height).toInt().coerceIn(0, height - 1) * width + (x * width).toInt().coerceIn(0, width - 1)
    val kept = FloatArray(answer.size)
    if (answer[start] < CONNECTS) return kept
    val waiting = ArrayDeque(listOf(start))
    kept[start] = answer[start]
    while (waiting.isNotEmpty()) {
        val at = waiting.removeFirst()
        val column = at % width
        for (next in intArrayOf(if (column > 0) at - 1 else -1, if (column < width - 1) at + 1 else -1, at - width, at + width)) {
            if (next !in answer.indices || kept[next] > 0f || answer[next] < CONNECTS) continue
            kept[next] = answer[next]
            waiting.addLast(next)
        }
    }
    return kept
}

private const val CONNECTS = 0.2f

/**
 * The box around the thing at this place, for following it. Null if the network found nothing of a useful size there, or took one of the
 * [heads] along, which would soon be all that is recognised.
 */
internal fun boxAround(mask: ThingMask, x: Float, y: Float, heads: List<FocusBox>): FocusBox? {
    val thing = connectedWith(FloatArray(mask.values.size) { at -> mask.values[at].takeIf { it > 0.5f } ?: 0f }, mask.width, x, y)
    val places = thing.indices.filter { thing[it] > 0f }.ifEmpty { return null }
    val left = places.minOf { it % mask.width } / mask.width.toFloat()
    val right = (places.maxOf { it % mask.width } + 1) / mask.width.toFloat()
    val top = places.first() / mask.width / mask.height.toFloat()
    val bottom = (places.last() / mask.width + 1) / mask.height.toFloat()
    val cut = ThingMask(mask.width, mask.height, thing)
    if (heads.any { cut.at(it.centerX, it.centerY) > 0f }) return null
    return FocusBox(BoxKind.Tracking, true, (left + right) / 2, (top + bottom) / 2, right - left, bottom - top).takeIf { it.width in 0.03f..0.7f && it.height in 0.05f..0.75f }
}

/**
 * Whether the network for subjects means it. Of a real subject, it is certain about most places. In a landscape it is half certain of
 * many things. With public photos, the former gave 0.4 and more, and the latter less than 0.1.
 */
internal fun isSure(answer: FloatArray): Boolean {
    val touched = answer.count { it > 0.1f }
    return touched > 0 && answer.count { it > 0.8f } > touched * 0.25f
}

private fun Bitmap.forNetwork(): Bitmap {
    val scale = 1024f / max(width, height)
    val small = if (scale >= 1) this else Bitmap.createScaledBitmap(this, (width * scale).roundToInt(), (height * scale).roundToInt(), true)
    return if (small.config == Bitmap.Config.ARGB_8888) small else small.copy(Bitmap.Config.ARGB_8888, false)
}

/**
 * Networks answer in coarse steps. This fits the edges of their [answer] to those in the photo, with a guided
 * filter: inside a small window, the mask may only change where the brightness of the photo does.
 */
internal fun refine(photo: Bitmap, answer: FloatArray, answerWidth: Int, answerHeight: Int, size: Float = MASK_SIZE): MaskGrid {
    val scale = min(1f, size / max(photo.width, photo.height).toFloat())
    val width = max(2, (photo.width * scale).roundToInt())
    val height = max(2, (photo.height * scale).roundToInt())
    val colors = photo.pixels(width, height)
    val coarse = MaskGrid(answerWidth, answerHeight, ByteArray(answer.size) { (answer[it].coerceIn(0f, 1f) * 255).roundToInt().toByte() })
    var mask = FloatArray(width * height) { coarse.at((it % width + 0.5f) / width, (it / width + 0.5f) / height) }
    val planes = List(3) { plane -> FloatArray(colors.size) { (colors[it] shr (16 - 8 * plane) and 0xff) / 255f } }
    // Each round comes closer to the edges, because the next one starts from a better mask.
    repeat(ROUNDS) { mask = fitted(mask, planes, width, height) }
    return MaskGrid(width, height, ByteArray(mask.size) { (mask[it] * 255).roundToInt().toByte() })
}

private fun fitted(mask: FloatArray, planes: List<FloatArray>, width: Int, height: Int): FloatArray {
    // Each colour finds edges that the others miss. Where one of them explains the mask better, it counts more.
    val sum = FloatArray(mask.size)
    val weights = FloatArray(mask.size)
    val meanMask = mask.averaged(width, height)
    for (guide in planes) {
        val meanGuide = guide.averaged(width, height)
        val both = FloatArray(mask.size) { guide[it] * mask[it] }.averaged(width, height)
        val square = FloatArray(mask.size) { guide[it] * guide[it] }.averaged(width, height)
        val slope = FloatArray(mask.size)
        val base = FloatArray(mask.size)
        for (index in mask.indices) {
            slope[index] = (both[index] - meanGuide[index] * meanMask[index]) / (square[index] - meanGuide[index] * meanGuide[index] + SMOOTHNESS)
            base[index] = meanMask[index] - slope[index] * meanGuide[index]
        }
        val slopes = slope.averaged(width, height)
        val bases = base.averaged(width, height)
        for (index in mask.indices) {
            val weight = 0.05f + abs(slopes[index])
            sum[index] += (slopes[index] * guide[index] + bases[index]) * weight
            weights[index] += weight
        }
    }
    // Half certain places are decided a little more clearly, so that the edge does not glow.
    return FloatArray(mask.size) { soft((sum[it] / weights[it] - 0.5f) * 1.2f + 0.5f) }
}

private const val ROUNDS = 3
private const val MASK_SIZE = 768f

/** For small things, which would only be a few places large otherwise. */
private const val FINE_MASK = 1280f
private const val SMOOTHNESS = 0.0008f
private const val WINDOW = 6

/** The average of the square around each place, in the same time for any size of it. */
internal fun FloatArray.averaged(width: Int, height: Int, window: Int = WINDOW): FloatArray {
    val across = FloatArray(size)
    val result = FloatArray(size)
    fun run(from: FloatArray, into: FloatArray, start: Int, step: Int, count: Int) {
        var sum = 0f
        for (index in -window..window) sum += from[start + index.coerceIn(0, count - 1) * step]
        for (index in 0 until count) {
            into[start + index * step] = sum / (2 * window + 1)
            sum += from[start + min(index + window + 1, count - 1) * step] - from[start + max(index - window, 0) * step]
        }
    }
    for (row in 0 until height) run(this, across, row * width, 1, width)
    for (column in 0 until width) run(across, result, column, width, height)
    return result
}

/** Everything that is in one of them. */
fun MaskGrid.joined(other: MaskGrid): MaskGrid = MaskGrid(width, height, ByteArray(values.size) { index ->
    max(values[index].toInt() and 0xff, (other.at((index % width + 0.5f) / width, (index / width + 0.5f) / height) * 255).roundToInt()).toByte()
})

/** What is in the first one but not in [other]. */
fun MaskGrid.without(other: MaskGrid): MaskGrid = MaskGrid(width, height, ByteArray(values.size) { index ->
    ((values[index].toInt() and 0xff) * (1 - other.at((index % width + 0.5f) / width, (index / width + 0.5f) / height))).roundToInt().toByte()
})
