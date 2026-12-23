package io.github.jobersi10.cameracompanion

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Base64
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.jobersi10.cameracompanion.blackmagic.BlackmagicClient
import io.github.jobersi10.cameracompanion.blackmagic.BlackmagicDiscovery
import io.github.jobersi10.cameracompanion.blackmagic.isBlackmagic
import io.github.jobersi10.cameracompanion.core.CameraClient
import io.github.jobersi10.cameracompanion.core.CameraDevice
import io.github.jobersi10.cameracompanion.core.CameraDiscovery
import io.github.jobersi10.cameracompanion.core.CameraSetup
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.core.Gimbal
import io.github.jobersi10.cameracompanion.core.MediaKind
import io.github.jobersi10.cameracompanion.core.OpenHand
import io.github.jobersi10.cameracompanion.core.takes.CardClip
import io.github.jobersi10.cameracompanion.core.takes.TakeLogger
import io.github.jobersi10.cameracompanion.core.takes.matchClips
import io.github.jobersi10.cameracompanion.edit.EditStore
import io.github.jobersi10.cameracompanion.edit.MaskFinder
import io.github.jobersi10.cameracompanion.edit.PartFinder
import io.github.jobersi10.cameracompanion.gestures.HandFinder
import io.github.jobersi10.cameracompanion.gimbal.DjiGimbal
import io.github.jobersi10.cameracompanion.gopro.GoProClient
import io.github.jobersi10.cameracompanion.gopro.GoProDiscovery
import io.github.jobersi10.cameracompanion.gopro.isGoPro
import io.github.jobersi10.cameracompanion.media.PhotoDecoder
import io.github.jobersi10.cameracompanion.sony.SonyCameraClient
import io.github.jobersi10.cameracompanion.sony.SonyCameraDiscovery
import io.github.jobersi10.cameracompanion.sony.SonyCameraSetup
import io.github.jobersi10.cameracompanion.sony.SonyLocationLink
import io.github.jobersi10.cameracompanion.tracking.SubjectFinder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Context.dataStore by preferencesDataStore("cameras")

/** Reads entries of the form "id|name". The last used camera comes first, also if it was connected before entries were kept. */
internal fun knownCameras(entries: Set<String>, lastId: String?, lastName: String?): List<CameraDevice> {
    val others = entries.map { CameraDevice(it.substringBefore('|'), it.substringAfter('|'), isPaired = true) }
        .filter { it.id != lastId }.sortedBy { it.name }
    return listOfNotNull(lastId?.let { CameraDevice(it, lastName ?: it, isPaired = true) }) + others
}

/** Where the picture lies that the user picked for this camera. */
fun ownPicture(context: Context, camera: CameraDevice) = File(context.filesDir, "camera-${camera.id.filter(Char::isLetterOrDigit)}.png")

/** Owns the camera connection for the whole process, so it outlives any screen. */
class CameraRepository(
    private val context: Context,
    testClient: CameraClient? = null,
    testGimbal: Gimbal? = null,
    testSetup: CameraSetup? = null,
    private val testHands: ((Bitmap) -> List<OpenHand>?)? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val preferences = AppPreferences(context.dataStore)
    val client: CameraClient = testClient ?: run {
        val sony = SonyCameraClient(
            context, scope, clientName = "Camera Companion", clientId = ::clientId,
            shouldSetClock = { preferences.isClockSyncOn.first() },
        )
        val goPro = GoProClient(context, scope, shouldSetClock = { preferences.isClockSyncOn.first() })
        val blackmagic = BlackmagicClient(context, scope)
        AnyCameraClient(scope, sony) {
            when {
                it.isGoPro -> goPro
                it.isBlackmagic -> blackmagic
                else -> sony
            }
        }
    }
    val setup: CameraSetup = testSetup ?: SonyCameraSetup(context)
    val luts = LutStore(context)
    val edits = EditStore(context)

    /** Notes every recording of the connected camera. */
    val takes = TakeLogger(scope, TakeStore(context), SystemClock::elapsedRealtime, System::currentTimeMillis)
    fun createPartFinder(): PartFinder = MaskFinder(context)
    val overlay = OverlayStore(context)
    val recorder = LiveRecorder(context)
    val photos = PhotoStore(context)
    val importer = Importer(scope, photos, preferences.importSize) { bytes ->
        PhotoDecoder.decode(bytes, PREVIEW_SIZE)?.let { bitmap ->
            withContext(Dispatchers.Default) {
                ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
            }
        }
    }
    /** Finds open hands in a picture. Made only when it is wanted, because it takes some memory. */
    fun createHandFinder(): (Bitmap) -> List<OpenHand>? = testHands ?: HandFinder(context).let { finder -> { picture -> finder.find(picture) } }
    fun createSubjectFinder() = SubjectFinder(context)
    val gimbal: Gimbal = testGimbal ?: DjiGimbal(context, scope)
    val gpsLink = SonyLocationLink(context)
    private val autoImporter = AutoImporter(client, preferences.isAutoImportOn, preferences.importChoice, preferences.importSize) {
        importer.add(client, it)
    }

    private val isMatching = MutableStateFlow(false)

    /** True while the card is in use, when live view has to wait. */
    val isCardBusy: Flow<Boolean> =
        combine(importer.state, autoImporter.isReading, isMatching) { state, isReading, isMatching -> state.isRunning || isReading || isMatching }

    val discovery: CameraDiscovery = object : CameraDiscovery {
        private val brands = listOf(SonyCameraDiscovery(context), GoProDiscovery(context), BlackmagicDiscovery(context))
        override fun discover() = combine(brands.map { it.discover() }) { lists -> lists.flatMap { it } }
    }

    val lastCamera: Flow<CameraDevice?> = context.dataStore.data.map { stored ->
        val id = stored[LAST_ID] ?: return@map null
        CameraDevice(id, stored[LAST_NAME] ?: id, isPaired = true)
    }

    /** Every camera that was connected once, the last used one first. */
    val knownCameras: Flow<List<CameraDevice>> = context.dataStore.data.map { stored ->
        knownCameras(stored[KNOWN].orEmpty(), stored[LAST_ID], stored[LAST_NAME])
    }

    /** The model of every camera that said so, by its ID. */
    val models: Flow<Map<String, String>> = context.dataStore.data.map { stored ->
        stored[MODELS].orEmpty().associate { it.substringBefore('|') to it.substringAfter('|') }
    }

    init {
        scope.launch { autoImporter.run() }
        scope.launch { takes.run(client.state, client.status) }
        scope.launch { TransferNotifier(context).run(importer.state) }
        scope.launch {
            client.state.filterIsInstance<ConnectionState.Connected>().collect { connected ->
                context.dataStore.edit {
                    it[LAST_ID] = connected.device.id
                    it[LAST_NAME] = connected.device.name
                    val others = it[KNOWN].orEmpty().filterNot { entry -> entry.substringBefore('|') == connected.device.id }
                    connected.capabilities.model?.let { model ->
                        val rest = it[MODELS].orEmpty().filterNot { entry -> entry.substringBefore('|') == connected.device.id }
                        it[MODELS] = rest.toSet() + "${connected.device.id}|$model"
                    }
                    it[KNOWN] = others.toSet() + "${connected.device.id}|${connected.device.name}"
                }
            }
        }
    }

    /** Turning it off for the last camera also ends the service, which watches the same setting. */
    fun setLocationTagging(camera: CameraDevice, isOn: Boolean) {
        scope.launch {
            preferences.setLocation(camera.id, isOn)
            if (isOn) GpsTaggingService.start(context)
        }
    }

    /**
     * An update of the app, a restart of the phone or Android itself may have ended the service. Android
     * lets it use the location again only once the app is on screen.
     */
    suspend fun resumeLocationTagging() {
        lastCamera.first()?.takeUnless { it.isGoPro || it.isBlackmagic }?.let { preferences.adoptOldLocationSwitch(it.id) }
        val isWanted = preferences.locationCameras.first().isNotEmpty()
        if (isWanted && GpsTaggingService.states.value.isEmpty() && GpsTaggingService.hasPermissions(context)) {
            GpsTaggingService.start(context)
        }
    }

    /** Looks on the card for the videos of takes that have none yet. Returns how many were found, or null if the card cannot be read. */
    suspend fun matchTakes(): Int? {
        val camera = (client.state.value as? ConnectionState.Connected)?.takeIf { it.capabilities.canImport }?.device ?: return null
        isMatching.value = true
        val shots = try {
            client.shots().last()
        } catch (_: IOException) {
            return null
        } catch (_: NoSuchElementException) {
            return null
        } finally {
            isMatching.value = false
        }
        val known = takes.sessions.value.mapNotNullTo(HashSet()) { it.clip }
        val clips = shots.flatMap { shot -> shot.files.filter { it.kind == MediaKind.Video && it.name !in known }.map { CardClip(it.name, shot.takenAtMillis, it.clip) } }
            .sortedByDescending { it.takenAtMillis }
        val open = takes.sessions.value.filter { !it.isRunning && it.clip == null && it.cameraId == camera.id }
        // Cameras note their own local time.
        val found = matchClips(open, clips) { it + ZoneId.systemDefault().rules.getOffset(Instant.ofEpochMilli(it)).totalSeconds * 1000L }
        found.forEach { (id, clip) -> takes.change(id) { it.copy(clip = clip.name, details = clip.details) } }
        return found.size
    }

    fun connect(device: CameraDevice) {
        client.connect(device)
        ContextCompat.startForegroundService(context, Intent(context, ConnectionService::class.java))
    }

    /** Removes everything that this app keeps about a camera. Android itself stays paired until told otherwise in its settings. */
    fun forget(camera: CameraDevice) {
        if (client.state.value.deviceId == camera.id) disconnect()
        scope.launch {
            preferences.setLocation(camera.id, false)
            context.dataStore.edit {
                fun others(entries: Set<String>?) = entries.orEmpty().filterNot { entry -> entry.substringBefore('|') == camera.id }.toSet()
                it[KNOWN] = others(it[KNOWN])
                it[MODELS] = others(it[MODELS])
                if (it[LAST_ID] == camera.id) {
                    // The next one takes its place, so that the page does not look as if nothing was ever connected.
                    val next = it[KNOWN].orEmpty().firstOrNull()
                    if (next == null) {
                        it.remove(LAST_ID)
                        if (it.contains(LAST_NAME)) it.remove(LAST_NAME)
                    } else {
                        it[LAST_ID] = next.substringBefore('|')
                        it[LAST_NAME] = next.substringAfter('|')
                    }
                }
            }
            withContext(Dispatchers.IO) { ownPicture(context, camera).delete() }
        }
    }

    private val ConnectionState.deviceId
        get() = when (this) {
            ConnectionState.Disconnected -> null
            is ConnectionState.Connecting -> device.id
            is ConnectionState.Connected -> device.id
            is ConnectionState.Reconnecting -> device.id
            is ConnectionState.Failed -> device.id
        }

    fun disconnect() {
        importer.cancel()
        client.disconnect()
    }

    /** A random identity for this installation, which cameras use to tell remotes apart. */
    private suspend fun clientId(): ByteArray {
        val stored = context.dataStore.edit {
            if (it[CLIENT_ID] == null) {
                val fresh = ByteArray(16).also(SecureRandom()::nextBytes)
                it[CLIENT_ID] = Base64.encodeToString(fresh, Base64.NO_WRAP)
            }
        }
        return Base64.decode(stored[CLIENT_ID], Base64.NO_WRAP)
    }

    private companion object {
        /** Larger than any preview a camera sends. */
        const val PREVIEW_SIZE = 4096
        val KNOWN = stringSetPreferencesKey("known_cameras")
        val MODELS = stringSetPreferencesKey("camera_models")
        val LAST_ID = stringPreferencesKey("last_id")
        val LAST_NAME = stringPreferencesKey("last_name")
        val CLIENT_ID = stringPreferencesKey("client_id")
    }
}
