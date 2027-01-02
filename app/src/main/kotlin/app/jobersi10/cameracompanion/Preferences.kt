package app.jobersi10.cameracompanion

import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import app.jobersi10.cameracompanion.core.CameraFile
import app.jobersi10.cameracompanion.core.CameraShot
import app.jobersi10.cameracompanion.core.Framing
import app.jobersi10.cameracompanion.core.GimbalDevice
import app.jobersi10.cameracompanion.core.MediaKind
import app.jobersi10.cameracompanion.core.Movement
import app.jobersi10.cameracompanion.core.Shortcut
import app.jobersi10.cameracompanion.core.StickFeel
import app.jobersi10.cameracompanion.ui.TrackingSpeed
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class FrameGuide(val label: String, val ratio: Float) {
    Square("1:1", 1f), Portrait("4:5", 4f / 5), Story("9:16", 9f / 16), Wide("16:9", 16f / 9), Cinema("2.35:1", 2.35f)
}

/** How the live picture is turned. [quarters] is null when the camera's own tilt decides. */
enum class PictureRotation(val quarters: Int?) { Auto(null), None(0), Right(1), Over(2), Left(3) }

/** What a finger on the shutter does. */
enum class ShutterMode { Click, Focus, Burst }

/** Whole files, or only the small JPEG that the camera makes for viewing. */
enum class ImportSize { Full, Preview }

/** What the phone's gallery shows of imported files. This app shows all of them in any case. */
enum class GalleryMode { Nothing, Jpeg, Originals }

val SQUEEZES = listOf(1f, 1.33f, 1.5f, 1.6f, 1.8f, 2f)

data class MonitorOptions(
    val grid: Boolean = false,
    val zebra: Boolean = false,
    val peaking: Boolean = false,
    val histogram: Boolean = false,
    val boxes: Boolean = true,
    val guide: FrameGuide? = null,
    val rotation: PictureRotation = PictureRotation.Auto,
    /** Set by the user if automatic rotation shows upright shots the wrong way round. */
    val isRotationFlipped: Boolean = false,
    val falseColor: Boolean = false,
    val waveform: Boolean = false,
    val mirror: Boolean = false,
    val flip: Boolean = false,
    /** How much an anamorphic lens squeezes the width. */
    val squeeze: Float = 1f,
    /** File name of the LUT shown on the live view. The recording is not changed. */
    val lut: String? = null,
    val vectorscope: Boolean = false,
    /** How much of the overlay picture shows, from 0 to 1. */
    val overlay: Float = 0f,
    /** Shows the overlay picture instead of everything green. */
    val greenScreen: Boolean = false,
    /** Shows only the outlines of the overlay picture. */
    val overlayEdges: Boolean = false,
    /** Every photo becomes the overlay for the next one. */
    val overlayFollows: Boolean = false,
    /** Draws fewer pictures, which keeps the phone cooler. Following a subject always uses all of them. */
    val isSaving: Boolean = false,
    /** The picture ends where the controls begin. Otherwise it is as large as possible, and they may lie over it. */
    val isFitted: Boolean = false,
)

/** What the volume buttons do while the live view is open. */
enum class VolumeKeys { Shutter, Follow, Volume }

/** What happens to the live view when the app is left while it shows one. */
enum class LeaveMode {
    Stop,

    /** A small window over other apps. */
    Window,

    /** Without a picture, but only while a gimbal follows somebody or the phone records. */
    KeepGoing,
}

enum class ImportChoice {
    All, Photos, Raw;

    /** Never leaves a shot out entirely: if the wanted type is missing, everything is taken. */
    fun filesOf(shot: CameraShot): List<CameraFile> = when (this) {
        All -> shot.files
        Photos -> shot.files.filter { it.kind != MediaKind.Raw }.ifEmpty { shot.files }
        Raw -> shot.files.filter { it.kind == MediaKind.Raw }.ifEmpty { shot.files }
    }
}

enum class Theme { System, Light, Dark }

class AppPreferences(private val store: DataStore<Preferences>) : Ratings {
    override val all: Flow<Map<String, Rating>> = store.data.map { saved ->
        saved[FAVOURITES].orEmpty().associateWith { Rating.Favourite } + saved[REJECTED].orEmpty().associateWith { Rating.Rejected }
    }.distinctUntilChanged()

    override suspend fun rate(uri: Uri, rating: Rating?) {
        val key = uri.toString()
        store.edit {
            it[FAVOURITES] = it[FAVOURITES].orEmpty() - key + setOfNotNull(key.takeIf { rating == Rating.Favourite })
            it[REJECTED] = it[REJECTED].orEmpty() - key + setOfNotNull(key.takeIf { rating == Rating.Rejected })
        }
    }

    val monitor: Flow<MonitorOptions> = store.data.map { saved ->
        MonitorOptions(
            grid = saved[GRID] == true,
            zebra = saved[ZEBRA] == true,
            peaking = saved[PEAKING] == true,
            histogram = saved[HISTOGRAM] == true,
            boxes = saved[BOXES] != false,
            guide = FrameGuide.entries.firstOrNull { it.name == saved[GUIDE] },
            rotation = PictureRotation.entries.firstOrNull { it.name == saved[ROTATION] } ?: PictureRotation.Auto,
            isRotationFlipped = saved[ROTATION_FLIPPED] == true,
            falseColor = saved[FALSE_COLOR] == true,
            waveform = saved[WAVEFORM] == true,
            mirror = saved[MIRROR] == true,
            flip = saved[FLIP] == true,
            squeeze = saved[SQUEEZE]?.takeIf { it in SQUEEZES } ?: 1f,
            lut = saved[LUT]?.ifEmpty { null },
            vectorscope = saved[VECTORSCOPE] == true,
            overlay = saved[OVERLAY]?.takeIf { it in 0f..1f } ?: 0f,
            greenScreen = saved[GREEN_SCREEN] == true,
            overlayEdges = saved[OVERLAY_EDGES] == true,
            overlayFollows = saved[OVERLAY_FOLLOWS] == true,
            isSaving = saved[SAVING] == true,
            isFitted = saved[FITTED] == true,
        )
    }

    val importChoice: Flow<ImportChoice> = store.data.map { saved ->
        ImportChoice.entries.firstOrNull { it.name == saved[IMPORT_CHOICE] } ?: ImportChoice.All
    }

    /** Also for the background, which had a switch of its own once. */
    val isAutoImportOn: Flow<Boolean> = store.data.map { it[AUTO_IMPORT] == true || it[BACKGROUND_IMPORT] == true }

    suspend fun setAutoImport(isOn: Boolean) {
        store.edit {
            it[AUTO_IMPORT] = isOn
            it.remove(BACKGROUND_IMPORT)
        }
    }

    val backgroundMode: Flow<BackgroundMode> = store.data.map { saved ->
        BackgroundMode.entries.firstOrNull { it.name == saved[BACKGROUND_MODE] } ?: BackgroundMode.Dynamic
    }.distinctUntilChanged()

    suspend fun setBackgroundMode(mode: BackgroundMode) {
        store.edit { it[BACKGROUND_MODE] = mode.name }
    }

    /** When the newest photo was taken that an import in the background has fetched from this camera. */
    suspend fun lastImported(cameraId: String): Long? =
        store.data.first()[LAST_IMPORTED].orEmpty().firstOrNull { it.substringBefore('|') == cameraId }?.substringAfter('|')?.toLongOrNull()

    suspend fun setLastImported(cameraId: String, takenAtMillis: Long) {
        store.edit { it[LAST_IMPORTED] = it[LAST_IMPORTED].orEmpty().filterNot { entry -> entry.substringBefore('|') == cameraId }.toSet() + "$cameraId|$takenAtMillis" }
    }

    /** When the app last connected by itself to fetch photos. */
    val lastImportTry: Flow<Long> = store.data.map { it[LAST_IMPORT_TRY] ?: 0L }
    suspend fun setLastImportTry(millis: Long) {
        store.edit { it[LAST_IMPORT_TRY] = millis }
    }

    val remoteKeys: Flow<RemoteKeys> = store.data.map { saved -> saved[REMOTE_KEYS]?.let(RemoteKeys::ofJson) ?: RemoteKeys.usual }.distinctUntilChanged()
    suspend fun setRemoteKeys(keys: RemoteKeys) {
        store.edit { it[REMOTE_KEYS] = keys.toJson().toString() }
    }

    /** Whether other apps on this phone may work the camera and are told what happens. */
    val isAutomationOn: Flow<Boolean> = store.data.map { it[AUTOMATION] == true }.distinctUntilChanged()
    suspend fun setAutomation(isOn: Boolean) {
        store.edit { it[AUTOMATION] = isOn }
    }

    val shortcuts: Flow<List<Shortcut>> = store.data.map { saved -> saved[SHORTCUTS]?.let(::shortcutsOf).orEmpty() }.distinctUntilChanged()
    suspend fun changeShortcuts(change: (List<Shortcut>) -> List<Shortcut>) {
        store.edit { it[SHORTCUTS] = change(it[SHORTCUTS]?.let(::shortcutsOf).orEmpty()).toJson() }
    }

    /** Ways of the gimbal that were recorded. */
    val movements: Flow<List<Movement>> = store.data.map { saved -> saved[MOVEMENTS]?.let(::movementsOf).orEmpty() }.distinctUntilChanged()
    suspend fun changeMovements(change: (List<Movement>) -> List<Movement>) {
        store.edit { it[MOVEMENTS] = change(it[MOVEMENTS]?.let(::movementsOf).orEmpty()).toJson() }
    }

    /** Whether the app asks once a day whether there is a newer version. */
    val looksForUpdates: Flow<Boolean> = store.data.map { it[LOOKS_FOR_UPDATES] == true }
    suspend fun setLooksForUpdates(isOn: Boolean) {
        store.edit { it[LOOKS_FOR_UPDATES] = isOn }
    }
    /** Whether development builds count as updates. */
    val wantsBetas: Flow<Boolean> = store.data.map { it[WANTS_BETAS] == true }
    suspend fun setWantsBetas(isOn: Boolean) {
        store.edit { it[WANTS_BETAS] = isOn }
    }
    val lookedForUpdates: Flow<Long> = store.data.map { it[LOOKED_FOR_UPDATES] ?: 0L }
    suspend fun setLookedForUpdates(millis: Long) {
        store.edit { it[LOOKED_FOR_UPDATES] = millis }
    }

    /** Whether the camera records while the gimbal makes a movement. */
    val filmsMovements: Flow<Boolean> = store.data.map { it[FILMS_MOVEMENTS] != false }
    suspend fun setFilmsMovements(isOn: Boolean) {
        store.edit { it[FILMS_MOVEMENTS] = isOn }
    }

    /** Whether the phone records the live view whenever the camera records, and whether with the sound around the phone. */
    val recordsAlong: Flow<Boolean> = store.data.map { it[RECORDS_ALONG] == true }
    suspend fun setRecordsAlong(isOn: Boolean) {
        store.edit { it[RECORDS_ALONG] = isOn }
    }
    val recordsSound: Flow<Boolean> = store.data.map { it[RECORDS_SOUND] == true }
    suspend fun setRecordsSound(isOn: Boolean) {
        store.edit { it[RECORDS_SOUND] = isOn }
    }

    val galleryMode: Flow<GalleryMode> = store.data.map { saved -> GalleryMode.entries.firstOrNull { it.name == saved[GALLERY_MODE] } ?: GalleryMode.Nothing }
    suspend fun setGalleryMode(mode: GalleryMode) {
        store.edit { it[GALLERY_MODE] = mode.name }
    }

    /** Photos that were moved have a new address. What was said about them goes along. */
    suspend fun moveRatings(moved: Map<Uri, Uri>) {
        val names = moved.entries.associate { it.key.toString() to it.value.toString() }
        store.edit { saved ->
            for (key in listOf(FAVOURITES, REJECTED)) saved[key]?.let { old -> saved[key] = old.mapTo(HashSet()) { names[it] ?: it } }
        }
    }

    /** Whether imported files are read once more and compared with what the camera sent. */
    val verifiesImports: Flow<Boolean> = store.data.map { it[VERIFIES_IMPORTS] == true }
    suspend fun setVerifiesImports(isOn: Boolean) {
        store.edit { it[VERIFIES_IMPORTS] = isOn }
    }

    val isCleanOutputOn: Flow<Boolean> = store.data.map { it[CLEAN_OUTPUT] != false }
    suspend fun setCleanOutput(isOn: Boolean) {
        store.edit { it[CLEAN_OUTPUT] = isOn }
    }

    /** Null until the welcome pages were seen. */
    val isWelcomed: Flow<Boolean> = store.data.map { it[WELCOMED] == true }
    suspend fun setWelcomed(isDone: Boolean) {
        store.edit { it[WELCOMED] = isDone }
    }

    /** Who the user last named as author, and the note about their rights. */
    val authorship: Flow<Pair<String, String>> = store.data.map { it[AUTHOR].orEmpty() to it[COPYRIGHT].orEmpty() }
    suspend fun setAuthorship(author: String, copyright: String) {
        store.edit {
            it[AUTHOR] = author
            it[COPYRIGHT] = copyright
        }
    }

    val isSoundOn: Flow<Boolean> = store.data.map { it[SOUND] != false }
    suspend fun setSound(isOn: Boolean) {
        store.edit { it[SOUND] = isOn }
    }
    val isVibrationOn: Flow<Boolean> = store.data.map { it[VIBRATION] != false }
    suspend fun setVibration(isOn: Boolean) {
        store.edit { it[VIBRATION] = isOn }
    }

    val shutterMode: Flow<ShutterMode> = store.data.map { saved ->
        ShutterMode.entries.firstOrNull { it.name == saved[SHUTTER_MODE] } ?: ShutterMode.Click
    }

    suspend fun setShutterMode(mode: ShutterMode) {
        store.edit { it[SHUTTER_MODE] = mode.name }
    }

    val importSize: Flow<ImportSize> = store.data.map { saved ->
        ImportSize.entries.firstOrNull { it.name == saved[IMPORT_SIZE] } ?: ImportSize.Full
    }

    suspend fun setImportSize(size: ImportSize) {
        store.edit { it[IMPORT_SIZE] = size.name }
    }

    val leaveMode: Flow<LeaveMode> = store.data.map { saved ->
        LeaveMode.entries.firstOrNull { it.name == saved[LEAVE_MODE] } ?: LeaveMode.Stop
    }

    suspend fun setLeaveMode(mode: LeaveMode) {
        store.edit { it[LEAVE_MODE] = mode.name }
    }

    val volumeKeys: Flow<VolumeKeys> = store.data.map { saved ->
        VolumeKeys.entries.firstOrNull { it.name == saved[VOLUME_KEYS] } ?: VolumeKeys.Shutter
    }

    suspend fun setVolumeKeys(keys: VolumeKeys) {
        store.edit { it[VOLUME_KEYS] = keys.name }
    }

    /** Whether following rather waits for its subject than takes something similar. */
    val isSubjectLocked: Flow<Boolean> = store.data.map { it[SUBJECT_LOCK] != false }

    suspend fun setSubjectLocked(isOn: Boolean) {
        store.edit { it[SUBJECT_LOCK] = isOn }
    }

    /** Whether the gimbal that was used last is connected as soon as it is nearby. */
    val isGimbalAutomatic: Flow<Boolean> = store.data.map { it[GIMBAL_AUTOMATIC] != false }.distinctUntilChanged()

    suspend fun setGimbalAutomatic(isOn: Boolean) {
        store.edit { it[GIMBAL_AUTOMATIC] = isOn }
    }

    val lastGimbal: Flow<GimbalDevice?> = store.data.map { saved ->
        saved[LAST_GIMBAL]?.split('\n', limit = 2)?.takeIf { it.size == 2 }?.let { (id, name) -> GimbalDevice(id, name, isKnownToWork = true) }
    }.distinctUntilChanged()

    suspend fun setLastGimbal(device: GimbalDevice) {
        store.edit { it[LAST_GIMBAL] = "${device.id}\n${device.name}" }
    }

    /** Whether whoever shows a peace sign stays where they are in the picture, instead of going to the chosen place. */
    val signKeepsPlace: Flow<Boolean> = store.data.map { it[SIGN_KEEPS_PLACE] != false }
    suspend fun setSignKeepsPlace(isOn: Boolean) {
        store.edit { it[SIGN_KEEPS_PLACE] = isOn }
    }

    val isRaisedHandOn: Flow<Boolean> = store.data.map { it[RAISED_HAND] == true }

    suspend fun setRaisedHand(isOn: Boolean) {
        store.edit { it[RAISED_HAND] = isOn }
    }

    val areBurstsGrouped: Flow<Boolean> = store.data.map { it[GROUP_BURSTS] != false }

    suspend fun setBurstsGrouped(isOn: Boolean) {
        store.edit { it[GROUP_BURSTS] = isOn }
    }

    val areMomentsGrouped: Flow<Boolean> = store.data.map { it[GROUP_MOMENTS] != false }
    suspend fun setMomentsGrouped(isOn: Boolean) {
        store.edit { it[GROUP_MOMENTS] = isOn }
    }

    val isClockSyncOn: Flow<Boolean> = store.data.map { it[CLOCK_SYNC] == true }

    /** The camera that said it wants to send photos, although there were none, or that the user did not want to hear about. */
    val falseSender: Flow<String?> = store.data.map { it[FALSE_SENDER]?.substringBefore('|') }
    suspend fun setFalseSender(id: String?) {
        store.edit { if (id == null) it.remove(FALSE_SENDER) else it[FALSE_SENDER] = id }
    }

    val trackingSpeed: Flow<TrackingSpeed> = store.data.map { saved -> TrackingSpeed.entries.firstOrNull { it.name == saved[TRACKING_SPEED] } ?: TrackingSpeed.Normal }
    suspend fun setTrackingSpeed(speed: TrackingSpeed) {
        store.edit { it[TRACKING_SPEED] = speed.name }
    }

    /** Where in the picture the subject belongs. */
    val framing: Flow<Framing> = store.data.map { saved ->
        val (x, y) = saved[FRAMING]?.split(' ')?.mapNotNull(String::toFloatOrNull)?.takeIf { it.size == 2 && it.all { place -> place in 0.1f..0.9f } } ?: return@map Framing()
        Framing(x, y)
    }
    suspend fun setFraming(framing: Framing) {
        store.edit { it[FRAMING] = "${framing.x} ${framing.y}" }
    }

    /** The names of the buttons beside the stick, or null if they were never changed. */
    val gimbalTiles: Flow<String?> = store.data.map { it[GIMBAL_TILES] }
    suspend fun setGimbalTiles(names: String) {
        store.edit { it[GIMBAL_TILES] = names }
    }

    val stickFeel: Flow<StickFeel> = store.data.map(::stickFeelIn)
    private fun stickFeelIn(saved: androidx.datastore.preferences.core.Preferences) =
        saved[STICK_FEEL]?.split(' ')?.mapNotNull(String::toIntOrNull)?.takeIf { it.size == 4 && it.all { value -> value in 0..100 } }?.let { (pan, tilt, roll, smoothing) -> StickFeel(pan, tilt, roll, smoothing) } ?: StickFeel()

    /** Changes what is saved by then, so that two quick changes do not undo each other. */
    suspend fun changeStickFeel(change: (StickFeel) -> StickFeel) {
        store.edit { it[STICK_FEEL] = change(stickFeelIn(it)).run { "$pan $tilt $roll $smoothing" } }
    }

    /** Whether whoever is followed may be anywhere in the picture. */
    val isFollowingFree: Flow<Boolean> = store.data.map { it[FOLLOWS_FREE] == true }
    suspend fun setFollowingFree(isOn: Boolean) {
        store.edit { it[FOLLOWS_FREE] = isOn }
    }

    /** Whether the camera is switched to 5 GHz before its Wi-Fi starts. */
    val isFastWifiPreferred: Flow<Boolean> = store.data.map { it[FAST_WIFI] == true }
    suspend fun setFastWifiPreferred(isOn: Boolean) {
        store.edit { it[FAST_WIFI] = isOn }
    }

    /** Whether the camera goes back to 2.4 GHz by itself after an import that was made over 5 GHz. */
    val returnsToOldBand: Flow<Boolean> = store.data.map { it[RETURNS_TO_OLD_BAND] == true }
    suspend fun setReturnsToOldBand(isOn: Boolean) {
        store.edit { it[RETURNS_TO_OLD_BAND] = isOn }
    }

    suspend fun setClockSync(isOn: Boolean) {
        store.edit { it[CLOCK_SYNC] = isOn }
    }

    /** The cameras that should get locations, also while the service that sends them is not running. */
    val locationCameras: Flow<Set<String>> = store.data.map { it[LOCATION_CAMERAS].orEmpty() }.distinctUntilChanged()

    suspend fun setLocation(cameraId: String, isOn: Boolean) {
        store.edit {
            it[LOCATION_CAMERAS] = it[LOCATION_CAMERAS].orEmpty().let { ids -> if (isOn) ids + cameraId else ids - cameraId }
            it -= LOCATION_PAUSED
        }
    }

    /** When it was stopped for now, or 0. That ends once the camera was switched off, and after half a day in any case. */
    val locationPaused: Flow<Long> = store.data.map { it[LOCATION_PAUSED] ?: 0L }.distinctUntilChanged()
    suspend fun pauseLocations(now: Long = System.currentTimeMillis()) {
        store.edit { it[LOCATION_PAUSED] = now }
    }
    suspend fun endLocationPause() {
        store.edit { it -= LOCATION_PAUSED }
    }
    suspend fun isLocationPaused(now: Long = System.currentTimeMillis()) = now - locationPaused.first() in 0..LOCATION_PAUSE_MILLIS

    /** Version 0.11.0 only knew one switch for all cameras. */
    suspend fun adoptOldLocationSwitch(cameraId: String) {
        store.edit {
            // Removing a value that was never stored would throw.
            if (it[LOCATION] == null) return@edit
            if (it[LOCATION] == true) it[LOCATION_CAMERAS] = it[LOCATION_CAMERAS].orEmpty() + cameraId
            it -= LOCATION
        }
    }

    val buttons: Flow<ButtonLayout> = store.data.map { ButtonLayout.of(it[BUTTONS]) }.distinctUntilChanged()
    suspend fun setButtons(layout: ButtonLayout) {
        store.edit { it[BUTTONS] = layout.toText() }
    }

    val theme: Flow<Theme> = store.data.map { saved ->
        Theme.entries.firstOrNull { it.name == saved[THEME] } ?: Theme.System
    }

    suspend fun setTheme(theme: Theme) {
        store.edit { it[THEME] = theme.name }
    }

    suspend fun setMonitor(options: MonitorOptions) {
        store.edit {
            it[GRID] = options.grid
            it[ZEBRA] = options.zebra
            it[PEAKING] = options.peaking
            it[HISTOGRAM] = options.histogram
            it[BOXES] = options.boxes
            it[GUIDE] = options.guide?.name.orEmpty()
            it[ROTATION] = options.rotation.name
            it[ROTATION_FLIPPED] = options.isRotationFlipped
            it[FALSE_COLOR] = options.falseColor
            it[WAVEFORM] = options.waveform
            it[MIRROR] = options.mirror
            it[FLIP] = options.flip
            it[SQUEEZE] = options.squeeze
            it[LUT] = options.lut.orEmpty()
            it[VECTORSCOPE] = options.vectorscope
            it[OVERLAY] = options.overlay
            it[GREEN_SCREEN] = options.greenScreen
            it[OVERLAY_EDGES] = options.overlayEdges
            it[OVERLAY_FOLLOWS] = options.overlayFollows
            it[SAVING] = options.isSaving
            it[FITTED] = options.isFitted
        }
    }

    suspend fun setImportChoice(choice: ImportChoice) {
        store.edit { it[IMPORT_CHOICE] = choice.name }
    }

    private companion object {
        val GRID = booleanPreferencesKey("monitor_grid")
        val ZEBRA = booleanPreferencesKey("monitor_zebra")
        val PEAKING = booleanPreferencesKey("monitor_peaking")
        val HISTOGRAM = booleanPreferencesKey("monitor_histogram")
        val BOXES = booleanPreferencesKey("monitor_boxes")
        val AUTO_IMPORT = booleanPreferencesKey("auto_import")
        val GIMBAL_AUTOMATIC = booleanPreferencesKey("gimbal_automatic")
        val LAST_GIMBAL = stringPreferencesKey("last_gimbal")
        val GUIDE = stringPreferencesKey("monitor_guide")
        val FALSE_COLOR = booleanPreferencesKey("monitor_false_color")
        val WAVEFORM = booleanPreferencesKey("monitor_waveform")
        val MIRROR = booleanPreferencesKey("monitor_mirror")
        val FLIP = booleanPreferencesKey("monitor_flip")
        val SQUEEZE = floatPreferencesKey("monitor_squeeze")
        val VECTORSCOPE = booleanPreferencesKey("monitor_vectorscope")
        val OVERLAY = floatPreferencesKey("monitor_overlay")
        val GREEN_SCREEN = booleanPreferencesKey("monitor_green_screen")
        val SAVING = booleanPreferencesKey("monitor_saving")
        val FAVOURITES = stringSetPreferencesKey("favourites")
        val REJECTED = stringSetPreferencesKey("rejected")
        val SUBJECT_LOCK = booleanPreferencesKey("subject_lock")
        val LEAVE_MODE = stringPreferencesKey("leave_mode")
        val VOLUME_KEYS = stringPreferencesKey("volume_keys")
        val LUT = stringPreferencesKey("monitor_lut")
        val SHUTTER_MODE = stringPreferencesKey("shutter_mode")
        val STICK_FEEL = stringPreferencesKey("stick_feel")
        val FOLLOWS_FREE = booleanPreferencesKey("follows_free")
        val GALLERY_MODE = stringPreferencesKey("gallery_mode")
        val IMPORT_SIZE = stringPreferencesKey("import_size")
        val CLOCK_SYNC = booleanPreferencesKey("clock_sync")
        val FALSE_SENDER = stringPreferencesKey("false_sender")
        val RETURNS_TO_OLD_BAND = booleanPreferencesKey("returns_to_old_band")
        val FAST_WIFI = booleanPreferencesKey("fast_wifi")
        val TRACKING_SPEED = stringPreferencesKey("tracking_speed")
        val FRAMING = stringPreferencesKey("framing")
        val GIMBAL_TILES = stringPreferencesKey("gimbal_tiles")
        val ROTATION = stringPreferencesKey("monitor_rotation")
        val ROTATION_FLIPPED = booleanPreferencesKey("monitor_rotation_flipped")
        val SIGN_KEEPS_PLACE = booleanPreferencesKey("sign_keeps_place")
        val RAISED_HAND = booleanPreferencesKey("raised_hand")
        val GROUP_MOMENTS = booleanPreferencesKey("group_moments")
        val GROUP_BURSTS = booleanPreferencesKey("group_bursts")
        const val LOCATION_PAUSE_MILLIS = 12 * 60 * 60_000L
        val LOCATION_PAUSED = longPreferencesKey("location_paused")
        val LOCATION_CAMERAS = stringSetPreferencesKey("location_cameras")
        val LOCATION = booleanPreferencesKey("location")
        val BACKGROUND_MODE = stringPreferencesKey("background_mode")
        val BACKGROUND_IMPORT = booleanPreferencesKey("background_import")
        val LAST_IMPORTED = stringSetPreferencesKey("last_imported")
        val LOOKS_FOR_UPDATES = booleanPreferencesKey("looks_for_updates")
        val WANTS_BETAS = booleanPreferencesKey("wants_betas")
        val LOOKED_FOR_UPDATES = longPreferencesKey("looked_for_updates")
        val FILMS_MOVEMENTS = booleanPreferencesKey("films_movements")
        val RECORDS_ALONG = booleanPreferencesKey("records_along")
        val RECORDS_SOUND = booleanPreferencesKey("records_sound")
        val VERIFIES_IMPORTS = booleanPreferencesKey("verifies_imports")
        val CLEAN_OUTPUT = booleanPreferencesKey("clean_output")
        val WELCOMED = booleanPreferencesKey("welcomed")
        val AUTHOR = stringPreferencesKey("author")
        val COPYRIGHT = stringPreferencesKey("copyright")
        val AUTOMATION = booleanPreferencesKey("automation")
        val FITTED = booleanPreferencesKey("picture_fitted")
        val MOVEMENTS = stringPreferencesKey("movements")
        val BUTTONS = stringPreferencesKey("buttons")
        val SHORTCUTS = stringPreferencesKey("shortcuts")
        val REMOTE_KEYS = stringPreferencesKey("remote_keys")
        val SOUND = booleanPreferencesKey("sound")
        val VIBRATION = booleanPreferencesKey("vibration")
        val OVERLAY_EDGES = booleanPreferencesKey("overlay_edges")
        val OVERLAY_FOLLOWS = booleanPreferencesKey("overlay_follows")
        val LAST_IMPORT_TRY = longPreferencesKey("last_import_try")
        val THEME = stringPreferencesKey("theme")
        val IMPORT_CHOICE = stringPreferencesKey("import_choice")
    }
}
