package app.jobersi10.cameracompanion.sony

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.hardware.usb.UsbRequest
import android.mtp.MtpConstants
import android.mtp.MtpDevice
import android.os.ParcelFileDescriptor
import androidx.core.content.ContextCompat
import app.jobersi10.cameracompanion.core.CameraDevice
import app.jobersi10.cameracompanion.core.CameraDiscovery
import app.jobersi10.cameracompanion.core.CameraException
import app.jobersi10.cameracompanion.core.CameraFailure
import app.jobersi10.cameracompanion.core.CameraFile
import app.jobersi10.cameracompanion.core.CameraLibrary
import app.jobersi10.cameracompanion.core.CameraShot
import app.jobersi10.cameracompanion.core.MediaKind
import app.jobersi10.cameracompanion.core.isRawName
import app.jobersi10.cameracompanion.sony.protocol.UsbPipes
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.TimeoutException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

private const val USB_PREFIX = "usb:"

/** Whether this camera is at a cable. */
val CameraDevice.isUsb get() = id.startsWith(USB_PREFIX)

private val UsbDevice.cameraInterface: UsbInterface?
    get() = (0 until interfaceCount).map(::getInterface).firstOrNull { it.interfaceClass == UsbConstants.USB_CLASS_STILL_IMAGE }

/** By its kind and not by its number, which would say whose it is. */
private val UsbDevice.cameraId get() = "$USB_PREFIX$vendorId:$productId"

private val Context.usb get() = getSystemService(UsbManager::class.java)

/** Cameras that are plugged into the phone. Any brand counts, because copying photos works the same with all of them. */
class UsbCameraDiscovery(private val context: Context) : CameraDiscovery {
    override fun discover(): Flow<List<CameraDevice>> = callbackFlow {
        fun tell() {
            trySend(context.usb?.deviceList?.values.orEmpty().filter { it.cameraInterface != null }.map { CameraDevice(it.cameraId, it.productName ?: "USB camera", isPaired = true) })
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = tell()
        }
        val filter = IntentFilter(UsbManager.ACTION_USB_DEVICE_ATTACHED).apply { addAction(UsbManager.ACTION_USB_DEVICE_DETACHED) }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        tell()
        awaitClose { context.unregisterReceiver(receiver) }
    }
}

/** A camera at the cable that may be used. [unplugged] completes when somebody pulls it out. */
internal class UsbCamera private constructor(private val context: Context, val device: UsbDevice, private val connection: UsbDeviceConnection) {
    val unplugged = CompletableDeferred<Unit>()
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (context.usb?.deviceList?.values.orEmpty().none { it.deviceName == device.deviceName }) unplugged.complete(Unit)
        }
    }

    init {
        ContextCompat.registerReceiver(context, receiver, IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED), ContextCompat.RECEIVER_EXPORTED)
    }

    fun pipes(): UsbPipes {
        val camera = device.cameraInterface ?: throw IOException("Not a camera")
        if (!connection.claimInterface(camera, true)) throw IOException("Another app uses the camera")
        val all = (0 until camera.endpointCount).map(camera::getEndpoint)
        fun find(type: Int, direction: Int) = all.firstOrNull { it.type == type && it.direction == direction } ?: throw IOException("The camera lacks a pipe")
        return Pipes(
            connection, camera, find(UsbConstants.USB_ENDPOINT_XFER_BULK, UsbConstants.USB_DIR_OUT), find(UsbConstants.USB_ENDPOINT_XFER_BULK, UsbConstants.USB_DIR_IN),
            find(UsbConstants.USB_ENDPOINT_XFER_INT, UsbConstants.USB_DIR_IN),
        )
    }

    /** Android's own way of copying files, for cameras that offer nothing else over the cable. */
    fun library(): UsbLibrary? = MtpDevice(device).let { if (it.open(connection)) UsbLibrary(it) else null }

    fun close() {
        context.unregisterReceiver(receiver)
        connection.close()
    }

    private class Pipes(private val connection: UsbDeviceConnection, private val camera: UsbInterface, private val output: UsbEndpoint, private val input: UsbEndpoint, event: UsbEndpoint) : UsbPipes {
        override val packetSize = output.maxPacketSize
        private val waiting = UsbRequest().apply { initialize(connection, event) }
        private var isWaiting = false
        private var eventBuffer = ByteBuffer.allocate(event.maxPacketSize.coerceAtLeast(64))

        override fun send(bytes: ByteArray, offset: Int, length: Int, timeoutMillis: Int) = connection.bulkTransfer(output, bytes, offset, length, timeoutMillis)
        override fun receive(buffer: ByteArray, timeoutMillis: Int) = connection.bulkTransfer(input, buffer, buffer.size, timeoutMillis)

        /** One request stays open until something comes, because a new one each time could lose what arrives in between. */
        override fun receiveEvent(buffer: ByteArray, timeoutMillis: Int): Int {
            if (!isWaiting) {
                eventBuffer.clear()
                if (!waiting.queue(eventBuffer)) {
                    Thread.sleep(timeoutMillis.toLong())
                    return -1
                }
                isWaiting = true
            }
            try {
                connection.requestWait(timeoutMillis.toLong()) ?: return -1
            } catch (_: TimeoutException) {
                return -1
            }
            isWaiting = false
            val count = eventBuffer.position().coerceAtMost(buffer.size)
            eventBuffer.flip()
            eventBuffer.get(buffer, 0, count)
            return count
        }

        override fun close() {
            waiting.cancel()
            waiting.close()
            connection.releaseInterface(camera)
        }
    }

    companion object {
        private const val ACTION_ALLOWED = "app.jobersi10.cameracompanion.USB_ALLOWED"

        suspend fun open(context: Context, id: String): UsbCamera {
            val manager = context.usb ?: throw CameraException(CameraFailure.Unsupported, "No USB")
            val device = manager.deviceList.values.firstOrNull { it.cameraInterface != null && it.cameraId == id } ?: throw CameraException(CameraFailure.CameraNotFound, "Not plugged in")
            if (!manager.hasPermission(device) && !ask(context, manager, device)) throw CameraException(CameraFailure.MissingPermission, "USB was not allowed")
            val connection = manager.openDevice(device) ?: throw IOException("The camera cannot be opened")
            return UsbCamera(context, device, connection)
        }

        @SuppressLint("MutableImplicitPendingIntent")
        private suspend fun ask(context: Context, manager: UsbManager, device: UsbDevice): Boolean {
            val answer = CompletableDeferred<Boolean>()
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    answer.complete(manager.hasPermission(device))
                }
            }
            ContextCompat.registerReceiver(context, receiver, IntentFilter(ACTION_ALLOWED), ContextCompat.RECEIVER_NOT_EXPORTED)
            try {
                // Android writes its answer into it, but it is asked again above, so nobody can fake one.
                manager.requestPermission(device, PendingIntent.getBroadcast(context, 0, Intent(ACTION_ALLOWED).setPackage(context.packageName), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                return answer.await()
            } finally {
                context.unregisterReceiver(receiver)
            }
        }
    }
}

/** Photos and videos of any camera that shows itself as a store of files. Nothing on it is changed. */
internal class UsbLibrary(private val device: MtpDevice) : CameraLibrary {
    val model: String? = device.deviceInfo?.model
    private val canContinue = device.deviceInfo?.operationsSupported?.contains(MtpConstants.OPERATION_GET_PARTIAL_OBJECT_64) == true

    fun close() = device.close()

    override fun shots(): Flow<List<CameraShot>> = flow {
        val found = mutableListOf<CameraShot>()
        var files = mutableListOf<Pair<CameraFile, Long>>()
        // Newer files have higher numbers with all cameras known so far. The list is put in order again at the end.
        val handles = device.storageIds?.flatMap { storage -> device.getObjectHandles(storage, 0, 0)?.toList().orEmpty() } ?: throw IOException("The card cannot be read")
        for ((index, handle) in handles.sortedDescending().withIndex()) {
            val info = device.getObjectInfo(handle) ?: continue
            val kind = kindOf(info.name.orEmpty()) ?: continue
            files += CameraFile(handle.toLong() and 0xffffffffL, info.name, kind, info.compressedSizeLong) to info.dateCreated
            if (index % 100 == 99) emit(shotsOf(files))
        }
        found += shotsOf(files)
        emit(found)
    }.flowOn(Dispatchers.IO)

    override suspend fun thumbnail(file: CameraFile, isLarge: Boolean): ByteArray? = withContext(Dispatchers.IO) {
        // A whole JPEG is quicker over a cable than a preview over Wi-Fi.
        if (isLarge && file.kind == MediaKind.Jpeg && file.size in 1..MOST_PREVIEW) device.getObject(file.id.toInt(), file.size.toInt()) else device.getThumbnail(file.id.toInt())
    }

    override suspend fun download(file: CameraFile, offset: Long, write: suspend (ByteArray) -> Unit) = withContext(Dispatchers.IO) {
        if (canContinue) {
            var position = offset
            val buffer = ByteArray(CHUNK)
            while (position < file.size) {
                val count = device.getPartialObject64(file.id.toInt(), position, minOf(CHUNK.toLong(), file.size - position), buffer).toInt()
                if (count <= 0) throw IOException("The camera stopped sending")
                write(buffer.copyOf(count))
                position += count
            }
            return@withContext
        }
        // Others only send a file as a whole, so what is known already is skipped.
        val (reader, writer) = ParcelFileDescriptor.createPipe().let { it[0] to it[1] }
        val copying = Thread { writer.use { device.importFile(file.id.toInt(), it) } }.apply { start() }
        try {
            ParcelFileDescriptor.AutoCloseInputStream(reader).use { input ->
                var skipped = 0L
                val buffer = ByteArray(CHUNK)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    val skip = minOf(offset - skipped, count.toLong()).toInt()
                    skipped += skip
                    if (skip < count) write(buffer.copyOfRange(skip, count))
                }
            }
        } finally {
            copying.join()
        }
    }

    private companion object {
        const val CHUNK = 1024 * 1024
        const val MOST_PREVIEW = 40_000_000L
    }
}

internal fun kindOf(name: String): MediaKind? = when (name.substringAfterLast('.', "").uppercase()) {
    "JPG", "JPEG" -> MediaKind.Jpeg
    "HIF", "HEIF", "HEIC" -> MediaKind.Heif
    "MP4", "MOV" -> MediaKind.Video
    // At a cable, it can be a camera of any brand.
    else -> if (isRawName(name)) MediaKind.Raw else null
}

/** RAW and JPEG of one press of the shutter have the same name and time. Newest first. */
internal fun shotsOf(files: List<Pair<CameraFile, Long>>): List<CameraShot> = files.groupBy { (file, taken) -> file.name.substringBeforeLast('.') to taken / 10_000 }.values
    .map { group -> CameraShot(group.minOf { it.first.id }, group.maxOf { it.second }, group.map { it.first }.sortedBy { it.kind.ordinal }) }.sortedWith(compareByDescending(CameraShot::takenAtMillis).thenByDescending { it.id })
