package app.jobersi10.cameracompanion

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Libraries can bring parts that start with the app and send statistics. ONNX Runtime did. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class NothingIsSentTest {
    @Test
    fun `no library starts anything that sends statistics`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val parts = PackageManager.GET_PROVIDERS or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS
        val info = context.packageManager.getPackageInfo(context.packageName, parts)
        val names = listOfNotNull(info.providers, info.services, info.receivers).flatMap { all -> all.map { it.name } }
        assertTrue("$names", names.any { it.startsWith("app.jobersi10") })
        val words = Regex("telemetry|analytics|crashlytics|firebase|datatransport|statistics", RegexOption.IGNORE_CASE)
        assertEquals(emptyList<String>(), names.filter { words.containsMatchIn(it) })
    }
}
