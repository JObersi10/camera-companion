package app.jobersi10.cameracompanion

import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdatesTest {
    @get:Rule
    val finishSaves = FinishSaves()
    private val preferences = AppPreferences(ApplicationProvider.getApplicationContext<CompanionApplication>().dataStore)
    private fun release(tag: String, page: String = "$SOURCE_URL/releases/tag/$tag") = """{"tag_name":"$tag","html_url":"$page"}"""

    @Test
    fun `versions are compared by their numbers`() {
        assertTrue(isNewer("1.0.1", "1.0.0") && isNewer("1.10", "1.9.9") && isNewer("2.0.0", "1.9"))
        assertFalse(isNewer("1.0.0", "1.0.0") || isNewer("1.0", "1.0.0") || isNewer("0.9", "1.0.0") || isNewer("dev", "1.0.0") || isNewer("", "1.0.0"))
    }

    @Test
    fun `a newer release is offered, but never a page from somewhere else`() = runBlocking {
        suspend fun found(reply: String?) = Updates(preferences, "1.0.0") { reply }.run { look(); state.value }
        assertEquals(UpdateState.Available("1.1.0", "$SOURCE_URL/releases/tag/v1.1.0"), found(release("v1.1.0")))
        assertEquals(UpdateState.Newest, found(release("v1.0.0")))
        assertEquals("there is no release yet", UpdateState.Newest, found(null))
        assertEquals(UpdateState.Newest, found("<html>"))
        assertEquals(UpdateState.Newest, found(release("v9.9.9", "https://example.com/app.apk")))
        assertEquals(UpdateState.Newest, found(release("v9.9.9", "$SOURCE_URL.example.com/app.apk")))
        assertEquals(UpdateState.Unreachable, Updates(preferences, "1.0.0") { throw IOException() }.run { look(); state.value })
    }

    @Test
    fun `by itself it asks only when that is turned on, and once a day`() = runBlocking {
        var asked = 0
        val updates = Updates(preferences, "1.0.0") { asked++; release("v1.0.0") }
        val day = 24 * 60 * 60_000L
        updates.lookIfDue(100 * day)
        assertEquals(0, asked)
        preferences.setLooksForUpdates(true)
        updates.lookIfDue(100 * day)
        updates.lookIfDue(100 * day + 1)
        assertEquals(1, asked)
        updates.lookIfDue(101 * day + 1)
        assertEquals(2, asked)
    }
}
