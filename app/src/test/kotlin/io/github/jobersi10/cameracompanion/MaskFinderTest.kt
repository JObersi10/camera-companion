package io.github.jobersi10.cameracompanion

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.jobersi10.cameracompanion.edit.MaskFinder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class MaskFinderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val photo = drawnScene(600, 400)

    /** What happens when somebody leaves the editor early. It used to end the whole app, which a test cannot catch either. */
    @Test
    fun `closing while a network is at work lets it finish`() = runBlocking {
        repeat(6) { round ->
            val finder = MaskFinder(context)
            assertNotNull(finder.subject(photo))
            val answer = async(Dispatchers.Default) { finder.subject(photo) }
            delay(5L + 12 * round)
            finder.close()
            answer.await()
            assertNull("a closed one does not start again", finder.subject(photo))
        }
    }
}
