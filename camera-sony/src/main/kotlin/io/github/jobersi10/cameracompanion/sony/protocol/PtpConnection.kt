package io.github.jobersi10.cameracompanion.sony.protocol

import java.io.Closeable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.SharedFlow

/** The same conversation, over Wi-Fi or over a cable. */
internal interface PtpConnection : Closeable {
    val events: SharedFlow<PtpEvent>
    val closed: CompletableDeferred<Unit>

    /** Runs one transaction. Any error in it closes the connection, because nobody could tell where the next reply begins. */
    suspend fun transact(operation: Int, vararg parameters: Int, dataOut: ByteArray? = null, timeoutMillis: Int = 10_000): PtpResponse
}
