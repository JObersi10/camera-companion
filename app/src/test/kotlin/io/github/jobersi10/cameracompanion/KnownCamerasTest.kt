package io.github.jobersi10.cameracompanion

import org.junit.Assert.assertEquals
import org.junit.Test

class KnownCamerasTest {
    private fun names(entries: Set<String>, id: String?, name: String?) = knownCameras(entries, id, name).map { it.name }

    @Test
    fun `the last used camera comes first and is listed once`() {
        assertEquals(listOf("B", "A", "C"), names(setOf("1|A", "2|B", "3|C"), "2", "B"))
    }

    @Test
    fun `a camera from before the list was kept still counts as one`() {
        assertEquals(listOf("B"), names(emptySet(), "2", "B"))
        assertEquals(emptyList<String>(), names(emptySet(), null, null))
    }
}
