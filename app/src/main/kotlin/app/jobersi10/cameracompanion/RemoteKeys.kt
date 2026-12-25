package app.jobersi10.cameracompanion

import android.view.KeyEvent
import app.jobersi10.cameracompanion.core.CameraSetting
import app.jobersi10.cameracompanion.core.SettingKind
import app.jobersi10.cameracompanion.core.SettingOption
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** What a button of a controller, a pedal or a keyboard can do. */
enum class RemoteAction(val title: Int, val step: Pair<SettingKind, Boolean>? = null) {
    Shutter(R.string.key_shutter), Record(R.string.key_record), Follow(R.string.key_follow), Pause(R.string.key_pause), Center(R.string.key_center),
    Left(R.string.key_left), Right(R.string.key_right), Up(R.string.key_up), Down(R.string.key_down),
    IsoUp(R.string.key_iso_up, SettingKind.Iso to true), IsoDown(R.string.key_iso_down, SettingKind.Iso to false),
    ShutterFaster(R.string.key_shutter_faster, SettingKind.ShutterSpeed to false), ShutterSlower(R.string.key_shutter_slower, SettingKind.ShutterSpeed to true),
    ApertureOpen(R.string.key_aperture_open, SettingKind.Aperture to false), ApertureClose(R.string.key_aperture_close, SettingKind.Aperture to true),
    Brighter(R.string.key_ev_up, SettingKind.ExposureCompensation to true), Darker(R.string.key_ev_down, SettingKind.ExposureCompensation to false),
    ZoomIn(R.string.key_zoom_in), ZoomOut(R.string.key_zoom_out),
    FocusNear(R.string.key_focus_near), FocusFar(R.string.key_focus_far), NextFocus(R.string.key_focus_next),
    Good(R.string.key_good), Bad(R.string.key_bad), Favourite(R.string.key_favourite),
    OnionSkin(R.string.key_onion), Peaking(R.string.key_peaking), Grid(R.string.key_grid), NextSet(R.string.key_next),
}

/** Which key does what. There are several sets, so that a few buttons can do many things. */
data class KeySet(val title: Int, val keys: Map<Int, RemoteAction>)

/** [shortcuts] has the ids of shortcuts for keys that start one, set by set. */
data class RemoteKeys(val sets: List<Map<Int, RemoteAction>>, val current: Int = 0, val shortcuts: List<Map<Int, String>> = sets.map { emptyMap() }) {
    val keys get() = sets[current]
    fun next() = copy(current = (current + 1) % sets.size)
    fun with(key: Int, action: RemoteAction?) = copy(sets = sets.mapIndexed { index, set -> if (index != current) set else if (action == null) set - key else set + (key to action) }, shortcuts = shortcuts.mapIndexed { index, set -> if (index == current) set - key else set })
    fun withShortcut(key: Int, id: String) = with(key, null).run { copy(shortcuts = shortcuts.mapIndexed { index, set -> if (index == current) set + (key to id) else set }) }
    fun withoutShortcut(id: String) = copy(shortcuts = shortcuts.map { set -> set.filterValues { it != id } })

    fun toJson(): JSONObject = JSONObject().put("current", current).put("sets", JSONArray(sets.map { set -> JSONObject().also { json -> set.forEach { (key, action) -> json.put(key.toString(), action.name) } } }))
        .put("shortcuts", JSONArray(shortcuts.map { set -> JSONObject().also { json -> set.forEach { (key, id) -> json.put(key.toString(), id) } } }))

    companion object {
        private val pads = mapOf(
            KeyEvent.KEYCODE_BUTTON_SELECT to RemoteAction.NextSet, KeyEvent.KEYCODE_BUTTON_X to RemoteAction.Follow, KeyEvent.KEYCODE_BUTTON_Y to RemoteAction.Record,
            KeyEvent.KEYCODE_BUTTON_A to RemoteAction.Shutter, KeyEvent.KEYCODE_BUTTON_R1 to RemoteAction.Shutter,
            KeyEvent.KEYCODE_HEADSETHOOK to RemoteAction.Follow, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to RemoteAction.Follow,
            KeyEvent.KEYCODE_MEDIA_PLAY to RemoteAction.Follow, KeyEvent.KEYCODE_MEDIA_PAUSE to RemoteAction.Follow,
            // Pedals for turning pages usually send these.
            KeyEvent.KEYCODE_PAGE_DOWN to RemoteAction.Shutter, KeyEvent.KEYCODE_PAGE_UP to RemoteAction.Follow,
        )
        private fun cross(up: RemoteAction, down: RemoteAction, left: RemoteAction, right: RemoteAction) = mapOf(
            KeyEvent.KEYCODE_DPAD_UP to up, KeyEvent.KEYCODE_DPAD_DOWN to down, KeyEvent.KEYCODE_DPAD_LEFT to left, KeyEvent.KEYCODE_DPAD_RIGHT to right,
        )
        val titles = listOf(R.string.keys_preset_photo, R.string.keys_preset_video, R.string.keys_preset_gimbal)
        val usual = RemoteKeys(
            listOf(
                pads + cross(RemoteAction.IsoUp, RemoteAction.IsoDown, RemoteAction.ShutterSlower, RemoteAction.ShutterFaster) +
                    mapOf(KeyEvent.KEYCODE_BUTTON_B to RemoteAction.Pause, KeyEvent.KEYCODE_BUTTON_L1 to RemoteAction.OnionSkin),
                pads + cross(RemoteAction.IsoUp, RemoteAction.IsoDown, RemoteAction.ApertureOpen, RemoteAction.ApertureClose) + mapOf(
                    KeyEvent.KEYCODE_BUTTON_A to RemoteAction.Record, KeyEvent.KEYCODE_BUTTON_R1 to RemoteAction.Record, KeyEvent.KEYCODE_PAGE_DOWN to RemoteAction.Record,
                    KeyEvent.KEYCODE_BUTTON_Y to RemoteAction.Good, KeyEvent.KEYCODE_BUTTON_B to RemoteAction.Bad, KeyEvent.KEYCODE_BUTTON_L1 to RemoteAction.Favourite,
                ),
                pads + cross(RemoteAction.Up, RemoteAction.Down, RemoteAction.Left, RemoteAction.Right) +
                    mapOf(KeyEvent.KEYCODE_BUTTON_B to RemoteAction.Pause, KeyEvent.KEYCODE_BUTTON_L1 to RemoteAction.Center),
            ),
        )

        fun ofJson(text: String): RemoteKeys? = try {
            val json = JSONObject(text)
            val sets = json.getJSONArray("sets").let { list -> List(list.length()) { list.getJSONObject(it) } }.map { set ->
                set.keys().asSequence().mapNotNull { key -> RemoteAction.entries.find { it.name == set.getString(key) }?.let { action -> key.toIntOrNull()?.to(action) } }.toMap()
            }
            val shortcuts = json.optJSONArray("shortcuts").let { list -> List(sets.size) { list?.optJSONObject(it) } }.map { set ->
                set?.keys()?.asSequence()?.mapNotNull { key -> key.toIntOrNull()?.to(set.getString(key)) }?.toMap().orEmpty()
            }
            if (sets.size != titles.size) null else RemoteKeys(sets, json.optInt("current").coerceIn(sets.indices), shortcuts)
        } catch (_: JSONException) {
            null
        }
    }
}

/** How a key is called, as plainly as Android knows it. */
fun keyName(key: Int): String = KeyEvent.keyCodeToString(key).removePrefix("KEYCODE_").removePrefix("BUTTON_").replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }.let { if (it.length < 2 || it.all(Char::isDigit)) "Button $it" else it }

/** The option that is one step higher or lower than the present one, whatever order the camera lists them in. Null at the end, and for "Auto". */
fun CameraSetting.stepped(isUp: Boolean): SettingOption? {
    val now = valueOf(current.label)
    val all = options.mapNotNull { option -> valueOf(option.label)?.let { it to option } }
    if (now == null) return if (kind == SettingKind.Iso) all.minByOrNull { it.first }?.second else null
    return (if (isUp) all.filter { it.first > now + 1e-9 }.minByOrNull { it.first } else all.filter { it.first < now - 1e-9 }.maxByOrNull { it.first })?.second
}

/** The same, and for what is no number, such as the white balance, simply what the camera names next. */
fun CameraSetting.nextTo(isUp: Boolean): SettingOption? {
    if (options.any { valueOf(it.label) != null }) return stepped(isUp)
    val here = options.indexOfFirst { it.value == current.value }
    return if (here < 0) options.firstOrNull() else options.getOrNull(if (isUp) here + 1 else here - 1)
}

/** "1/250", "0.5\"", "f/2.8", "+0.7" or "12800" as a number. */
internal fun valueOf(label: String): Double? {
    val text = label.trim().replace(',', '.').replace('\u2212', '-')
    Regex("""^1/(\d+(?:\.\d+)?)""").find(text)?.let { return 1 / it.groupValues[1].toDouble() }
    return Regex("""^(?:f/|F|ISO )?([+-]?\d+(?:\.\d+)?)""").find(text)?.groupValues?.get(1)?.toDoubleOrNull()
}
