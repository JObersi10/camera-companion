package io.github.jobersi10.cameracompanion

import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TransferTest {
    private val file = CameraFile(1, "DSC1.HIF", MediaKind.Heif, 1_000)

    @Test
    fun `progress counts finished files and the part of the current one`() {
        assertEquals(0, TransferNotifier.percent(ImportState(total = 4, current = file)))
        assertEquals(62, TransferNotifier.percent(ImportState(total = 4, saved = 1, failed = listOf(file), current = file, currentBytes = 500)))
        assertEquals(100, TransferNotifier.percent(ImportState(total = 4, saved = 4)))
    }

    @Test
    fun `cube files are recognised and get names the camera accepts`() {
        assertEquals(33, cubeGridSize(sequenceOf("# comment", "TITLE \"a\"", "LUT_3D_SIZE 33")))
        assertNull(cubeGridSize(sequenceOf("hello")))
        assertEquals("My look.cube", LutStore.safeName("My look.CUBE"))
        assertEquals("a_b.cube", LutStore.safeName("../x/a:b.cube"))
        assertEquals("LUT.cube", LutStore.safeName(null))
        assertEquals(63, LutStore.safeName("x".repeat(100)).length)
    }
}
