package io.github.jobersi10.cameracompanion

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.jobersi10.cameracompanion.core.CameraFile
import io.github.jobersi10.cameracompanion.core.CameraShot
import io.github.jobersi10.cameracompanion.core.MediaKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class FrameGuide(val label: String, val ratio: Float) {
    Square("1:1", 1f), Portrait("4:5", 4f / 5), Story("9:16", 9f / 16), Wide("16:9", 16f / 9), Cinema("2.35:1", 2.35f)
}

/** How the live picture is turned. [quarters] is null when the camera's own tilt decides. */
enum class PictureRotation(val quarters: Int?) { Auto(null), None(0), Right(1), Over(2), Left(3) }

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
)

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

class AppPreferences(private val store: DataStore<Preferences>) {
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
        )
    }

    val importChoice: Flow<ImportChoice> = store.data.map { saved ->
        ImportChoice.entries.firstOrNull { it.name == saved[IMPORT_CHOICE] } ?: ImportChoice.All
    }

    val isAutoImportOn: Flow<Boolean> = store.data.map { it[AUTO_IMPORT] == true }

    suspend fun setAutoImport(isOn: Boolean) {
        store.edit { it[AUTO_IMPORT] = isOn }
    }

    val isClockSyncOn: Flow<Boolean> = store.data.map { it[CLOCK_SYNC] == true }

    suspend fun setClockSync(isOn: Boolean) {
        store.edit { it[CLOCK_SYNC] = isOn }
    }

    /** Whether the user was already pointed to the setup page. */
    val hasSeenSetup: Flow<Boolean> = store.data.map { it[SETUP_SEEN] == true }

    suspend fun setSetupSeen() {
        store.edit { it[SETUP_SEEN] = true }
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
        val GUIDE = stringPreferencesKey("monitor_guide")
        val CLOCK_SYNC = booleanPreferencesKey("clock_sync")
        val SETUP_SEEN = booleanPreferencesKey("setup_seen")
        val ROTATION = stringPreferencesKey("monitor_rotation")
        val ROTATION_FLIPPED = booleanPreferencesKey("monitor_rotation_flipped")
        val THEME = stringPreferencesKey("theme")
        val IMPORT_CHOICE = stringPreferencesKey("import_choice")
    }
}
