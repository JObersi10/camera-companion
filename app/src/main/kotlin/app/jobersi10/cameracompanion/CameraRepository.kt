package app.jobersi10.cameracompanion

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.BatteryManager
import android.os.Environment
import android.os.PowerManager
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.jobersi10.cameracompanion.blackmagic.BlackmagicClient
import app.jobersi10.cameracompanion.blackmagic.BlackmagicDiscovery
import app.jobersi10.cameracompanion.blackmagic.isBlackmagic
import app.jobersi10.cameracompanion.core.CameraClient
import app.jobersi10.cameracompanion.core.CameraDevice
import app.jobersi10.cameracompanion.core.CameraDiscovery
import app.jobersi10.cameracompanion.core.CameraFile
import app.jobersi10.cameracompanion.core.CameraSetup
import app.jobersi10.cameracompanion.core.CameraShot
import app.jobersi10.cameracompanion.core.ConnectionState
import app.jobersi10.cameracompanion.core.Gimbal
import app.jobersi10.cameracompanion.core.GimbalAngles
import app.jobersi10.cameracompanion.core.GimbalState
import app.jobersi10.cameracompanion.core.Hand
import app.jobersi10.cameracompanion.core.MediaKind
import app.jobersi10.cameracompanion.core.SetupResult
import app.jobersi10.cameracompanion.core.WifiBand
import app.jobersi10.cameracompanion.core.takes.CardClip
import app.jobersi10.cameracompanion.core.takes.TakeLogger
import app.jobersi10.cameracompanion.core.takes.matchClips
import app.jobersi10.cameracompanion.edit.EditStore
import app.jobersi10.cameracompanion.edit.MaskFinder
import app.jobersi10.cameracompanion.edit.PartFinder
import app.jobersi10.cameracompanion.gestures.BodyFinder
import app.jobersi10.cameracompanion.gestures.ThingFinder
import app.jobersi10.cameracompanion.gestures.CloseFaceFinder
import app.jobersi10.cameracompanion.gestures.HandFinder
import app.jobersi10.cameracompanion.gimbal.DjiGimbal
import app.jobersi10.cameracompanion.gopro.GoProClient
import app.jobersi10.cameracompanion.gopro.GoProDiscovery
import app.jobersi10.cameracompanion.gopro.isGoPro
import app.jobersi10.cameracompanion.media.PhotoDecoder
import app.jobersi10.cameracompanion.sony.SonyCameraClient
import app.jobersi10.cameracompanion.sony.SonyCameraDiscovery
import app.jobersi10.cameracompanion.sony.SonyCameraSetup
import app.jobersi10.cameracompanion.sony.SonyLocationLink
import app.jobersi10.cameracompanion.sony.UsbCameraDiscovery
import app.jobersi10.cameracompanion.sony.isUsb
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal val Context.dataStore by preferencesDataStore("cameras")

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
    private val testHands: ((Bitmap) -> List<Hand>?)? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val preferences = AppPreferences(context.dataStore)
    val client: CameraClient = testClient ?: run {
        val sony = SonyCameraClient(
            context, scope, clientName = "Camera Companion", clientId = ::clientId,
            shouldSetClock = { preferences.isClockSyncOn.first() }, prefersFastWifi = { preferences.isFastWifiPreferred.first() },
            isNeeded = ::areFilesComing,
        )
        val goPro = GoProClient(context, scope, shouldSetClock = { preferences.isClockSyncOn.first() }, isNeeded = ::areFilesComing)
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
    val updates = Updates(preferences, InstalledBuild(installedVersion(context), BuildConfig.COMMIT, BuildConfig.COMMIT_SECONDS, installedCertificate(context)))
    val edits = EditStore(context)

    /** Notes every recording of the connected camera. */
    val takes = TakeLogger(scope, TakeStore(context), SystemClock::elapsedRealtime, System::currentTimeMillis)
    fun createPartFinder(): PartFinder = MaskFinder(context)
    val overlay = OverlayStore(context)
    val recorder = LiveRecorder(context)
    val photos = PhotoStore(context, { preferences.verifiesImports.first() }) { preferences.galleryMode.first() }
    private val arrived = ConcurrentHashMap<Long, Uri>()
    val unfinished = UnfinishedImport(context)
    val importer = Importer(
        scope, { file, download -> arrived[file.id] = photos.save(file, download) }, preferences.importSize, { bytes, size -> PhotoDecoder.decode(bytes, size) },
        makePreview = { bytes ->
            PhotoDecoder.decode(bytes, PREVIEW_SIZE)?.let { bitmap ->
                withContext(Dispatchers.Default) {
                    ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
                }
            }
        },
        freeBytes = { Environment.getExternalStorageDirectory().usableSpace.takeIf { it > 0 } ?: Long.MAX_VALUE },
        onLeft = ::rememberLeft,
        finish = { file, all ->
            val photo = arrived.remove(file.id)
            if (photo != null && preferences.galleryMode.first() == GalleryMode.Jpeg && needsGalleryCopy(file, all) && !saveGalleryCopy(context, photo, file.name)) {
                Log.w("CameraRepository", "No copy for the gallery")
            }
        },
    )

    /** Moves imported files out of the phone's gallery. Ratings and edits stay with them. Returns how many could not be moved. */
    suspend fun hideFromGallery(files: List<SavedPhoto>): Int {
        val moved = photos.hide(files)
        preferences.moveRatings(moved)
        moved.forEach { (old, new) -> edits.move(old, new) }
        return files.size - moved.size
    }

    /** A connection that drops meanwhile is worth more patience. */
    private fun areFilesComing() = importer.state.value.isRunning

    /** What was chosen on the camera is not kept, because the camera offers it again by itself. */
    private suspend fun rememberLeft(files: List<CameraFile>) {
        val camera = client.state.value.deviceId ?: return
        if (!importer.state.value.isFromCamera) unfinished.set(camera, files)
    }

    /** The user does not want the rest of it. */
    fun cancelImport() {
        val camera = unfinished.state.value?.cameraId
        importer.cancel()
        if (camera != null) scope.launch { unfinished.set(camera, emptyList()) }
    }

    /** Goes on with what did not arrive the last time. */
    suspend fun continueImport() {
        val left = unfinished.state.value ?: return
        if ((client.state.value as? ConnectionState.Connected)?.device?.id != left.cameraId) return
        val onPhone = photos.photos.first().mapTo(HashSet()) { it.name to it.size }
        val files = left.files.filterNot { (it.name to it.size) in onPhone }
        if (files.isEmpty()) unfinished.set(left.cameraId, emptyList()) else importer.add(client, files)
    }

    /**
     * Changes the camera to 5 GHz first, which ends the connection, and imports as soon as it is back. What was chosen is kept as
     * unfinished, so nothing is lost if the camera does not return. It imports as well if the camera stays on 2.4 GHz.
     */
    suspend fun importOverFastWifi(files: List<CameraFile>): SetupResult {
        val device = (client.state.value as? ConnectionState.Connected)?.device ?: return SetupResult.Unreachable
        unfinished.set(device.id, files)
        val result = changeBand(device, WifiBand.Ghz5)
        if (result == SetupResult.Done) isOnFastForImport.value = true
        withTimeoutOrNull(CONNECT_TIMEOUT_MILLIS) { client.state.first { (it as? ConnectionState.Connected)?.device?.id == device.id } } ?: return result
        withTimeoutOrNull(CARD_TIMEOUT_MILLIS) { client.status.first { it.isCardReady == true } } ?: return result
        continueImport()
        return result
    }

    /** The app itself changed the camera to 5 GHz, for an import. */
    private val isOnFastForImport = MutableStateFlow(false)
    private val mutableAsksForOldBand = MutableStateFlow(false)

    /** The import is over, and the user may want the camera back on 2.4 GHz, which reaches further. */
    val asksForOldBand = mutableAsksForOldBand.asStateFlow()

    /** Waits for the end of each import. Only what was changed for it is offered to be changed back. */
    private suspend fun offerOldBand() = importer.state.map { it.isComplete && it.total > 0 }.distinctUntilChanged().collect { isComplete ->
        if (!isComplete || !isOnFastForImport.value) return@collect
        // Changing it ends the connection, which must not happen to a recording.
        if (preferences.returnsToOldBand.first() && !client.status.value.isRecording) scope.launch { returnToOldBand() } else mutableAsksForOldBand.value = true
    }

    fun stayOnFastBand() {
        isOnFastForImport.value = false
        mutableAsksForOldBand.value = false
    }

    suspend fun returnToOldBand(): SetupResult {
        stayOnFastBand()
        val device = (client.state.value as? ConnectionState.Connected)?.device ?: return SetupResult.Unreachable
        return changeBand(device, WifiBand.Ghz24)
    }

    /** Finds open hands in a picture. Made only when it is wanted, because it takes some memory. */
    fun createFeedback(scope: CoroutineScope, isSoundOn: () -> Boolean, isVibrationOn: () -> Boolean) = Feedback(context, scope, isSoundOn, isVibrationOn)
    fun createHandFinder(): (Bitmap) -> List<Hand>? = testHands ?: HandFinder(context).let { finder -> { picture -> finder.find(picture) } }
    /** Where this phone looks. */
    var phoneAim: Flow<GimbalAngles?> = phoneAim(context)
    fun createBodyFinder() = BodyFinder(context)
    fun createThingFinder() = ThingFinder(context)
    fun createCloseFaceFinder() = CloseFaceFinder(context)

    val phonePercent get() = context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 1..100 }

    /** Android slows everything down soon, so the app should do less before that. */
    val isHot get() = (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.let { it.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE } == true
    val gimbal: Gimbal = testGimbal ?: DjiGimbal(context, scope)
    val gpsLink = SonyLocationLink(context)
    private val autoImporter = AutoImporter(client, preferences.isAutoImportOn, preferences.importChoice, preferences.importSize) {
        importer.add(client, it)
    }

    private val chosenPhotos = ChosenPhotos(client, importer.state, { importer.add(client, it, isFromCamera = true) }, importer::cancel)

    private val isMatching = MutableStateFlow(false)

    /** Whether the page with the photos on the card is open. Following goes on in other menus, but a camera cannot show its card meanwhile. */
    val isCardOpen = MutableStateFlow(false)

    /** True while the card is in use, when live view has to wait. */
    val isCardBusy: Flow<Boolean> =
        combine(importer.state, autoImporter.isReading, isMatching, chosenPhotos.isTaking, isCardOpen) { state, isReading, isMatching, isTaking, isOpen -> state.isRunning || isReading || isMatching || isTaking || isOpen }

    val discovery: CameraDiscovery = object : CameraDiscovery {
        private val brands = listOf(UsbCameraDiscovery(context), SonyCameraDiscovery(context), GoProDiscovery(context), BlackmagicDiscovery(context))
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

    val background = BackgroundCameras(context, scope, this)

    val unseenLive = UnseenLive(context)
    val watch = WatchServer(context, scope, this)
    val automation = Automation(context, scope, this)

    /** Whether the app is on the screen, also as a small window. */
    val isVisible: StateFlow<Boolean> = (context.applicationContext as? CompanionApplication)?.isVisible ?: MutableStateFlow(true)

    /** Set while a time lapse or panorama goes on. */
    @Volatile
    var isSeriesRunning = false

    @Volatile
    var isShortcutRunning = false

    /** True while leaving the camera would interrupt something. */
    val isBusy get() = importer.state.value.isRunning || isMatching.value || client.status.value.isRecording || recorder.since.value != null || unseenLive.isOn.value || isSeriesRunning || isShortcutRunning || gimbal.state.value == GimbalState.Ready

    init {
        background.begin()
        watch.begin()
        automation.begin()
        scope.launch {
            unfinished.load()
            // Only what an earlier run of the app left behind.
            if (!importer.state.value.isRunning) photos.removeHalves().let { if (it > 0) Log.i("CameraRepository", "Removed $it halves of files") }
        }
        scope.launch { keepAwakeWhile(importer.state) }
        scope.launch { offerOldBand() }
        // A camera's Wi-Fi has no internet, so it waits until there is some.
        scope.launch { combine(isVisible, internet(context)) { visible, online -> visible && online }.distinctUntilChanged().collect { if (it) updates.lookIfDue() } }
        scope.launch { autoImporter.run() }
        scope.launch { chosenPhotos.run() }
        scope.launch { takes.run(client.state, client.status) }
        scope.launch { TransferNotifier(context).run(importer.state) }
        scope.launch {
            // One at a cable is only there while it is plugged in, so there is nothing to remember.
            client.state.filterIsInstance<ConnectionState.Connected>().filter { !it.device.isUsb }.collect { connected ->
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

    /** With the screen off, the phone would otherwise fall asleep in the middle of a file, and the camera would hang up. */
    private suspend fun keepAwakeWhile(imports: Flow<ImportState>) {
        val awake = context.getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CameraCompanion:Import")?.apply { setReferenceCounted(false) } ?: return
        var renewed = 0L
        imports.collect { state ->
            val now = SystemClock.elapsedRealtime()
            if (!state.isRunning) {
                if (awake.isHeld) awake.release()
                renewed = 0L
            } else if (renewed == 0L || now - renewed > AWAKE_MILLIS / 4) {
                // It runs out by itself, in case nothing arrives any more.
                awake.acquire(AWAKE_MILLIS)
                renewed = now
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
        lastCamera.first()?.takeUnless { it.isGoPro || it.isBlackmagic || it.isUsb }?.let { preferences.adoptOldLocationSwitch(it.id) }
        // Asleep until a camera is there. Looking anew also finds one that was switched on before.
        if (preferences.backgroundMode.first() == BackgroundMode.Dynamic) return background.refresh()
        val isWanted = preferences.locationCameras.first().isNotEmpty()
        if (isWanted && !preferences.isLocationPaused() && GpsTaggingService.states.value.isEmpty() && GpsTaggingService.hasPermissions(context)) {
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

    /**
     * Fetches what is new on the camera's card, and connects for it if necessary. Returns how many files were
     * found, or null if the camera could not be read.
     */
    suspend fun importNew(id: String): Int? {
        val camera = knownCameras.first().find { it.id == id } ?: return null
        val current = client.state.value
        val wasConnected = current is ConnectionState.Connected && current.device.id == id
        // Somebody is using another camera.
        if (!wasConnected && !current.isOver) return null
        if (!wasConnected) client.connect(camera)
        try {
            val connected = withTimeoutOrNull(CONNECT_TIMEOUT_MILLIS) {
                client.state.first { !it.isOver }
                // Over again means that it failed, or that somebody pressed Disconnect.
                client.state.first { it is ConnectionState.Connected || it.isOver }
            } as? ConnectionState.Connected
            if (connected?.capabilities?.canImport != true) return null
            withTimeoutOrNull(CARD_TIMEOUT_MILLIS) { client.status.first { it.isCardReady == true } } ?: return null
            isMatching.value = true
            val last = preferences.lastImported(id)
            var listed = emptyList<CameraShot>()
            try {
                // The list grows from new to old, so it can end as soon as it reaches what is known.
                client.shots().firstOrNull { shots ->
                    listed = shots
                    shots.isNotEmpty() && (last == null || shots.last().takenAtMillis <= last)
                }
            } catch (error: IOException) {
                Log.w("CameraRepository", "Card not read", error)
                return null
            } finally {
                isMatching.value = false
            }
            val choice = preferences.importChoice.first()
            val size = preferences.importSize.first()
            val onPhone = photos.photos.first()
            val shots = listed.since(last)
            val files = shots.sortedBy { it.takenAtMillis }.flatMap { size.filesOf(it, choice) }.filterNot { file ->
                onPhone.any { it.name == file.name && it.size == file.size || it.name == previewName(file.name) && size == ImportSize.Preview }
            }
            if (files.isNotEmpty()) {
                importer.add(client, files)
                importer.state.first { !it.isRunning }
                // Whatever is missing, also because it was stopped, has to be found again next time.
                if (!importer.state.value.isComplete) return files.size
            }
            shots.maxOfOrNull { it.takenAtMillis }?.let { preferences.setLastImported(id, it) }
            return files.size
        } finally {
            // The camera is free again, unless the user opened the app meanwhile.
            if (!wasConnected && (context.applicationContext as? CompanionApplication)?.isVisible?.value != true) client.disconnect()
        }
    }

    /** From a notification. Unknown cameras are ignored, because any app could ask. */
    suspend fun connectKnown(id: String) {
        val camera = knownCameras.first().find { it.id == id } ?: return
        if (client.state.value.isOver) connect(camera)
    }

    /** Somebody plugged a camera in and chose this app for it. */
    suspend fun connectCable() {
        val camera = UsbCameraDiscovery(context).discover().first().firstOrNull() ?: return
        val state = client.state.value
        // The cable is quicker than whatever is connected, unless that is busy.
        if (state.deviceId == camera.id && !state.isOver || isBusy) return
        connect(camera)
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

    private val mutableChangingBand = MutableStateFlow<WifiBand?>(null)

    /** The band that the camera is changed to right now, until it is connected again. */
    val changingBand = mutableChangingBand.asStateFlow()

    /** The camera has to start its Wi-Fi anew, so an open connection is closed first and opened again afterwards. */
    suspend fun changeBand(device: CameraDevice, band: WifiBand): SetupResult {
        mutableChangingBand.value = band
        try {
        val wasConnected = client.state.value is ConnectionState.Connected && lastCamera.first()?.id == device.id
        if (wasConnected) {
            disconnect()
            delay(WIFI_OFF_MILLIS)
        }
        val result = setup.setWifiBand(device.id, band)
        // Preferring 5 GHz would change it back before connecting. What was chosen last counts.
        if (result == SetupResult.Done && band == WifiBand.Ghz24) preferences.setFastWifiPreferred(false)
        if (wasConnected) {
            connect(device)
            // Until it is back, there is something to wait for.
            withTimeoutOrNull(CONNECT_TIMEOUT_MILLIS) { client.state.first { it is ConnectionState.Connected || it is ConnectionState.Failed } }
        }
        return result
        } finally {
            mutableChangingBand.value = null
        }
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
        const val WIFI_OFF_MILLIS = 2_500L
        const val CONNECT_TIMEOUT_MILLIS = 120_000L
        const val CARD_TIMEOUT_MILLIS = 15_000L
        const val AWAKE_MILLIS = 120_000L

        /** Larger than any preview a camera sends. */
        const val PREVIEW_SIZE = 4096
        val KNOWN = stringSetPreferencesKey("known_cameras")
        val MODELS = stringSetPreferencesKey("camera_models")
        val LAST_ID = stringPreferencesKey("last_id")
        val LAST_NAME = stringPreferencesKey("last_name")
        val CLIENT_ID = stringPreferencesKey("client_id")
    }
}
