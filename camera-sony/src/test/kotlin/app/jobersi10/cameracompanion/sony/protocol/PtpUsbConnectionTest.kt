package app.jobersi10.cameracompanion.sony.protocol

import app.jobersi10.cameracompanion.core.CameraFile
import app.jobersi10.cameracompanion.core.MediaKind
import app.jobersi10.cameracompanion.sony.kindOf
import app.jobersi10.cameracompanion.sony.shotsOf
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PtpUsbConnectionTest {
    private val job = Job()
    private val scope = CoroutineScope(Dispatchers.IO + job)

    @After
    fun end() = job.cancel()

    /** A camera that answers in packets of [packet] bytes, several in one piece or cut anywhere, as USB does. */
    private class Cable(override val packetSize: Int = 512, private val piece: Int = 700, val answer: (code: Int, parameters: List<Int>, data: ByteArray?) -> Pair<Int, ByteArray?>) : UsbPipes {
        private val toPhone = LinkedBlockingQueue<ByteArray>()
        val events = LinkedBlockingQueue<ByteArray>()
        val ids = mutableListOf<Int>()
        private val heard = ByteArrayOutputStream()
        private var command: Triple<Int, Int, List<Int>>? = null
        var isClosed = false

        override fun send(bytes: ByteArray, offset: Int, length: Int, timeoutMillis: Int): Int {
            heard.write(bytes, offset, length)
            val all = ByteBuffer.wrap(heard.toByteArray()).order(ByteOrder.LITTLE_ENDIAN)
            if (all.remaining() < 12 || all.remaining() < all.getInt(0)) return length
            val size = all.getInt()
            val kind = all.getShort().toInt()
            val code = all.getShort().toInt() and 0xffff
            val id = all.getInt()
            val body = ByteArray(size - 12).also { all.get(it) }
            heard.reset()
            if (kind == 1) {
                command = Triple(code, id, List(body.size / 4) { ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN).getInt(it * 4) })
                ids += id
                if (code == 0x9205) return length
            }
            val (asked, number, parameters) = command!!
            val (result, data) = answer(asked, parameters, body.takeIf { kind == 2 })
            var reply = ByteArray(0)
            if (data != null) reply += message(2, asked, number, data)
            reply += message(3, result, number, ByteArray(0))
            reply.toList().chunked(piece).forEach { toPhone += it.toByteArray() }
            return length
        }

        private fun message(kind: Int, code: Int, id: Int, body: ByteArray) = littleEndian(12 + body.size) { putInt(12 + body.size); putShort(kind.toShort()); putShort(code.toShort()); putInt(id); put(body) }
        fun tell(code: Int, value: Int) { events += message(4, code, 0, littleEndian(4) { putInt(value) }) }

        override fun receive(buffer: ByteArray, timeoutMillis: Int): Int = toPhone.poll(200, TimeUnit.MILLISECONDS)?.let { it.copyInto(buffer); it.size } ?: -1
        override fun receiveEvent(buffer: ByteArray, timeoutMillis: Int): Int = events.poll(50, TimeUnit.MILLISECONDS)?.let { it.copyInto(buffer); it.size } ?: -1
        override fun close() { isClosed = true }
    }

    @Test
    fun `messages survive however the cable cuts them`() = runBlocking<Unit> {
        val file = ByteArray(5_000) { it.toByte() }
        for (piece in listOf(1, 13, 512, 700, 16_000)) {
            val cable = Cable(piece = piece) { code, parameters, data -> if (code == 0x1009) 0x2001 to file else if (data != null) data.size to null else (0x2000 + parameters.sum()) to null }
            val camera = PtpUsbConnection(cable, scope)
            assertEquals(0x2006, camera.transact(0x9201, 1, 2, 3).code)
            assertArrayEquals(file, camera.transact(0x1009, 7).data)
            assertEquals(3, camera.transact(0x9205, 1, dataOut = byteArrayOf(1, 2, 3)).code)
            // Asking who it is happens outside of a session, and has no number.
            camera.transact(0x1001)
            assertEquals(listOf(1, 2, 3, 0), cable.ids)
            camera.close()
            assertTrue(cable.isClosed)
        }
    }

    @Test
    fun `what the camera says by itself arrives, and silence ends the connection`() = runBlocking<Unit> {
        val cable = Cable { _, _, _ -> 0x2001 to null }
        val camera = PtpUsbConnection(cable, scope)
        val event = async(Dispatchers.IO) { withTimeout(5_000) { camera.events.first() } }
        while (!event.isCompleted) {
            cable.tell(0xc203, 5)
            kotlinx.coroutines.delay(20)
        }
        assertEquals(PtpEvent(0xc203, listOf(5)), event.await())
        val deaf = object : UsbPipes by cable { override fun receive(buffer: ByteArray, timeoutMillis: Int) = -1 }
        val gone = PtpUsbConnection(deaf, scope)
        assertThrows(IOException::class.java) { runBlocking { gone.transact(0x1001) } }
        assertTrue(gone.closed.isCompleted)
    }

    private fun codes(vararg codes: Int) = littleEndian(4 + 2 * codes.size) { putInt(codes.size); codes.forEach { putShort(it.toShort()) } }

    @Test
    fun `a session over a cable shows the live view and controls the camera`() = runBlocking<Unit> {
        val jpeg = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte(), 1, 2, 3, 0xff.toByte(), 0xd9.toByte())
        var asked = 0
        val cable = Cable { code, _, _ ->
            when (code) {
                0x1001 -> 0x2001 to ByteArray(8) + byteArrayOf(2, 65, 0, 0, 0) + ByteArray(2) + codes(0x1001, 0x1002, 0x1009, 0x9201, 0x9202, 0x9205, 0x9207, 0x9209) + ByteArray(5)
                0x9202 -> 0x2001 to ByteArray(2) + codes(0xd278) + codes(0xd2c1, 0xd2c2, 0xd2c8)
                0x9209 -> 0x2001 to ByteArray(8)
                0x1009 -> if (++asked < 3) 0x200b to null else 0x2001 to littleEndian(32) { putInt(24); putInt(jpeg.size); put(ByteArray(16)); put(jpeg) }
                else -> 0x2001 to null
            }
        }
        val session = SonySession.open(PtpUsbConnection(cable, scope), cameraHost = null)
        assertTrue(session.capabilities.run { canCapture && canLiveView && canRecord && !canImport })
        // The first pictures are not ready, which is no reason to give up.
        val frames = withTimeout(10_000) { session.liveView().take(2).toList() }
        assertArrayEquals(jpeg, frames.last().jpeg)
        session.close(turnOffWifi = false)
        assertTrue(cable.isClosed)
    }

    @Test
    fun `files of one shot belong together, whatever order the camera lists them in`() {
        fun file(id: Long, name: String) = CameraFile(id, name, kindOf(name)!!, 1)
        val shots = shotsOf(listOf(file(1, "A.ARW") to 10_000L, file(3, "B.MP4") to 50_000L, file(2, "A.JPG") to 10_000L, file(9, "A.JPG") to 99_000_000L))
        assertEquals(listOf(listOf("A.JPG"), listOf("B.MP4"), listOf("A.JPG", "A.ARW")), shots.map { shot -> shot.files.map { it.name } })
        assertEquals(MediaKind.Heif, kindOf("X.hif"))
        listOf("IMG_1.CR3", "a.b.nef", "DSCF1.RAF", "P1.dng").forEach { assertEquals(it, MediaKind.Raw, kindOf(it)) }
        assertNull(kindOf("INDEX.BDM"))
        assertNull(kindOf("CR3"))
    }
}
