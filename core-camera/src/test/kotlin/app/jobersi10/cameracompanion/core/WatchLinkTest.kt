package app.jobersi10.cameracompanion.core

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchLinkTest {
    @Test
    fun `the watch reads what the phone writes`() {
        val state = WatchState("Zoë’s = camera\n2", true, false, true, 75, 64, "1/3 & Auto", "1/250", "f/2.8", 80, true, true, false, "4B", 3, true, true, 812, true, 2, listOf(WatchSetting("Iso", "ISO", "800"), WatchSetting("WhiteBalance", "White & balance", "Sun")), listOf("a-1" to "Zoë = 1", "b" to "Two\tlines"), "Turning", true)
        assertEquals(state.copy(shortcuts = listOf("a-1" to "Zoë = 1", "b" to "Two lines")), WatchState.ofBytes(state.toBytes()))
        assertEquals(WatchState(), WatchState.ofBytes(WatchState().toBytes()))
    }

    @Test
    fun `what the watch asks for arrives, and nonsense does nothing`() {
        assertEquals("Iso" to true, WatchPaths.readStep(WatchPaths.stepOf("Iso", true)))
        assertEquals(null, WatchPaths.readStep(byteArrayOf()))
        assertEquals(-0.5f to 0.25f, WatchPaths.readTurn(WatchPaths.turnOf(-0.5f, 0.25f)))
        assertEquals(1f to 0f, WatchPaths.readTurn("9,0".toByteArray()))
        for (odd in listOf("", "1", "1,2,3", "NaN,0", "a,b")) assertEquals(odd, null, WatchPaths.readTurn(odd.toByteArray()))
    }

    @Test
    fun `another version or broken bytes do no harm`() {
        assertEquals(WatchState(camera = "A", battery = null), WatchState.ofBytes("camera=A\nbattery=many\nfuture=1\nnonsense".toByteArray()))
        assertEquals(WatchState(), WatchState.ofBytes(byteArrayOf(-1, 0, 7, 61, 37)))
    }
}
