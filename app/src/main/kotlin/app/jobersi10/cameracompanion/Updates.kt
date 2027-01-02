package app.jobersi10.cameracompanion

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import java.time.format.DateTimeParseException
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
    data class Available(val version: String, val page: String, override val hasOtherKey: Boolean = false) : UpdateState

    /** A development build from [millis]. */
    data class Beta(val millis: Long, val page: String, override val hasOtherKey: Boolean = false) : UpdateState

    /** Android only updates an app with one that was signed with the same key. Otherwise the old one has to go first. */
    val hasOtherKey: Boolean get() = false
}

/** Which state of the code is installed, when that was written, and the fingerprint of the certificate that it was signed with. */
class InstalledBuild(val version: String, val commit: String = "", val seconds: Long = 0, val certificate: String = "")

/**
 * Asks GitHub for the newest release, and for the newest development build if the user wants those too. Nothing goes along, not even the version that is installed. By itself it only asks once a day, and only
 * if the user turned that on. Downloading and installing stays with the user.
 */
class Updates(private val preferences: AppPreferences, private val installed: InstalledBuild, private val askBeta: suspend () -> String? = ::newestBeta, private val ask: suspend () -> String? = ::newestRelease) {
    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.Unknown)
    val state = mutableState.asStateFlow()

    suspend fun look() {
        if (mutableState.value == UpdateState.Looking) return
        mutableState.value = UpdateState.Looking
        mutableState.value = try {
            ask()?.let { parse(it) } ?: (if (preferences.wantsBetas.first()) askBeta()?.let { parseBeta(it) } else null) ?: UpdateState.Newest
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
        if (isNewer(version, installed.version) && page.startsWith("$SOURCE_URL/")) UpdateState.Available(version.take(20), page, hasOtherKey(release)) else null
    } catch (_: JSONException) {
        null
    }

    /** A development build has no number. It names the state of the code that it was made from. */
    private fun parseBeta(reply: String): UpdateState? = try {
        val release = JSONObject(reply)
        val page = release.getString("html_url")
        val commit = Regex("Built from ([0-9a-f]{40})").find(release.getString("body"))?.groupValues?.get(1)
        val files = release.getJSONArray("assets")
        val made = (0 until files.length()).map(files::getJSONObject).firstOrNull { it.getString("name") == BETA_FILE }?.getString("updated_at")?.let { Instant.parse(it) }
        // Somebody who built the app themselves may have a newer one.
        if (commit != null && made != null && commit != installed.commit && made.epochSecond > installed.seconds && page.startsWith("$SOURCE_URL/")) UpdateState.Beta(made.toEpochMilli(), page, hasOtherKey(release)) else null
    } catch (_: JSONException) {
        null
    } catch (_: DateTimeParseException) {
        null
    }

    /** Every release says in its text with which certificate it was signed. If it does not, nobody is warned for nothing. */
    private fun hasOtherKey(release: JSONObject): Boolean {
        // The first is its own. The others belong to older versions that it can update as well.
        val line = release.optString("body").lineSequence().firstOrNull { "Certificate:" in it }?.substringAfter("Certificate:") ?: return false
        val accepted = Regex("[0-9a-f]{64}").findAll(line).map { it.value }.toList()
        return installed.certificate.isNotEmpty() && accepted.isNotEmpty() && installed.certificate !in accepted
    }

    private companion object {
        const val BETA_FILE = "cc-debug.apk"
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

/** The SHA-256 of the certificate that the installed app was signed with. */
fun installedCertificate(context: Context): String =
    context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
        ?.let { MessageDigest.getInstance("SHA-256").digest(it) }?.joinToString("") { "%02x".format(it) }.orEmpty()

/** Null while there is no release. */
private suspend fun newestRelease(): String? = withContext(Dispatchers.IO) { fetchOrNull("https://api.github.com/repos/JObersi10/camera-companion/releases/latest")?.decodeToString() }

private suspend fun newestBeta(): String? = withContext(Dispatchers.IO) { fetchOrNull("https://api.github.com/repos/JObersi10/camera-companion/releases/tags/dev")?.decodeToString() }

const val SOURCE_URL = "https://github.com/JObersi10/camera-companion"
