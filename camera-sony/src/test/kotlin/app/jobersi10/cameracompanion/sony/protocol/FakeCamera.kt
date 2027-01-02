package app.jobersi10.cameracompanion.sony.protocol

import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

/** A scripted PTP/IP camera on localhost. It follows the documented sequence, not a real camera's timing. */
internal class FakeCamera(
    private val serverVersion: String = "4.00",
    private val vendorVersion: Int = 310,
    private val photoEvent: Boolean = true,
    private val refuse: Set<Int> = emptySet(),
    private val dropOnFullPress: Boolean = false,
    private val hasCard: Boolean = true,
    private val mode: Int = 0x00020003,
    private val shots: List<FakeShot> = emptyList(),
    private val lutResult: Int = 1,
) : Closeable {
    private val server = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
    private lateinit var commandSocket: Socket
    private lateinit var eventSocket: Socket

    /** Every operation as "code(parameters)" plus ":data" for data-out, in hexadecimal. */
    val log = CopyOnWriteArrayList<String>()
    val probeAnswered = CountDownLatch(1)

    init {
        thread(isDaemon = true) {
            try {
                commandSocket = server.accept()
                val commands = DataInputStream(commandSocket.getInputStream())
                check(commands.readPacket().type == PacketType.INIT_COMMAND_REQUEST)
                commandSocket.send(PacketType.INIT_COMMAND_ACK, littleEndian(26) { putInt(77) })
                eventSocket = server.accept()
                val events = DataInputStream(eventSocket.getInputStream())
                check(events.readPacket().reader().getInt() == 77)
                eventSocket.send(PacketType.INIT_EVENT_ACK, ByteArray(0))
                eventSocket.send(PacketType.PROBE_REQUEST, ByteArray(0))
                thread(isDaemon = true) {
                    try {
                        if (events.readPacket().type == PacketType.PROBE_RESPONSE) probeAnswered.countDown()
                    } catch (_: IOException) {
                    }
                }
                while (true) serve(commands)
            } catch (_: IOException) {
            }
        }
    }

    /** Name, format and size of what was chosen on the camera to be sent. */
    var chosen = emptyList<Triple<String, Int, Int>>()

    var chosenAt = 1_700_000_000_000

    fun stopOnCamera() = tellAboutChosen(2)
    fun startOnCamera() = tellAboutChosen(1)
    private fun tellAboutChosen(what: Int) = eventSocket.send(PacketType.EVENT, littleEndian(10) { putShort(0xc235.toShort()); putInt(0); putInt(what) })

    private fun chosenContents(): ByteArray {
        val entries = chosen.mapIndexed { index, (name, format, size) ->
            val isVideo = format == 0xb982
            littleEndian(4 + 4 + 2 + 4 + name.length + 1 + 4 + 8 + 32 + 1 + 4 + 2 + 1 + 4 + if (isVideo) 20 else 0) {
                putInt(1); putInt(index + 1); putShort(1); putInt(name.length + 1); put(name.toByteArray()); put(0)
                putInt(format); putLong(size.toLong()); put(ByteArray(32)); put(0)
                putInt(2); put(1); put(0); put(0); putInt(if (isVideo) 1 else 0)
            }
        }
        return littleEndian(16) { putShort(1); putShort(0); putLong(chosenAt); putInt(chosen.size) } + entries.fold(ByteArray(0)) { all, entry -> all + entry }
    }

    fun openSocket() = Socket(server.inetAddress, server.localPort)

    fun dropConnection() {
        commandSocket.close()
        eventSocket.close()
    }

    private fun serve(commands: DataInputStream) {
        val request = commands.readPacket().reader()
        val hasData = request.getInt() == 2
        val code = request.uint16()
        val id = request.getInt()
        val parameters = List(request.remaining() / 4) { request.getInt() }
        var entry = "%x(%s)".format(code, parameters.joinToString(",") { "%x".format(it) })
        if (hasData) {
            check(commands.readPacket().type == PacketType.START_DATA)
            val data = commands.readPacket().body.drop(4)
            entry += ":" + data.joinToString("") { "%02x".format(it) }
        }
        log += entry
        if (code in refuse) return respond(id, 0x2005)
        if (dropOnFullPress && entry == "9207(d2c2,1):0200") return dropConnection()
        when (code) {
            0x1001 -> sendData(id, deviceInfo())
            0x923a -> sendData(id, if (parameters[0] == 1) description() else imaging())
            0x9201 -> sendData(id, ByteArray(8))
            0x9202 -> sendData(id, extendedInfo())
            0x9209 -> sendData(id, properties())
            0x923b -> sendData(id, littleEndian(4 + 8 * shots.size) {
                putInt(shots.size)
                shots.forEach { putLong(it.takenAt) }
            })

            0x923c -> {
                val from = (parameters[0].toLong() and 0xffffffffL) or (parameters[1].toLong() shl 32)
                sendData(id, contents(shots.filter { it.takenAt >= from }.sortedBy { it.takenAt }.take(parameters[2])))
            }

            0x923d -> if (parameters[4] < 0) sendData(id, ByteArray(1)) else sendData(id, content.copyOfRange(parameters[2], parameters[2] + parameters[4]))
            0x923e -> sendData(id, byteArrayOf(1, 2, 3))
            0x923f -> sendData(id, chosenContents())
            0x9216 -> return respond(id, OK, vendorVersion)
            0x9215 -> sendData(id, littleEndian(51) {
                putInt(12); putInt(35); putInt(0); putShort(2); putShort(0)
                putInt(2); putShort(2); putShort(1); put(1); putShort(0)
                putInt(3); putShort(4); putShort(2)
                putShort(0x0001); putShort(5); put("s709\u0000".toByteArray())
                putShort(0x0102); putShort(3); put("Mine".toByteArray(), 0, 3)
            })
        }
        respond(id, OK)
        if (entry.startsWith("9207(d311")) stopOnCamera()
        if (code == 0x921b) {
            eventSocket.send(PacketType.EVENT, littleEndian(14) { putShort(0xc214.toShort()); putInt(0); putInt(lutResult); putInt(0x20000) })
        }
        if (photoEvent && code == 0x9207 && parameters[0] == 0xd2c2 && entry.endsWith("0200")) {
            eventSocket.send(PacketType.EVENT, littleEndian(6) { putShort(0xc206.toShort()); putInt(0) })
        }
    }

    private fun respond(id: Int, code: Int, vararg parameters: Int) =
        commandSocket.send(PacketType.OPERATION_RESPONSE, littleEndian(6 + 4 * parameters.size) {
            putShort(code.toShort())
            putInt(id)
            parameters.forEach(::putInt)
        })

    /** Splits the payload across packets, as a real transfer does. */
    private fun sendData(id: Int, data: ByteArray) {
        commandSocket.send(PacketType.START_DATA, littleEndian(12) { putInt(id); putLong(data.size.toLong()) })
        val half = data.size / 2
        commandSocket.send(PacketType.DATA, littleEndian(4 + half) { putInt(id); put(data, 0, half) })
        commandSocket.send(PacketType.END_DATA, littleEndian(4 + data.size - half) {
            putInt(id)
            put(data, half, data.size - half)
        })
    }

    private fun Socket.send(type: Int, body: ByteArray) = getOutputStream().writePacket(PtpIpPacket(type, body))

    private fun codes(vararg codes: Int) = littleEndian(4 + 2 * codes.size) {
        putInt(codes.size)
        codes.forEach { putShort(it.toShort()) }
    }

    private fun deviceInfo() = ByteArray(8) + byteArrayOf(2, 65, 0, 0, 0) + ByteArray(2) +
        codes(
            0x1001, 0x1002, 0x9201, 0x9202, 0x9205, 0x9207, 0x9209, 0x9210, 0x9216,
            0x923a, 0x923b, 0x923c, 0x923d, 0x923e, 0x923f, 0x9215, 0x921a, 0x921b,
        ) + ByteArray(5)

    private fun description() = "<root><av:X_ScalarWebAPI_LiveView_URL xmlns:av=\"a\">$LIVE_VIEW_URL</av:X_ScalarWebAPI_LiveView_URL></root>".toByteArray()

    private fun imaging() = "<root><X_ServerVersion>$serverVersion</X_ServerVersion></root>".toByteArray()

    private fun extendedInfo() = ByteArray(2) + codes(0xd12b, 0xd278) + codes(
        0xd2c1, 0xd2c2, 0xd2c8, 0xd2dd, 0xd2e4, 0xd308, 0xd30f, 0xd310, 0xd311, 0xd312, 0xd313,
    )

    private fun properties(): ByteArray {
        val entries = listOf(
            property(0xd12b, 1, 1),
            property(0xd1d4, 1, if (hasCard) 1 else 0),
            property(0xd284, 1, 1),
            property(0xd25b, 1, 1),
            property(0xd25d, 5, 0x02010032),
            property(0xd00b, 5, 70_000),
            property(0xd1d8, 1, if (chosen.isEmpty()) 0 else 1),
            property(0xd1d9, 1, 2),
            property(0xd25c, 5, 1_400),
            property(0xd0d9, 1, 2, isSettable = true, options = listOf(1, 2)),
            property(0xd213, 1, 2),
            property(0x500a, 3, 2),
            property(0xd03c, 3, 0x0001, isSettable = true, options = listOf(0x0001, 0x0102)),
            property(0xd059, 5, 100),
            property(0xd0c1, 5, 1_000_000),
            property(0x500e, 5, mode),
            property(0xd25a, 1, 0, isSettable = true, options = listOf(0, 1)),
            property(0xd218, 1, 64),
            property(0xd24a, 5, 5_430),
            property(0xd0fa, 3, 2, isSettable = true, options = listOf(1, 2)),
            property(0xd0fb, 1, -2, isSettable = true).dropLast(1).toByteArray() + byteArrayOf(1, -9, 9, 1),
            property(0xd23f, 1, 8, isSettable = true, options = listOf(0, 8, 0x41)),
            property(0x5007, 3, 280, isSettable = true, options = listOf(280, 400)),
            property(0xd21e, 5, 0xffffff, isSettable = true, options = listOf(0xffffff, 800, 0x01000320)),
        )
        return littleEndian(8) { putLong(entries.size.toLong()) } + entries.reduce(ByteArray::plus)
    }

    /** PTP types used here: 1 is a signed byte, 3 a 16-bit and 5 a 32-bit number. */
    private fun property(
        code: Int, type: Int, value: Int, isSettable: Boolean = false, options: List<Int> = emptyList(),
    ): ByteArray {
        val size = 1 shl ((type - 1) / 2)
        fun encoded(number: Int) = ByteArray(size) { (number shr (8 * it)).toByte() }
        val form = if (options.isEmpty()) byteArrayOf(0) else {
            val list = littleEndian(2) { putShort(options.size.toShort()) } + options.map(::encoded).reduce(ByteArray::plus)
            byteArrayOf(2) + list + list
        }
        return littleEndian(6) {
            putShort(code.toShort())
            putShort(type.toShort())
            put(if (isSettable) 1 else 0)
            put(1)
        } + encoded(0) + encoded(value) + form
    }

    private fun contents(page: List<FakeShot>): ByteArray =
        ByteArray(140) + littleEndian(8) { putInt(1); putInt(page.size) } +
            page.map(::shot).fold(ByteArray(0), ByteArray::plus)

    private fun shot(shot: FakeShot): ByteArray = littleEndian(28) {
        putInt(1); putInt(shot.id); putInt(100); putInt(shot.id)
        putInt(if (shot.series == 0) 0 else 1); putInt(shot.series); putInt(if (shot.series == shot.id) 1 else 0)
    } +
        littleEndian(32) { putLong(0); putLong(0); putLong(shot.takenAt); putLong(0) } +
        ByteArray(12) + littleEndian(6) { putInt(2) } + littleEndian(4) { putInt(shot.files.size) } +
        shot.files.map { (fileId, format, path) ->
            littleEndian(8) { putShort(fileId.toShort()); putShort(0); putInt(path.length + 1) } +
                path.toByteArray() + ByteArray(1) + littleEndian(12) { putInt(format); putLong(content.size.toLong()) } +
                ByteArray(32) + littleEndian(4) { putInt(1) } + ByteArray(8) + ByteArray(8)
        }.reduce(ByteArray::plus)

    override fun close() {
        server.close()
        if (::commandSocket.isInitialized) commandSocket.close()
        if (::eventSocket.isInitialized) eventSocket.close()
    }

    companion object {
        /** The bytes of every file on the card, larger than one download chunk. */
        val content = ByteArray(5_000_000) { (it * 31).toByte() }

        const val LIVE_VIEW_URL = "http://127.0.0.1:60152/liveview.JPG?a=1&amp;b=2"
        private const val OK = 0x2001

        /** Like a real preview, the stream stays open and silent after the last frame until closed. */
        fun liveViewStream(vararg images: ByteArray): InputStream = SequenceInputStream(frames(*images), SilentStream())

        private fun frames(vararg images: ByteArray) = ByteArrayInputStream(
            images.fold(ByteArray(0)) { all, image ->
                all + littleEndian(16) { putInt(24); putInt(image.size); putInt(24 + image.size); putInt(3) } +
                    ByteArray(8) + image + ByteArray(3)
            },
        )
    }
}

private class SilentStream : InputStream() {
    private val closed = CountDownLatch(1)

    override fun read(): Int {
        closed.await()
        throw IOException("Stream closed")
    }

    override fun close() = closed.countDown()
}

/** [files] holds Sony's file ID, format code and path. [series] is the burst it belongs to, or 0. */
internal class FakeShot(val id: Int, val takenAt: Long, val files: List<Triple<Int, Int, String>>, val series: Int = 0)
