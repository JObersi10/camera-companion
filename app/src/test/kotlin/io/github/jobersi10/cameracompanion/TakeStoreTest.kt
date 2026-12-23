package io.github.jobersi10.cameracompanion

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import io.github.jobersi10.cameracompanion.core.takes.ClipDetails
import io.github.jobersi10.cameracompanion.core.takes.ExportFile
import io.github.jobersi10.cameracompanion.core.takes.FrameRate
import io.github.jobersi10.cameracompanion.core.takes.MarkerKind
import io.github.jobersi10.cameracompanion.core.takes.RecordingMarker
import io.github.jobersi10.cameracompanion.core.takes.RecordingSession
import io.github.jobersi10.cameracompanion.core.takes.StartSource
import io.github.jobersi10.cameracompanion.core.takes.Timecode
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TakeStoreTest {
    private val context = ApplicationProvider.getApplicationContext<CompanionApplication>()

    @Test
    fun `takes come back as they were, and damaged files are skipped`() = runTest {
        val full = RecordingSession(
            "a", "id", "ILCE-6700", 5_000, StartSource.Seen, 1_234, "4B", 7, "C0001.MP4", ClipDetails(Timecode(3, 49, 14, 20, true), Timecode(3, 49, 20, 4, true), FrameRate(29_970)),
            mapOf("Iso" to "800"), listOf(RecordingMarker("m", 900, MarkerKind.Note, "wind, \"loud\"")),
        )
        val running = RecordingSession("b", null, "Other", 6_000, StartSource.ByHand)
        TakeStore(context).apply { save(full); save(running) }
        File(context.filesDir, "takes/broken.json").writeText("{\"id\":")
        File(context.filesDir, "takes/odd.json").writeText("{\"id\":\"x\",\"camera\":\"\",\"startedAt\":1,\"startSource\":\"Never\"}")
        assertEquals(setOf(full, running), TakeStore(context).load().toSet())
        TakeStore(context).delete(full)
        assertEquals(listOf(running), TakeStore(context).load())
    }

    @Test
    fun `exports are packed into one file`() = runTest {
        val target = File(context.cacheDir, "takes.zip")
        assertTrue(saveZip(context, Uri.fromFile(target), listOf(ExportFile("a.edl", "TITLE"), ExportFile("b.csv", "x"))))
        ZipFile(target).use { zip -> assertEquals("TITLE", zip.getInputStream(zip.getEntry("a.edl")).reader().readText()) }
    }
}
