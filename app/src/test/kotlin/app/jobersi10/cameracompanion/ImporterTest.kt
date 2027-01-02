package app.jobersi10.cameracompanion

import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import app.jobersi10.cameracompanion.core.CameraFile
import app.jobersi10.cameracompanion.core.MediaKind
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ImporterTest {
    private val files = (1L..4L).map { CameraFile(it, "$it.ARW", MediaKind.Raw, 50_000_000) }
    private val saved = mutableListOf<String>()
    private var left = emptyList<String>()

    @Test
    fun `a file that Android refuses does not stop the others, and stays noted`() = runTest {
        val importer = Importer(
            backgroundScope, { file, _ -> if (file.id == 2L) throw IllegalStateException("no card") else saved.add(file.name) }, flowOf(ImportSize.Full),
            onLeft = { files -> left = files.map { it.name } },
        )
        importer.add(ScriptedClient(), files)
        runCurrent()
        assertEquals(listOf("1.ARW", "3.ARW", "4.ARW"), saved)
        assertEquals(listOf("2.ARW"), left)
        assertFalse(importer.state.value.isComplete)
        importer.add(ScriptedClient(), files.take(1))
        runCurrent()
        assertTrue(importer.state.value.isComplete)
        assertEquals(emptyList<String>(), left)
    }

    @Test
    fun `an import that was stopped is not complete, although nothing failed, and what is missing is noted`() = runTest {
        val third = CompletableDeferred<Unit>()
        val importer = Importer(
            backgroundScope, { file, _ -> if (file.id == 3L) third.await(); saved.add(file.name) }, flowOf(ImportSize.Full), onLeft = { files -> left = files.map { it.name } },
        )
        importer.add(ScriptedClient(), files)
        runCurrent()
        importer.cancel()
        runCurrent()
        val state = importer.state.value
        assertTrue(!state.isRunning && state.failed.isEmpty() && state.saved == 2)
        // Otherwise the last two would count as fetched, and never be looked for again.
        assertFalse(state.isComplete)
        assertEquals(listOf("3.ARW", "4.ARW"), left)
    }

    @Test
    fun `what is left to do with a file happens while the next one arrives, and nothing is forgotten at the end`() = runTest {
        val copy = CompletableDeferred<Unit>()
        val done = mutableListOf<String>()
        lateinit var importer: Importer
        importer = Importer(backgroundScope, { file, _ -> saved.add(file.name) }, flowOf(ImportSize.Full), finish = { file, _ ->
            if (file.id == 2L) copy.await()
            if (file.id == 3L) throw IllegalStateException("cannot be drawn")
            done += file.name
        })
        importer.add(ScriptedClient(), files.take(2))
        runCurrent()
        assertEquals(listOf("1.ARW", "2.ARW"), saved)
        // The last copy is still being made, so the import goes on, and takes more files.
        assertTrue(importer.state.value.isRunning)
        importer.add(ScriptedClient(), files.drop(2))
        copy.complete(Unit)
        runCurrent()
        assertEquals(files.map { it.name }, saved)
        assertEquals(listOf("1.ARW", "2.ARW", "4.ARW"), done)
        assertTrue(importer.state.value.isComplete)
    }

    @Test
    fun `a full phone says so, instead of filling up to the last byte`() = runTest {
        val importer = Importer(backgroundScope, { file, _ -> saved.add(file.name) }, flowOf(ImportSize.Full), freeBytes = { 120_000_000 })
        importer.add(ScriptedClient(), files.take(1))
        runCurrent()
        assertTrue(importer.state.value.isPhoneFull && saved.isEmpty())
    }

    @Test
    fun `what is missing survives being written down`() = runTest {
        val some = Unfinished("AA:BB", files + CameraFile(Long.MIN_VALUE + 5, "Clip \"1\".MP4", MediaKind.Video, 6_000_000_000))
        assertEquals(some, unfinishedOf(JSONObject(some.toJson().toString())))
        val context = ApplicationProvider.getApplicationContext<CompanionApplication>()
        UnfinishedImport(context).set(some.cameraId, some.files)
        assertEquals(some, UnfinishedImport(context).apply { load() }.state.value)
        UnfinishedImport(context).set(some.cameraId, emptyList())
        assertNull(UnfinishedImport(context).apply { load() }.state.value)
        // Half a file must not end the app.
        File(context.filesDir, "unfinished-import.json").writeText("{\"camera\":\"AA")
        assertNull(UnfinishedImport(context).apply { load() }.state.value)
    }

    @Test
    fun `an import in the background is tried again after half an hour, whatever happened to the clock`() {
        val hour = 60 * 60_000L
        assertTrue(BackgroundCameras.isImportDue(now = 1000 * hour, last = 0))
        assertFalse(BackgroundCameras.isImportDue(now = 1000 * hour, last = 1000 * hour - hour / 4))
        assertTrue(BackgroundCameras.isImportDue(now = 1000 * hour, last = 1000 * hour - hour))
        assertTrue(BackgroundCameras.isImportDue(now = 1000 * hour, last = 2000 * hour))
    }

    @Test
    fun `a copy that ends too early does not count as saved`() {
        val picture = Bitmap.createBitmap(60, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(0xff336699.toInt()) }
        val file = File.createTempFile("copy", null)
        for (format in ExportFormat.entries) {
            val bytes = ByteArrayOutputStream().also { picture.writeAs(format, 90, it) }.toByteArray()
            file.writeBytes(bytes)
            file.check(60, 40, format)
            assertThrows("$format of another size", IOException::class.java) { file.check(61, 40, format) }
            file.writeBytes(bytes.copyOf(bytes.size - 10))
            assertThrows("$format without its end", IOException::class.java) { file.check(60, 40, format) }
        }
        file.delete()
    }

    @Test
    fun `sharing one photo does not remove another that is still being read`() {
        val context = ApplicationProvider.getApplicationContext<CompanionApplication>()
        val first = File(freshSharedFolder(context), "a.jpg").apply { writeText("a") }
        val second = freshSharedFolder(context)
        assertTrue(first.exists() && second.exists() && first.parentFile != second)
        first.parentFile!!.setLastModified(System.currentTimeMillis() - 48 * 60 * 60_000L)
        freshSharedFolder(context)
        assertTrue(!first.exists() && second.exists())
    }
}
