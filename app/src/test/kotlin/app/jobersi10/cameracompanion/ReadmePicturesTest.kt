package app.jobersi10.cameracompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.platform.ViewRootForTest
import androidx.test.core.app.ApplicationProvider
import app.jobersi10.cameracompanion.core.BoxKind
import app.jobersi10.cameracompanion.core.CameraCapabilities
import app.jobersi10.cameracompanion.core.CameraDevice
import app.jobersi10.cameracompanion.core.ConnectionState
import app.jobersi10.cameracompanion.core.FocusBox
import app.jobersi10.cameracompanion.core.GimbalAngles
import app.jobersi10.cameracompanion.core.GimbalReport
import app.jobersi10.cameracompanion.core.GimbalState
import app.jobersi10.cameracompanion.core.Heat
import app.jobersi10.cameracompanion.core.Shortcut
import app.jobersi10.cameracompanion.core.ShortcutStep
import app.jobersi10.cameracompanion.core.StepAction
import app.jobersi10.cameracompanion.core.takes.MarkerKind
import app.jobersi10.cameracompanion.edit.MaskFinder
import app.jobersi10.cameracompanion.ui.CameraViewModel
import app.jobersi10.cameracompanion.ui.CompanionApp
import app.jobersi10.cameracompanion.ui.CompanionTheme
import app.jobersi10.cameracompanion.ui.ImportViewModel
import app.jobersi10.cameracompanion.ui.LibraryViewModel
import app.jobersi10.cameracompanion.ui.PhotoViewer
import app.jobersi10.cameracompanion.ui.SetupViewModel
import app.jobersi10.cameracompanion.ui.ViewerItem
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A hiker in front of a lake and mountains in the evening. Drawn, so that the README needs nobody's photo. */
internal fun drawnScene(width: Int, height: Int): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    Canvas(bitmap).apply {
        scale(width / 1500f, height / 1000f)
        fun fill(top: Float, bottom: Float, vararg colors: String) {
            paint.shader = LinearGradient(0f, top, 0f, bottom, colors.map(Color::parseColor).toIntArray(), null, Shader.TileMode.CLAMP)
        }
        fill(0f, 560f, "#2f5d93", "#7fa3c4", "#f2c79a", "#f6a56b")
        drawRect(0f, 0f, 1500f, 600f, paint)
        paint.shader = RadialGradient(1060f, 430f, 330f, intArrayOf(Color.argb(255, 255, 244, 214), Color.argb(120, 255, 214, 150), Color.TRANSPARENT), floatArrayOf(0.12f, 0.3f, 1f), Shader.TileMode.CLAMP)
        drawCircle(1060f, 430f, 330f, paint)
        fun ridge(base: Float, rise: Float, seed: Int, top: String, bottom: String) {
            fill(base - rise, base + 60, top, bottom)
            val path = Path().apply { moveTo(0f, base + 80) }
            for (step in 0..60) {
                val x = step * 25f
                val wave = kotlin.math.sin(step * 0.21 + seed) * 0.5 + kotlin.math.sin(step * 0.53 + seed * 2.3) * 0.3 + kotlin.math.sin(step * 1.7 + seed) * 0.08
                path.lineTo(x, (base - rise * (0.45 + wave * 0.6)).toFloat())
            }
            path.lineTo(1500f, base + 80)
            drawPath(path, paint)
        }
        ridge(560f, 220f, 1, "#8d93ad", "#c7a59b")
        ridge(590f, 150f, 4, "#5b6a85", "#8f8790")
        fill(590f, 800f, "#e0a77d", "#5f86a3", "#3c617f")
        drawRect(0f, 590f, 1500f, 820f, paint)
        paint.shader = null
        for (line in 0..26) {
            paint.color = Color.argb(90 - line * 2, 255, 226, 178)
            val y = 604f + line * 7.5f
            val half = 26f + (line * 37 % 60) + line * 2f
            drawRoundRect(1060 - half, y, 1060 + half, y + 3, 2f, 2f, paint)
        }
        fill(760f, 1000f, "#4c5a3a", "#28321f")
        drawPath(Path().apply { moveTo(0f, 790f); cubicTo(400f, 740f, 900f, 830f, 1500f, 770f); lineTo(1500f, 1000f); lineTo(0f, 1000f); close() }, paint)
        paint.shader = null
        for (blade in 0 until 420) {
            val x = (blade * 97 % 1500).toFloat()
            val y = 830f + blade * 53 % 170
            paint.color = Color.rgb(70 + blade % 40, 88 + blade % 50, 40)
            paint.strokeWidth = 2.5f
            drawLine(x, y, x + blade % 9 - 4, y - 16 - blade % 14, paint)
        }
        fun shape(color: String, block: Path.() -> Unit) {
            paint.color = Color.parseColor(color)
            drawPath(Path().apply(block), paint)
        }
        // Legs, boots, jacket, backpack, arm, head and hat.
        shape("#2c3440") { addRoundRect(RectF(478f, 690f, 520f, 880f), 16f, 16f, Path.Direction.CW); addRoundRect(RectF(530f, 690f, 572f, 872f), 16f, 16f, Path.Direction.CW) }
        shape("#5a3d28") { addRoundRect(RectF(466f, 862f, 524f, 896f), 12f, 12f, Path.Direction.CW); addRoundRect(RectF(526f, 854f, 584f, 888f), 12f, 12f, Path.Direction.CW) }
        shape("#d1472f") { addRoundRect(RectF(462f, 470f, 588f, 720f), 44f, 44f, Path.Direction.CW) }
        shape("#b53a25") { addRoundRect(RectF(566f, 500f, 606f, 680f), 20f, 20f, Path.Direction.CW) }
        shape("#23465e") { addRoundRect(RectF(424f, 490f, 520f, 672f), 30f, 30f, Path.Direction.CW) }
        shape("#2f5c7a") { addRoundRect(RectF(434f, 590f, 508f, 658f), 18f, 18f, Path.Direction.CW) }
        shape("#d9a17c") { addCircle(532f, 428f, 42f, Path.Direction.CW); addCircle(588f, 688f, 17f, Path.Direction.CW) }
        shape("#e3b23c") { addRoundRect(RectF(486f, 376f, 580f, 424f), 26f, 26f, Path.Direction.CW); addRoundRect(RectF(560f, 410f, 606f, 424f), 7f, 7f, Path.Direction.CW) }
    }
}

internal fun Bitmap.jpeg() = ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.JPEG, 93, it) }.toByteArray()

/** Draws the pictures for the README into build/readme. They are the real screens, with a drawn scene in place of a camera. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
@OptIn(ExperimentalTestApi::class)
class ReadmePicturesTest {
    @get:Rule(order = 0)
    val saves = FinishSaves()

    @get:Rule(order = 1)
    val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<CompanionApplication>()
    private val client = ScriptedClient().apply {
        scene = drawnScene(960, 640).jpeg()
        boxes = listOf(FocusBox(BoxKind.Tracking, true, 0.35f, 0.63f, 0.16f, 0.56f))
    }

    /** With round corners and a thin edge, so that it looks like a phone on any background. */
    private fun save(name: String) {
        compose.waitForIdle()
        val windows = compose.onAllNodes(isRoot()).fetchSemanticsNodes().map { (it.root as ViewRootForTest).view.rootView }.filter { it.width > 0 && it.height > 0 }
        val screen = Bitmap.createBitmap(windows.first().width, windows.first().height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { windows.forEach { it.draw(Canvas(screen)) } }
        val scale = 620f / minOf(screen.width, screen.height)
        val edge = 12f
        val result = Bitmap.createBitmap((screen.width * scale + 2 * edge).toInt(), (screen.height * scale + 2 * edge).toInt(), Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        Canvas(result).apply {
            paint.color = Color.rgb(24, 24, 28)
            drawRoundRect(0f, 0f, result.width.toFloat(), result.height.toFloat(), 66f, 66f, paint)
            clipPath(Path().apply { addRoundRect(RectF(edge, edge, result.width - edge, result.height - edge), 54f, 54f, Path.Direction.CW) })
            drawBitmap(screen, null, RectF(edge, edge, result.width - edge, result.height - edge), paint)
        }
        val folder = File("build/readme").apply { mkdirs() }
        File(folder, "$name.webp").outputStream().use { result.compress(Bitmap.CompressFormat.WEBP_LOSSY, 88, it) }
    }

    /** Lets work in the background finish, and what it leads to on the screen. */
    private fun settle() = repeat(6) {
        compose.waitForIdle()
        Thread.sleep(250)
    }

    private fun waitFor(text: String) = compose.waitUntil(20_000) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    /** Every page begins its live view anew, which takes a moment. */
    private fun waitForPicture() = compose.waitUntil(20_000) {
        compose.onAllNodes(hasContentDescription("Live view from the camera")).fetchSemanticsNodes().isNotEmpty() && compose.onAllNodes(hasText("Starting live view", substring = true)).fetchSemanticsNodes().isEmpty()
    }

    private val gimbal = ScriptedGimbal()

    private fun app(): CameraRepository {
        val device = CameraDevice("id", "My camera", isPaired = true)
        client.state.value = ConnectionState.Connected(device, CameraCapabilities(canCapture = true, canLiveView = true, canRecord = true, canImport = true, model = "ILCE-6700"))
        client.status.value = client.status.value.copy(heat = Heat.Fine)
        val repository = CameraRepository(application, client, gimbal, ScriptedSetup()) { emptyList() }
        val camera = CameraViewModel(repository)
        val import = ImportViewModel(repository)
        val library = LibraryViewModel(application)
        compose.setContent { CompanionApp(camera, import, library, SetupViewModel(repository), emptyList()) { } }
        waitForPicture()
        return repository
    }

    @Test
    fun `remote control and takes`() {
        val repository = app()
        save("remote")
        client.status.value = client.status.value.copy(isRecording = true, recordingSeconds = 0)
        compose.waitUntil(5_000) { repository.takes.running != null }
        android.os.SystemClock.setCurrentTimeMillis(android.os.SystemClock.uptimeMillis() + 14_300)
        client.status.value = client.status.value.copy(recordingSeconds = 14)
        repository.takes.setNext("4B", 3)
        repository.takes.mark(MarkerKind.Good)
        compose.onNodeWithContentDescription("Takes").performClick()
        waitFor("Recording on")
        waitForPicture()
        settle()
        save("takes")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-xhdpi")
    fun `a shortcut and the buttons of a controller`() {
        val repository = app()
        val steps = listOf(
            ShortcutStep(StepAction.Record(true)), ShortcutStep(StepAction.Turn(GimbalAngles(35f, 0f), 6f)), ShortcutStep(StepAction.Focus(1, 3f), isTogether = true, afterSeconds = 2f),
            ShortcutStep(StepAction.Record(false)),
        )
        runBlocking { repository.preferences.changeShortcuts { listOf(Shortcut("1", "Reveal", steps)) } }
        // Without those that are not on the drawing, because a computer knows no names for them.
        val drawn = RemoteKeys.usual.sets.map { set -> set.filterKeys { it !in listOf(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN) && !KeyEvent.isMediaSessionKey(it) } }
        runBlocking { repository.preferences.setRemoteKeys(RemoteKeys(drawn).withShortcut(KeyEvent.KEYCODE_BUTTON_R2, "1")) }
        compose.onNodeWithContentDescription("Shortcuts").performClick()
        waitFor("Reveal")
        settle()
        compose.onNodeWithText("Reveal").performClick()
        waitFor("At the same time")
        settle()
        save("shortcuts")
        compose.onNodeWithText("Done").performScrollTo().performClick()
        settle()
        compose.onAllNodes(isRoot()).onLast().performKeyInput { pressKey(Key.Back) }
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Buttons and automation").performScrollTo().performClick()
        compose.onNodeWithText("Choose what each button does").performScrollTo().performClick()
        waitFor("Add button")
        settle()
        save("controller")
        runBlocking {
            repository.preferences.changeShortcuts { emptyList() }
            repository.preferences.setRemoteKeys(RemoteKeys.usual)
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-xhdpi")
    fun `the page of the gimbal`() {
        app()
        gimbal.report.value = GimbalReport(GimbalAngles(38f, 14f), batteryPercent = 76)
        gimbal.state.value = GimbalState.Ready
        compose.onNodeWithContentDescription("Accessories").performClick()
        compose.onNodeWithText("DJI Ronin Gimbal").performClick()
        waitFor("Use phone")
        settle()
        save("gimbal")
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-xhdpi")
    fun `full screen`() {
        app()
        compose.onNodeWithContentDescription("Full screen").performClick()
        settle()
        waitForPicture()
        save("full-screen")
    }

    @Test
    fun `editor with the subject found by the network`() {
        val scene = drawnScene(1500, 1000)
        val finder = MaskFinder(application)
        val subject = runBlocking { finder.subject(scene) }!!
        fun at(x: Int, y: Int) = subject.at(x / 1500f, y / 1000f)
        assertTrue("jacket ${at(530, 600)}, lake ${at(1000, 700)}, sky ${at(300, 100)}", at(530, 600) > 0.8f && at(1000, 700) < 0.1f && at(300, 100) < 0.1f)
        val sky = runBlocking { finder.sky(scene) }!!
        assertTrue("sky ${sky.at(0.3f, 0.1f)}, grass ${sky.at(0.5f, 0.95f)}", sky.at(0.3f, 0.1f) > 0.8f && sky.at(0.5f, 0.95f) < 0.2f)
        finder.close()

        // Without loss, or the smooth colours of a drawing look like a blurred photo, where the app looks for what is in focus.
        val file = File(application.cacheDir, "evening.png").apply { outputStream().use { scene.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        compose.setContent { CompanionTheme(isDark = true) { PhotoViewer(listOf(ViewerItem(Uri.fromFile(file)))) { } } }
        compose.onNodeWithText("Edit").performClick()
        waitFor("Auto")
        settle()
        save("editor")
        fun page(name: String) = compose.onNode(hasText(name) and isSelectable()).performScrollTo().performClick()
        page("Select")
        waitFor("Sky")
        settle()
        save("editor-select")
        compose.onNodeWithText("Subject").performClick()
        waitFor("Remove")
        compose.onNodeWithText("− Remove").performClick()
        settle()
        save("editor-subject")
        compose.onNodeWithText("Done").performClick()
        page("Grading")
        settle()
        save("editor-grading")
    }
}
