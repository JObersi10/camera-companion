package io.github.jobersi10.cameracompanion.core

import org.junit.Assert.assertEquals
import org.junit.Test

class GimbalListTest {
    private fun gimbal(id: String, name: String, isNearby: Boolean) = GimbalDevice(id, name, true, isNearby)

    @Test
    fun `what the phone only remembers is gone as soon as one is nearby`() {
        val remembered = emptyList<GimbalDevice>().with(gimbal("a", "Old", false))
        assertEquals(listOf("Old"), remembered.map { it.name })
        val list = remembered.with(gimbal("b", "New", true))
        assertEquals(listOf("New"), list.map { it.name })
        assertEquals(list, list.with(gimbal("a", "Old", false)))
    }

    @Test
    fun `a new name replaces the remembered one, and not the other way round`() {
        val renamed = listOf(gimbal("a", "Old name", false)).with(gimbal("a", "New name", true))
        assertEquals(listOf("New name"), renamed.map { it.name })
        assertEquals(renamed, renamed.with(gimbal("a", "Old name", false)))
    }
}
