package app.jobersi10.cameracompanion

import app.jobersi10.cameracompanion.CameraButton.Accessories
import app.jobersi10.cameracompanion.CameraButton.Center
import app.jobersi10.cameracompanion.CameraButton.Follow
import app.jobersi10.cameracompanion.CameraButton.FullScreen
import app.jobersi10.cameracompanion.CameraButton.Lock
import app.jobersi10.cameracompanion.CameraButton.Look
import app.jobersi10.cameracompanion.CameraButton.Monitor
import app.jobersi10.cameracompanion.CameraButton.More
import app.jobersi10.cameracompanion.CameraButton.Phone
import app.jobersi10.cameracompanion.CameraButton.Shortcuts
import app.jobersi10.cameracompanion.CameraButton.Takes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ButtonLayoutTest {
    private val standard = ButtonLayout.Standard

    @Test
    fun `a button moves within its place, and on into the next one`() {
        assertEquals(listOf(Look, Monitor, Takes, Shortcuts, More), standard.move(Monitor, isLater = true).bar)
        // The place above is full, so the two change places.
        val swapped = standard.move(Monitor, isLater = false)
        assertEquals(listOf(Follow, Lock, Monitor), swapped.top)
        assertEquals(listOf(FullScreen, Look, Takes, Shortcuts, More), swapped.bar)
        val roomy = standard.remove(Lock).move(Monitor, isLater = false)
        assertEquals(listOf(Follow, FullScreen, Monitor), roomy.top)
        assertEquals(listOf(Look, Takes, Shortcuts, More), roomy.bar)
        val beside = standard.move(More, isLater = true)
        assertEquals(listOf(More), beside.side)
        assertEquals(listOf(Monitor, Look, Takes, Shortcuts, Accessories), beside.bar)
        assertFalse(standard.canMove(Follow, isLater = false))
        assertFalse(standard.canMove(Accessories, isLater = true))
    }

    @Test
    fun `no button is ever lost or doubled, however they are moved`() {
        var layout = standard.add(Center)
        val random = java.util.Random(7)
        repeat(2_000) {
            layout = layout.move(CameraButton.entries[random.nextInt(CameraButton.entries.size)], random.nextBoolean())
            val all = layout.top + layout.bar + layout.side
            assertEquals(all.size, all.toSet().size)
            assertEquals((standard.top + standard.bar + standard.side + Center).toSet(), all.toSet())
            ButtonPlace.entries.forEach { assertTrue(layout.of(it).size <= it.room) }
            assertEquals(layout, ButtonLayout.of(layout.toText()))
        }
    }

    @Test
    fun `buttons are added where there is room, and the one for settings stays`() {
        val more = standard.add(Center)
        assertEquals(Center, more.bar.last())
        assertFalse(more.hasRoom)
        assertEquals(more, more.add(Phone))
        assertEquals(Phone, more.remove(Lock).add(Phone).top.last())
        assertEquals(standard, standard.remove(More))
        assertTrue(Lock in standard.remove(Lock).unused)
    }

    @Test
    fun `what cannot be read is left out`() {
        assertEquals(standard, ButtonLayout.of(null))
        assertEquals(standard, ButtonLayout.of("nonsense"))
        assertEquals(ButtonLayout(listOf(Lock), listOf(Monitor, More), emptyList()), ButtonLayout.of("Lock,Teleport|Monitor,Lock|"))
    }
}
