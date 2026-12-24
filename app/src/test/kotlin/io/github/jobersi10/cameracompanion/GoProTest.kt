package io.github.jobersi10.cameracompanion

import io.github.jobersi10.cameracompanion.core.CaptureResult
import io.github.jobersi10.cameracompanion.core.MediaKind
import io.github.jobersi10.cameracompanion.core.SettingKind
import io.github.jobersi10.cameracompanion.gopro.GoProAssembler
import io.github.jobersi10.cameracompanion.gopro.GoProCommand
import io.github.jobersi10.cameracompanion.gopro.GoProHttp
import io.github.jobersi10.cameracompanion.gopro.GoProRefusal
import io.github.jobersi10.cameracompanion.gopro.GoProSession
import io.github.jobersi10.cameracompanion.gopro.ModernGoPro
import io.github.jobersi10.cameracompanion.gopro.detectGoPro
import io.github.jobersi10.cameracompanion.gopro.goProPackets
import io.github.jobersi10.cameracompanion.gopro.parseCapabilities
import io.github.jobersi10.cameracompanion.gopro.parseGoProMedia
import io.github.jobersi10.cameracompanion.gopro.toShot
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Against a scripted camera that follows the published description. No real GoPro was available. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GoProTest {
    private class FakeGoPro : GoProHttp {
        val asked = mutableListOf<String>()
        var mode = 1000
        var recording = 0
        var resolution = 1
        var photos = 3
        var card = 0

        override suspend fun get(path: String): ByteArray {
            asked += path
            return when {
                path == ":8080/gopro/camera/state" -> """{"status":{"8":0,"10":$recording,"30":"GP12345678","33":$card,"34":990,"35":3600,
                    "38":$photos,"39":2,"70":81,"96":$mode},"settings":{"2":$resolution,"3":8,"121":4,"122":101,"125":0,"135":1}}"""
                path.startsWith(":8080/gopro/camera/presets/set_group?id=") -> "{}".also { mode = path.substringAfter('=').toInt() }
                path == ":8080/gopro/camera/shutter/start" -> "{}".also { if (mode == 1001) photos++ else recording = 1 }
                path == ":8080/gopro/camera/shutter/stop" -> "{}".also { recording = 0 }
                path == ":8080/gopro/camera/setting?setting=2&option=100" -> "{}".also { resolution = 100 }
                path.startsWith(":8080/gopro/camera/setting") -> throw GoProRefusal(403)
                path == ":8080/gopro/media/list" -> MEDIA
                path.startsWith(":8080/gopro/media/info") -> """{"s":"5000"}"""
                else -> throw GoProRefusal(404)
            }.toByteArray()
        }

        override suspend fun size(path: String): Long? = 7000
        override suspend fun download(path: String, offset: Long, write: suspend (ByteArray) -> Unit) {
            asked += "$path from $offset"
            write(byteArrayOf(1, 2, 3))
        }
    }

    private val camera = FakeGoPro()
    private val session = GoProSession(camera, ModernGoPro { mapOf(2 to listOf(1L, 100L, 250L), 3 to listOf(8L, 5L)) })

    @Test
    fun `next to a video lies its small version, and photos have none`() {
        val shots = parseGoProMedia(MEDIA).map { it.toShot(it.size ?: 1) }
        assertEquals(listOf("GL010002.LRV" to 70_000L), shots.mapNotNull { it.preview }.map { it.name to it.size })
        assertEquals("GX010002.MP4", shots.single { it.preview != null }.files.single().name)
    }

    @Test
    fun `long messages are cut into packets and put back together`() {
        val message = ByteArray(75) { it.toByte() }
        val packets = goProPackets(message)
        assertTrue(packets.all { it.size <= 20 })
        assertEquals(listOf(0x20, 75), packets[0].take(2).map { it.toInt() })
        assertEquals(listOf(0x80, 0x81, 0x82), packets.drop(1).map { it[0].toInt() and 0xff })
        val assembler = GoProAssembler()
        assertArrayEquals(message, packets.mapNotNull(assembler::add).single())
        assertArrayEquals(byteArrayOf(3, 0x17, 1, 1), goProPackets(GoProCommand.ACCESS_POINT_ON).single())
        assertNull("a part without a beginning is ignored", GoProAssembler().add(byteArrayOf(0x80.toByte(), 1)))
    }

    @Test
    fun `capabilities list every value of a setting`() {
        assertEquals(mapOf(2 to listOf(1L, 100L), 3 to listOf(8L)), parseCapabilities(byteArrayOf(0x32, 0, 2, 1, 1, 2, 1, 100, 3, 1, 8)))
        assertNull(parseCapabilities(byteArrayOf(0x32, 0, 2, 9, 1)))
        assertNull(parseCapabilities(byteArrayOf(0x12, 0, 2, 1, 1)))
    }

    @Test
    fun `status shows what fits the mode, with choices that can be named`() = runTest {
        session.refresh()
        val status = session.status.value
        assertEquals(81, status.batteryPercent)
        assertEquals(true, status.isCardReady)
        val settings = status.settings.associateBy { it.kind }
        assertEquals("Video", settings.getValue(SettingKind.ExposureMode).current.label)
        assertEquals(listOf("4K", "5.3K"), settings.getValue(SettingKind.Resolution).options.map { it.label })
        assertEquals("30p", settings.getValue(SettingKind.VideoFrameRate).current.label)
        assertFalse(SettingKind.PhotoFormat in settings)
    }

    @Test
    fun `settings are changed and refusals are reported`() = runTest {
        session.refresh()
        val resolution = session.status.value.settings.first { it.kind == SettingKind.Resolution }
        assertTrue(session.change(SettingKind.Resolution, resolution.options[1]))
        assertEquals("5.3K", session.status.value.settings.first { it.kind == SettingKind.Resolution }.current.label)
        assertFalse(session.change(SettingKind.Resolution, resolution.options[0]))
        assertFalse(session.change(SettingKind.Aperture, resolution.options[0]))
    }

    @Test
    fun `the shutter switches to photo mode, and recording back to video`() = runTest {
        session.refresh()
        assertEquals(CaptureResult.Captured, session.capture())
        assertEquals(1001, camera.mode)
        assertTrue(session.setRecording(true))
        assertEquals(1000, camera.mode)
        assertTrue(session.status.value.isRecording)
        assertEquals(CaptureResult.Rejected, session.capture())
        assertTrue(session.setRecording(false))
        camera.card = 2
        session.refresh()
        assertEquals(CaptureResult.NotSaved, session.capture())
    }

    @Test
    fun `media are listed newest first, with bursts as series`() = runTest {
        val shots = session.shots().toList().last()
        assertEquals(listOf("GX010002.MP4", "G0010013.JPG", "G0010011.JPG", "G0010010.JPG", "GOPR0001.JPG"), shots.map { it.files.single().name })
        assertEquals(MediaKind.Video, shots[0].files.single().kind)
        assertEquals(listOf(5000L, 5000L, 5000L), shots.subList(1, 4).map { it.files.single().size })
        assertEquals(3, shots.count { it.series != null })
        assertTrue(shots[3].series!!.isRepresentative)
        // Another session knows the same file, so that an import can go on after reconnecting.
        GoProSession(camera, ModernGoPro { emptyMap() }).download(shots.last().files.single(), 7) { }
        assertEquals(":8080/videos/DCIM/100GOPRO/GOPR0001.JPG from 7", camera.asked.last())
    }

    @Test
    fun `names that could lead elsewhere are left out`() {
        val media = """{"media":[{"d":"../..","fs":[{"n":"A.JPG","cre":"1","s":"5"}]},{"d":"100GOPRO","fs":[{"n":"../A.JPG","cre":"1","s":"5"}]}]}"""
        assertEquals(0, parseGoProMedia(media).size)
    }

    /** Shortened, but in the form a HERO7 Black sends. */
    private class FakeClassic : GoProHttp {
        val asked = mutableListOf<String>()
        var mode = 0
        var subMode = 0
        var protune = 0
        var resolution = 1
        var isEncoding = 0

        override suspend fun get(path: String): ByteArray {
            asked += path
            // As seen on a real HERO7 Black: it stays silent until pairing is declared done.
            if ("gpControl" in path && "pair/complete" !in path && asked.none { "pair/complete" in it }) throw java.net.SocketTimeoutException()
            return when (path) {
                "/gp/gpControl/command/wireless/pair/complete?success=1&deviceName=phone" -> "{}"
                "/gp/gpControl" -> DESCRIPTION
                "/gp/gpControl/status" -> """{"status":{"1":1,"8":0,"10":$isEncoding,"13":7,"30":"GP12345678","33":0,"34":100,"35":60,"38":1,"39":1,"43":$mode,"44":$subMode,"70":55},
                    "settings":{"2":$resolution,"3":8,"78":1,"13":1,"10":$protune,"5":1,"83":1,"17":0,"82":0}}"""
                "/gp/gpControl/setting/10/1" -> "{}".also { protune = 1 }
                "/gp/gpControl/command/sub_mode?mode=0&sub_mode=1" -> "{}".also { subMode = 1 }
                "/gp/gpControl/command/sub_mode?mode=2&sub_mode=1" -> "{}".also { mode = 2; subMode = 1 }
                "/gp/gpControl/command/setup/date_time?p=%1a%0c%17%01%0e%24" -> "{}"
                "/gp/gpControl/setting/2/9" -> "{}".also { resolution = 9 }
                "/gp/gpControl/command/sub_mode?mode=1&sub_mode=1" -> "{}".also { mode = 1; subMode = 0 }
                "/gp/gpControl/command/shutter?p=1" -> "{}".also { isEncoding = if (mode == 1) 0 else 1 }
                "/gp/gpControl/command/shutter?p=0" -> "{}".also { isEncoding = 0 }
                "/gp/gpMediaList" -> MEDIA
                else -> throw GoProRefusal(404)
            }.toByteArray()
        }

        override suspend fun size(path: String): Long? = 7000
        override suspend fun download(path: String, offset: Long, write: suspend (ByteArray) -> Unit) = Unit
    }

    @Test
    fun `older cameras explain their settings themselves`() = runTest {
        val old = FakeClassic()
        val session = GoProSession(old, detectGoPro(old) { error("Not asked over Bluetooth") })
        session.refresh()
        fun setting(kind: SettingKind) = session.status.value.settings.firstOrNull { it.kind == kind }
        assertEquals(55, session.status.value.batteryPercent)
        assertEquals("4K", setting(SettingKind.Resolution)!!.current.label)
        assertEquals("120 is impossible in 4K", listOf("30p"), setting(SettingKind.VideoFrameRate)!!.options.map { it.label })
        assertTrue(session.change(SettingKind.Resolution, setting(SettingKind.Resolution)!!.options.last()))
        assertEquals(listOf("120p", "30p"), setting(SettingKind.VideoFrameRate)!!.options.map { it.label })
        assertEquals("On", setting(SettingKind.Stabilization)!!.current.label)
        assertEquals(listOf("On", "Off"), setting(SettingKind.Stabilization)!!.options.map { it.label })
        assertEquals(CaptureResult.Captured, session.capture())
        assertEquals("JPEG", setting(SettingKind.PhotoFormat)!!.current.label)
        assertEquals(null, setting(SettingKind.Resolution))
        val shots = session.shots().toList().last()
        assertEquals(5, shots.size)
        assertEquals(7000L, shots[1].files.single().size)
        assertTrue("the status light is left alone", old.asked.none { "91" in it })
    }

    @Test
    fun `Protune unlocks exposure, and the kind of a mode decides what else it offers`() = runTest {
        val old = FakeClassic()
        val language = detectGoPro(old) { error("Not asked over Bluetooth") }
        val session = GoProSession(old, language)
        session.refresh()
        fun setting(kind: SettingKind) = session.status.value.settings.firstOrNull { it.kind == kind }
        assertEquals("HERO7 Black", language.model)
        assertEquals(emptyList<Any>(), setting(SettingKind.Iso)!!.options)
        assertFalse(SettingKind.Iso in session.status.value.quickKinds!!)
        assertTrue(session.change(SettingKind.Protune, setting(SettingKind.Protune)!!.options.first { it.label == "On" }))
        assertEquals(listOf("6400", "3200"), setting(SettingKind.Iso)!!.options.map { it.label })
        assertTrue(SettingKind.Iso in session.status.value.quickKinds!!)
        assertEquals("On", setting(SettingKind.LocationInVideos)!!.current.label)

        assertEquals(null, setting(SettingKind.Interval))
        val kind = setting(SettingKind.SubMode)!!
        assertEquals("Video", kind.current.label)
        assertTrue(session.change(SettingKind.SubMode, kind.options.first { it.label == "Time Lapse Video" }))
        assertEquals("0.5 s", setting(SettingKind.Interval)!!.options.first().label)
        assertEquals("Time Lapse Video", setting(SettingKind.ExposureMode)!!.current.short)
        assertTrue(session.setClock(java.time.LocalDateTime.of(2026, 12, 23, 1, 14, 36)))
    }

    @Test
    fun `a time lapse runs until the shutter is pressed again`() = runTest {
        val old = FakeClassic()
        val session = GoProSession(old, detectGoPro(old) { error("Not asked over Bluetooth") })
        session.refresh()
        val modes = session.status.value.settings.first { it.kind == SettingKind.ExposureMode }
        assertTrue(session.change(SettingKind.ExposureMode, modes.options.last()))
        assertEquals(CaptureResult.Captured, session.capture())
        assertTrue(session.status.value.isRecording)
        assertEquals(7, session.status.value.recordingSeconds)
        assertEquals(CaptureResult.Captured, session.capture())
        assertFalse(session.status.value.isRecording)
        assertEquals(null, session.status.value.recordingSeconds)
    }

    private companion object {
        const val DESCRIPTION = """{"info":{"model_name":"HERO7 Black"},"camera_mode_map":[{"mode_value":1,"sub_mode_value":0,"mapping_type":"read"},{"mode_value":1,"sub_mode_value":1,"mapping_type":"read_write"},{"mode_value":2,"sub_mode_value":1,"mapping_type":"read_write"},{"mode_value":2,"sub_mode_value":2,"mapping_type":"read_write"}],"modes":[
            {"path_segment":"video","value":0,"display_name":"Video","settings":[
              {"id":2,"path_segment":"resolution","display_name":"Resolution","options":[{"value":1,"display_name":"4K"},{"value":9,"display_name":"1080"}]},
              {"id":3,"path_segment":"fps","display_name":"FPS","options":[{"value":1,"display_name":"120"},{"value":8,"display_name":"30"}]},
              {"id":78,"path_segment":"eis","display_name":"EIS","options":[{"value":1,"display_name":"ON"},{"value":0,"display_name":"OFF"}]},
              {"id":68,"path_segment":"current_sub_mode","display_name":"Sub","options":[{"value":0,"display_name":"Video"},{"value":1,"display_name":"Time Lapse Video"}]},
              {"id":5,"path_segment":"timelapse_rate","display_name":"Speed","options":[{"value":0,"display_name":"0.5 Seconds"},{"value":1,"display_name":"1 Second"}]},
              {"id":10,"path_segment":"protune","display_name":"Protune","options":[{"value":1,"display_name":"ON"},{"value":0,"display_name":"OFF"}]},
              {"id":13,"path_segment":"protune_iso","display_name":"ISO","options":[{"value":0,"display_name":"6400"},{"value":1,"display_name":"3200"}]}]},
            {"path_segment":"multi_shot","value":2,"display_name":"Multi","settings":[
              {"id":70,"path_segment":"current_sub_mode","display_name":"Sub","options":[{"value":0,"display_name":"Burst"},{"value":1,"display_name":"Time Lapse Photo"}]}]},
            {"path_segment":"photo","value":1,"display_name":"Photo","settings":[
              {"id":17,"path_segment":"resolution","display_name":"FOV","options":[{"value":0,"display_name":"Wide"}]},
              {"id":82,"path_segment":"single_raw","display_name":"RAW","options":[{"value":1,"display_name":"ON"},{"value":0,"display_name":"OFF"}]}]},
            {"path_segment":"setup","value":5,"display_name":"Setup","settings":[{"id":83,"path_segment":"gps","display_name":"GPS","options":[{"value":1,"display_name":"ON"},{"value":0,"display_name":"OFF"}]}]}],
            "filters":[
              {"activated_by":[{"setting_id":10,"setting_value":0}],"blacklist":{"setting_id":13,"values":[0,1]}},
              {"activated_by":[{"setting_id":2,"setting_value":1}],"blacklist":{"setting_id":3,"values":[1]}},
              {"activated_by":[{"setting_id":2,"values":[1]},{"status_id":43,"values":[1,2]}],"blacklist":{"setting_id":78,"values":[0]}},
              {"activated_by":[{"unheard_of":1}],"blacklist":{"setting_id":78,"values":[0,1]}}]}"""

        const val MEDIA = """{"id":"1","media":[{"d":"100GOPRO","fs":[
            {"n":"GOPR0001.JPG","cre":"1700000000","mod":"1700000000","s":"4000"},
            {"n":"G0010010.JPG","g":"1","b":"10","l":"13","m":["12"],"t":"b","cre":"1700000100","mod":"1700000100","s":"16000"},
            {"n":"GX010002.MP4","cre":"1700000200","mod":"1700000200","glrv":"70000","ls":"-1","s":"900000"}]}]}"""
    }
}
