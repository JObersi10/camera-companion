package io.github.jobersi10.cameracompanion

import android.os.Looper
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf

/**
 * Lets everything be saved before a test ends. All tests share one store, which saves one thing after the other, partly
 * on the main thread. Robolectric forgets what is still waiting there, and then every later test waits forever.
 */
class FinishSaves : ExternalResource() {
    private companion object {
        /** How somebody is followed must not reach from one test into the next. */
        val REMEMBERED = listOf(stringPreferencesKey("framing"), stringPreferencesKey("tracking_speed"), booleanPreferencesKey("keeps_start_place"))
    }

    override fun after() {
        val store = ApplicationProvider.getApplicationContext<CompanionApplication>().dataStore
        val last = CoroutineScope(Dispatchers.IO).async { store.edit { saved -> REMEMBERED.forEach { saved.remove(it) } } }
        val end = System.nanoTime() + 10_000_000_000
        while (!last.isCompleted) {
            check(System.nanoTime() < end) { "Something is never saved" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(2)
        }
    }
}
