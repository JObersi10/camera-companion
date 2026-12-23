package io.github.jobersi10.cameracompanion.sony.protocol

import io.github.jobersi10.cameracompanion.core.BoxKind
import io.github.jobersi10.cameracompanion.core.CameraTilt
import io.github.jobersi10.cameracompanion.core.FocusBox
import io.github.jobersi10.cameracompanion.core.SettingKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

class FormatsTest {
    @Test
    fun `reads pairing and power flags from an advertisement`() {
        val record = byteArrayOf(3, 0, 0x64, 0, 'E'.code.toByte(), '1'.code.toByte(), 0x22, 0xc0.toByte(), 0, 0x21, 0x40, 0, 0)
        val advertisement = parseAdvertisement(record)!!
        assertTrue(advertisement.isReadyToPair && advertisement.isPoweredOn)
        assertFalse(parseAdvertisement(record.copyOf(6))!!.isReadyToPair)
        assertNull(parseAdvertisement(byteArrayOf(4, 0, 0, 0, 0, 0)))
    }

    @Test
    fun `the watch matches cameras that are on, wherever that is written`() {
        // As Android and the Bluetooth chip compare it.
        fun matches(record: ByteArray) = switchedOnPatterns().any { (data, mask) ->
            record.size >= data.size && data.indices.all { data[it].toInt() and mask[it].toInt() == record[it].toInt() and mask[it].toInt() }
        }
        fun record(vararg marks: Int) = byteArrayOf(3, 0, 0x64, 0, 'E'.code.toByte(), '1'.code.toByte()) + marks.map { it.toByte() }.toByteArray()
        assertTrue(matches(record(0x22, 0xc0, 0, 0x21, 0xc0, 0, 0)))
        assertTrue(matches(record(0x21, 0x70, 0, 0x22, 0, 0)))
        assertTrue(matches(record(0x22, 0, 0, 0x23, 0, 0, 0x20, 0, 0, 0x21, 0x40, 0)))
        assertFalse(matches(record(0x22, 0xc0, 0, 0x21, 0x80, 0, 0)))
        assertFalse(matches(record(0x22, 0x40, 0)))
        assertFalse(matches(byteArrayOf(4, 0) + record(0x21, 0x40, 0).drop(2)))
    }

    @Test
    fun `tells when photos were chosen on the camera to be sent`() {
        fun record(vararg marks: Int) = byteArrayOf(3, 0, 0x64, 0, 'E'.code.toByte(), '1'.code.toByte()) + marks.map { it.toByte() }.toByteArray()
        fun matches(record: ByteArray) = wantsToSendPatterns().any { (data, mask) ->
            record.size >= data.size && data.indices.all { data[it].toInt() and mask[it].toInt() == record[it].toInt() and mask[it].toInt() }
        }
        val waiting = record(0x21, 0x40, 0, 0x23, 0x93, 0, 0)
        assertTrue(parseAdvertisement(waiting)!!.wantsToSend && matches(waiting))
        // It could, but does not want to.
        val quiet = record(0x21, 0x41, 0, 0x23, 0x92, 0, 0)
        assertTrue(!parseAdvertisement(quiet)!!.wantsToSend && !matches(quiet))
        assertEquals(listOf(true, false, null, null), listOf(byteArrayOf(3, 0, 0, 2), byteArrayOf(3, 0, 0, 1), byteArrayOf(3, 0, 1, 2), byteArrayOf(2)).map(::parseWantsToSend))
    }

    @Test
    fun `reads the battery that a connected camera tells about`() {
        fun battery(kind: Int, present: Int, percent: Int) = byteArrayOf(18, 0, 0, kind.toByte(), present.toByte(), 1, 1, 0, 3, 0, 0, 0, 0, percent.toByte(), 0, 0, 0, 0, 1)
        assertEquals(54, parseBattery(battery(2, 1, 54)))
        assertNull("none inside", parseBattery(battery(2, 0, 54)))
        assertNull("not known", parseBattery(battery(0, 1, 54)))
        assertNull(parseBattery(byteArrayOf(3, 0, 0, 2)))
    }

    @Test
    fun `finds the wifi record among other status records`() {
        val status = parseWifiStatus(byteArrayOf(3, 0, 2, 9, 4, 0, 1, 2, 0))!!
        assertEquals(CameraWifiState.On, status.state)
        assertTrue(parseWifiStatus(byteArrayOf(4, 0, 1, 0, 5))!!.hasNoMemoryCard)
        assertNull(parseWifiStatus(byteArrayOf(9, 0, 1)))
    }

    @Test
    fun `wifi text drops its header and rejects binary`() {
        assertEquals("DIRECT-x", parseWifiText(byteArrayOf(10, 0, 0) + "DIRECT-x".toByteArray()))
        assertNull(parseWifiText(byteArrayOf(1, 0, 0, 7)))
        assertNull(parseWifiText(byteArrayOf(2, 0, 0)))
    }

    @Test
    fun `preview address must point at the camera`() {
        assertTrue(isCameraUrl("http://192.168.122.1:60152/live", "192.168.122.1"))
        assertFalse(isCameraUrl("http://example.com/live", "192.168.122.1"))
        assertFalse(isCameraUrl("https://192.168.122.1/live", "192.168.122.1"))
        assertFalse(isCameraUrl("http://192.168.122.1@example.com/", "192.168.122.1"))
    }

    @Test
    fun `malformed frames and packets fail instead of allocating`() {
        val hugeFrame = littleEndian(16) { putInt(16); putInt(Int.MAX_VALUE); putInt(0); putInt(0) }
        assertThrows(IOException::class.java) { LiveViewReader(ByteArrayInputStream(hugeFrame)).next() }
        val hugePacket = littleEndian(8) { putInt(-1); putInt(1) }
        assertThrows(IOException::class.java) {
            java.io.DataInputStream(ByteArrayInputStream(hugePacket)).readPacket()
        }
        assertThrows(IOException::class.java) { parseSupportedOperations(ByteArray(9)) }
    }

    @Test
    fun `property walk skips arrays, ranges and lists to reach the wanted one`() {
        val data = littleEndian(8) { putLong(3) } +
            littleEndian(6) { putShort(0x5001); putShort(0x4004); put(0); put(1) } +
            littleEndian(4) { putInt(0) } + littleEndian(6) { putInt(1); putShort(7) } + byteArrayOf(0) +
            littleEndian(6) { putShort(0x5002); putShort(2); put(0); put(1) } +
            byteArrayOf(1, 2, 2) + littleEndian(4) { putShort(1); put(5); put(0) } + byteArrayOf(0) +
            littleEndian(6) { putShort(0x5003); putShort(-1); put(0); put(1) } +
            byteArrayOf(0, 2, 'a'.code.toByte(), 0, 0, 0, 0)
        assertEquals("a", parseProperties(data, emptySet())[0x5003]?.text)
    }

    @Test
    fun `setting labels read the way photographers write them`() {
        assertEquals("1/250", label(SettingKind.ShutterSpeed, 0x000100fa))
        assertEquals("0.4″", label(SettingKind.ShutterSpeed, 0x0004000a))
        assertEquals("2″", label(SettingKind.ShutterSpeed, 0x0014000a))
        assertEquals("Bulb", label(SettingKind.ShutterSpeed, 0))
        assertEquals("f/8", label(SettingKind.Aperture, 800))
        assertEquals("-0.7", label(SettingKind.ExposureCompensation, 0xfd44))
        assertEquals("0", label(SettingKind.ExposureCompensation, 0))
        assertNull(label(SettingKind.DriveMode, 12345))
    }

    @Test
    fun `camera modes are named whether or not their family is included`() {
        assertEquals("P", label(SettingKind.ExposureMode, 0x00010002))
        assertEquals("P", label(SettingKind.ExposureMode, 2))
        assertEquals("Auto", label(SettingKind.ExposureMode, 0x00048000))
        assertEquals("Movie M", label(SettingKind.ExposureMode, 0x00078053))
    }

    @Test
    fun `short ranges become choices and long ones do not`() {
        fun range(first: Int, last: Int, step: Int) = littleEndian(8) { putLong(1) } +
            littleEndian(6) { putShort(0xd20f.toShort()); putShort(4); put(1); put(1) } +
            littleEndian(4) { putInt(0) } + byteArrayOf(1) +
            littleEndian(6) { putShort(first.toShort()); putShort(last.toShort()); putShort(step.toShort()) }
        assertEquals(75, parseProperties(range(2500, 9900, 100), emptySet())[0xd20f]?.options?.size)
        assertEquals(0, parseProperties(range(0, 60000, 1), emptySet())[0xd20f]?.options?.size)
        assertEquals("5500 K", label(SettingKind.ColorTemperature, 5500))
    }

    private fun boxList(vararg boxes: List<Int>) =
        littleEndian(16) { putInt(640); putInt(480); putShort(boxes.size.toShort()) } +
            boxes.fold(ByteArray(0)) { all, (status, x, y, height, width) ->
                all + littleEndian(24) {
                    putShort(1); putShort(status.toShort()); putInt(0)
                    putInt(x); putInt(y); putInt(height); putInt(width)
                }
            }

    private fun focusInfo() = ByteArray(16) +
        littleEndian(24) { putInt(2); putInt(0); putInt(-3); putInt(90); putInt(7); putInt(0) } +
        boxList() + boxList(listOf(2, 320, 240, 48, 64)) + boxList(listOf(1, 64, 48, 96, 128)) + boxList()

    @Test
    fun `focus boxes and tilt are read from a live view frame`() {
        val info = parseFocusInfo(focusInfo())!!
        assertEquals(CameraTilt(-3, 90, 7), info.tilt)
        assertEquals(
            listOf(
                FocusBox(BoxKind.FocusPoint, true, 0.5f, 0.5f, 0.1f, 0.1f),
                FocusBox(BoxKind.Face, false, 0.1f, 0.1f, 0.2f, 0.2f),
            ),
            info.boxes.map { it.copy(state = 0) },
        )
    }

    @Test
    fun `broken focus data never costs the picture`() {
        assertNull(parseFocusInfo(focusInfo().copyOf(70)))
        val picture = byteArrayOf(1, 2, 3)
        val frame = littleEndian(16) { putInt(16); putInt(3); putInt(19); putInt(5) } + picture + ByteArray(5)
        val result = LiveViewReader(ByteArrayInputStream(frame)).next()
        assertEquals(listOf<Byte>(1, 2, 3), result.jpeg.toList())
        assertTrue(result.boxes.isEmpty())
    }
}
