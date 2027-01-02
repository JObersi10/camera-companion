package app.jobersi10.cameracompanion.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A small picture for tracking. Brightness runs from 0 to 255, row by row. [colors] holds the colour
 * group of every pixel, see [colorGroup].
 */
class TrackingPicture(val width: Int, val height: Int, val pixels: FloatArray, val colors: ByteArray) {
    /** Blends the four nearest pixels. Beyond the edge, the edge repeats. */
    fun at(x: Float, y: Float): Float {
        val safeX = x.coerceIn(0f, width - 1.001f)
        val safeY = y.coerceIn(0f, height - 1.001f)
        val column = safeX.toInt()
        val row = safeY.toInt()
        val right = safeX - column
        val down = safeY - row
        val index = row * width + column
        val top = pixels[index] * (1 - right) + pixels[index + 1] * right
        val bottom = pixels[index + width] * (1 - right) + pixels[index + width + 1] * right
        return top * (1 - down) + bottom * down
    }
}

const val COLOR_GROUPS = 16

/** Twelve hues for colourful pixels, and four brightness levels for the rest. */
fun colorGroup(red: Int, green: Int, blue: Int): Byte {
    val high = maxOf(red, green, blue)
    val spread = high - minOf(red, green, blue)
    if (high < 40 || spread * 5 < high) return (12 + high / 64).toByte()
    val sixth = when (high) {
        red -> (green - blue).toFloat() / spread
        green -> 2 + (blue - red).toFloat() / spread
        else -> 4 + (red - green).toFloat() / spread
    }
    return ((sixth * 2 + 12).toInt() % 12).toByte()
}

/**
 * Follows whatever the user chose by how it looks, without help from the camera's autofocus.
 *
 * It combines three things: a correlation filter for the shape, from "Visual Object Tracking using
 * Adaptive Correlation Filters" (Bolme and others, 2010); the mix of colours; and the direction the
 * subject was moving. A second filter that hardly changes remembers what the user chose. After the
 * subject was gone, only something that matches this memory and its colours is followed again.
 */
class VisualTracker {
    private class Target(var x: Float, var y: Float, var width: Float, var height: Float)

    private class Filter {
        val top = Spectrum()
        val bottom = FloatArray(AREA)

        fun clear() {
            top.real.fill(0f)
            top.imaginary.fill(0f)
            bottom.fill(0f)
        }
    }

    private var target: Target? = null
    private val recent = Filter()
    private val memory = Filter()

    /** How a thing looks from other sides, noticed while it was surely followed. */
    private val sides = mutableListOf<Filter>()

    /** Which side and which size is looked for right now, while a thing is lost. */
    private var searchStep = 0
    private var chosenColors = FloatArray(COLOR_GROUPS)
    private var usualColorMatch = 1f
    private var speedX = 0f
    private var speedY = 0f
    private var isLost = false
    private var blurredFrames = 0
    private var scanStep = 0

    /** Where something like the lost subject was seen, and how often in a row. */
    private var suspect: Match? = null
    private var sightings = 0
    private var isSuspectOdd = false

    /** Why the subject was believed to be back, for the log. */
    var note: String? = null
    private var lostFrames = 0

    /** Over which edge the lost subject went: -1 left, 1 right, 0 if it was lost inside the picture. */
    private var leftSide = 0
    private val hasLeft get() = leftSide != 0
    private var chosenHeight = 0f

    /**
     * Something in the room that looks like the subject, at its place in the room. It was noticed while the subject was
     * somewhere else, so it cannot be the subject later.
     */
    private class Double(var x: Float, var y: Float, var certainty: Float, var seen: Int, var lastFrame: Int)

    private val doubles = mutableListOf<Double>()
    private var frame = 0
    private var surelyFollowed = 0
    private var roomX = 0f
    private var roomY = 0f

    /** Things in the room that look like the subject, for the log. */
    val doubleCount get() = doubles.count { it.seen >= DOUBLE_SIGHTINGS }

    /** White, grey and black things are everywhere, so for a subject without colours these prove nothing. */
    private val isColorless get() = (COLOR_GROUPS - 4 until COLOR_GROUPS).sumOf { chosenColors[it].toDouble() } > 0.7

    private val wanted = Spectrum().also { goal ->
        for (row in 0 until SIDE) for (column in 0 until SIDE) {
            val x = column - SIDE / 2f
            val y = row - SIDE / 2f
            goal.real[row * SIDE + column] = exp(-(x * x + y * y) / (2 * GOAL_WIDTH * GOAL_WIDTH))
        }
        goal.transform()
    }

    val isActive get() = target != null

    /** Rather waits for the subject than follows something that is only similar, although it may take longer to come back. */
    @Volatile
    var isLocked = false

    fun stop() {
        target = null
    }

    /** The lens was zoomed since the picture before, so that everything is [factor] times as large and further from the middle. */
    fun zoomed(factor: Float, picture: TrackingPicture) {
        val current = target ?: return
        current.x = picture.width / 2f + (current.x - picture.width / 2f) * factor
        current.y = picture.height / 2f + (current.y - picture.height / 2f) * factor
        current.width = (current.width * factor).coerceAtLeast(MIN_SIZE)
        current.height = (current.height * factor).coerceAtLeast(MIN_SIZE)
        chosenHeight *= factor
        headHeight *= factor
        // They are remembered by their place in the room, which is somewhere else now.
        doubles.clear()
    }

    /** Whether a thing was chosen while everybody in the picture was known. Then nobody can be it, however close to them it is. */
    private var isThing = false

    /** Position and size run from 0 to 1 across the picture. */
    fun start(picture: TrackingPicture, x: Float, y: Float, width: Float, height: Float, person: Body? = null, isThing: Boolean = false) {
        this.isThing = isThing
        val chosen = Target(
            x * picture.width, y * picture.height,
            (width * picture.width).coerceAtLeast(MIN_SIZE), (height * picture.height).coerceAtLeast(MIN_SIZE),
        )
        // Whoever never moved since they were found again was somebody on a poster, or the user would not point at somebody else.
        target?.let { before -> if (person != null && isPerson && !isLost && proof != null && distance(before, chosen) > maxOf(before.width, before.height) * 0.6f) rememberStranger(picture, before) }
        proof = null
        closeUp = null
        headHeight = person?.let { it.head.height * picture.height } ?: 0f
        headFrame = frame
        walkers.clear()
        target = chosen
        chosenHeight = chosen.height
        face = null
        isPerson = false
        strangePictures = 0
        nobodyFrames = 0
        doubles.clear()
        person?.let { becomePerson(picture, it.head) }
        surelyFollowed = 0
        suspect = null
        sightings = 0
        isLost = false
        blurredFrames = 0
        speedX = 0f
        speedY = 0f
        recent.clear()
        memory.clear()
        sides.clear()
        searchStep = 0
        // Slightly different views of the same thing teach the filters what may change.
        teach(picture, chosen, recent, memory)
        chosenColors = colorsOf(picture, chosen)
        usualColorMatch = 1f
        // Whoever the user points at is no stranger, whatever was believed before.
        strangers.removeAll { alike(it, chosenColors) > 0.9f }
        person?.let { reframe(picture, chosen, it.head) }
    }

    /**
     * Very close, the shoulders are mostly below the picture, so then only the head is followed. This keeps where the
     * shoulders are, measured in boxes around the head, and what their clothes look like.
     */
    private class CloseUp(val x: Float, val y: Float, val width: Float, val height: Float, val colors: FloatArray, val usualColorMatch: Float)

    private var closeUp: CloseUp? = null

    /** How high the head of the subject was when it was seen last, in pixels, and when. 0 if it never was. */
    private var headHeight = 0f
    private var headFrame = 0

    /**
     * Whether this can be the head of the subject by its size alone. Nobody shrinks to a tenth from one moment to the next,
     * but whoever is found on a poster behind somebody does. The longer they were not seen, the more they may have changed.
     */
    private fun hasPossibleSize(head: FocusBox, picture: TrackingPicture): Boolean {
        if (headHeight <= 0f) return true
        val change = head.height * picture.height / headHeight
        // They come closer while they are lost, or were measured much too small before. A picture on the wall never grows.
        if (isLost && lostFrames > LONELY_FRAMES && change > 1) return true
        val most = (1.9f + (frame - headFrame) * GROWTH_PER_FRAME).coerceAtMost(if (isAlive(head, picture)) 12f else 4f)
        return change < most && change > 1 / most
    }

    /** The head that was seen in this picture and belongs to the subject. */
    private var ownHead: FocusBox? = null

    /** Head and shoulders, also while only the head is followed. */
    private fun whole(place: Target) = closeUp?.run { Target(place.x + x * place.width, place.y + y * place.height, place.width * width, place.height * height) } ?: place

    /** Changes between following head and shoulders and following the head alone, depending on how large it is. */
    private fun reframe(picture: TrackingPicture, current: Target, head: FocusBox) {
        val known = closeUp
        if (head.height > (if (known == null) CLOSE_UP else CLOSE_UP_ENDS) == (known != null)) return
        val before = whole(current)
        if (known == null) {
            current.x = head.centerX * picture.width
            current.y = head.centerY * picture.height
            current.width = (head.width * picture.width * AROUND_HEAD).coerceAtLeast(MIN_SIZE)
            current.height = (head.height * picture.height * AROUND_HEAD).coerceAtLeast(MIN_SIZE)
            closeUp = CloseUp(
                (before.x - current.x) / current.width, (before.y - current.y) / current.height,
                before.width / current.width, before.height / current.height, chosenColors, usualColorMatch,
            )
            chosenColors = colorsOf(picture, current)
            usualColorMatch = 1f
        } else {
            closeUp = null
            current.x = before.x
            current.y = before.y
            current.width = before.width
            current.height = before.height
            chosenColors = known.colors
            usualColorMatch = known.usualColorMatch
        }
        becomePerson(picture, head)
        chosenHeight = current.height
        surelyFollowed = 0
        suspect = null
        doubles.clear()
        recent.clear()
        memory.clear()
        teach(picture, current, recent, memory)
    }

    /** The colours of people who are not the subject, such as somebody on a poster. Unlike a place, they stay the same when the camera turns or zooms. */
    private val strangers = mutableListOf<FloatArray>()

    /** For the log. */
    val strangerCount get() = strangers.size

    private fun rememberStranger(picture: TrackingPicture, place: Target) = rememberColors(picture, whole(place))

    /** [place] is their head and shoulders. */
    private fun rememberColors(picture: TrackingPicture, place: Target) {
        if (visibleShare(picture, place) < 0.6f) return
        val colors = colorsOf(picture, place)
        // In the same clothes, nobody could tell them apart by this.
        if (alike(colors, closeUp?.colors ?: chosenColors) > 0.9f) return
        strangers.removeAll { alike(it, colors) > 0.95f }
        strangers += colors
        if (strangers.size > MOST_STRANGERS) strangers.removeAt(0)
    }

    /** Whether both may be the same head, found twice. */
    private fun FocusBox.holds(other: FocusBox) = abs(other.centerX - centerX) < width / 2 && abs(other.centerY - centerY) < height / 2

    private fun isStranger(picture: TrackingPicture, place: Target): Boolean {
        if (strangers.isEmpty()) return false
        val colors = colorsOf(picture, whole(place))
        val own = alike(colors, closeUp?.colors ?: chosenColors)
        return strangers.any { alike(it, colors).let { match -> match > 0.9f && match > own + 0.1f } }
    }

    /** Somebody who is seen while the subject is lost. Whoever moves by themselves is not on a poster, whatever they look like. */
    private class Walker(var x: Float, var y: Float, val fromX: Float, val fromY: Float, var lastFrame: Int, var isAlive: Boolean = false)

    private val walkers = mutableListOf<Walker>()
    private var walkersRoom = 0f

    private fun watchWalkers(people: People, picture: TrackingPicture) {
        // Only while the camera stands still, everything that moves does so by itself.
        val room = roomX + roomY
        if (abs(room - walkersRoom) > picture.width * 0.01f) walkers.clear()
        if (walkers.isEmpty()) walkersRoom = room
        walkers.removeAll { frame - it.lastFrame > WALKER_FRAMES }
        for (head in people.heads) {
            val x = head.centerX * picture.width
            val y = head.centerY * picture.height
            val height = head.height * picture.height
            val known = walkers.filter { it.lastFrame != frame }.minByOrNull { hypot(it.x - x, it.y - y) }?.takeIf { hypot(it.x - x, it.y - y) < height * 0.7f }
            if (known == null) {
                walkers += Walker(x, y, x, y, frame)
                continue
            }
            known.x = x
            known.y = y
            known.lastFrame = frame
            if (hypot(x - known.fromX, y - known.fromY) > height * WALKED) known.isAlive = true
        }
    }

    private fun isAlive(head: FocusBox, picture: TrackingPicture) = walkers.any {
        it.isAlive && hypot(it.x - head.centerX * picture.width, it.y - head.centerY * picture.height) < head.height * picture.height * 0.7f
    }

    /** Things on a table can look like somebody to the network, but they show no face, and never move. Only for finding the subject again. */
    private fun isReal(head: FocusBox, people: People, picture: TrackingPicture) = people.hasFace(head) || isAlive(head, picture)

    /** 1 for the same mix of colours, 0 for nothing in common. */
    private fun alike(a: FloatArray, b: FloatArray): Float {
        var match = 0f
        for (i in a.indices) match += sqrt(a[i] * b[i])
        return match
    }

    /**
     * Whoever was found again has to prove that they are alive. Nobody stands as still as a picture on the wall for
     * seconds, which can only be told while the camera stands still.
     */
    private class Proof(var x: Float, var y: Float, var sinceFrame: Int, var room: Float)

    private var proof: Proof? = null

    /** Whether the [head] of somebody who was found again turns out to be only a picture. */
    private fun isOnlyPicture(head: FocusBox, place: Target, picture: TrackingPicture): Boolean {
        val open = proof ?: return false
        val x = head.centerX * picture.width
        val y = head.centerY * picture.height
        val height = head.height * picture.height
        if (abs(roomX + roomY - open.room) > height * STILL) {
            // The camera turned, so it begins anew.
            open.x = x
            open.y = y
            open.room = roomX + roomY
            open.sinceFrame = frame
            return false
        }
        if (hypot(x - open.x, y - open.y) > height * ALIVE) {
            proof = null
            return false
        }
        // Somebody in the clothes that were chosen may stand as still as they like.
        if (frame - open.sinceFrame <= PROOF_FRAMES) return false
        val clothes = alike(colorsOf(picture, whole(place)), closeUp?.colors ?: chosenColors)
        return (clothes < (closeUp?.usualColorMatch ?: usualColorMatch) * 0.85f).also { if (!it) proof = null }
    }

    private fun teach(picture: TrackingPicture, place: Target, vararg filters: Filter) {
        for (angle in listOf(0f, -0.1f, 0.1f, -0.05f, 0.05f)) for (scale in listOf(1f, 0.95f, 1.05f)) {
            val view = look(picture, place, scale, angle)
            filters.forEach { learn(it, view, 1f, keep = 1f) }
        }
    }

    /** Where the face sits in the followed box, once one was seen there. Tells that a person is followed. */
    private class Face(var x: Float, var y: Float, var size: Float, var seen: Int)

    private var face: Face? = null

    /** Whether somebody was chosen, and not a thing. Then only people are taken for the subject. */
    var isPerson = false
        private set
    private var strangePictures = 0
    private var nobodyFrames = 0

    /** Call this when the chosen place turns out to be on somebody. [head] is theirs. */
    fun becomePerson(picture: TrackingPicture, head: FocusBox) {
        val current = target ?: return
        isPerson = true
        isThing = false
        face = Face(
            (head.centerX * picture.width - current.x) / current.width, (head.centerY * picture.height - current.y) / current.height,
            head.height * picture.height / current.height, MIN_FACE_SIGHTINGS,
        )
        headHeight = head.height * picture.height
        headFrame = frame
    }

    /** Where the followed box would be if this were the head of the subject. */
    private fun placeUnder(head: FocusBox, known: Face, picture: TrackingPicture, current: Target): Target {
        val scale = (head.height * picture.height / known.size / current.height).coerceIn(0.4f, if (isLost) 8f else 2.5f)
        return Target(
            head.centerX * picture.width - known.x * current.width * scale, head.centerY * picture.height - known.y * current.height * scale,
            current.width * scale, current.height * scale,
        )
    }

    /** Null if what is followed is nobody any more. Otherwise it keeps the box on them, because it drifts when they turn. */
    private fun checked(found: Match?, picture: TrackingPicture, current: Target, people: People?): Match? {
        val known = face
        if (found == null || !isPerson || known == null || people == null || !people.isNew) return found
        val places = people.heads.map { placeUnder(it, known, picture, current) }
        val size = maxOf(current.width, current.height)
        val mine = places.minByOrNull { hypot(it.x - found.x, it.y - found.y) }?.takeIf { hypot(it.x - found.x, it.y - found.y) < size * 0.8f }
        // Only while the subject is seen as well. Otherwise it could be them, and the box went astray.
        if (mine != null) places.filter { it !== mine && hypot(it.x - found.x, it.y - found.y) > size }.forEach { noteDouble(it, PERSON, current) }
        if (mine == null) {
            // People are missed now and then, but not while somebody else is seen.
            strangePictures += if (places.isEmpty()) 1 else 5
            // A face that fills the picture is missed most of the time.
            return found.takeIf { strangePictures < if (closeUp == null) STRANGE_PICTURES else STRANGE_PICTURES * 4 }
        }
        strangePictures = 0
        val head = people.heads[places.indexOf(mine)]
        // Two heads beside each other are two people, however close they are.
        // But only while it is certain which of them is the subject, and not the poster.
        val isCertain = proof == null && colorMatch(picture, mine) > usualColorMatch * 0.85f
        for ((i, place) in places.withIndex()) if (isCertain && place !== mine && abs(people.heads[i].centerX - head.centerX) > (people.heads[i].width + head.width) / 2) rememberStranger(picture, place)
        if (isOnlyPicture(head, mine, picture)) {
            note = "It was only a picture, for it never moved, colours ${(colorMatch(picture, mine) / usualColorMatch * 100).toInt()} %"
            rememberStranger(picture, mine)
            repeat(DOUBLE_SIGHTINGS) {
                noteDouble(mine, PERSON, current)
                doubles.last().seen = maxOf(doubles.last().seen, DOUBLE_SIGHTINGS)
            }
            proof = null
            return null
        }
        ownHead = head
        val share = if (hypot(mine.x - found.x, mine.y - found.y) > size * 0.15f) 0.25f else 0f
        val difference = mine.height / current.height
        // Far off means that the lens was zoomed or that they came close, not that they turned the head.
        val change = 1 + (difference - 1) * if (difference in 0.7f..1.4f) 0.1f else 0.4f
        current.width *= change
        current.height *= change
        return Match(found.x + (mine.x - found.x) * share, found.y + (mine.y - found.y) * share, found.scale, found.certainty, found.isBlurred)
    }

    private fun learnFace(picture: TrackingPicture, current: Target, faces: List<FocusBox>) {
        val inside = faces.singleOrNull {
            abs(it.centerX * picture.width - current.x) < current.width / 2 && abs(it.centerY * picture.height - current.y) < current.height / 2
        } ?: return
        val x = (inside.centerX * picture.width - current.x) / current.width
        val y = (inside.centerY * picture.height - current.y) / current.height
        val size = inside.height * picture.height / current.height
        val known = face ?: Face(x, y, size, 0).also { face = it }
        known.x += (x - known.x) * 0.2f
        known.y += (y - known.y) * 0.2f
        known.size += (size - known.size) * 0.2f
        known.seen++
    }

    /**
     * The camera finds faces much sooner than their looks can be compared, also in the dark and from the
     * side. A lone face is taken for the lost person, and among several the colours decide.
     */
    private fun returnByFace(picture: TrackingPicture, current: Target, faces: List<FocusBox>): Match? {
        if (isThing) return null
        val known = face?.takeIf { it.seen >= MIN_FACE_SIGHTINGS } ?: return null
        val candidates = faces.map { found ->
            val place = placeUnder(found, known, picture, current)
            Triple(place, place.height / current.height, colorMatch(picture, place))
        }.filterIndexed { i, (place) -> !isPerson || isAlive(faces[i], picture) || !isDouble(Match(place.x, place.y, 1f, SURE), current, ofPeople = true) && !isStranger(picture, place) }
        if (candidates.isEmpty() && faces.isNotEmpty()) refusal = "a stranger"
        val (place, scale, colors) = candidates.maxByOrNull { it.third } ?: return null
        // A lone face right where somebody was lost, who did not leave, is most likely theirs.
        val isSamePlace = candidates.size == 1 && !hasLeft && scale in 0.7f..1.4f && distance(place, current) < minOf(current.width, current.height) * 1.5f
        val needed = if (candidates.size > 1) 0.7f else if (isSamePlace || !isLocked) 0.35f else if (isPerson) (if (lostFrames > LONELY_FRAMES) 0.3f else 0.45f) else 0.75f
        if (colors < usualColorMatch * needed) {
            refusal = "other colours, ${(colors / usualColorMatch * 100).toInt()} %"
            return null
        }
        // A poster has faces too. Somewhere else, it also has to look a little like the subject.
        val isAlike = isSamePlace || colors > usualColorMatch * 0.9f || match(memory, picture, place, 1f).certainty > HINT
        if (isLocked && !isAlike && !isPerson) return null
        if (isPerson) ownHead = faces.minByOrNull { placeUnder(it, known, picture, current).let { other -> hypot(other.x - place.x, other.y - place.y) } }
        current.width *= scale
        current.height *= scale
        // Their looks may have changed with the light or the angle, so they are learned afresh.
        recent.clear()
        teach(picture, place, recent)
        // Hardly the same colours could be anybody, so then it takes longer to believe.
        val isTrue = isSamePlace || isPerson && isAlike && colors > usualColorMatch * 0.75f
        return Match(place.x, place.y, 1f, if (isTrue) BEYOND_DOUBT else if (isPerson) SURE_WITHOUT_COLOR else GOOD_MATCH)
    }

    /**
     * Null while the subject cannot be recognised. It is found again wherever it reappears. [faces] are
     * those the camera reports, and help with people. [people] is everybody in the picture, or null if nobody looked. [room] is how far the background moved since the beginning, in pictures.
     */
    fun update(picture: TrackingPicture, faces: List<FocusBox> = emptyList(), room: Framing = Framing(0f, 0f), people: People? = null): FocusBox? {
        val current = target ?: return null
        frame++
        if (isLost && isPerson && people != null && people.isNew) {
            roomX = room.x * picture.width
            roomY = room.y * picture.height
            watchWalkers(people, picture)
        }
        // While the subject is in plain view, whoever cannot be them by their size is somebody else, and stays that wherever they are seen.
        if (isPerson && !isLost && proof == null && people != null && people.isNew && headFrame > frame - 15) {
            // But only smaller ones. If a small face is followed by mistake, the large one is the subject, and must not be refused later.
            // Alone in the picture it is them, turned away or leaning back, which also makes a head look smaller. Somebody else is seen beside them.
            val own = people.heads.filter { hasPossibleSize(it, picture) }.minByOrNull { hypot(it.centerX * picture.width - current.x, it.centerY * picture.height - current.y) }
            if (own != null) for (head in people.heads) if (!hasPossibleSize(head, picture) && head.height * picture.height < headHeight && !own.holds(head)) Body.ofFace(head).chest.let {
                rememberColors(picture, Target(it.centerX * picture.width, it.centerY * picture.height, it.width * picture.width, it.height * picture.height))
            }
        }
        if (isPerson && people != null && people.isNew) nearest(people, picture)?.let { return adopt(picture, current, it, room) }
        return updateWith(current, picture, faces, room, if (isPerson) people?.filter { hasPossibleSize(it, picture) && (!isLost || isReal(it, people, picture)) } else people)
    }

    private var nearHead: FocusBox? = null
    private var nearLooks = 0

    /**
     * Somebody right in front of the camera, while the subject is lost or a doubtful face elsewhere is followed. Nobody on a poster
     * is that large, so it is them, whatever their colours look like from so close. Null until they were seen a few times.
     */
    private fun nearest(people: People, picture: TrackingPicture): FocusBox? {
        val isDoubtful = isLost || proof != null && headHeight > 0f
        val large = people.heads.filter { it.height > NEAR && (isLost || it.height * picture.height > headHeight * 2f) }.maxByOrNull { it.height }
        // Two people in front of the camera cannot be told apart by this.
        val isAlone = large != null && people.heads.none { it !== large && it.height > large.height * 0.6f }
        val before = nearHead
        if (!isDoubtful || large == null || !isAlone) {
            // One miss in between says nothing.
            if (!isDoubtful || --nearLooks <= 0) nearHead = null
            return null
        }
        val isSame = before != null && abs(before.centerX - large.centerX) < large.width && abs(before.centerY - large.centerY) < large.height
        nearLooks = if (isSame) nearLooks + 1 else 1
        nearHead = large
        return large.takeIf { nearLooks >= NEAR_LOOKS }
    }

    /** Follows whoever has this [head] as the subject from now on. */
    private fun adopt(picture: TrackingPicture, current: Target, head: FocusBox, room: Framing): FocusBox {
        note = "Found again after $lostFrames pictures, right in front of the camera, ${(head.height * 100).toInt()} % of its height"
        closeUp?.let {
            chosenColors = it.colors
            usualColorMatch = it.usualColorMatch
        }
        closeUp = null
        roomX = room.x * picture.width
        roomY = room.y * picture.height
        current.x = head.centerX * picture.width
        current.y = (head.centerY + head.height * 0.6f) * picture.height
        current.width = head.width * 2.7f * picture.width
        current.height = head.height * 2.4f * picture.height
        reframe(picture, current, head)
        val colors = colorsOf(picture, whole(current))
        strangers.removeAll { alike(it, colors) > 0.9f }
        nearHead = null
        nearLooks = 0
        isLost = false
        lostFrames = 0
        strangePictures = 0
        nobodyFrames = 0
        blurredFrames = 0
        speedX = 0f
        speedY = 0f
        proof = null
        return whole(current).run { FocusBox(BoxKind.Tracking, true, x / picture.width, y / picture.height, width / picture.width, height / picture.height) }
    }

    /** Why whoever is seen is not taken for the lost subject, for the log. */
    var refusal: String? = null
        private set

    private fun updateWith(current: Target, picture: TrackingPicture, faces: List<FocusBox>, room: Framing, people: People?): FocusBox? {
        ownHead = null
        refusal = null
        roomX = room.x * picture.width
        roomY = room.y * picture.height
        lostFrames = if (isLost) lostFrames + 1 else 0
        nobodyFrames = if (people == null || people.heads.isEmpty()) nobodyFrames + 1 else 0
        val heads = if (isPerson && people != null) people.heads else faces
        if (!isLost) walkers.clear()
        val found = if (isLost) (returnByFace(picture, current, heads) ?: searchEverywhere(picture, current)?.takeIf { isSomebody(it, picture, current, people) && !isOnHead(it, picture, faces, people) }).confirmed(picture, current)
        else checked(follow(picture, current)?.takeUnless { it.certainty < VERY_SURE && isOnHead(it, picture, faces, people) }, picture, current, people) ?: returnByFace(picture, current, heads)
        val wasLost = isLost
        isLost = found == null
        // The box stops at the last place where it was recognised, which is just before the edge.
        if (isLost && !wasLost) {
            val next = current.x + speedX * 6
            leftSide = if (next < current.width / 2) -1 else if (next > picture.width - current.width / 2) 1 else 0
        }
        if (found == null) {
            surelyFollowed = 0
            return null
        }
        if (wasLost && isPerson) {
            proof = Proof(-1e6f, -1e6f, frame, Float.MAX_VALUE)
            note = note?.plus(", colours ${(colorMatch(picture, Target(found.x, found.y, current.width, current.height)) / usualColorMatch * 100).toInt()} %")
        }
        surelyFollowed = if (found.certainty > VERY_SURE && !found.isBlurred) surelyFollowed + 1 else 0
        if (surelyFollowed > SETTLED_FRAMES && frame % 3 == 0) noticeDoubles(picture, current)
        if (isThing && !wasLost && surelyFollowed > SIDE_FRAMES && frame % SIDE_FRAMES == 0) noticeSide(picture, Target(found.x, found.y, current.width, current.height))

        val movedX = found.x - current.x
        val movedY = found.y - current.y
        // Quick changes count at once. Small ones are evened out, because they are mostly noise.
        val isQuick = hypot(movedX - speedX, movedY - speedY) > minOf(current.width, current.height) * 0.15f
        val share = if (isQuick) 0.9f else 0.5f
        speedX = if (wasLost) 0f else speedX * (1 - share) + movedX * share
        speedY = if (wasLost) 0f else speedY * (1 - share) + movedY * share
        current.x = found.x
        current.y = found.y
        // Something much smaller or larger than what was chosen is something else.
        val sizes = if (isLocked) maxOf(MIN_SIZE, chosenHeight * 0.5f)..minOf(picture.height * 0.95f, chosenHeight * 2.5f) else MIN_SIZE..picture.height * 0.95f
        if (current.height * found.scale in sizes) {
            // Half steps keep the size from pumping. But what was found again in another size has it.
            val step = if (wasLost) found.scale else 1 + (found.scale - 1) * 0.5f
            current.width *= step
            current.height *= step
        }
        if (wasLost && isThing && visibleShare(picture, current) > 0.85f) {
            recent.clear()
            teach(picture, current, recent)
        }
        // At the edge, part of the view is not the subject, and learning that would lead astray.
        if (visibleShare(picture, current) > 0.85f && !found.isBlurred) {
            val view = look(picture, current, 1f, 0f)
            learn(recent, view, LEARNING, keep = 1 - LEARNING)
            // Not before it is sure to be them. Otherwise a poster would soon count as what they usually look like.
            if (found.certainty > VERY_SURE && proof == null) {
                learn(memory, view, SLOW_LEARNING, keep = 1 - SLOW_LEARNING)
                usualColorMatch = usualColorMatch * 0.95f + colorMatch(picture, current) * 0.05f
            }
        }
        if (!isPerson && !isThing) learnFace(picture, current, faces)
        ownHead?.let {
            headHeight = it.height * picture.height
            headFrame = frame
            reframe(picture, current, it)
        }
        return whole(current).run { FocusBox(BoxKind.Tracking, true, x / picture.width, y / picture.height, width / picture.width, height / picture.height) }
    }

    /** Starts where the subject should be by now, so that quick movements stay in view. */
    private fun follow(picture: TrackingPicture, current: Target): Match? {
        val expected = Target(current.x + speedX, current.y + speedY, current.width, current.height)
        var best = match(recent, picture, expected, 1f)
        for (scale in SCALES) {
            val other = match(recent, picture, expected, scale)
            if (other.certainty > best.certainty * 1.03f) best = other
        }
        if (best.certainty < SURE) {
            // It may have jumped further than one view shows, so look around before giving up. Colours rule
            // out most of the places, so that this stays quick.
            var hint: Match? = null
            for (row in -REACH..REACH) for (column in -REACH..REACH) if (row != 0 || column != 0) {
                val around = Target(
                    current.x + column * current.width, current.y + row * current.height, current.width, current.height,
                )
                if (colorMatch(picture, around) < usualColorMatch * 0.4f) continue
                val other = match(recent, picture, around, 1f)
                if (other.certainty > (hint?.certainty ?: HINT) && !isDouble(other, current)) hint = other
            }
            // Something far off is only believed after looking straight at it.
            val needed = if (isLocked && isColorless) SURE_WITHOUT_COLOR else VERY_SURE
            hint?.let { match(recent, picture, Target(it.x, it.y, current.width, current.height), 1f) }
                ?.takeIf { it.certainty > maxOf(best.certainty, needed) }?.let { best = it }
        }
        if (best.certainty < SURE) return followBlur(picture, expected)
        // It may only be hidden behind a blur, and its colours still show where it is.
        if (isLocked && isSnap(best, current)) return followBlur(picture, expected)
        blurredFrames = 0
        val place = Target(best.x, best.y, current.width, current.height)
        if (visibleShare(picture, place) < 0.5f) return null
        // Something else took its place if the colours changed at the same time as the shape.
        val hasOtherColors = colorMatch(picture, place) < usualColorMatch * 0.6f
        return best.takeUnless { hasOtherColors && best.certainty < VERY_SURE }
    }

    /**
     * People get faster over several pictures, however quick they are. Whatever is suddenly somewhere else without having
     * moved there is something else that looks alike, such as a curtain behind a dark shirt.
     */
    private fun isSnap(found: Match, current: Target): Boolean {
        val way = hypot(found.x - current.x, found.y - current.y)
        if (way < minOf(current.width, current.height) * SNAP_SIZE) return false
        // How much of the way it was already moving there before.
        return (speedX * (found.x - current.x) + speedY * (found.y - current.y)) / way < way * 0.3f
    }

    /**
     * Quick movements smear the shape away, but not the colours. For a few frames these are enough, as
     * long as they stand out from what is around.
     */
    private fun followBlur(picture: TrackingPicture, expected: Target): Match? {
        // Black, white and grey are all around, so these alone are followed only half as long.
        if (++blurredFrames > if (isLocked && isColorless) MAX_BLURRED / 2 else MAX_BLURRED) return null
        var best: Target? = null
        var bestMatch = usualColorMatch * 0.7f
        for (row in -BLUR_STEPS..BLUR_STEPS) for (column in -BLUR_STEPS..BLUR_STEPS) {
            val place = Target(
                expected.x + column * expected.width / 4, expected.y + row * expected.height / 4, expected.width, expected.height,
            )
            if (visibleShare(picture, place) < 0.5f) continue
            val match = colorMatch(picture, place)
            if (match > bestMatch + 0.001f || match > bestMatch - 0.001f && best != null && distance(place, expected) < distance(best, expected)) {
                best = place
                bestMatch = maxOf(match, bestMatch)
            }
        }
        val found = best ?: return null
        val around = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1).map { (x, y) ->
            Target(found.x + x * found.width * 1.5f, found.y + y * found.height * 1.5f, found.width, found.height)
        }.filter { visibleShare(picture, it) > 0.5f }
        // Similar colours next to it could be anything, for instance the wall behind.
        if (around.isEmpty() || around.any { colorMatch(picture, it) > bestMatch * 0.75f }) return null
        return Match(found.x, found.y, 1f, SURE, isBlurred = true)
    }

    private fun distance(a: Target, b: Target) = hypot(a.x - b.x, a.y - b.y)

    /** Remembers the thing as it looks now, if nothing that is known would recognise it. */
    private fun noticeSide(picture: TrackingPicture, place: Target) {
        if (visibleShare(picture, place) < 0.95f || (listOf(memory) + sides).any { match(it, picture, place, 1f).certainty > VERY_SURE }) return
        if (sides.size >= MOST_SIDES) sides.removeAt(0)
        sides += Filter().also { teach(picture, place, it) }
    }

    /** Colours rule out most places cheaply. Half of the picture is searched per frame to keep up with the camera. */
    private fun searchEverywhere(picture: TrackingPicture, current: Target): Match? {
        val columns = (picture.width / (current.width * 0.6f)).toInt().coerceIn(1, 14)
        val rows = (picture.height / (current.height * 0.6f)).toInt().coerceIn(1, 10)
        // A thing may come back turned, closer or further away. One of these is tried in every second picture, because all at once would take too long.
        // What was just seen is looked at once more, to be sure of it.
        if (isThing && sightings == 0) searchStep++
        val step = if (isThing) searchStep / 2 else 0
        // Every second time it is the usual one, which is the likeliest.
        val isUsual = step % 2 == 0
        val known = listOf(memory) + sides
        val filter = if (isUsual) memory else known[step / 2 / SEARCH_SCALES.size % known.size]
        val scale = if (isUsual) 1f else SEARCH_SCALES[step / 2 % SEARCH_SCALES.size]
        var best: Match? = null
        // Half of the places in each picture, like the fields of one colour on a chessboard. But looking closely takes time, and
        // where many colours fit, looking at all of them took so long that two of three pictures were missed. So it goes on next time.
        var looks = 0
        val half = (columns * rows + 1) / 2
        for (ignored in 0 until half) {
            if (looks >= MOST_LOOKS) break
            scanStep = (scanStep + 1) % (columns * rows)
            val index = if (scanStep < half) scanStep * 2 else (scanStep - half) * 2 + 1
            val row = index / columns
            val column = index % columns xor if (columns % 2 == 0) row and 1 else 0
            val place = Target(
                (column + 0.5f) * picture.width / columns, (row + 0.5f) * picture.height / rows, current.width, current.height,
            )
            if (colorMatch(picture, place) < usualColorMatch * 0.5f) continue
            looks++
            val found = match(filter, picture, place, scale)
            if (found.certainty > (best?.certainty ?: if (isUsual) SURE_AGAIN else VERY_SURE) && !isDouble(found, current)) best = found
        }
        val found = best ?: return null
        val place = Target(found.x, found.y, current.width, current.height)
        val isAlike = colorMatch(picture, place) > usualColorMatch * (if (isLocked) 0.85f else 0.75f) && visibleShare(picture, place) > 0.6f
        return found.takeIf { isAlike }
    }

    /** Remembers what else looks like the subject, while the subject itself is in plain view. */
    private fun noticeDoubles(picture: TrackingPicture, current: Target) {
        doubles.removeAll { frame - it.lastFrame > if (it.seen < DOUBLE_SIGHTINGS) FLEETING_FRAMES else DOUBLE_FRAMES }
        val size = minOf(current.width, current.height)
        // A few places at a time, so that following does not wait for it.
        repeat(DOUBLE_PLACES) {
            doublePlace++
            val columns = (picture.width / (current.width * 0.6f)).toInt().coerceIn(1, 14)
            val rows = (picture.height / (current.height * 0.6f)).toInt().coerceIn(1, 10)
            val index = doublePlace % (columns * rows)
            val place = Target((index % columns + 0.5f) * picture.width / columns, (index / columns + 0.5f) * picture.height / rows, current.width, current.height)
            if (distance(place, current) < size * 1.5f || isPerson || colorMatch(picture, place) < usualColorMatch * 0.5f) return@repeat
            val found = match(memory, picture, place, 1f)
            if (found.certainty < SURE || hypot(found.x - current.x, found.y - current.y) < size * 1.2f) return@repeat
            noteDouble(Target(found.x, found.y, 0f, 0f), found.certainty, current)
        }
    }

    private fun noteDouble(place: Target, certainty: Float, current: Target) {
        val known = doubles.firstOrNull { hypot(it.x + roomX - place.x, it.y + roomY - place.y) < minOf(current.width, current.height) * 0.4f }
        if (known == null) doubles += Double(place.x - roomX, place.y - roomY, certainty, 1, frame)
        else if (known.lastFrame != frame) {
            known.x = place.x - roomX
            known.y = place.y - roomY
            known.certainty = maxOf(known.certainty, certainty)
            known.seen++
            known.lastFrame = frame
        }
    }

    /** Whether something that looks like the chosen person is one. If nobody is recognised for long, their looks have to do. */
    private fun isSomebody(found: Match, picture: TrackingPicture, current: Target, people: People?): Boolean {
        val known = face
        if (!isPerson || known == null) return true
        if (people == null || nobodyFrames > NOBODY_FRAMES) return found.certainty > BEYOND_DOUBT
        return people.heads.any { head -> placeUnder(head, known, picture, current).let { hypot(it.x - found.x, it.y - found.y) } < maxOf(current.width, current.height) * 0.8f }
    }

    /** Whether a thing seems to be where somebody's head is. What was learned with it, such as somebody behind it, is then mistaken for it. */
    private fun isOnHead(found: Match, picture: TrackingPicture, faces: List<FocusBox>, people: People?) = isThing && (faces + people?.heads.orEmpty()).any {
        abs(it.centerX * picture.width - found.x) < it.width * picture.width / 2 && abs(it.centerY * picture.height - found.y) < it.height * picture.height / 2
    }

    private var doublePlace = 0

    /** Somebody who stands in front of it is recognised much better than the thing itself was. */
    private fun isDouble(found: Match, current: Target, ofPeople: Boolean = false) = isLocked && doubles.any {
        it.seen >= DOUBLE_SIGHTINGS && found.certainty < it.certainty + 2 && (!ofPeople || it.certainty >= PERSON) &&
            hypot(it.x + roomX - found.x, it.y + roomY - found.y) < minOf(current.width, current.height) * 0.6f
    }

    /**
     * When locked, something is only taken for the lost subject after it was recognised several times at the same place. At
     * first it has to be close to where the subject was last seen. Soon it may be anywhere, because the gimbal turns meanwhile.
     */
    private fun Match?.confirmed(picture: TrackingPicture, current: Target): Match? {
        if (!isLocked) return this
        // Only half of the picture is searched each time, so one miss in between says nothing.
        val found = this ?: return null
        val reach = minOf(current.width, current.height) * (2.5f + lostFrames * REACH_PER_FRAME)
        // Whoever left over the edge comes back over an edge. What stands in the middle was there all the time.
        // First over the same one. Only once the gimbal turned a while, they can be on the other side.
        val isSameEdge = (if (leftSide > 0) picture.width - found.x else found.x) < picture.width * 0.3f
        val isAtEdge = isSameEdge || lostFrames > TURNED_FRAMES && minOf(found.x, picture.width - found.x) < picture.width * 0.3f
        val isFollowingUp = suspect.let { it != null && hypot(found.x - it.x, found.y - it.y) < minOf(current.width, current.height) }
        val isWeak = lostFrames > WEAK_FRAMES && found.certainty < GOOD_MATCH
        val isOdd = isWeak || if (hasLeft) lostFrames < EDGE_FRAMES && !isAtEdge && !isFollowingUp
        // Nobody gets that far in so short a time, so it stood there before.
        else distance(Target(found.x, found.y, 0f, 0f), current) > minOf(current.width, current.height) * (1 + lostFrames * WALK_PER_FRAME)
        // Somebody who is only known by their face never gets more than this.
        // A thing may be anything, so elsewhere in the picture it has to be recognised clearly.
        val isElsewhere = isThing && distance(Target(found.x, found.y, 0f, 0f), current) > maxOf(current.width, current.height) * 1.5f
        val needed = if (isElsewhere) GOOD_MATCH else ((if (isColorless) SURE_WITHOUT_COLOR else SURE_AGAIN) + if (hasLeft && isOdd) 1 else 0).let { if (isPerson) minOf(it, SURE_WITHOUT_COLOR) else it }
        if (hypot(found.x - current.x, found.y - current.y) > reach || found.certainty < needed) {
            refusal = "too far away or unlike them, certainty ${found.certainty.toInt()}"
            return null
        }
        val before = suspect
        sightings = if (before != null && hypot(found.x - before.x, found.y - before.y) < minOf(current.width, current.height)) sightings + 1 else 1
        suspect = found
        if (sightings == 1) isSuspectOdd = isOdd
        if (sightings < if (isSuspectOdd && found.certainty < BEYOND_DOUBT) ODD_CONFIRMATIONS else CONFIRMATIONS) return null
        note = "Found again after $lostFrames pictures, ${if (hasLeft) "left" else "hidden"}, certainty ${found.certainty.toInt()}, seen $sightings times, odd $isSuspectOdd"
        suspect = null
        sightings = 0
        return found
    }

    private fun visibleShare(picture: TrackingPicture, place: Target): Float {
        val across = minOf(place.x + place.width / 2, picture.width.toFloat()) - maxOf(place.x - place.width / 2, 0f)
        val down = minOf(place.y + place.height / 2, picture.height.toFloat()) - maxOf(place.y - place.height / 2, 0f)
        return if (across <= 0 || down <= 0) 0f else across * down / (place.width * place.height)
    }

    /** The share of every colour group. The corners are left out, because subjects are rarely square. */
    private fun colorsOf(picture: TrackingPicture, place: Target): FloatArray {
        val counts = FloatArray(COLOR_GROUPS)
        var total = 0
        for (row in 0 until COLOR_SAMPLES) for (column in 0 until COLOR_SAMPLES) {
            val x = (column + 0.5f) / COLOR_SAMPLES - 0.5f
            val y = (row + 0.5f) / COLOR_SAMPLES - 0.5f
            if (x * x + y * y > 0.2f) continue
            val pixelX = (place.x + x * place.width).toInt()
            val pixelY = (place.y + y * place.height).toInt()
            if (pixelX !in 0 until picture.width || pixelY !in 0 until picture.height) continue
            counts[picture.colors[pixelY * picture.width + pixelX].toInt()]++
            total++
        }
        if (total > 0) for (i in counts.indices) counts[i] /= total
        return counts
    }

    /** 1 for the same mix of colours as the chosen subject, 0 for nothing in common. */
    private fun colorMatch(picture: TrackingPicture, place: Target): Float {
        val colors = colorsOf(picture, place)
        var match = 0f
        for (i in colors.indices) match += sqrt(colors[i] * chosenColors[i])
        return match
    }

    private class Match(val x: Float, val y: Float, val scale: Float, val certainty: Float, val isBlurred: Boolean = false)

    /** The peak shows where the subject went. How far it stands out shows whether it is the subject at all. */
    private fun match(filter: Filter, picture: TrackingPicture, around: Target, scale: Float): Match {
        val top = filter.top
        val bottom = filter.bottom
        val view = look(picture, around, scale, 0f)
        for (i in 0 until AREA) {
            val real = (top.real[i] * view.real[i] - top.imaginary[i] * view.imaginary[i]) / (bottom[i] + CALM)
            val imaginary = (top.real[i] * view.imaginary[i] + top.imaginary[i] * view.real[i]) / (bottom[i] + CALM)
            view.real[i] = real
            view.imaginary[i] = imaginary
        }
        view.transform(isInverse = true)
        val answer = view.real
        val peak = answer.indices.maxBy { answer[it] }
        val peakX = peak % SIDE
        val peakY = peak / SIDE
        var sum = 0.0
        var squares = 0.0
        var count = 0
        for (i in answer.indices) {
            if (i % SIDE - peakX in -5..5 && i / SIDE - peakY in -5..5) continue
            sum += answer[i]
            squares += answer[i].toDouble() * answer[i]
            count++
        }
        val mean = sum / count
        val spread = sqrt((squares / count - mean * mean).coerceAtLeast(1e-12))
        return Match(
            around.x + (peakX - SIDE / 2) * around.width * VIEW * scale / SIDE,
            around.y + (peakY - SIDE / 2) * around.height * VIEW * scale / SIDE,
            scale, ((answer[peak] - mean) / spread).toFloat(),
        )
    }

    private fun learn(filter: Filter, view: Spectrum, share: Float, keep: Float) {
        val top = filter.top
        val bottom = filter.bottom
        for (i in 0 until AREA) {
            val real = wanted.real[i] * view.real[i] + wanted.imaginary[i] * view.imaginary[i]
            val imaginary = wanted.imaginary[i] * view.real[i] - wanted.real[i] * view.imaginary[i]
            top.real[i] = top.real[i] * keep + real * share
            top.imaginary[i] = top.imaginary[i] * keep + imaginary * share
            bottom[i] = bottom[i] * keep + (view.real[i] * view.real[i] + view.imaginary[i] * view.imaginary[i]) * share
        }
    }

    /** Cuts out the subject with some surroundings, evens out the light and fades towards the edges. */
    private fun look(picture: TrackingPicture, around: Target, scale: Float, angle: Float): Spectrum {
        // Used up before the next look, so that a long session does not leave thousands of them behind every second.
        val view = scratch
        view.imaginary.fill(0f)
        val stepX = around.width * VIEW * scale / SIDE
        val stepY = around.height * VIEW * scale / SIDE
        val cosine = cos(angle)
        val sine = sin(angle)
        var sum = 0f
        for (row in 0 until SIDE) for (column in 0 until SIDE) {
            val x = (column - SIDE / 2) * stepX
            val y = (row - SIDE / 2) * stepY
            val light = ln(1 + picture.at(around.x + x * cosine - y * sine, around.y + x * sine + y * cosine))
            view.real[row * SIDE + column] = light
            sum += light
        }
        val mean = sum / AREA
        var squares = 0f
        for (value in view.real) squares += (value - mean) * (value - mean)
        val spread = sqrt(squares / AREA) + 0.01f
        for (row in 0 until SIDE) for (column in 0 until SIDE) {
            val i = row * SIDE + column
            view.real[i] = (view.real[i] - mean) / spread * FADE[row] * FADE[column]
        }
        view.transform()
        return view
    }

    private val scratch = Spectrum()

    /** Complex numbers on a square, with a fast Fourier transform. */
    private class Spectrum {
        val real = FloatArray(AREA)
        val imaginary = FloatArray(AREA)

        fun transform(isInverse: Boolean = false) {
            for (row in 0 until SIDE) line(row * SIDE, 1, isInverse)
            for (column in 0 until SIDE) line(column, SIDE, isInverse)
            if (isInverse) for (i in 0 until AREA) {
                real[i] /= AREA
                imaginary[i] /= AREA
            }
        }

        private fun line(start: Int, step: Int, isInverse: Boolean) {
            var reversed = 0
            for (i in 1 until SIDE) {
                var bit = SIDE shr 1
                while (reversed and bit != 0) {
                    reversed = reversed xor bit
                    bit = bit shr 1
                }
                reversed = reversed or bit
                if (i < reversed) {
                    val a = start + i * step
                    val b = start + reversed * step
                    real[a] = real[b].also { real[b] = real[a] }
                    imaginary[a] = imaginary[b].also { imaginary[b] = imaginary[a] }
                }
            }
            var size = 2
            while (size <= SIDE) {
                val half = size / 2
                for (offset in 0 until half) {
                    val turn = offset * (SIDE / size)
                    val turnReal = COSINES[turn]
                    val turnImaginary = if (isInverse) SINES[turn] else -SINES[turn]
                    for (group in offset until SIDE step size) {
                        val a = start + group * step
                        val b = start + (group + half) * step
                        val r = real[b] * turnReal - imaginary[b] * turnImaginary
                        val i = real[b] * turnImaginary + imaginary[b] * turnReal
                        real[b] = real[a] - r
                        imaginary[b] = imaginary[a] - i
                        real[a] += r
                        imaginary[a] += i
                    }
                }
                size *= 2
            }
        }
    }

    private companion object {
        const val SIDE = 64
        const val AREA = SIDE * SIDE
        const val GOAL_WIDTH = 2f

        /** How much more than the subject itself is looked at. */
        const val VIEW = 2f
        const val MIN_SIZE = 12f
        const val LEARNING = 0.05f
        const val SLOW_LEARNING = 0.005f
        const val COLOR_SAMPLES = 24
        const val MIN_FACE_SIGHTINGS = 5
        /** How many of its own sizes away a subject that jumped is looked for. */
        const val REACH = 3
        const val BLUR_STEPS = 6
        const val MAX_BLURRED = 14

        /** Moving people are never seen this often at the same place in the room. */
        const val DOUBLE_SIGHTINGS = 3
        const val DOUBLE_PLACES = 24
        const val MOST_STRANGERS = 8

        /** Parts of the height of the head. A picture seems to move by a twentieth, because finding it is not exact. */
        const val ALIVE = 0.1f
        const val STILL = 0.15f

        /** Four seconds. */
        const val PROOF_FRAMES = 120
        const val WALKER_FRAMES = 30

        /** Of the height of the head. Clearly more than somebody on a poster seems to move. */
        const val WALKED = 0.3f
        const val DOUBLE_FRAMES = 900
        const val FLEETING_FRAMES = 40

        /** Somebody else who sits there, or a person on a poster, stays somebody else however much they look alike. */
        const val PERSON = 50f
        const val STRANGE_PICTURES = 10

        /** How high the head is in the picture when only that is followed, and when no longer. */
        const val CLOSE_UP = 0.25f
        const val CLOSE_UP_ENDS = 0.18f
        const val AROUND_HEAD = 1.2f

        /** A head this high belongs to somebody an arm's length or two away. */
        const val NEAR = 0.3f
        const val NEAR_LOOKS = 4
        const val MOST_LOOKS = 24

        /** Within a second, somebody can come from three steps away to one. */
        const val GROWTH_PER_FRAME = 0.035f
        const val NOBODY_FRAMES = 90

        /** After this, the only one in the picture is most likely the one who was lost, even if the light changed. */
        const val LONELY_FRAMES = 30
        const val SETTLED_FRAMES = 15
        const val SIDE_FRAMES = 6
        const val MOST_SIDES = 4
        const val CALM = 0.1f
        const val HINT = 5f
        const val SURE = 7f
        const val VERY_SURE = 9f

        /** Following something wrong is worse than waiting, so finding it again needs more proof. */
        const val SURE_AGAIN = 8f
        const val SURE_WITHOUT_COLOR = 9f
        const val CONFIRMATIONS = 2
        const val ODD_CONFIRMATIONS = 6
        const val BEYOND_DOUBT = 12f

        /** Of the size of the subject, between two pictures. */
        const val SNAP_SIZE = 0.7f

        /** Four seconds of live view. */
        const val EDGE_FRAMES = 120
        const val TURNED_FRAMES = 40

        /** In five minutes of use, the subject itself mostly came back with a certainty of 10 to 12, and other things with 8. */
        const val WEAK_FRAMES = 15
        const val GOOD_MATCH = 10f
        const val REACH_PER_FRAME = 0.3f

        /** How many of its own sizes a subject walks from one picture to the next, at most. */
        const val WALK_PER_FRAME = 0.1f
        val SCALES = floatArrayOf(0.95f, 1.05f)
        val SEARCH_SCALES = floatArrayOf(1f, 1.25f, 0.8f, 1.55f, 0.65f)
        val FADE = FloatArray(SIDE) { (0.5 - 0.5 * cos(2 * PI * it / (SIDE - 1))).toFloat() }
        val COSINES = FloatArray(SIDE / 2) { cos(2 * PI * it / SIDE).toFloat() }
        val SINES = FloatArray(SIDE / 2) { sin(2 * PI * it / SIDE).toFloat() }
    }
}
