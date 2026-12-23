package io.github.jobersi10.cameracompanion

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.jobersi10.cameracompanion.core.CameraDevice
import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.CameraShot
import io.github.jobersi10.cameracompanion.core.MediaKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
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
    fun `the background is dynamic unless chosen otherwise, and imports remember each camera`() = runTest {
        val preferences = CameraRepository(context).preferences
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
    fun `watching does nothing without permission`() {
        val watch = CameraWatch(context)
        watch.start()
        watch.stop()
        assertTrue(watch.note("a") && !watch.note("a"))
        watch.forget("a")
        assertTrue(watch.present.value.isEmpty())
    }
}
