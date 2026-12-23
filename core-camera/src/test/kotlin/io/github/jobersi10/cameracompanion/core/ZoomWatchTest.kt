package io.github.jobersi10.cameracompanion.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ZoomWatchTest {
    private val watch = ZoomWatch()
    private var now = 1_000L

    private fun after(vararg steps: Triple<Float?, Float, Float?>) = steps.fold(1f) { total, (background, head, lens) ->
        now += 33
        total * watch.next(background, head, lens, now)
    }

    @Test
    fun `what the picture shows and what the camera says count only once`() {
        assertEquals(1f, after(Triple(1f, 0.1f, 18f)), 0.001f)
        // The picture saw only a part of the zoom, before the camera told the new focal length.
        assertEquals(3f, after(Triple(1.5f, 0.1f, 18f), Triple(2f, 0.1f, 18f)), 0.001f)
        assertEquals(70f / 18 / 3, after(Triple(1f, 0.4f, 70f)), 0.001f)
        assertEquals(1f, after(Triple(1f, 0.4f, 70f)), 0.001f)
    }

    @Test
    fun `a head that suddenly grows counts only while the background cannot be measured`() {
        val seen = Array(30) { Triple<Float?, Float, Float?>(1f, 0.1f + it * 0.01f, null) }
        assertEquals(1f, after(*seen), 0.001f)
        val blurred = Array(30) { Triple<Float?, Float, Float?>(null, 0.1f + it * 0.005f, null) }
        assertEquals(2.4f, after(*blurred), 0.45f)
    }

    @Test
    fun `slowly coming closer is no zoom`() {
        assertEquals(1f, after(*Array(300) { Triple<Float?, Float, Float?>(null, 0.1f + it * 0.0003f, null) }), 0.001f)
    }
}
