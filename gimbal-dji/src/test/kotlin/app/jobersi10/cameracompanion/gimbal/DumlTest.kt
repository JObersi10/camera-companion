package app.jobersi10.cameracompanion.gimbal

import app.jobersi10.cameracompanion.core.GimbalAngles
import org.junit.Assert.assertEquals
import org.junit.Test

class DumlTest {
    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    @Test
    fun `sleep and wake match what DJI's app sent, and the state is read back`() {
        assertEquals("5510045602043e0040040f2301012192", GimbalCommands.sleep(0x3e, true).hex())
        assertEquals("551004560204440040040f230100022d", GimbalCommands.sleep(0x44, false).hex())
        fun state(hex: String) = DumlReader().add(hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()).single().isAsleep()
        assertEquals(true, state("551204c7040215050004270080000001b873"))
        assertEquals(null, DumlMessage.decode(GimbalCommands.center(1))!!.isAsleep())
    }

    @Test
    fun `battery is the last number of its message`() {
        val payload = "00141f00000000000000000000000000000601004c".chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        assertEquals(76, DumlMessage(0xe5, 0x02, 1, 0, 0x0d, 0x02, payload).batteryPercent())
        assertEquals(null, DumlMessage(0xe5, 0x02, 1, 0, 0x0d, 0x02, payload.copyOf(8)).batteryPercent())
    }

    @Test
    fun `calibration is asked for like DJI's app does, and its progress is read`() {
        val message = DumlMessage.decode(GimbalCommands.calibrate(1))!!
        assertEquals(listOf(0x02, 0x04, 0x00, 0x04, 0x6a), message.run { listOf(source, target, type, commandSet, command) })
        assertEquals("000101", message.payload.hex())
        val progress = "0006012800000000".chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        assertEquals(40, DumlMessage(0x04, 0x02, 1, 0, 0x04, 0x6e, progress).calibrationPercent())
    }

    /** Messages recorded from DJI's own app, published by the rs4-remote project. */
    @Test
    fun `messages match recordings of the original app byte for byte`() {
        val sticks = DumlMessage(
            0x00, 0x04, 247, 0x00, 0x04, 0x01, byteArrayOf(0, 4, 0, 4, 0x54, 4, 0, 0, 2),
        )
        assertEquals("551604fc0004f700000401000400045404000002c78a", sticks.encode().hex())
        assertEquals("550d043302e52c0040000e649d", DumlMessage(0x02, 0xe5, 0x2c, 0x40, 0, 0x0e, ByteArray(0)).encode().hex())
    }

    @Test
    fun `speeds become stick positions within the allowed range`() {
        fun values(pan: Float, tilt: Float, roll: Float = 0f) = GimbalCommands.sticks(1, pan, tilt, roll).let { bytes ->
            List(3) { (bytes[11 + it * 2].toInt() and 0xff) or (bytes[12 + it * 2].toInt() shl 8) }
        }
        assertEquals(listOf(1024, 1024, 1024), values(0f, 0f))
        assertEquals(listOf(364, 1024, 1684), values(pan = 5f, tilt = -5f))
        assertEquals(listOf(1024, 1024, 1354), values(pan = 0.5f, tilt = 0f))
        assertEquals(listOf(1024, 694, 1024), values(pan = 0f, tilt = 0f, roll = -0.5f))
    }

    private fun attitude(tilt: Int, pan: Int): ByteArray {
        val words = listOf(1800 - tilt, 0, pan).flatMap { listOf(it.toByte(), (it shr 8).toByte()) }
        return DumlMessage(0x04, 0x02, 1, 0x00, 0x04, 0x05, words.toByteArray()).encode()
    }

    @Test
    fun `angles are read from packets that split and join messages`() {
        val reader = DumlReader()
        val bytes = byteArrayOf(0x55, 1, 2) + attitude(tilt = -302, pan = 1079) + attitude(tilt = 50, pan = -1275)
        val found = bytes.toList().chunked(20).flatMap { reader.add(it.toByteArray()) }.mapNotNull { it.angles() }
        assertEquals(listOf(GimbalAngles(107.9f, -30.2f), GimbalAngles(-127.5f, 5f)), found)
    }

    @Test
    fun `a gimbal that ignores commands is noticed and one that moves is not`() {
        val check = MovementCheck()
        fun second(pan: Float, speed: Float): Boolean? {
            repeat(15) { check.onSent(speed, 0f) }
            return check.onAngles(GimbalAngles(pan, 0f))
        }
        second(0f, 0f)
        assertEquals(null, second(0f, 0f))
        assertEquals(null, second(0f, 0.6f))
        assertEquals(true, second(0f, 0.6f))
        assertEquals(false, second(5f, 0.6f))
        assertEquals(null, second(5f, 0.05f))
    }

    private fun payload(message: ByteArray) = DumlMessage.decode(message)!!.payload.toList()

    @Test
    fun `push mode and exact moves use the recorded layout and stay within limits`() {
        var sequence = 0
        assertEquals(listOf(listOf<Byte>(0x14, 1, 1), listOf<Byte>(0x15, 1, 1), listOf<Byte>(0x16, 1, 0)),
            GimbalCommands.pushMode(true) { ++sequence }.map(::payload))
        assertEquals(listOf<Byte>(0, 0, 0), GimbalCommands.pushMode(false) { ++sequence }.map { payload(it).last() })
        // -127.4 degrees is -1274, or 06 FB, and 30.2 degrees is 302, or 2E 01.
        assertEquals(listOf<Byte>(0x06, 0xfb.toByte(), 0, 0, 0x2e, 1, 5, 20), payload(GimbalCommands.goTo(1, GimbalAngles(-127.4f, 30.2f), 2f)))
        assertEquals(listOf<Byte>(0x08, 0x07, 0, 0, 0x58, 0x02, 5, 10), payload(GimbalCommands.goTo(1, GimbalAngles(900f, 90f), 0f)))
    }
}
