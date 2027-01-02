package app.jobersi10.cameracompanion

import android.content.Context
import android.util.Log
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/** What is known about newer versions. */
sealed interface UpdateState {
    data object Unknown : UpdateState
    data object Looking : UpdateState
    data object Newest : UpdateState
    data object Unreachable : UpdateState

    /** [page] is where it can be read about and downloaded. */
    data class Available(val version: String, val page: String) : UpdateState
}

/**
 * Asks GitHub for the newest release. Nothing goes along, not even the version that is installed. By itself it only asks once a day, and only
 * if the user turned that on. Downloading and installing stays with the user.
 */
class Updates(private val preferences: AppPreferences, private val installed: String, private val ask: suspend () -> String? = ::newestRelease) {
    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.Unknown)
    val state = mutableState.asStateFlow()

    suspend fun look() {
        if (mutableState.value == UpdateState.Looking) return
        mutableState.value = UpdateState.Looking
        mutableState.value = try {
            ask()?.let { parse(it) } ?: UpdateState.Newest
        } catch (error: IOException) {
            Log.i("Updates", "Not reached: ${error.javaClass.simpleName}")
            UpdateState.Unreachable
        }
    }

    /** Call it when the app is opened and the internet is there. */
    suspend fun lookIfDue(now: Long = System.currentTimeMillis()) {
        if (!preferences.looksForUpdates.first() || now - preferences.lookedForUpdates.first() in 0..DAY_MILLIS) return
        look()
        if (mutableState.value != UpdateState.Unreachable) preferences.setLookedForUpdates(now)
    }

    /** Not mentioned again until the next look. */
    fun dismiss() {
        mutableState.value = UpdateState.Unknown
    }

    private fun parse(reply: String): UpdateState? = try {
        val release = JSONObject(reply)
        val version = release.getString("tag_name").removePrefix("v")
        val page = release.getString("html_url")
        // The answer comes from elsewhere, so it may only lead to where this app comes from.
        if (isNewer(version, installed) && page.startsWith("$SOURCE_URL/")) UpdateState.Available(version.take(20), page) else null
    } catch (_: JSONException) {
        null
    }

    private companion object {
        const val DAY_MILLIS = 24 * 60 * 60_000L
    }
}

/** Compares versions such as 1.2.0 number by number. What is no version is never newer. */
internal fun isNewer(version: String, than: String): Boolean {
    fun numbers(text: String): List<Int>? = text.substringBefore('-').split('.').map { it.toIntOrNull() ?: return null }
    val new = numbers(version) ?: return false
    val old = numbers(than) ?: return false
    for (index in 0 until maxOf(new.size, old.size)) {
        val step = (new.getOrNull(index) ?: 0) - (old.getOrNull(index) ?: 0)
        if (step != 0) return step > 0
    }
    return false
}

fun installedVersion(context: Context): String = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

/** Null while there is no release. */
private suspend fun newestRelease(): String? = withContext(Dispatchers.IO) { fetchOrNull("https://api.github.com/repos/JObersi10/camera-companion/releases/latest")?.decodeToString() }

const val SOURCE_URL = "https://github.com/JObersi10/camera-companion"
