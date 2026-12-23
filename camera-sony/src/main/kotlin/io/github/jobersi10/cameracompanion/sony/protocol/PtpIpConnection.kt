package io.github.jobersi10.cameracompanion.sony.protocol

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.net.Socket

internal class PtpResponse(val code: Int, val parameters: List<Int>, val data: ByteArray?) {
    val isOk get() = code == OK

    companion object {
        const val OK = 0x2001
    }
}

internal data class PtpEvent(val code: Int, val parameters: List<Int>)

/** The PTP/IP command and event channels. Any I/O error closes both, since framing is then lost. */
internal class PtpIpConnection private constructor(
    private val command: Socket,
    private val event: Socket,
    scope: CoroutineScope,
) : Closeable {
    private val input = DataInputStream(command.getInputStream().buffered(64 * 1024))
    private val output = command.getOutputStream()
    private val transactions = Mutex()
    private var transactionId = 0

    private val eventFlow = MutableSharedFlow<PtpEvent>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events = eventFlow.asSharedFlow()
    val closed = CompletableDeferred<Unit>()

    init {
        scope.launch(Dispatchers.IO) { readEvents() }
    }

    /**
     * Runs one PTP transaction. The blocking exchange always completes or times out, even if the
     * caller is cancelled, so the next transaction never reads a stale reply.
     */
    suspend fun transact(
        operation: Int,
        vararg parameters: Int,
        dataOut: ByteArray? = null,
        timeoutMillis: Int = 10_000,
    ): PtpResponse = transactions.withLock {
        withContext(Dispatchers.IO) {
            try {
                command.soTimeout = timeoutMillis
                exchange(operation, parameters, dataOut)
            } catch (error: IOException) {
                close()
                throw error
            }
        }
    }

    private fun exchange(operation: Int, parameters: IntArray, dataOut: ByteArray?): PtpResponse {
        val id = ++transactionId
        output.writePacket(
            PtpIpPacket(PacketType.OPERATION_REQUEST, littleEndian(10 + 4 * parameters.size) {
                putInt(if (dataOut == null) 1 else 2)
                putShort(operation.toShort())
                putInt(id)
                parameters.forEach(::putInt)
            }),
        )
        if (dataOut != null) {
            output.writePacket(PtpIpPacket(PacketType.START_DATA, littleEndian(12) {
                putInt(id)
                putLong(dataOut.size.toLong())
            }))
            output.writePacket(PtpIpPacket(PacketType.END_DATA, littleEndian(4 + dataOut.size) {
                putInt(id)
                put(dataOut)
            }))
        }

        var data: ByteArray? = null
        var received = 0
        while (true) {
            val packet = input.readPacket()
            val body = packet.reader()
            when (packet.type) {
                PacketType.START_DATA -> {
                    checkProtocol(body.remaining() == 12 && body.getInt() == id && data == null)
                    val size = body.getLong()
                    checkProtocol(size in 0..MAX_PACKET_BYTES)
                    data = ByteArray(size.toInt())
                }

                PacketType.DATA, PacketType.END_DATA -> {
                    checkProtocol(body.remaining() >= 4 && body.getInt() == id)
                    val target = data ?: throw IOException("Data before start packet")
                    checkProtocol(body.remaining() <= target.size - received)
                    val count = body.remaining()
                    body.get(target, received, count)
                    received += count
                }

                PacketType.OPERATION_RESPONSE -> {
                    checkProtocol(body.remaining() >= 6)
                    val code = body.uint16()
                    checkProtocol(body.getInt() == id && received == (data?.size ?: 0))
                    return PtpResponse(code, List(body.remaining() / 4) { body.getInt() }, data)
                }

                else -> throw IOException("Unexpected packet type ${packet.type}")
            }
        }
    }

    private suspend fun readEvents() {
        try {
            val events = DataInputStream(event.getInputStream().buffered())
            while (true) {
                val packet = events.readPacket()
                when (packet.type) {
                    PacketType.PROBE_REQUEST ->
                        event.getOutputStream().writePacket(PtpIpPacket(PacketType.PROBE_RESPONSE))

                    PacketType.EVENT -> {
                        val body = packet.reader()
                        checkProtocol(body.remaining() >= 6)
                        val code = body.uint16()
                        body.getInt()
                        eventFlow.emit(PtpEvent(code, List(body.remaining() / 4) { body.getInt() }))
                    }
                }
            }
        } catch (_: IOException) {
        } finally {
            close()
        }
    }

    override fun close() {
        closed.complete(Unit)
        command.closeQuietly()
        event.closeQuietly()
    }

    companion object {
        /** [clientId] identifies this app to the camera and must be 16 bytes. */
        suspend fun open(
            clientId: ByteArray,
            clientName: String,
            scope: CoroutineScope,
            openSocket: () -> Socket,
        ): PtpIpConnection = withContext(Dispatchers.IO) {
            require(clientId.size == 16 && clientName.length in 1..39)
            val opened = mutableListOf<Socket>()
            try {
                val command = openSocket().also(opened::add).apply { configure() }
                command.getOutputStream().writePacket(
                    PtpIpPacket(PacketType.INIT_COMMAND_REQUEST, littleEndian(16 + 2 * clientName.length + 2 + 4) {
                        put(clientId)
                        clientName.forEach(::putChar)
                        putChar('\u0000')
                        putInt(PROTOCOL_VERSION)
                    }),
                )
                val ack = DataInputStream(command.getInputStream()).readPacket()
                if (ack.type != PacketType.INIT_COMMAND_ACK) throw IOException("Camera refused the connection")
                val connectionNumber = ack.reader().also { checkProtocol(it.remaining() >= 4) }.getInt()

                val event = openSocket().also(opened::add).apply { configure() }
                event.getOutputStream().writePacket(
                    PtpIpPacket(PacketType.INIT_EVENT_REQUEST, littleEndian(4) { putInt(connectionNumber) }),
                )
                val eventAck = DataInputStream(event.getInputStream()).readPacket()
                if (eventAck.type != PacketType.INIT_EVENT_ACK) throw IOException("Camera refused the event channel")
                event.soTimeout = 0
                PtpIpConnection(command, event, scope)
            } catch (error: Throwable) {
                opened.forEach { it.closeQuietly() }
                throw error
            }
        }

        private fun Socket.configure() {
            tcpNoDelay = true
            soTimeout = 15_000
        }

        private const val PROTOCOL_VERSION = 0x00010000
    }
}

internal fun checkProtocol(valid: Boolean) {
    if (!valid) throw IOException("Malformed camera reply")
}

private fun Socket.closeQuietly() {
    try {
        close()
    } catch (_: IOException) {
    }
}
