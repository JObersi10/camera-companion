package app.jobersi10.cameracompanion.core

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubjectTrackerTest {
    private val tracker = SubjectTracker()
    private var now = 1_000L

    private fun box(x: Float, y: Float = 0.5f, kind: BoxKind = BoxKind.Face) = FocusBox(kind, true, x, y, 0.1f, 0.1f)

    private fun follow(vararg boxes: FocusBox, frames: Int = 10): GimbalSpeed {
        var speed = GimbalSpeed.Stop
        repeat(frames) {
            now += 60
            speed = tracker.update(boxes.toList(), now)
        }
        return speed
    }

    @Test
    fun `turns towards the subject and rests once it is framed`() {
        assertTrue(follow(box(0.8f)).pan > 0.03f)
        val framed = SubjectTracker()
        repeat(10) { assertEquals(GimbalSpeed.Stop, framed.update(listOf(box(0.52f)), 1_000L + it * 33)) }
    }

    @Test
    fun `a new place in the picture right where the subject is moves nothing`() {
        tracker.isPaused = true
        follow(box(0.8f))
        tracker.isPaused = false
        tracker.framing = Framing(0.8f, 0.5f)
        repeat(30) { assertEquals(GimbalSpeed.Stop, follow(box(0.8f), frames = 1)) }
    }

    /** Turns a gimbal whose picture comes late, and returns where a hand that is held still ends up, and how far it swung past. */
    private fun steer(x: Float, y: Float, reach: Float, isSteered: Boolean): List<Framing> {
        val tracker = SubjectTracker().apply { vigour = 0.5f; maxSpeed = 0.5f; this.isSteered = isSteered }
        val places = mutableListOf(Framing(x, y))
        var pan = 0f
        var tilt = 0f
        repeat(150) { step ->
            // Held in front of the room, so it moves through the picture as the gimbal turns.
            val late = places[maxOf(0, places.size - 22)]
            val speed = tracker.follow(FocusBox(BoxKind.Tracking, false, late.x, late.y, 0.1f, 0.15f), 1_000L + step * 33)
            pan += speed.pan * reach * 0.033f
            tilt += speed.tilt * reach * 0.033f
            places += Framing(x - pan, y + tilt)
        }
        return places
    }

    @Test
    fun `a hand turns the gimbal about as quickly as a face at the edge, up and down as well, and does not swing`() {
        for (reach in listOf(0.7f, 1.5f, 2.5f)) {
            val hand = steer(0.9f, 0.15f, reach, isSteered = true)
            val face = steer(0.9f, 0.15f, reach, isSteered = false)
            // After one and a half seconds, of which the first is only waiting for the picture.
            assertTrue("reach $reach: ${hand[45].x} and ${face[45].x}", hand[45].x < face[45].x + 0.04f)
            assertTrue("reach $reach up: ${hand[45].y} and ${face[45].y}", hand[45].y > face[45].y - 0.04f)
            assertTrue("swings at $reach: ${hand.minOf { it.x }} ${hand.maxOf { it.y }}", hand.minOf { it.x } > 0.3f && hand.maxOf { it.y } < 0.7f)
            // A gimbal that turns much less than was thought, and has not been learned yet, creeps over the last bit.
            val near = if (reach < 1f) 0.36f..0.64f else 0.4f..0.6f
            assertTrue("rests at $reach: ${hand.last()}", hand.last().x in near && hand.last().y in near)
        }
    }

    @Test
    fun `a hand that is held still or moves slowly does not make the gimbal bounce`() {
        for (late in listOf(22, 30)) for (reach in listOf(0.6f, 1.4f, 2.5f, 4f)) for (moves in listOf(false, true)) {
            val tracker = SubjectTracker().apply { isSteered = true }
            val hand = ArrayDeque(List(late) { 0f })
            var aim = 0f
            var seen = 0f
            var turns = 0
            var way = 0f
            val places = (0 until 360).map { step ->
                // The hand is found only every fourth picture, and a little beside where it is.
                val place = if (moves) 0.3f + 0.1f * kotlin.math.sin(step * 0.02f) else 0.3f
                hand.addLast(place - aim)
                val shown = hand.removeFirst()
                if (step % 4 == 0) seen = shown + (if (step % 8 == 0) 0.008f else -0.008f)
                val speed = tracker.follow(FocusBox(BoxKind.Tracking, false, 0.5f, 0.5f - seen, 0.1f, 0.15f), 1_000L + step * 33).tilt
                if (speed * way < 0) turns++
                if (speed != 0f) way = speed
                aim += speed * reach * 0.033f
                place - aim
            }
            val what = "late $late reach $reach moves $moves: past it ${-places.min()}, turned round $turns times, end ${places.takeLast(60).maxOf { kotlin.math.abs(it) }}, after 1.5 s ${places[45 + late]}"
            // Only a gimbal that turns twice as far as it was thought to goes past the hand, and only once.
            val most = if (reach > 3f) 0.2f else 0.05f
            assertTrue(what, if (moves) turns <= 4 else places.min() > -most && turns <= 1)
            assertTrue(what, places.takeLast(60).all { kotlin.math.abs(it) < (if (moves) 0.2f else 0.1f) })
        }
    }

    @Test
    fun `while paused, the subject is watched but nothing turns`() {
        tracker.isPaused = true
        assertEquals(GimbalSpeed.Stop, follow(box(0.8f)))
        assertEquals(0.8f, tracker.subject!!.centerX, 0.001f)
        tracker.isPaused = false
        assertTrue(follow(box(0.8f)).pan > 0.03f)
    }

    @Test
    fun `a subject near the top needs the camera to look up`() {
        val speed = follow(box(0.5f, 0.2f))
        assertTrue(speed.tilt > 0f)
        assertEquals(0f, speed.pan)
    }

    @Test
    fun `starts gently, never exceeds the limit and brakes at once`() {
        tracker.maxSpeed = 0.3f
        assertTrue(follow(box(0.65f), frames = 1).pan <= 0.2f)
        assertTrue(follow(box(0.69f)).pan in 0.02f..0.3f)
        assertEquals(0f, follow(box(0.8f), box(0.75f), frames = 3).let { follow(box(0.6f), box(0.52f)) }.tilt)
    }

    @Test
    fun `framing on the left third keeps the subject there`() {
        tracker.framing = Framing(1f / 3, 0.5f)
        assertEquals(GimbalSpeed.Stop, follow(box(1f / 3)))
        assertTrue(follow(box(0.5f)).pan > 0f)
    }

    @Test
    fun `stays with the chosen subject when several are visible`() {
        tracker.choose(0.8f, 0.5f)
        follow(box(0.2f), box(0.8f))
        assertEquals(0.8f, tracker.subject!!.centerX)
        follow(box(0.3f), box(0.7f))
        assertEquals(0.7f, tracker.subject!!.centerX)
    }

    @Test
    fun `stops when the subject is lost instead of searching or jumping to another`() {
        assertTrue(follow(box(0.8f)).pan > 0f)
        assertEquals(GimbalSpeed.Stop, follow(box(0.1f), frames = 12))
        assertNull(tracker.subject)
    }

    private fun point(x: Float, isFocused: Boolean = true) = FocusBox(BoxKind.FocusPoint, isFocused, x, 0.5f, 0.05f, 0.05f)

    @Test
    fun `a focus point that is fixed in the picture cannot keep the gimbal turning`() {
        val tracker = SubjectTracker().apply { choose(0.8f, 0.5f) }
        val speeds = (0..60).map { tracker.update(listOf(point(0.8f)), 1_000L + it * 60) }
        assertTrue(speeds[5].pan > 0f)
        assertTrue(speeds.drop(35).all { it == GimbalSpeed.Stop })
        assertEquals(null, tracker.subject)
    }

    @Test
    fun `a focus point on a subject is followed for as long as it moves`() {
        val tracker = SubjectTracker().apply { choose(0.8f, 0.5f) }
        val speeds = (0..60).map { tracker.update(listOf(point(0.8f - (it % 10) * 0.01f)), 1_000L + it * 60) }
        assertTrue(speeds.last().pan > 0f)
    }

    @Test
    fun `many focus points on one subject count as one and tracking wins over them`() {
        val tracker = SubjectTracker().apply { choose(0.7f, 0.5f) }
        tracker.update(listOf(point(0.6f), point(0.7f), point(0.8f), point(0.1f, isFocused = false)), 1_000)
        assertEquals(0.7f, tracker.subject!!.centerX, 0.001f)
        val tracked = FocusBox(BoxKind.Tracking, false, 0.75f, 0.5f, 0.2f, 0.2f)
        tracker.update(listOf(point(0.7f), tracked), 1_060)
        assertEquals(tracked, tracker.subject)
    }

    @Test
    fun `focus alone never moves the gimbal unless the user pointed there`() {
        assertEquals(GimbalSpeed.Stop, follow(point(0.8f)))
        tracker.choose(0.5f, 0.5f)
        // Focus spread over the whole picture is not a subject.
        assertEquals(GimbalSpeed.Stop, follow(point(0.3f), point(0.5f), point(0.74f), point(0.72f)))
    }

    @Test
    fun `after losing the subject for long, only a tap starts again`() {
        follow(box(0.8f))
        follow(frames = 130)
        assertEquals(GimbalSpeed.Stop, follow(box(0.8f)))
        assertNull(tracker.subject)
        tracker.choose(0.8f, 0.5f)
        assertTrue(follow(box(0.8f)).pan > 0f)
    }

    @Test
    fun `a subject that walks out of the picture is pursued for a moment only`() {
        for (x in listOf(0.7f, 0.76f, 0.82f, 0.88f, 0.93f)) follow(box(x), frames = 1)
        repeat(12) { assertTrue(follow(frames = 1).pan > 0.3f) }
        // Then back again, slowly, and at last it rests.
        assertTrue(follow(frames = 16).pan in -0.21f..-0.1f)
        follow(frames = 75)
        // To where they went, and there it waits.
        assertEquals(GimbalSpeed.Stop, follow(frames = 95))
        tracker.choose(0.8f, 0.5f)
        // Chosen again, it is followed as before.
        assertTrue(follow(box(0.8f), frames = 3).pan > 0.1f)
    }

    @Test
    fun `a subject that disappears in the middle is not pursued`() {
        follow(box(0.5f))
        assertEquals(GimbalSpeed.Stop, follow(frames = 12))
    }

    @Test
    fun `somebody lost while walking through the middle is followed on for a moment`() {
        for (step in 0..20) follow(box(0.42f + step * 0.012f), frames = 1)
        assertTrue(follow(frames = 5).pan > 0.02f)
        // They are most likely still there, so it waits instead of searching.
        repeat(80) { step -> follow(frames = 1).let { if (step > 5) assertEquals(GimbalSpeed.Stop, it) } }
    }

    @Test
    fun `a moving subject is met earlier than one that stands still`() {
        val still = SubjectTracker().run { (0..9).map { follow(box(0.6f), 1_000L + it * 60) }.last().pan }
        val moving = SubjectTracker().run { (0..9).map { follow(box(0.51f + it * 0.01f), 1_000L + it * 60) }.last().pan }
        assertTrue("$moving should be above $still", moving > still)
    }

    @Test
    fun `never turns faster than chosen, not even when the subject is about to leave or gone`() {
        tracker.maxSpeed = 0.3f
        assertTrue(follow(box(0.68f)).pan <= 0.3f)
        follow(box(0.82f, 0.35f))
        assertTrue(follow(box(0.94f, 0.18f), frames = 30).pan in 0.1f..0.3f)
        val lost = follow(frames = 3)
        assertTrue("$lost", lost.pan <= 0.3f && lost.tilt <= 0.13f)
    }

    @Test
    fun `something quick is pursued although it was never seen at the edge`() {
        for (x in listOf(0.5f, 0.6f, 0.7f, 0.8f)) follow(box(x), frames = 1)
        assertTrue(follow(frames = 3).pan > 0.3f)
    }

    @Test
    fun `whoever stops right beside the picture is not passed by`() {
        for (step in 0..25) follow(box(0.6f + step * 0.012f), frames = 1)
        // At 1.7 pictures a second, as measured. After a whole picture they would be gone on the other side.
        val turned = (1..45).runningFold(0.0) { way, _ -> way + follow(frames = 1).pan * 1.7 * 0.06 }.max()
        assertTrue("turned $turned pictures", turned in 0.3..0.9)
    }

    @Test
    fun `never goes up after somebody it does not see, but back down`() {
        for (step in 0..12) follow(box(0.7f, 0.5f - step * 0.03f), frames = 1)
        // It may glide on for half a second.
        follow(frames = 10)
        // Then only back to where it was before it went up.
        val tilts = (1..150).map { follow(frames = 1).tilt }
        assertTrue("$tilts", tilts.all { it in -0.21f..0.001f } && tilts.any { it < 0f } && tilts.last() == 0f)
    }

    @Test
    fun `slow, normal and fast differ clearly`() {
        val (slow, normal, fast) = listOf(0.35f to 0.3f, 0.5f to 0.5f, 1f to 1f).map { (limit, vigour) ->
            chase(width = 0.6f, late = 0.7f, limit = limit, from = 0.85f, vigour = vigour).indexOfFirst { it < 0.6f } / 30f
        }
        assertTrue("$slow $normal $fast seconds", slow > normal * 1.3f && normal > fast * 1.15f)
    }

    private fun face(x: Float, y: Float, size: Float) = FocusBox(BoxKind.Face, false, x, y, size * 0.6f, size)

    @Test
    fun `talking and swaying does not move the camera, but walking away does`() {
        for ((size, sway) in listOf(0.15f to 0.05f, 0.4f to 0.09f)) {
            val tracker = SubjectTracker().apply { vigour = 0.5f; maxSpeed = 0.5f }
            fun at(frame: Int, x: Float, y: Float): GimbalSpeed {
                val now = 1_000L + frame * 33
                val body = box(x, y)
                if (frame % 3 == 0) tracker.onFaces(listOf(face(x, y, size)), now, body)
                return tracker.follow(body, now)
            }
            repeat(30) { at(it, 0.5f, 0.5f) }
            val swaying = (30..330).map { at(it, 0.5f + sway * kotlin.math.sin(it * 0.12f), 0.5f + sway * kotlin.math.sin(it * 0.19f)) }
            assertTrue("$size: ${swaying.map { it.pan }}", swaying.all { it == GimbalSpeed.Stop })
            assertTrue((331..360).map { at(it, 0.5f + (it - 330) * 0.012f, 0.5f) }.last().pan > 0.05f)
        }
    }

    @Test
    fun `somebody who stays beside the middle is centred after a while`() {
        tracker.vigour = 0.5f
        repeat(30) { follow(box(0.5f), frames = 1) }
        val speeds = (0..100).map { follow(box(0.57f), frames = 1).pan }
        assertEquals(0f, speeds[3])
        assertTrue("$speeds", speeds.any { it > 0.01f })
    }

    @Test
    fun `whoever turns round again and again does not fool it`() {
        // A quick step to the right and back to the left, over and over. It should not add to the way by itself.
        var place = 0f
        val places = chase(width = 1.7f, late = 0.7f, limit = 0.5f, vigour = 0.5f, seconds = 16) { seconds ->
            (if ((seconds / 0.8f).toInt() % 2 == 0) 0.5f else -0.5f).also { place += it / 30 }
        }
        assertTrue("${places.min()} to ${places.max()}", places.all { it in 0.05f..0.95f })
    }

    @Test
    fun `zooming in does not make it swing`() {
        fun swing(isTold: Boolean): Float {
            val tracker = SubjectTracker().apply { vigour = 0.5f; maxSpeed = 0.5f }
            val seen = ArrayDeque(List(21) { 0f })
            var aim = 0f
            var width = 0.6f
            var subject = 0f
            val places = (0 until 20 * 30).map { frame ->
                val now = 1_000L + frame * 33
                // It learned the wide lens, then the lens is zoomed four times in, and the subject takes a step.
                subject += if (frame < 300) kotlin.math.sin(frame * 0.05f) * 0.02f else 0f
                if (frame == 330) {
                    width *= 4
                    subject = aim / 0.6f * 0.6f
                    if (isTold) tracker.onZoom(4f)
                }
                if (frame == 360) subject += 0.09f
                seen.addLast((subject - aim) * width / 0.6f)
                val x = 0.5f + seen.removeFirst()
                val speed = tracker.follow(box(x).takeIf { x in 0f..1f }, now)
                aim += speed.pan * 0.6f / 30
                (subject - aim) * width / 0.6f
            }
            return -places.drop(365).min()
        }
        assertTrue("${swing(true)}", swing(true) < 0.12f)
    }

    @Test
    fun `finds somebody again without bouncing, also through a long lens`() {
        for (lens in listOf(1f, 1.6f)) {
            val tracker = SubjectTracker().apply { vigour = 0.5f; maxSpeed = 0.5f; onZoom(lens) }
            val seen = ArrayDeque(List(21) { 0.5f })
            var aim = 0f
            var subject = 0.5f
            val places = (0 until 14 * 30).map { frame ->
                // Steps out to the right, and stays right beside the picture.
                if (frame in 60..90) subject += 0.024f
                seen.addLast(subject - aim)
                val x = seen.removeFirst()
                aim += tracker.follow(box(x).takeIf { x in 0f..1f }, 1_000L + frame * 33).pan * 2f * lens / 30
                subject - aim
            }
            assertTrue("$lens went to ${places.min()}", places.drop(60).min() > 0.2f)
            assertTrue("$lens ends at ${places.last()}", places.last() in 0.35f..0.65f)
        }
    }

    /** How far the camera looks up or down over time, while somebody is at the height [heightOf] tells for each second. */
    private fun tilts(lens: Float, heightOf: (Float) -> Float): List<Pair<Float, Float>> {
        val tracker = SubjectTracker().apply { vigour = 0.5f; maxSpeed = 0.5f; onZoom(lens) }
        val seen = ArrayDeque(List(21) { 0.5f })
        var aim = 0f
        return (0 until 10 * 30).map { frame ->
            val height = heightOf(frame / 30f)
            seen.addLast(height + aim)
            val y = seen.removeFirst()
            aim += tracker.follow(box(0.5f, y).takeIf { y in 0f..1f }, 1_000L + frame * 33).tilt * 2f * lens / 30
            aim to height + aim
        }
    }

    @Test
    fun `ducking and coming up again does not rock the camera, but sitting down is followed in one move`() {
        for (lens in listOf(1f, 1.6f)) {
            val ducking = tilts(lens) { if (it in 2f..2.5f) 0.75f else 0.5f }
            assertTrue("$lens: ${ducking.minOf { it.first }}", ducking.minOf { it.first } > -0.06f)
            val sitting = tilts(lens) { if (it > 2f) 0.75f else 0.5f }
            assertTrue("$lens ends at ${sitting.last().second}", sitting.last().second in 0.43f..0.57f)
            // Never down and then up again.
            assertTrue("$lens", sitting.zipWithNext { a, b -> b.first - a.first }.max() < 0.004f)
            val arrived = sitting.indexOfFirst { it.first < -0.17f } / 30f
            assertTrue("$lens took until $arrived", arrived in 2f..5.5f)
        }
    }

    @Test
    fun `whoever seems to drop to the floor right before they are lost is not followed down`() {
        for (speed in listOf(0.3f, 0.44f, 1f)) {
            val tracker = SubjectTracker().apply { vigour = speed }
            val told = (0 until 150).map { frame ->
                // As it was when things on a table were taken for somebody.
                val y = if (frame < 60) 0.48f else 0.86f
                tracker.follow(box(0.6f, y).takeIf { frame < 78 }, 1_000L + frame * 33).tilt
            }
            assertTrue("$speed: ${told.drop(58).min()}", told.drop(58).min() > -0.01f)
        }
    }

    /** Somebody whose face is known, at [heightOf] the second. Out of the picture, or while [isMissed], nobody sees them. Returns where their eyes are in the picture, and how far the gimbal turned. */
    private fun rises(speed: Float, place: Float = 0.45f, isMissed: (Float) -> Boolean = { false }, heightOf: (Float) -> Float): List<Pair<Float, Float>> {
        val tracker = SubjectTracker().apply { vigour = speed; maxSpeed = 0.5f; framing = Framing(0.36f, place) }
        val seen = ArrayDeque(List(21) { heightOf(0f) })
        var aim = 0f
        return (0 until 14 * 30).map { frame ->
            val now = 1_000L + frame * 33
            val height = heightOf(frame / 30f) + aim
            seen.addLast(height)
            val y = seen.removeFirst()
            val body = FocusBox(BoxKind.Tracking, true, 0.36f, y + 0.25f, 0.66f, 0.9f).takeIf { y in 0.02f..0.98f && !isMissed(frame / 30f) }
            if (body != null) tracker.onFaces(listOf(FocusBox(BoxKind.Face, false, 0.36f, y + 0.04f, 0.2f, 0.3f)), now, body)
            val told = tracker.follow(body, now)
            assertTrue("looks beside them at $frame: ${told.pan}", body != null || told.pan > -0.1f)
            aim += told.tilt * 2.5f / 30
            height to aim
        }
    }

    @Test
    fun `whoever sits down or stands up so quickly that they are gone is followed down or up`() {
        for (speed in listOf(0.3f, 0.44f, 1f)) {
            val down = rises(speed) { if (it < 2f) 0.45f else minOf(0.45f + (it - 2f) * 1.4f, 1.15f) }
            assertTrue("$speed ends at ${down.last()}", down.last().first in 0.35f..0.6f)
            val up = rises(speed) { if (it < 2f) 0.45f else maxOf(0.45f - (it - 2f) * 1.4f, -0.25f) }
            assertTrue("$speed ends at ${up.last()}", up.last().first in 0.3f..0.55f)
        }
    }

    /** Somebody so close that the head fills 40 % of the height, whom nobody recognises once half of the head is outside. Returns where the eyes are, and the gimbal. */
    private fun closeUp(speed: Float, reach: Float = 2.3f, late: Int = 21, heightOf: (Float) -> Float): List<Pair<Float, Float>> {
        val tracker = SubjectTracker().apply { vigour = speed; maxSpeed = 0.5f; onLens(17f) }
        val seen = ArrayDeque(List(late) { heightOf(0f) })
        var aim = 0f
        return (0 until 14 * 30).map { frame ->
            val now = 1_000L + frame * 33
            val height = heightOf(frame / 30f) + aim
            seen.addLast(height)
            val y = seen.removeFirst()
            val body = FocusBox(BoxKind.Tracking, true, 0.5f, y + 0.3f, 0.7f, 1f).takeIf { y in 0.03f..0.93f }
            if (body != null) tracker.onFaces(listOf(FocusBox(BoxKind.Face, false, 0.5f, y + 0.05f, 0.27f, 0.4f)), now, body)
            aim += tracker.follow(body, now).tilt * reach / 30
            height to aim
        }
    }

    @Test
    fun `whoever moves up or down close to the camera does not make it nod`() {
        for (speed in listOf(0.3f, 0.44f, 1f)) for (reach in listOf(1.9f, 2.3f, 2.7f)) for (way in listOf(-0.75f, -0.55f, 0.55f, 0.75f)) {
            val seen = closeUp(speed, reach) { if (it < 2f) 0.5f else 0.5f + way * minOf(1f, (it - 2f) * 2f) }
            val turned = seen.map { it.second }
            val tooFar = abs(if (way < 0) turned.max() else turned.min()) - abs(way)
            assertTrue("$speed $reach $way went too far by $tooFar", tooFar < 0.08f)
            assertTrue("$speed $reach $way ends at ${seen.last().first}", seen.last().first in 0.42f..0.58f)
        }
        // What was told to the gimbal before they were lost is still under way. Without counting it, this was 3.1.
        val bobbing = closeUp(1f) { if (it < 2f || it > 8f) 0.5f else 0.5f - 0.35f * kotlin.math.sin((it - 2f) * 2.513f) }
        val way = bobbing.zipWithNext { a, b -> abs(b.second - a.second) }.sum()
        assertTrue("turned $way pictures", way < 2.8f)
    }

    /** Somebody right in front of the camera, whose head is [size] of the picture high. [seenAt] is where their eyes seem to be, or null. Returns how far it turned. */
    private fun rightInFront(speed: Float, size: Float, seenAt: (Float, Float) -> Float?): List<Float> {
        val tracker = SubjectTracker().apply { vigour = speed; maxSpeed = 0.5f; framing = Framing(0.5f, 0.42f); onLens(17f) }
        val turned = ArrayDeque(List(21) { 0f })
        var aim = 0f
        return (0 until 10 * 30).map { frame ->
            val now = 1_000L + frame * 33
            turned.addLast(aim)
            val y = seenAt(frame / 30f, turned.removeFirst())
            val body = y?.let { FocusBox(BoxKind.Tracking, true, 0.5f, it + size * 0.6f, 0.8f, 1.2f) }
            if (body != null) tracker.onFaces(listOf(FocusBox(BoxKind.Face, false, 0.5f, y + size * 0.125f, size * 0.6f, size)), now, body)
            aim += tracker.follow(body, now).tilt * 2.5f / 30
            aim
        }
    }

    @Test
    fun `whoever is right in front of the camera and lost for a moment does not make it shoot up`() {
        for (speed in listOf(0.3f, 0.44f, 0.6f, 1f)) {
            // As it was in the log: the eyes seemed to jump to the top, then nobody was seen for 12 pictures, and they had never left.
            val moment = rightInFront(speed, 0.58f) { time, aim -> if (time < 2f) 0.43f + aim else if (time < 2.25f) 0.43f + aim - (time - 2f) * 1.3f else if (time < 2.75f) null else 0.43f + aim }
            assertTrue("$speed shot up by ${moment.max()}", moment.max() < 0.08f)
            val stood = rightInFront(speed, 0.58f) { time, aim -> (0.43f + aim - (time - 2f).coerceIn(0f, 0.5f) * 1.2f).takeIf { it > 0.08f } }
            assertTrue("$speed follows whoever really stands up: ${stood.last()}", stood.last() in 0.45f..0.65f)
        }
    }

    @Test
    fun `whoever leaves at a lower corner is followed to the side and down`() {
        // As it was in the log: last seen at 90 and 91 %, and then it only turned to the side.
        val tracker = SubjectTracker().apply { vigour = 0.5f; maxSpeed = 0.5f; onLens(13f) }
        var now = 1_000L
        for (step in 0..30) {
            val body = FocusBox(BoxKind.Tracking, true, 0.55f + step * 0.0125f, 0.5f + step * 0.0135f, 0.3f, 0.5f)
            tracker.onFaces(listOf(FocusBox(BoxKind.Face, false, body.centerX, body.centerY, 0.2f, 0.3f)), now, body)
            tracker.follow(body, now)
            now += 33
        }
        val told = (1..45).map { tracker.follow(null, now + it * 33L) }
        assertTrue("$told", told.maxOf { it.pan } > 0.3f && told.minOf { it.tilt } < -0.15f)
    }

    @Test
    fun `whoever is not found below is waited for where they were`() {
        val gone = rises(0.44f, isMissed = { it > 2.7f }) { if (it < 2f) 0.45f else 0.85f }
        assertTrue("goes after them: ${gone.minOf { it.second }}", gone.minOf { it.second } in -0.9f..-0.3f)
        assertTrue("and back: ${gone.last()}", gone.last().second > -0.25f)
    }

    /** Somebody at [placeOf] the second in a room, through a wide lens that turns 0.65 pictures a second. Returns where they are in the picture each time. */
    private fun throughWideLens(place: Float, placeOf: (Float) -> Float): List<Float> {
        val tracker = SubjectTracker().apply { vigour = 0.5f; maxSpeed = 0.5f; framing = Framing(place, 0.5f); onLens(13f) }
        val seen = ArrayDeque(List(21) { place })
        var aim = 0f
        return (0 until 16 * 30).map { frame ->
            val now = placeOf(frame / 30f) - aim
            seen.addLast(now)
            val x = seen.removeFirst()
            aim += tracker.follow(FocusBox(BoxKind.Tracking, true, x, 0.5f, 0.25f, 0.4f).takeIf { x in 0.02f..0.98f }, 1_000L + frame * 33).pan * 0.65f / 30
            now
        }
    }

    @Test
    fun `whoever walks out quickly is caught up with, also from a place close to that side`() {
        for (place in listOf(0.5f, 2f / 3)) {
            // Out of the picture within a second, and then they stand still.
            val places = throughWideLens(place) { place + ((it - 2) * 0.9f).coerceIn(0f, 1f) }
            assertTrue("$place: ${places.filterIndexed { i, _ -> i % 15 == 0 }}", places.takeLast(60).all { it in place - 0.12f..place + 0.12f })
        }
    }

    /** Somebody at [placeOf] the second in a room, and a gimbal that turns 2.5 pictures a second. Returns where they are in the picture, and how the gimbal turned. */
    private fun freely(placeOf: (Float) -> Float): List<Pair<Float, Float>> {
        val tracker = SubjectTracker().apply { isFree = true; vigour = 0.44f; maxSpeed = 0.5f }
        val seen = ArrayDeque(List(18) { placeOf(0f) })
        var aim = 0f
        return (0 until 300).map { frame ->
            val place = placeOf(frame / 30f) - aim
            seen.addLast(place)
            val x = seen.removeFirst()
            val speed = tracker.follow(box(x, 0.45f).takeIf { x in 0f..1f }, 1_000L + frame * 33).pan
            aim += speed * 2.5f / 30
            place to speed
        }
    }

    @Test
    fun `whoever moves freely is left alone anywhere in the picture, and brought back before they leave it`() {
        val pacing = freely { 0.5f + 0.2f * kotlin.math.sin(it) }
        assertTrue("${pacing.maxOf { kotlin.math.abs(it.second) }}", pacing.all { it.second == 0f })
        val leaving = freely { if (it < 2) 0.5f else minOf(0.5f + (it - 2) * 0.3f, 1.4f) }
        assertTrue("${leaving.map { it.first }}", leaving.all { it.first in 0.05f..0.95f })
        // Not to the middle, only back into it.
        assertTrue("ends at ${leaving.last()}", leaving.last().first in 0.53f..0.8f && leaving.last().second == 0f)
    }

    @Test
    fun `knows that the gimbal stopped while no pictures came`() {
        val axis = DelayedAxis()
        axis.order(0.5f, 1_000)
        axis.order(0.5f, 1_200)
        // Then nothing for more than a second.
        assertEquals(0.1f + 0.2f, axis.turnedUntil(2_500), 0.001f)
        axis.order(0.5f, 2_500)
        assertEquals(0.3f + 0.05f, axis.turnedUntil(2_600), 0.001f)
    }

    @Test
    fun `is only settled once the late picture shows the truth`() {
        fun at(frame: Int, x: Float): Boolean {
            tracker.follow(box(x), 1_000L + frame * 33)
            return tracker.isSettled(1_000L + frame * 33)
        }
        assertTrue((0..40).map { at(it, 0.5f) }.last())
        // Walking, and shortly after it, a camera told to focus there would find the wall.
        assertTrue((41..60).map { at(it, 0.5f + (it - 40) * 0.012f) }.takeLast(10).none { it })
        tracker.reset()
        val still = (61..160).map { at(it, 0.5f) }
        assertTrue(still.take(18).none { it } && still.last())
    }

    @Test
    fun `slow starts and stops more softly than fast`() {
        fun hardestChange(limit: Float, vigour: Float): Float {
            val tracker = SubjectTracker().apply { maxSpeed = limit; this.vigour = vigour }
            val places = List(30) { 0.85f } + List(40) { 0.5f }
            val speeds = places.mapIndexed { frame, x -> tracker.follow(box(x), 1_000L + frame * 33).pan }
            return speeds.zipWithNext { a, b -> kotlin.math.abs(b - a) }.max()
        }
        val (slow, normal, fast) = listOf(0.35f to 0.3f, 0.5f to 0.5f, 1f to 1f).map { (limit, vigour) -> hardestChange(limit, vigour) }
        assertTrue("$slow $normal $fast", slow < normal && normal < fast && slow < fast * 0.6f)
    }

    /** A gimbal that turns up to [width] pictures a second, seen [late] seconds ago at 30 pictures a second, as over Wi-Fi. */
    private fun chase(width: Float = 2.5f, late: Float = 0.5f, limit: Float = 0.28f, from: Float = 0.5f, seconds: Int = 12, vigour: Float = 1f, speedOf: (Float) -> Float = { 0f }): List<Float> {
        val tracker = SubjectTracker().apply { maxSpeed = limit; this.vigour = vigour }
        val seen = ArrayDeque(List((late * 30).toInt()) { from })
        var subject = from
        var aim = 0f
        return (0 until seconds * 30).map { frame ->
            subject += speedOf(frame / 30f) / 30
            seen.addLast(subject - aim)
            val x = seen.removeFirst()
            val speed = tracker.follow(box(x).takeIf { x in 0f..1f }, 1_000L + frame * 33)
            aim += speed.pan * width / 30
            subject - aim
        }
    }

    @Test
    fun `keeps somebody who walks by in the picture and settles without swinging`() {
        val places = chase { seconds -> if (seconds < 4) 0.35f else 0f }
        assertTrue("$places", places.all { it in 0.05f..0.95f })
        assertTrue("${places.takeLast(20)}", places.takeLast(20).all { it in 0.4f..0.6f })
    }

    @Test
    fun `turns to a subject at the side in one calm move, although the picture is late`() {
        for (limit in listOf(0.12f, 0.28f, 0.6f)) {
            val places = chase(limit = limit, from = 0.85f)
            assertTrue("$limit goes too far, to ${places.min()}", places.min() > 0.4f)
            assertTrue("$limit ends at ${places.last()}", places.last() in 0.42f..0.58f)
        }
    }

    /** Like [chase], but it also sees the background move, and the subject paces up and down all the time. */
    private fun calibrated(width: Float, late: Float, seconds: Int = 24, since: Long = 1_000L): Pair<SubjectTracker, List<Float>> {
        val tracker = SubjectTracker()
        val seen = ArrayDeque(List((late * 30).toInt()) { 0.5f to 0f })
        var subject = 0.5f
        var aim = 0f
        return tracker to (0 until seconds * 30).map { frame ->
            val time = frame / 30f
            if (time < seconds - 8) subject += kotlin.math.sin(time * 1.3f) * 0.35f / 30
            if (frame == (seconds - 6) * 30) subject += 0.3f
            seen.addLast(subject - aim to aim)
            val (x, turned) = seen.removeFirst()
            tracker.onBackground(Framing(-turned, 0f), since + frame * 33)
            aim += tracker.follow(box(x).takeIf { x in 0f..1f }, since + frame * 33).pan * width / 30
            subject - aim
        }
    }

    @Test
    fun `steers just as well on a phone that was switched on for months`() {
        val (fresh, places) = calibrated(1.7f, 0.9f)
        val (old, later) = calibrated(1.7f, 0.9f, since = 90L * 24 * 60 * 60 * 1_000)
        assertEquals(fresh.learned, old.learned)
        places.zip(later).forEach { (a, b) -> assertEquals(a, b, 0.001f) }
    }

    @Test
    fun `learns from the background how late the picture is, however the subject moves`() {
        for ((width, late) in listOf(1.2f to 0.6f, 1.7f to 0.9f, 1.7f to 1.1f, 4f to 0.7f)) {
            val (tracker, places) = calibrated(width, late)
            val (reach, delay) = tracker.learned.substringBefore(" s").split("/").map { it.toFloat() }
            assertEquals("delay of $width and $late: ${tracker.learned}", late, delay, 0.1f)
            assertEquals("reach of $width and $late: ${tracker.learned}", width, reach, width * 0.15f)
            // A jump to the side six seconds before the end is in the middle again soon after it can be seen.
            val after = places.takeLast(6 * 30).drop(((late + 1.2f) * 30).toInt())
            assertTrue("$width and $late: ${after.min()} to ${after.max()}", after.all { it in 0.38f..0.62f })
        }
    }

    @Test
    fun `with a long lens it calms down within seconds`() {
        for (width in listOf(5f, 8f)) {
            val places = chase(width = width, from = 0.8f, seconds = 20)
            assertTrue("$width still swings from ${places.takeLast(150).min()} to ${places.takeLast(150).max()}", places.takeLast(150).run { max() - min() } < 0.15f)
        }
    }
}
