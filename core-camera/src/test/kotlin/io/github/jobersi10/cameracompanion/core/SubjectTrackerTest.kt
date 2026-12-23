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
        assertTrue(follow(box(0.8f)).pan > 0.03f)
        val framed = SubjectTracker()
        repeat(10) { assertEquals(GimbalSpeed.Stop, framed.update(listOf(box(0.52f)), 1_000L + it * 33)) }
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
        assertEquals(GimbalSpeed.Stop, follow(frames = 75))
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
        for (step in 0..20) follow(box(0.3f + step * 0.012f), frames = 1)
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
        val turned = (1..45).sumOf { follow(frames = 1).pan * 1.7 / 30 }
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
        val (slow, normal, fast) = listOf(0.3f to 0.35f, 0.7f to 0.7f, 1f to 1f).map { (limit, vigour) ->
            chase(width = 0.6f, late = 0.7f, limit = limit, from = 0.85f, vigour = vigour).indexOfFirst { it < 0.6f } / 30f
        }
        assertTrue("$slow $normal $fast seconds", slow > normal * 1.4f && normal > fast * 1.15f)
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
