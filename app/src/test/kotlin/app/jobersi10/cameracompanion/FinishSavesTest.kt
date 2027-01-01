package app.jobersi10.cameracompanion

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FinishSavesTest {
    @Test
    fun `a test only ends once nothing is at work in the background any more`() {
        val begun = AtomicInteger()
        val done = AtomicInteger()
        val scope = CoroutineScope(Dispatchers.Default)
        repeat(3) {
            scope.launch {
                begun.incrementAndGet()
                // Like a neural network, which does not hear that it was cancelled.
                Thread.sleep(400)
                done.incrementAndGet()
            }
        }
        Thread.sleep(100)
        scope.cancel()
        FinishSaves().after()
        assertEquals(begun.get(), done.get())
    }
}
