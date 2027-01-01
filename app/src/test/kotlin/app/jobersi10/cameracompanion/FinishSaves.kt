package app.jobersi10.cameracompanion

import android.os.Looper
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf

/**
 * Lets everything be saved before a test ends. All tests share one store, which saves one thing after the other, partly
 * on the main thread. Robolectric forgets what is still waiting there, and then every later test waits forever.
 */
class FinishSaves : ExternalResource() {
    public override fun after() {
        finishSaves()
        finishWork()
    }

    /**
     * What was looking for hands or people goes on for a moment after its screen was closed. If Robolectric takes Android away meanwhile,
     * the next test fails with an error that is not its own. Once every thread has come to the same gate, nothing else is running.
     */
    private fun finishWork() {
        val threads = max(2, Runtime.getRuntime().availableProcessors())
        val gate = CountDownLatch(threads)
        repeat(threads) {
            CoroutineScope(Dispatchers.Default).launch {
                gate.countDown()
                gate.await(LONGEST_WORK_SECONDS, TimeUnit.SECONDS)
            }
        }
        check(gate.await(LONGEST_WORK_SECONDS, TimeUnit.SECONDS)) { "Something in the background never ends" }
    }

    private companion object {
        const val LONGEST_WORK_SECONDS = 10L

        /** How somebody is followed must not reach from one test into the next. */
        val REMEMBERED = listOf(stringPreferencesKey("framing"), stringPreferencesKey("tracking_speed"), booleanPreferencesKey("keeps_start_place"))
    }

    private fun finishSaves() {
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
