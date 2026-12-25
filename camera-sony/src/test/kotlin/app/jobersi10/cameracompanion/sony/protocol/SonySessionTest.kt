package app.jobersi10.cameracompanion.sony.protocol

import app.jobersi10.cameracompanion.core.CameraException
import app.jobersi10.cameracompanion.core.CameraFailure
import app.jobersi10.cameracompanion.core.CameraFile
import app.jobersi10.cameracompanion.core.CaptureResult
import app.jobersi10.cameracompanion.core.LutResult
import app.jobersi10.cameracompanion.core.MediaKind
import app.jobersi10.cameracompanion.core.SettingKind
import app.jobersi10.cameracompanion.core.SettingOption
import app.jobersi10.cameracompanion.core.groupSeries
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SonySessionTest {
    private val scope = CoroutineScope(Dispatchers.Default)
    private var camera: FakeCamera? = null
    private val openedUrls = mutableListOf<String>()
    private val image = ByteArray(5_000) { it.toByte() }

    @After
    fun tearDown() {
        camera?.close()
        scope.cancel()
    }

    private suspend fun open(fake: FakeCamera): SonySession {
        camera = fake
        val connection = PtpIpConnection.open(ByteArray(16), "Test", scope) { fake.openSocket() }
        return SonySession.open(connection, "127.0.0.1", { url ->
            openedUrls += url
            FakeCamera.liveViewStream(image, image)
        }, halfPressMillis = 10)
    }

    private fun test(block: suspend () -> Unit) = runBlocking { withTimeout(20_000) { block() } }

    @Test
    fun `modern camera gets the combined session handshake in order`() = test {
        val fake = FakeCamera()
        val session = open(fake)
        assertEquals(
            listOf(
                "1001()", "923a(1)", "923a(2)", "9210(1,2)", "9201(1,0,0)", "9201(2,0,0)", "9216()",
                "9202(12c,1)", "9201(3,0,0)",
            ),
            fake.log.toList(),
        )
        assertTrue(session.capabilities.canCapture && session.capabilities.canLiveView)
        assertTrue(fake.probeAnswered.await(5, TimeUnit.SECONDS))
    }

    @Test
    fun `older camera gets the standard session without the extra flag`() = test {
        val fake = FakeCamera(serverVersion = "3.00", vendorVersion = 300)
        val session = open(fake)
        assertTrue("1002(1)" in fake.log && "9202(12c)" in fake.log)
        fake.log.clear()
        session.capture()
        assertEquals("9207(d2c1):0200", fake.log.first())
    }

    @Test
    fun `capture presses and releases both buttons and waits for the photo`() = test {
        val fake = FakeCamera()
        val session = open(fake)
        fake.log.clear()
        assertEquals(CaptureResult.Captured, session.capture())
        assertEquals(
            listOf("9207(d2c1,1):0200", "9207(d2c2,1):0200", "9207(d2c2,1):0100", "9207(d2c1,1):0100"),
            fake.log.toList(),
        )
    }

    @Test
    fun `refused shutter is reported as rejected`() = test {
        val session = open(FakeCamera(refuse = setOf(0x9207)))
        assertEquals(CaptureResult.Rejected, session.capture())
    }

    @Test
    fun `connection lost during the shutter press is uncertain, not failed`() = test {
        val session = open(FakeCamera(dropOnFullPress = true))
        assertEquals(CaptureResult.Uncertain, session.capture())
        session.closed.await()
    }

    @Test
    fun `refused handshake explains itself`() = test {
        try {
            open(FakeCamera(refuse = setOf(0x9210)))
            fail("Expected a failure")
        } catch (error: CameraException) {
            assertEquals(CameraFailure.CameraRefused, error.failure)
        }
    }

    @Test
    fun `dropped connection completes closed`() = test {
        val fake = FakeCamera()
        val session = open(fake)
        fake.dropConnection()
        session.closed.await()
    }

    @Test
    fun `live view enables preview, delivers the image and disables preview again`() = test {
        val fake = FakeCamera()
        val session = open(fake)
        fake.log.clear()
        assertArrayEquals(image, session.liveView().first().jpeg)
        assertEquals("http://127.0.0.1:60152/liveview.JPG?a=1&b=2", openedUrls.single())
        assertEquals(
            listOf("9207(d312,1):0200", "9207(d313,1):0200", "9207(d313,1):0100", "9207(d312,1):0100"),
            fake.log.toList(),
        )
        assertEquals(CaptureResult.Captured, session.capture())
    }

    @Test
    fun `closing turns camera wifi off only when asked`() = test {
        val fake = FakeCamera()
        val session = open(fake)
        fake.log.clear()
        session.close(turnOffWifi = true)
        assertEquals(listOf("9209(0,1)", "9207(d308,1):0200", "9207(d308,1):0100", "1003()"), fake.log.toList())
    }

    private suspend fun SonySession.withStatus(block: suspend () -> Unit) = coroutineScope {
        val watcher = launch { watchStatus() }
        status.first { it.settings.isNotEmpty() }
        block()
        watcher.cancel()
    }

    @Test
    fun `the model is read behind the lists of the device information`() {
        fun text(value: String) = byteArrayOf((value.length + 1).toByte()) + "$value\u0000".toByteArray(Charsets.UTF_16LE)
        fun list(vararg codes: Int) = littleEndian(4 + codes.size * 2) { putInt(codes.size); codes.forEach { putShort(it.toShort()) } }
        val start = ByteArray(8) + text("sony.com") + ByteArray(2) + list(0x1001, 0x9201) + list(0x4002) + list() + list(0x3801)
        assertEquals("ILCE-6700", parseModel(start + list(0x3801, 0xb101) + text("Sony") + text("ILCE-6700") + text("1.0")))
        assertNull(parseModel(start))
    }

    @Test
    fun `a camera that is set to film says so instead of waiting for a photo`() = test {
        val session = open(FakeCamera(photoEvent = false, mode = 0x00078051))
        session.withStatus {
            val began = System.nanoTime()
            assertEquals(CaptureResult.MovieMode, session.capture())
            assertTrue((System.nanoTime() - began) / 1_000_000 < 10_000)
        }
    }

    @Test
    fun `a photo that a filming camera does take still counts`() = test {
        val session = open(FakeCamera(mode = 0x00078051))
        session.withStatus { assertEquals(CaptureResult.Captured, session.capture()) }
    }

    @Test
    fun `missing card is reported instead of waiting for a photo`() = test {
        val session = open(FakeCamera(photoEvent = false, hasCard = false))
        session.withStatus { assertEquals(CaptureResult.NotSaved, session.capture()) }
    }

    @Test
    fun `status lists current values and only choices that can be named`() = test {
        val session = open(FakeCamera())
        session.withStatus {
            val status = session.status.value
            assertEquals(64, status.batteryPercent)
            assertEquals(5_430, status.videoSecondsLeft)
            assertEquals(true, status.isCardReady)
            assertTrue(status.canTouchFocus)
            val settings = status.settings.associateBy { it.kind }
            assertEquals("f/2.8", settings[SettingKind.Aperture]?.current?.label)
            assertEquals(listOf("Off", "PP8", "PP LUT 1"), settings[SettingKind.PictureProfile]?.options?.map { it.label })
            assertEquals(listOf("Look 1", "Look 2"), settings[SettingKind.CreativeLook]?.options?.map { it.label })
            val contrast = settings.getValue(SettingKind.LookContrast)
            assertEquals("-2", contrast.current.label)
            assertEquals((-9..9).map { if (it > 0) "+$it" else "$it" }, contrast.options.map { it.label })
            assertTrue(contrast.current in contrast.options)
            assertEquals(listOf("Auto", "800"), settings[SettingKind.Iso]?.options?.map { it.label })
            assertEquals(emptyList<SettingOption>(), settings[SettingKind.FocusMode]?.options)
        }
    }

    @Test
    fun `changing a setting sends it with the camera's own size and refuses locked ones`() = test {
        val fake = FakeCamera()
        val session = open(fake)
        session.withStatus {
            fake.log.clear()
            assertTrue(session.change(SettingKind.Aperture, SettingOption(400, "f/4")))
            assertTrue(session.change(SettingKind.Iso, SettingOption(800, "800")))
            assertFalse(session.change(SettingKind.Aperture, SettingOption(999, "f/10")))
            assertFalse(session.change(SettingKind.FocusMode, SettingOption(1, "MF")))
            assertEquals(listOf("9205(5007,1):9001", "9205(d21e,1):20030000"), fake.log.filter { it.startsWith("9205") })
        }
    }

    @Test
    fun `touch focus maps the picture onto the camera's grid`() = test {
        val fake = FakeCamera()
        val session = open(fake)
        fake.log.clear()
        assertTrue(session.focusAt(0.5f, 0.25f))
        assertTrue(session.focusAt(1f, 1f))
        assertEquals(listOf("9207(d2e4,1):78004001", "9207(d2e4,1):df017f02"), fake.log.toList())
    }

    @Test
    fun `record button is only pressed when the state should change`() = test {
        val fake = FakeCamera()
        val session = open(fake)
        fake.log.clear()
        assertTrue(session.setRecording(false))
        assertTrue(session.setRecording(true))
        assertEquals(listOf("9207(d2c8,1):0200", "9207(d2c8,1):0100"), fake.log.toList())
    }

    @Test
    fun `zooming runs until it is stopped`() = test {
        val fake = FakeCamera()
        val session = open(fake)
        session.withStatus {
            // Half way through the second of two parts.
            assertEquals(0.75f, session.status.value.zoom!!, 0.001f)
            assertEquals(70f, session.status.value.focalLength!!, 0.001f)
            assertEquals(1.4f, session.status.value.zoomScale!!, 0.001f)
            fake.log.clear()
            assertTrue(session.zoom(1))
            assertTrue(session.zoom(0))
            assertTrue(session.zoom(-1))
            assertEquals(listOf("9207(d2dd,1):01", "9207(d2dd,1):00", "9207(d2dd,1):ff"), fake.log.filter { "d2dd" in it })
            assertEquals("On", session.status.value.settings.single { it.kind == SettingKind.Stabilization }.current.label)
            assertEquals(null, zoomPlace(0))
        }
    }

    @Test
    fun `photos chosen on the camera are taken, and the camera is told when it is over`() = test {
        val fake = FakeCamera()
        fake.chosen = listOf(Triple("DCIM/100MSDCF/A.JPG", 0x3801, 500), Triple("DCIM/100MSDCF/B.HIF", 0xb110, 700), Triple("C.MP4", 0xb982, 900), Triple("C.XML", 0xba82, 90))
        val session = open(fake)
        session.withStatus {
            assertTrue(session.status.value.hasChosenPhotos)
            fake.log.clear()
            var taken = emptyList<CameraFile>()
            assertTrue(session.takeChosenPhotos({}) { taken = it; true })
            assertEquals(listOf("A.JPG", "B.HIF", "C.MP4"), taken.map { it.name })
            assertEquals(listOf(500L, 700L, 900L), taken.map { it.size })
            // The same number as in the catalogue: slot, file, photo.
            assertEquals((1L shl 56) or (1L shl 32) or 1L, taken.first().id)
            assertEquals(
                listOf("9207(d30f,1):0200", "923f()", "9207(d310,1):0200", "923f()", "9207(d310,1):0100", "9207(d30f,1):0100"),
                fake.log.filter { "d30f" in it || "d310" in it || "923f" in it },
            )
        }
    }

    @Test
    fun `photos that are added on the camera meanwhile, or sent later, are taken too`() = test {
        val fake = FakeCamera()
        fake.chosen = listOf(Triple("A.JPG", 0x3801, 500))
        val session = open(fake)
        val taken = mutableListOf<List<String>>()
        assertTrue(session.takeChosenPhotos({}) { files ->
            taken += files.map { it.name }
            if (taken.size == 1) {
                fake.chosen += Triple("B.JPG", 0x3801, 500)
                fake.startOnCamera()
                withTimeout(5_000) { while (taken.size < 2) delay(10) }
            }
            // Just before the end, without a word.
            if (taken.size == 2 && files.single().name == "B.JPG") fake.chosen += Triple("C.JPG", 0x3801, 500)
            true
        })
        assertEquals(listOf(listOf("A.JPG"), listOf("B.JPG"), listOf("C.JPG")), taken)
        // The same list is not taken twice, but sending something once more is.
        assertFalse(session.takeChosenPhotos({}) { error("Again") })
        fake.chosenAt++
        fake.chosen = listOf(Triple("A.JPG", 0x3801, 500))
        assertTrue(session.takeChosenPhotos({}) { true })
        session.withStatus {
            // Until it listens. The camera tells it only once.
            delay(300)
            val before = session.status.value.chosenRound
            fake.startOnCamera()
            withTimeout(5_000) { session.status.first { it.chosenRound == before + 1 } }
        }
    }

    @Test
    fun `stopping on the camera stops taking photos, and nothing chosen takes nothing`() = test {
        val fake = FakeCamera()
        val session = open(fake)
        assertFalse(session.takeChosenPhotos({}) { error("There is nothing") })
        fake.chosen = listOf(Triple("A.JPG", 0x3801, 500))
        assertFalse(session.takeChosenPhotos({}) {
            fake.stopOnCamera()
            awaitCancellation()
        })
        assertEquals("9207(d30f,1):0100", fake.log.last())
        fake.log.clear()
        fake.chosenAt++
        // Stopped on the phone, the camera is told before everything is closed.
        assertFalse(session.takeChosenPhotos({}) { false })
        assertEquals(
            listOf("9207(d30f,1):0200", "9207(d310,1):0200", "9207(d311,1):0000", "9207(d310,1):0100", "9207(d30f,1):0100"),
            fake.log.filter { it.startsWith("9207") },
        )
    }

    @Test
    fun `card is listed newest first without losing bursts that share a timestamp`() = test {
        val day = 86_400_000L
        val jpeg = Triple(1, 0x3801, "DCIM/100MSDCF/DSC1.JPG")
        val raw = Triple(2, 0xb101, "DCIM/100MSDCF/DSC1.ARW")
        val sidecar = Triple(6, 0xba82, "PRIVATE/CLIP.XML")
        val old = FakeShot(1, 5 * day + 10, listOf(jpeg, raw, sidecar))
        val burst = (2..451).map { FakeShot(it, 7 * day + 500, listOf(jpeg), series = 2) }
        val newest = FakeShot(900, 7 * day + 900, listOf(raw))
        val session = open(FakeCamera(shots = listOf(old, newest) + burst))
        val steps = session.shots().toList()
        assertEquals(listOf(0, 451, 452), steps.map { it.size })
        assertEquals(900L, steps.last().first().id)
        assertEquals(1L, steps.last().last().id)
        assertEquals(listOf("DSC1.JPG", "DSC1.ARW"), steps.last().last().files.map { it.name })
        val groups = groupSeries(steps.last())
        assertEquals(listOf(1, 450, 1), groups.map { it.size })
        assertEquals(2L, groups[1].single { it.series!!.isRepresentative }.id)
        assertNull(steps.last().last().series)
    }

    @Test
    fun `the small version of a video is for looking at it, and not a file of its own`() = runBlocking {
        val session = open(FakeCamera(shots = listOf(
            FakeShot(1, 10, listOf(Triple(5, 0xb982, "CLIP/C0001.MP4"), Triple(6, 0xb982, "SUB/C0001S03.MP4"), Triple(9, 0x3000, "CLIP/C0001M01.XML"))),
            FakeShot(2, 20, listOf(Triple(5, 0xb982, "CLIP/C0002.MP4"))),
        )))
        val (second, first) = session.shots().toList().last()
        assertEquals(listOf("C0001.MP4"), first.files.map { it.name })
        assertEquals("C0001S03.MP4", first.preview?.name)
        assertEquals(null, second.preview)
        assertEquals(setOf("3000/9", "b982/5", "b982/6"), session.videoFiles)
    }

    @Test
    fun `download delivers the original bytes in order`() = test {
        val fake = FakeCamera(shots = listOf(FakeShot(1, 10, listOf(Triple(3, 0xb110, "DCIM/A.HIF")))))
        val session = open(fake)
        val file = session.shots().toList().last().single().files.single()
        assertEquals(MediaKind.Heif, file.kind)
        val received = ByteArrayOutputStream()
        session.download(file, 0) { received.write(it) }
        assertArrayEquals(FakeCamera.content, received.toByteArray())
        assertEquals("923d(1,1000003,0,0,200000)", fake.log.first { it.startsWith("923d") })
        // The camera waits to hear that the file has arrived.
        assertEquals("923d(1,1000003,0,0,80000001)", fake.log.last { it.startsWith("923d") })
        received.reset()
        session.download(file, 4_999_990) { received.write(it) }
        assertArrayEquals(FakeCamera.content.takeLast(10).toByteArray(), received.toByteArray())
    }

    @Test
    fun `card access waits until live view has ended`() = test {
        val fake = FakeCamera()
        val session = open(fake)
        coroutineScope {
            val preview = launch { session.liveView().collect { } }
            while ("9207(d313,1):0200" !in fake.log) delay(10)
            val listing = launch { session.shots().collect { } }
            delay(100)
            assertTrue(fake.log.none { it.startsWith("923b") })
            preview.cancel()
            listing.join()
            assertTrue(fake.log.indexOf("9207(d313,1):0100") < fake.log.indexOfFirst { it.startsWith("923b") })
        }
    }

    @Test
    fun `mode dial is handed back to the camera when leaving`() = test {
        val fake = FakeCamera()
        val session = open(fake)
        session.withStatus {
            val settings = session.status.value.settings.associateBy { it.kind }
            assertEquals("A", settings[SettingKind.ExposureMode]?.current?.label)
            assertTrue(session.change(SettingKind.ModeControl, settings.getValue(SettingKind.ModeControl).options[1]))
        }
        fake.log.clear()
        session.close(turnOffWifi = false)
        assertEquals(listOf("9205(d25a,1):00", "1003()"), fake.log.toList())
    }

    @Test
    fun `LUT slots are named, and an import sends the file before choosing the slot`() = test {
        val fake = FakeCamera()
        val session = open(fake)
        session.withStatus {
            val luts = session.status.first { it.luts?.slots?.any { slot -> slot.name != null } == true }.luts!!
            assertTrue(luts.canImport && luts.canSelect)
            assertEquals(17, luts.slots.size)
            assertEquals("s709", luts.slots.first { !it.isUser }.name)
            assertEquals("Min", luts.slots.first { it.isUser && it.index == 2 }.name)
            fake.log.clear()
            assertEquals(LutResult.Done, session.importLut(3, "a.cube", byteArrayOf(9, 8)))
            assertEquals(
                listOf(
                    "921a(20001):64000000" + "14000000" + "06000000" + "1a000000" + "02000000" + "612e63756265" + "0908",
                    "921b(20000):640000000300",
                ),
                fake.log.take(2),
            )
            assertEquals(LutResult.TooLarge, session.importLut(3, "a.cube", ByteArray(1_000_000)))
            fake.log.clear()
            assertTrue(session.selectLut(luts.slots.first { it.index == 2 && it.isUser }))
            assertEquals("9205(d03c,1):0201", fake.log.first())
            assertFalse(session.selectLut(luts.slots.first { it.index == 5 }))
        }
    }

    @Test
    fun `a LUT the camera rejects is reported`() = test {
        val session = open(FakeCamera(lutResult = 3))
        session.withStatus { assertEquals(LutResult.BadName, session.importLut(1, "a.cube", byteArrayOf(1))) }
    }

    @Test
    fun `holding focuses first and takes the photo on release, unless the finger slides off`() = test {
        val fake = FakeCamera()
        val session = open(fake)
        fake.log.clear()
        assertEquals(CaptureResult.Captured, session.captureHeld(isBurst = false) {
            assertEquals(listOf("9207(d2c1,1):0200"), fake.log.toList())
            true
        })
        val press = listOf("9207(d2c1,1):0200", "9207(d2c2,1):0200", "9207(d2c2,1):0100", "9207(d2c1,1):0100")
        assertEquals(press, fake.log.toList())
        fake.log.clear()
        assertEquals(CaptureResult.Cancelled, session.captureHeld(isBurst = false) { false })
        assertEquals(listOf("9207(d2c1,1):0200", "9207(d2c1,1):0100"), fake.log.toList())
        fake.log.clear()
        assertEquals(CaptureResult.Captured, session.captureHeld(isBurst = true) {
            assertEquals(press.take(2), fake.log.toList())
            true
        })
        assertEquals(press, fake.log.toList())
    }
}
