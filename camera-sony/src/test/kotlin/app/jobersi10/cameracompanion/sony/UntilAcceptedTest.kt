package app.jobersi10.cameracompanion.sony

import app.jobersi10.cameracompanion.core.SetupResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UntilAcceptedTest {
    private var asked = 0

    @Test
    fun `a camera that seems to offer nothing is asked again with a new connection, but not for ever`() = runTest {
        var asked = 0
        assertEquals(SetupResult.Done, whileListIsEmpty { if (++asked < 2) SetupResult.Unsupported else SetupResult.Done })
        assertEquals(2, asked)
        asked = 0
        assertEquals(SetupResult.Unsupported, whileListIsEmpty { asked++; SetupResult.Unsupported })
        assertEquals(3, asked)
    }

    @Test
    fun `a camera that refuses right after using its Wi-Fi is asked again`() = runTest {
        assertEquals(SetupResult.Done, untilAccepted { if (++asked < 3) SetupResult.Refused else SetupResult.Done })
        assertEquals(3, asked)
        assertEquals(4_000, currentTime)
    }

    @Test
    fun `a camera that never agrees is left alone after a few times`() = runTest {
        assertEquals(SetupResult.Refused, untilAccepted { asked++; SetupResult.Refused })
        assertEquals(6, asked)
    }

    @Test
    fun `other answers are final`() = runTest {
        assertEquals(SetupResult.NoAnswer, untilAccepted { asked++; SetupResult.NoAnswer })
        assertEquals(1, asked)
    }
}
