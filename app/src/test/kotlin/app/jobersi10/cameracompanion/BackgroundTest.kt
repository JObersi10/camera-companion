package app.jobersi10.cameracompanion

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.util.Rational
import androidx.test.core.app.ApplicationProvider
import app.jobersi10.cameracompanion.core.CameraCapabilities
import app.jobersi10.cameracompanion.core.CameraDevice
import app.jobersi10.cameracompanion.core.CameraFile
import app.jobersi10.cameracompanion.core.CameraShot
import app.jobersi10.cameracompanion.core.ConnectionState
import app.jobersi10.cameracompanion.core.MediaKind
import app.jobersi10.cameracompanion.ui.CameraViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackgroundTest {
    @get:Rule
    val saves = FinishSaves()

    private val context = ApplicationProvider.getApplicationContext<CompanionApplication>()
    private val camera = CameraDevice("AA:BB", "My camera", isPaired = true)
    private val day = 24 * 60 * 60_000L
    private fun shot(at: Long) = CameraShot(at, at, listOf(CameraFile(at, "$at.JPG", MediaKind.Jpeg, 1)))

    @Test
    fun `only what is new is fetched, and the first time only the newest day`() {
        val card = listOf(shot(9 * day + 500), shot(9 * day + 100), shot(8 * day + 900), shot(3 * day))
        assertEquals(listOf(9 * day + 500, 9 * day + 100), card.since(null).map { it.id })
        assertEquals(listOf(9 * day + 500), card.since(9 * day + 100).map { it.id })
        assertEquals(3, card.since(5 * day).size)
        assertTrue(card.since(9 * day + 500).isEmpty() && emptyList<CameraShot>().since(null).isEmpty())
        // Midnight belongs to the new day.
        assertEquals(1, listOf(shot(9 * day), shot(9 * day - 1)).since(null).size)
    }

    @Test
    fun `the background is dynamic unless chosen otherwise, and imports remember each camera`() {
        val preferences = CameraRepository(context).preferences
        // The repository saves on the main thread too. Whoever blocks that thread here waits forever.
        val check = CoroutineScope(Dispatchers.IO).async { remembers(preferences) }
        val end = System.nanoTime() + 20_000_000_000
        while (!check.isCompleted) {
            assertTrue("Something is never saved", System.nanoTime() < end)
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(2)
        }
        runBlocking { check.await() }
    }

    private suspend fun remembers(preferences: AppPreferences) {
        assertEquals(BackgroundMode.Dynamic, preferences.backgroundMode.first())
        preferences.setBackgroundMode(BackgroundMode.Never)
        assertEquals(BackgroundMode.Never, preferences.backgroundMode.first())
        assertNull(preferences.lastImported("a"))
        preferences.setLastImported("a", 5)
        preferences.setLastImported("b", 7)
        preferences.setLastImported("a", 9)
        assertEquals(9L to 7L, preferences.lastImported("a") to preferences.lastImported("b"))
    }

    private val shown get() = shadowOf(context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).allNotifications.lastOrNull()
    private val Notification.buttons get() = actions.orEmpty().map { it.title.toString() }

    @Test
    fun `a camera nearby can be connected, and its notification leaves half an hour after it`() {
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val notifier = CameraNotifier(context)
        notifier.gone(camera, isOnlyUpdate = true)
        assertNull("nothing appears for a camera that was not announced", shown)
        notifier.nearby(camera, offersLocation = true)
        assertEquals(listOf("Connect", "Import new", "Send location"), shown!!.buttons)
        notifier.gone(camera, isOnlyUpdate = true)
        assertEquals(30 * 60_000L, shown!!.timeoutAfter)
        assertEquals(listOf("Connect", "Import new"), shown!!.buttons)
        notifier.clear()
        assertNull(shown)
    }

    @Test
    fun `a camera that wants to send photos says so once, and offers to receive them`() {
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val notifier = CameraNotifier(context)
        notifier.wantsToSend(camera)
        assertEquals(listOf("Receive"), shown!!.buttons)
        val first = shown
        notifier.wantsToSend(camera)
        assertTrue("only once", first === shown)
        // The notice that the camera is there is another one.
        notifier.clear()
        assertEquals(listOf("Receive"), shown!!.buttons)
        notifier.clearSending()
        assertNull(shown)
    }

    @Test
    fun `following goes on unseen only if wanted, and ends from the notification`() {
        val client = ScriptedClient()
        val repository = CameraRepository(context, client, ScriptedGimbal(), ScriptedSetup()) { emptyList() }
        val camera = CameraViewModel(repository)
        fun waitUntil(what: String, condition: () -> Boolean) {
            val end = System.nanoTime() + 5_000_000_000
            while (!condition()) {
                assertTrue(what, System.nanoTime() < end)
                shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20))
                Thread.sleep(5)
            }
        }
        client.state.value = ConnectionState.Connected(CameraDevice("AA:BB", "My camera", isPaired = true), CameraCapabilities(true, true, true, true))
        camera.isLiveViewShown = true
        camera.setTracking(true)
        repeat(20) { shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20)) }
        assertEquals(false, repository.unseenLive.isOn.value)
        camera.setLeaveMode(LeaveMode.KeepGoing)
        waitUntil("goes on") { repository.unseenLive.isOn.value }
        assertTrue("nobody disconnects meanwhile", repository.isBusy)
        repository.unseenLive.stop()
        waitUntil("ends") { !repository.unseenLive.isOn.value && !camera.tracking.value.isOn }
        // Following alone does not bring it back until the app was open.
        camera.setTracking(true)
        repeat(20) { shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20)) }
        assertEquals(false, repository.unseenLive.isOn.value)
    }

    @Test
    fun `following goes on in the other menus of the app if it is wanted`() {
        val client = ScriptedClient()
        val repository = CameraRepository(context, client, ScriptedGimbal(), ScriptedSetup()) { emptyList() }
        val camera = CameraViewModel(repository)
        fun wait(isOn: Boolean) {
            repeat(60) {
                shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20))
                Thread.sleep(5)
            }
            assertEquals(isOn, repository.unseenLive.isOn.value)
        }
        client.state.value = ConnectionState.Connected(CameraDevice("AA:BB", "My camera", isPaired = true), CameraCapabilities(true, true, true, true))
        val screen = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup()
        assertTrue(repository.isVisible.value)
        camera.isLiveViewShown = true
        camera.setTracking(true)
        camera.isLiveViewShown = false
        // Another test may have left it on.
        camera.setLeaveMode(LeaveMode.Stop)
        wait(isOn = false)
        camera.setLeaveMode(LeaveMode.KeepGoing)
        wait(isOn = true)
        // Back on the live view, the screen shows it by itself again.
        camera.isLiveViewShown = true
        wait(isOn = false)
        camera.isLiveViewShown = false
        wait(isOn = true)
        camera.setTracking(false)
        wait(isOn = false)
        screen.pause().stop().destroy()
    }

    @Test
    fun `the small window has a shape that Android accepts`() {
        assertEquals(Rational(3, 2), windowShape(1024 to 683 - 1).let { if (it.toFloat() in 1.49f..1.51f) Rational(3, 2) else it })
        listOf(4000 to 1000, 1000 to 4000, 0 to 0, 1920 to 1080).forEach { assertTrue(windowShape(it).toFloat() in 1 / 2.39f..2.39f) }
    }

    @Test
    fun `watching does nothing without permission`() {
        val watch = CameraWatch(context)
        watch.start()
        watch.stop()
        assertTrue(watch.note("a") && !watch.note("a"))
        watch.forget("a")
        assertTrue(watch.present.value.isEmpty())
    }
}
