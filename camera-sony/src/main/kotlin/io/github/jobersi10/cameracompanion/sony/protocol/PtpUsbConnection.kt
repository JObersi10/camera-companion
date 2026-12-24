package io.github.jobersi10.cameracompanion.sony.protocol

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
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

/** The three pipes of a camera at a cable. All return how many bytes went through, or a negative number after an error or when time was up. */
internal interface UsbPipes {
    /** The size of one packet. A message that fills its last one is followed by an empty one. */
    val packetSize: Int
    fun send(bytes: ByteArray, offset: Int, length: Int, timeoutMillis: Int): Int
    fun receive(buffer: ByteArray, timeoutMillis: Int): Int
    fun receiveEvent(buffer: ByteArray, timeoutMillis: Int): Int
    fun close()
}

/**
 * PTP over USB, as the standard describes it: every message is a container with its length, kind, code and the number of its
 * transaction in front. All in little endian.
 */
internal class PtpUsbConnection(private val pipes: UsbPipes, scope: CoroutineScope) : PtpConnection {
    private val eventFlow = MutableSharedFlow<PtpEvent>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val events = eventFlow.asSharedFlow()
    override val closed = CompletableDeferred<Unit>()
    private val transactions = Mutex()
    private var transactionId = 0
    private val chunk = ByteArray(CHUNK)

    init {
        scope.launch(Dispatchers.IO) {
            val buffer = ByteArray(1024)
            while (!closed.isCompleted) {
                // Silence is normal here, and Android does not tell it from a cable that was pulled out. The next transaction will.
                val count = pipes.receiveEvent(buffer, EVENT_MILLIS)
                if (count < HEADER) continue
                val body = ByteBuffer.wrap(buffer, 0, count).order(ByteOrder.LITTLE_ENDIAN)
                val length = body.getInt()
                if (body.getShort().toInt() != EVENT || length > count) continue
                val code = body.uint16()
                body.getInt()
                eventFlow.emit(PtpEvent(code, List((length - HEADER) / 4) { body.getInt() }))
            }
        }
    }

    override suspend fun transact(operation: Int, vararg parameters: Int, dataOut: ByteArray?, timeoutMillis: Int): PtpResponse = transactions.withLock {
        withContext(Dispatchers.IO) {
            if (closed.isCompleted) throw IOException("The cable connection is closed")
            try {
                exchange(operation, parameters, dataOut, timeoutMillis)
            } catch (error: IOException) {
                close()
                throw error
            }
        }
    }

    private fun exchange(operation: Int, parameters: IntArray, dataOut: ByteArray?, timeoutMillis: Int): PtpResponse {
        // Before there is a session, transactions have no number.
        val id = if (operation == Operation.GET_DEVICE_INFO || operation == Operation.OPEN_SESSION) 0 else ++transactionId
        send(container(COMMAND, operation, id, littleEndian(4 * parameters.size) { parameters.forEach(::putInt) }), timeoutMillis)
        if (dataOut != null) send(container(DATA, operation, id, dataOut), timeoutMillis)
        var data: ByteArray? = null
        while (true) {
            val reply = receive(timeoutMillis)
            if (reply.id != id) throw IOException("The camera answered something else")
            if (reply.kind == RESPONSE) return PtpResponse(reply.code, List(reply.body.size / 4) { ByteBuffer.wrap(reply.body).order(ByteOrder.LITTLE_ENDIAN).getInt(it * 4) }, data)
            checkProtocol(reply.kind == DATA && data == null)
            data = reply.body
        }
    }

    private fun container(kind: Int, code: Int, id: Int, body: ByteArray) = littleEndian(HEADER + body.size) {
        putInt(HEADER + body.size)
        putShort(kind.toShort())
        putShort(code.toShort())
        putInt(id)
        put(body)
    }

    private fun send(bytes: ByteArray, timeoutMillis: Int) {
        var sent = 0
        while (sent < bytes.size) {
            val count = pipes.send(bytes, sent, minOf(CHUNK, bytes.size - sent), timeoutMillis)
            if (count <= 0) throw IOException("The camera does not listen")
            sent += count
        }
        if (bytes.size % pipes.packetSize == 0) pipes.send(ByteArray(0), 0, 0, timeoutMillis)
    }

    private class Container(val kind: Int, val code: Int, val id: Int, val body: ByteArray)

    /** What came with the message before, but belongs to the next one. */
    private var rest = ByteArray(0)

    private fun more(timeoutMillis: Int): ByteArray {
        if (rest.isNotEmpty()) return rest.also { rest = ByteArray(0) }
        var empty = 0
        while (true) {
            val count = pipes.receive(chunk, timeoutMillis)
            if (count < 0) throw IOException("The camera does not answer")
            if (count > 0) return chunk.copyOf(count)
            // One empty packet ends a full message. More of them mean that nothing comes any more.
            if (++empty > 3) throw IOException("The camera sends nothing")
        }
    }

    private fun receive(timeoutMillis: Int): Container {
        var first = more(timeoutMillis)
        while (first.size < HEADER) first += more(timeoutMillis)
        val head = ByteBuffer.wrap(first).order(ByteOrder.LITTLE_ENDIAN)
        val length = head.getInt()
        checkProtocol(length in HEADER..MAX_PACKET_BYTES.toInt())
        val kind = head.uint16()
        val code = head.uint16()
        val id = head.getInt()
        val body = ByteArray(length - HEADER)
        var got = 0
        var part = first.copyOfRange(HEADER, first.size)
        while (true) {
            val fits = minOf(part.size, body.size - got)
            part.copyInto(body, got, 0, fits)
            got += fits
            if (fits < part.size) rest = part.copyOfRange(fits, part.size)
            if (got == body.size) return Container(kind, code, id, body)
            part = more(timeoutMillis)
        }
    }

    override fun close() {
        if (closed.complete(Unit)) pipes.close()
    }

    private companion object {
        const val HEADER = 12
        const val COMMAND = 1
        const val DATA = 2
        const val RESPONSE = 3
        const val EVENT = 4
        const val EVENT_MILLIS = 500

        /** Older versions of Android move no more than this at once. */
        const val CHUNK = 16 * 1024
    }
}
