package app.jobersi10.cameracompanion

import android.webkit.MimeTypeMap
import app.jobersi10.cameracompanion.core.CameraFile
import app.jobersi10.cameracompanion.core.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RawTypeTest {
    private fun typeOf(name: String, kind: MediaKind = MediaKind.Raw) = galleryType(CameraFile(1, name, kind, 1))

    @Test
    fun `only kinds of RAW that the phone knows go to the gallery`() {
        shadowOf(MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("nef", "image/x-nikon-nef")
        assertEquals("image/x-nikon-nef", typeOf("DSC_1.NEF"))
        assertNull(typeOf("IMG_1.CR3"))
        assertEquals("image/x-sony-arw", typeOf("DSC1.ARW"))
        assertEquals("image/jpeg", typeOf("A.JPG", MediaKind.Jpeg))
    }

    @Test
    fun `a photo that is gone is not opened again after an update, but one of another app is`() {
        val own = android.net.Uri.parse("content://media/external/file/1")
        assertFalse(isStillThere(own) { null })
        assertTrue(isStillThere(own) { "image/jpeg" })
        assertTrue(isStillThere(android.net.Uri.parse("content://com.example.files/1")) { null })
    }
}
