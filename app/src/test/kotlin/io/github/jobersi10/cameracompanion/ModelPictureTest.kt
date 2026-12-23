package io.github.jobersi10.cameracompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ModelPictureTest {
    private fun reply(path: String) =
        """{"camera_images":{"medium":{"square":{"images":[{"path":"$path"}]}}}}"""

    @Test
    fun `only real model names are looked up`() {
        assertEquals("ILCE-6700", modelIn("ILCE-6700"))
        assertEquals("ZV-E10M2", modelIn("My ZV-E10M2"))
        assertNull(modelIn("Holiday camera"))
        assertNull(modelIn("../ILCE"))
    }

    @Test
    fun `only pictures from the catalogue itself are followed`() {
        val path = "/clients/device/v2/camera/models/ILCE-6700/images/a.png"
        assertEquals(path, picturePath(reply(path), "ILCE-6700"))
        assertNull(picturePath(reply("https://example.com/a.png"), "ILCE-6700"))
        assertNull(picturePath("<html>", "ILCE-6700"))
    }
}
