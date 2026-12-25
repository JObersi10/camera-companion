package app.jobersi10.cameracompanion

import android.os.Looper
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * DataStore 1.2.0 sometimes left somebody who began to listen during a save with what was there before, until the next save.
 * A page then showed something old. It happened about once in thirty rounds.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SavedForEveryoneTest {
    private val key = stringPreferencesKey("saved_for_everyone")
    private val store = ApplicationProvider.getApplicationContext<CompanionApplication>().dataStore

    private fun idleUntil(millis: Long, isTrue: () -> Boolean) {
        val end = System.nanoTime() + millis * 1_000_000
        while (!isTrue() && System.nanoTime() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(0, 200_000)
        }
    }

    @Test
    fun `whoever begins to listen during a save hears of it`() {
        repeat(300) { round ->
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val value = "$round"
            val save = scope.async { store.edit { it[key] = value } }
            val heard = List(20) { store.data.map { it[key] }.stateIn(scope, SharingStarted.Eagerly, null) }
            idleUntil(5_000) { save.isCompleted && heard.all { it.value == value } }
            assertEquals("Round $round", List(20) { value }, heard.map { it.value })
            scope.cancel()
        }
        val tidied = CoroutineScope(Dispatchers.IO).async { store.edit { it.remove(key) } }
        idleUntil(5_000) { tidied.isCompleted }
    }
}
