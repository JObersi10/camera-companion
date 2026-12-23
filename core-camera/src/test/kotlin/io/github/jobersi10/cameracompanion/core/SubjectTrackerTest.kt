package io.github.jobersi10.cameracompanion.core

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
        assertTrue(follow(box(0.8f)).pan > 0.3f)
        assertTrue(follow(box(0.6f)).pan < 0.15f)
        assertEquals(GimbalSpeed.Stop, follow(box(0.52f)))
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
        assertTrue(follow(box(0.69f)).pan in 0.2f..0.3f)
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
        follow(frames = 60)
        assertEquals(GimbalSpeed.Stop, follow(box(0.8f)))
        assertNull(tracker.subject)
        tracker.choose(0.8f, 0.5f)
        assertTrue(follow(box(0.8f)).pan > 0f)
    }

    @Test
    fun `a subject that walks out of the picture is pursued for a moment only`() {
        for (x in listOf(0.7f, 0.76f, 0.82f, 0.88f, 0.93f)) follow(box(x), frames = 1)
        repeat(20) { assertTrue(follow(frames = 1).pan > 0.3f) }
        assertEquals(GimbalSpeed.Stop, follow(frames = 10))
        // Seen again in time, it is followed as before.
        assertTrue(follow(box(0.8f)).pan > 0f)
    }

    @Test
    fun `a subject that disappears in the middle is not pursued`() {
        follow(box(0.5f))
        assertEquals(GimbalSpeed.Stop, follow(frames = 12))
    }

    @Test
    fun `a moving subject is met earlier than one that stands still`() {
        val still = SubjectTracker().run { (0..9).map { follow(box(0.6f), 1_000L + it * 60) }.last().pan }
        val moving = SubjectTracker().run { (0..9).map { follow(box(0.51f + it * 0.01f), 1_000L + it * 60) }.last().pan }
        assertTrue("$moving should be above $still", moving > still)
    }

    @Test
    fun `hurries beyond the chosen speed only when the subject is about to leave`() {
        tracker.maxSpeed = 0.3f
        assertTrue(follow(box(0.68f)).pan <= 0.3f)
        assertTrue(follow(box(0.9f)).pan > 0.45f)
    }

    @Test
    fun `something quick is pursued although it was never seen at the edge`() {
        for (x in listOf(0.5f, 0.6f, 0.7f, 0.8f)) follow(box(x), frames = 1)
        assertTrue(follow(frames = 3).pan > 0.5f)
    }

    /** A gimbal that turns up to two and a half picture widths per second, seen a sixth of a second late. */
    private fun chase(speedOf: (Float) -> Float): List<Float> {
        val tracker = SubjectTracker()
        val seen = ArrayDeque(List(5) { 0.5f })
        var subject = 0.5f
        var aim = 0f
        return (0 until 150).map { frame ->
            subject += speedOf(frame / 30f) / 30
            seen.addLast(subject - aim)
            val x = seen.removeFirst()
            val speed = tracker.follow(box(x).takeIf { x in 0f..1f }, 1_000L + frame * 33)
            aim += speed.pan * 2.5f / 30
            subject - aim
        }
    }

    @Test
    fun `keeps a runner in the picture and settles without swinging`() {
        val places = chase { seconds -> if (seconds < 2) 1.2f else 0f }
        assertTrue("$places", places.all { it in 0.05f..0.95f })
        assertTrue("${places.takeLast(20)}", places.takeLast(20).all { it in 0.42f..0.58f })
    }

    /**
     * A still subject, seen [late] frames of 60 ms ago, by a gimbal that turns [width] pictures a second. Returns how far
     * it swings in the first and in the last five seconds of a minute.
     */
    private fun swing(width: Float, late: Int, tracker: SubjectTracker = SubjectTracker()): Pair<Float, Float> {
        var place = 0.8f
        val seen = ArrayDeque(List(late + 1) { place })
        val places = (0 until 1_000).map { frame ->
            seen += place
            val speed = tracker.follow(box(0.5f, seen.removeFirst()), 1_000L + frame * 60)
            place = (place + speed.tilt * width * 0.06f).coerceIn(0f, 1f)
            place
        }
        fun List<Float>.width() = max() - min()
        return places.subList(20, 103).width() to places.takeLast(83).width()
    }

    @Test
    fun `with a long lens it stops swinging by itself`() {
        assertTrue("a short lens is calm from the start", swing(width = 2.5f, late = 3).second < 0.03f)
        for (width in listOf(6f, 10f, 16f)) for (late in listOf(3, 5)) {
            val (first, last) = swing(width, late)
            assertTrue("$width, $late: from $first to $last", last < 0.09f)
        }
    }

    @Test
    fun `it keeps its full force where nothing swings`() {
        val tracker = SubjectTracker()
        swing(width = 2.5f, late = 1, tracker)
        assertEquals(1f to 1f, tracker.force)
        swing(width = 10f, late = 4, tracker)
        assertTrue(tracker.force.second < 0.7f && tracker.force.first == 1f)
    }
}
