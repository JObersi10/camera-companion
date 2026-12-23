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
        assertTrue(follow(box(0.95f), frames = 1).pan <= 0.12f)
        assertEquals(0.3f, follow(box(0.95f)).pan)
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
}
