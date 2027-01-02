package app.jobersi10.cameracompanion

import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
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

    @Before
    fun noBetas() = runBlocking { preferences.setWantsBetas(false) }

    private fun release(tag: String, page: String = "$SOURCE_URL/releases/tag/$tag") = """{"tag_name":"$tag","html_url":"$page"}"""

    @Test
    fun `versions are compared by their numbers`() {
        assertTrue(isNewer("1.0.1", "1.0.0") && isNewer("1.10", "1.9.9") && isNewer("2.0.0", "1.9"))
        assertFalse(isNewer("1.0.0", "1.0.0") || isNewer("1.0", "1.0.0") || isNewer("0.9", "1.0.0") || isNewer("dev", "1.0.0") || isNewer("", "1.0.0"))
    }

    @Test
    fun `a newer release is offered, but never a page from somewhere else`() = runBlocking {
        suspend fun found(reply: String?) = Updates(preferences, InstalledBuild("1.0.0")) { reply }.run { look(); state.value }
        assertEquals(UpdateState.Available("1.1.0", "$SOURCE_URL/releases/tag/v1.1.0"), found(release("v1.1.0")))
        assertEquals(UpdateState.Newest, found(release("v1.0.0")))
        assertEquals("there is no release yet", UpdateState.Newest, found(null))
        assertEquals(UpdateState.Newest, found("<html>"))
        assertEquals(UpdateState.Newest, found(release("v9.9.9", "https://example.com/app.apk")))
        assertEquals(UpdateState.Newest, found(release("v9.9.9", "$SOURCE_URL.example.com/app.apk")))
        assertEquals(UpdateState.Unreachable, Updates(preferences, InstalledBuild("1.0.0")) { throw IOException() }.run { look(); state.value })
    }

    @Test
    fun `by itself it asks only when that is turned on, and once a day`() = runBlocking {
        var asked = 0
        val updates = Updates(preferences, InstalledBuild("1.0.0")) { asked++; release("v1.0.0") }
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

    @Test
    fun `development builds count only if they are wanted, and only if they are newer`() = runBlocking {
        val mine = "a".repeat(40)
        val other = "b".repeat(40)
        fun dev(commit: String, page: String = "$SOURCE_URL/releases/tag/dev") =
            """{"html_url":"$page","body":"Built from $commit in [this run](x).","assets":[{"name":"cc-watch-debug.apk","updated_at":"2020-01-01T00:00:00Z"},{"name":"cc-debug.apk","updated_at":"2027-01-02T02:43:51Z"}]}"""
        suspend fun found(beta: String?, seconds: Long = 1_798_000_000, stable: String? = release("v1.0.0")) = Updates(preferences, InstalledBuild("1.0.0", mine, seconds), { beta }) { stable }.run { look(); state.value }
        assertEquals("not asked for", UpdateState.Newest, found(dev(other)))
        preferences.setWantsBetas(true)
        assertEquals(UpdateState.Beta(1_798_857_831_000, "$SOURCE_URL/releases/tag/dev"), found(dev(other)))
        assertEquals("the same", UpdateState.Newest, found(dev(mine)))
        assertEquals("this one is newer", UpdateState.Newest, found(dev(other), seconds = 1_798_900_000))
        assertEquals(UpdateState.Newest, found(dev(other, "https://example.com/app.apk")))
        assertEquals(UpdateState.Newest, found("""{"html_url":"$SOURCE_URL/releases/tag/dev","body":"","assets":[]}"""))
        assertEquals(UpdateState.Newest, found(null))
        assertEquals("a release comes first", UpdateState.Available("1.1.0", "$SOURCE_URL/releases/tag/v1.1.0"), found(dev(other), stable = release("v1.1.0")))
    }

    @Test
    fun `says when a version cannot be installed over this one`() = runBlocking {
        val mine = "c".repeat(64)
        fun release(certificate: String) = """{"tag_name":"v2.0.0","html_url":"$SOURCE_URL/releases/tag/v2.0.0","body":"New. Certificate: `$certificate`"}"""
        suspend fun found(reply: String, own: String = mine) = Updates(preferences, InstalledBuild("1.0.0", certificate = own)) { reply }.run { look(); state.value.hasOtherKey }
        assertFalse(found(release(mine)))
        assertTrue(found(release("d".repeat(64))))
        assertFalse("the new key was vouched for by this one", found(release("d".repeat(64) + "`, `" + mine)))
        assertFalse("an older release says nothing about it", found("""{"tag_name":"v2.0.0","html_url":"$SOURCE_URL/releases/tag/v2.0.0"}"""))
    }
}
