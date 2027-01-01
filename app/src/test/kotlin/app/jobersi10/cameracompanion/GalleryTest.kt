package app.jobersi10.cameracompanion

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.jobersi10.cameracompanion.core.CameraFile
import app.jobersi10.cameracompanion.core.MediaKind
import app.jobersi10.cameracompanion.edit.EditStore
import app.jobersi10.cameracompanion.edit.EditVersion
import app.jobersi10.cameracompanion.edit.PhotoRecord
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GalleryTest {
    @get:Rule
    val finishSaves = FinishSaves()

    private val raw = CameraFile(1, "DSC1.ARW", MediaKind.Raw, 10)
    private val jpeg = CameraFile(2, "DSC1.JPG", MediaKind.Jpeg, 10)
    private val heif = CameraFile(3, "DSC1.HIF", MediaKind.Heif, 10)
    private val video = CameraFile(4, "C1.MP4", MediaKind.Video, 10)
    private val all = listOf(raw, jpeg, heif, video)

    @Test
    fun `the gallery shows nothing, what it can draw, or the originals`() {
        assertEquals(emptyList<CameraFile>(), all.filter { isForGallery(it, GalleryMode.Nothing) })
        assertEquals(listOf(jpeg, video), all.filter { isForGallery(it, GalleryMode.Jpeg) })
        assertEquals(listOf(raw, jpeg, video), all.filter { isForGallery(it, GalleryMode.Originals) })
    }

    @Test
    fun `one copy is made of each photo, and none if the camera took a JPEG too`() {
        assertEquals(emptyList<CameraFile>(), all.filter { needsGalleryCopy(it, all) })
        assertEquals(listOf(heif), all.filter { needsGalleryCopy(it, listOf(raw, heif)) })
        assertTrue(needsGalleryCopy(raw, listOf(raw, CameraFile(5, "DSC2.JPG", MediaKind.Jpeg, 10))))
    }

    @Test
    fun `only imports are moved out of the gallery, and not what was exported on purpose`() {
        fun photo(name: String, type: String, place: String = "images/media") = SavedPhoto(Uri.parse("content://media/external/$place/5"), name, type, 1, 1)
        val imported = photo("DSC1.JPG", "image/jpeg")
        assertTrue(imported.isWronglyInGallery(GalleryMode.Nothing))
        assertFalse(imported.isWronglyInGallery(GalleryMode.Jpeg) || imported.isWronglyInGallery(GalleryMode.Originals))
        assertTrue(photo("DSC1.ARW", "image/x-sony-arw").isWronglyInGallery(GalleryMode.Jpeg))
        assertTrue(photo("DSC1.HIF", "image/heif").isWronglyInGallery(GalleryMode.Originals))
        assertFalse(photo("DSC1-edited.jpg", "image/jpeg").isWronglyInGallery(GalleryMode.Nothing))
        assertFalse(photo("Live view 1.mp4", "video/mp4", "video/media").isWronglyInGallery(GalleryMode.Nothing))
        assertFalse(photo("DSC1.JPG", "image/jpeg", "file").isWronglyInGallery(GalleryMode.Nothing))
    }

    @Test
    fun `hidden files are still known for what they are`() {
        assertEquals(listOf("image/jpeg", "video/mp4", "image/heif", "image/x-sony-arw", "image/x-dcraw", null), listOf("a.JPG", "a.MP4", "a.HIF", "a.ARW", "a.CR3", "a.xmp").map(::hiddenType))
    }

    @Test
    fun `ratings and edits follow a photo that was moved`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<CompanionApplication>()
        val (old, new, other) = listOf("images/media/5", "file/5", "images/media/6").map { Uri.parse("content://media/external/$it") }
        val preferences = context.cameras.preferences
        preferences.rate(old, Rating.Favourite)
        preferences.rate(other, Rating.Rejected)
        preferences.moveRatings(mapOf(old to new))
        assertEquals(mapOf(new.toString() to Rating.Favourite, other.toString() to Rating.Rejected), preferences.all.first())
        val edits = EditStore(context)
        edits.save(old, PhotoRecord(listOf(EditVersion("", PhotoEdits(exposure = 0.5f)))))
        edits.move(old, new)
        assertNull(edits.record(old))
        assertNotNull(edits.record(new))
    }
}
