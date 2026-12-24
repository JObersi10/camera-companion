package io.github.jobersi10.cameracompanion.core

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchLinkTest {
    @Test
    fun `the watch reads what the phone writes`() {
        val state = WatchState("Zoë’s = camera\n2", true, false, true, 75, 64, "1/3 & Auto", "1/250", "f/2.8", 80, true, true, false, "4B", 3, true)
        assertEquals(state, WatchState.ofBytes(state.toBytes()))
        assertEquals(WatchState(), WatchState.ofBytes(WatchState().toBytes()))
    }

    @Test
    fun `another version or broken bytes do no harm`() {
        assertEquals(WatchState(camera = "A", battery = null), WatchState.ofBytes("camera=A\nbattery=many\nfuture=1\nnonsense".toByteArray()))
        assertEquals(WatchState(), WatchState.ofBytes(byteArrayOf(-1, 0, 7, 61, 37)))
    }
}
