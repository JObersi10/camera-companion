package app.jobersi10.cameracompanion

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.jobersi10.cameracompanion.core.CameraStatus
import app.jobersi10.cameracompanion.core.Heat
import app.jobersi10.cameracompanion.core.Warning
import app.jobersi10.cameracompanion.core.warningsOf
import app.jobersi10.cameracompanion.media.PhotoNotes
import app.jobersi10.cameracompanion.media.readPhotoNotes
import app.jobersi10.cameracompanion.media.toXmp
import app.jobersi10.cameracompanion.media.writePhotoNotes
import app.jobersi10.cameracompanion.video.Waveform
import app.jobersi10.cameracompanion.video.syncBySound
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.random.Random
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class NotesAndSyncTest {
    @Test
    fun `notes are written into a copy without touching its picture`() = runTest {
        val context = ApplicationProvider.getApplicationContext<CompanionApplication>()
        val file = File(context.cacheDir, "notes.jpg")
        val picture = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).apply { eraseColor(0xff4080c0.toInt()) }
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val before = android.graphics.BitmapFactory.decodeFile(file.path)
        val notes = PhotoNotes("Sonnenuntergang für Zoë 🌅 & <mehr>", "Łukasz", "© Somebody", "2026-05-31 18:30:00", removesPlace = true)
        writePhotoNotes(file, notes)
        assertEquals(notes.copy(removesPlace = false), readPhotoNotes(context, Uri.fromFile(file)))
        assertTrue(before.sameAs(android.graphics.BitmapFactory.decodeFile(file.path)))
    }

    @Test
    fun `notes beside a RAW are proper XML, whatever somebody writes`() {
        val text = PhotoNotes("A <b> & \"c\"", "Me", "", "2026-05-31 18:30:00").toXmp()
        val xml = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(text.substringAfter("?>").substringBeforeLast("<?xpacket").trim().byteInputStream())
        assertEquals("A <b> & \"c\"", xml.getElementsByTagNameNS("*", "description").item(0).textContent)
        assertEquals("2026-05-31T18:30:00", xml.getElementsByTagNameNS("*", "DateTimeOriginal").item(0).textContent)
        assertEquals(0, xml.getElementsByTagNameNS("*", "rights").length)
        assertFalse(PhotoNotes(takenAt = "yesterday").isTimeRight)
    }

    /** Claps and words at the same moments, heard from another place: quieter, with other noise, and begun later. */
    private fun heard(events: List<Int>, begin: Int, length: Int, loudness: Float, seed: Int): Waveform {
        val random = Random(seed)
        val levels = FloatArray(length) { 0.01f + random.nextFloat() * 0.01f }
        for (event in events) for (step in 0..6) (event - begin + step).takeIf { it in levels.indices }?.let { levels[it] += loudness * (1 - step / 7f) }
        return Waveform(levels, levels)
    }

    @Test
    fun `two cameras that heard the same are put in step by it`() {
        val random = Random(4)
        val events = generateSequence(0) { it + random.nextInt(15, 90) }.takeWhile { it < 9_000 }.toList()
        val first = heard(events, begin = 0, length = 5_000, loudness = 0.7f, seed = 1)
        val second = heard(events, begin = 1_237, length = 6_000, loudness = 0.15f, seed = 2)
        val sync = syncBySound(first, second)!!
        // What the first one shows at 1237 steps is the beginning of the second one.
        assertEquals(-1_237 * Waveform.STEP_MILLIS.toFloat(), sync.shiftMillis.toFloat(), 40f)
        val other = heard(generateSequence(3) { it + random.nextInt(15, 90) }.takeWhile { it < 9_000 }.toList(), 0, 5_000, 0.5f, 3)
        assertNull("different places have nothing in common", syncBySound(first, other))
        assertNull(syncBySound(Waveform(FloatArray(0), FloatArray(0)), first))
    }

    @Test
    fun `warnings name what ends the shoot soonest, and only what matters in this mode`() {
        assertEquals(emptyList<Warning>(), warningsOf(CameraStatus(batteryPercent = 80, photosLeft = 500, videoSecondsLeft = 20), isMovie = false, 70, 90, false))
        // As it was with a camera set to photos, which counts none while it records.
        assertEquals(emptyList<Warning>(), warningsOf(CameraStatus(batteryPercent = 80, photosLeft = 0, videoSecondsLeft = 0, isRecording = true), isMovie = false, null, 90, false))
        assertEquals(listOf(Warning.CardFull), warningsOf(CameraStatus(batteryPercent = 80, photosLeft = 500, videoSecondsLeft = 20), isMovie = true, null, null, false))
        assertEquals(
            listOf(Warning.CameraTooHot, Warning.GimbalBatteryEmpty, Warning.CameraBatteryLow),
            warningsOf(CameraStatus(heat = Heat.TooHot, batteryPercent = 12), isMovie = false, 4, 50, false),
        )
    }
}
