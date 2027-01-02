package app.jobersi10.cameracompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import app.jobersi10.cameracompanion.edit.MaskShape
import app.jobersi10.cameracompanion.core.Shortcut
import app.jobersi10.cameracompanion.core.ShortcutStep
import app.jobersi10.cameracompanion.core.StepAction
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performKeyInput
import kotlinx.coroutines.flow.update
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.jobersi10.cameracompanion.core.BoxKind
import app.jobersi10.cameracompanion.core.CameraCapabilities
import app.jobersi10.cameracompanion.core.CameraClient
import app.jobersi10.cameracompanion.core.CameraDevice
import app.jobersi10.cameracompanion.core.CameraFailure
import app.jobersi10.cameracompanion.core.CameraFile
import app.jobersi10.cameracompanion.core.CameraSetting
import app.jobersi10.cameracompanion.core.CameraSetup
import app.jobersi10.cameracompanion.core.CameraShot
import app.jobersi10.cameracompanion.core.CameraStatus
import app.jobersi10.cameracompanion.core.CameraTilt
import app.jobersi10.cameracompanion.core.CaptureResult
import app.jobersi10.cameracompanion.core.ConnectionState
import app.jobersi10.cameracompanion.core.ConnectionStep
import app.jobersi10.cameracompanion.core.FocusBox
import app.jobersi10.cameracompanion.core.FocusState
import app.jobersi10.cameracompanion.core.Gimbal
import app.jobersi10.cameracompanion.core.GimbalAngles
import app.jobersi10.cameracompanion.core.GimbalAxis
import app.jobersi10.cameracompanion.core.GimbalDevice
import app.jobersi10.cameracompanion.core.GimbalReport
import app.jobersi10.cameracompanion.core.GimbalState
import app.jobersi10.cameracompanion.core.Hand
import app.jobersi10.cameracompanion.core.HandSign
import app.jobersi10.cameracompanion.core.Heat
import app.jobersi10.cameracompanion.core.LiveViewFrame
import app.jobersi10.cameracompanion.core.LutResult
import app.jobersi10.cameracompanion.core.LutSlot
import app.jobersi10.cameracompanion.core.LutStatus
import app.jobersi10.cameracompanion.core.MediaKind
import app.jobersi10.cameracompanion.core.OptionSymbol
import app.jobersi10.cameracompanion.core.SeriesKind
import app.jobersi10.cameracompanion.core.SettingKind
import app.jobersi10.cameracompanion.core.SettingOption
import app.jobersi10.cameracompanion.core.SetupResult
import app.jobersi10.cameracompanion.core.ShotSeries
import app.jobersi10.cameracompanion.core.WifiBand
import app.jobersi10.cameracompanion.core.WifiBands
import app.jobersi10.cameracompanion.ui.CameraViewModel
import app.jobersi10.cameracompanion.ui.CompanionApp
import app.jobersi10.cameracompanion.ui.FirstSettings
import app.jobersi10.cameracompanion.ui.WelcomeScreen
import app.jobersi10.cameracompanion.ui.CompanionTheme
import app.jobersi10.cameracompanion.ui.ImportViewModel
import app.jobersi10.cameracompanion.ui.LibraryViewModel
import app.jobersi10.cameracompanion.ui.OpenViewer
import app.jobersi10.cameracompanion.ui.PhotoViewer
import app.jobersi10.cameracompanion.ui.SetupViewModel
import app.jobersi10.cameracompanion.ui.ViewerItem
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

/** Draws the real screens on the computer. Pictures land in build/screens for a person to look at. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class ScreensTest {
    @get:Rule(order = 0)
    val saves = FinishSaves()

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val device = CameraDevice("id", "Test camera", isPaired = true)
    private val client = ScriptedClient()
    private val gimbal = ScriptedGimbal()

    private val setup = ScriptedSetup()
    private var raised: List<Hand>? = emptyList()
    private val hands = { _: Bitmap -> raised }

    private fun show(): CameraRepository {
        val application = ApplicationProvider.getApplicationContext<CompanionApplication>()
        val repository = CameraRepository(application, client, gimbal, setup, hands)
        val camera = CameraViewModel(repository)
        val import = ImportViewModel(repository)
        val library = LibraryViewModel(application)
        compose.setContent { CompanionApp(camera, import, library, SetupViewModel(repository), emptyList()) { } }
        return repository
    }

    /** Sets the text without focusing the field, whose blinking cursor would keep the test waiting forever. */
    private fun type(field: String, text: String) =
        compose.onNodeWithText(field).performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(text)) }

    private fun <T> finish(block: suspend () -> T): T {
        val result = CoroutineScope(Dispatchers.IO).async { block() }
        compose.waitUntil(10_000) { result.isCompleted }
        return result.getCompleted()
    }

    private fun openGimbal() {
        compose.onNodeWithContentDescription("Accessories").performClick()
        compose.onNodeWithText("DJI Ronin Gimbal").performClick()
    }

    /** One of the pages behind the first one of the gimbal. */
    private fun openPage(title: String) {
        compose.onNodeWithText(title).performClick()
        compose.waitForIdle()
    }

    /** Puts the figure in the small picture there. */
    private fun placeAt(x: Float, y: Float) {
        compose.onNodeWithContentDescription("Position of the subject", substring = true).performScrollTo().performTouchInput { down(center); moveTo(Offset(width * x, height * y)); up() }
        compose.waitForIdle()
    }

    /** Lets time pass for everything that waits on the main thread. */
    private fun until(what: String, isTrue: () -> Boolean) {
        var looks = 0
        while (!isTrue()) {
            assertTrue(what, looks++ < 600)
            // What is written to the disk takes real time.
            Thread.sleep(5)
            compose.mainClock.advanceTimeBy(50)
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        }
    }

    private fun connect() {
        client.state.value = ConnectionState.Connected(device, CameraCapabilities(true, true, true, true))
    }

    private fun waitFor(text: String) = try {
        compose.waitUntil(30_000) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
    } catch (error: ComposeTimeoutException) {
        // Says what was there instead, because that cannot be looked up after a run on GitHub.
        val shown = compose.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
        throw AssertionError("“$text” did not appear. On the screen: ${shown.joinToString(" | ")}", error)
    }

    /** Opens one page of the settings, also from another one. */
    private fun openSettings(page: String) {
        compose.onAllNodes(hasContentDescription("Back")).fetchSemanticsNodes().firstOrNull()?.let { compose.onNodeWithContentDescription("Back").performClick() }
        openTab("Settings")
        waitFor(page)
        compose.onNodeWithText(page).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun openTab(name: String) = compose.onAllNodes(hasText(name) and isSelectable()).onFirst().performClick()

    /** Draws every window, so that open sheets appear on top of the screen behind them. */
    private fun save(name: String) {
        compose.waitForIdle()
        val windows = compose.onAllNodes(isRoot()).fetchSemanticsNodes().map { (it.root as ViewRootForTest).view.rootView }
            .filter { it.width > 0 && it.height > 0 }
        val picture = Bitmap.createBitmap(windows.first().width, windows.first().height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { windows.forEach { it.draw(Canvas(picture)) } }
        val folder = File("build/screens").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitForPicture() = compose.waitUntil(10_000) {
        compose.onAllNodes(hasContentDescription("Live view from the camera")).fetchSemanticsNodes().isNotEmpty()
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test
    fun `buttons of a controller can be given another meaning`() {
        val repository = show()
        openSettings("Buttons and automation")
        compose.onNodeWithText("Choose what each button does").performScrollTo().performClick()
        waitFor("Add button")
        save("keys")
        compose.onNodeWithText("Video").performClick()
        compose.waitUntil(5_000) { compose.waitForIdle(); compose.onAllNodes(hasContentDescription("Y, Mark the take as good")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Y, Mark the take as good").performClick()
        compose.onNodeWithText("Peaking on or off").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.waitForIdle(); compose.onAllNodes(hasContentDescription("Y, Peaking on or off")).fetchSemanticsNodes().isNotEmpty() }
        // A pedal that nobody drew is heard once it is pressed.
        compose.onNodeWithText("Add button").performScrollTo().performClick()
        waitFor("Press the button now")
        compose.onNode(androidx.compose.ui.test.isDialog()).performKeyInput { pressKey(androidx.compose.ui.input.key.Key.F5) }
        waitFor("Does nothing yet")
        save("keys-added")
        compose.onNodeWithText("Zoom in").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.waitForIdle(); runBlocking { repository.preferences.remoteKeys.first() }.keys[android.view.KeyEvent.KEYCODE_F5] == RemoteAction.ZoomIn }
        compose.waitUntil(10_000) { compose.waitForIdle(); runBlocking { repository.preferences.remoteKeys.first() }.let { it.current == 1 && RemoteAction.Peaking in it.keys.values } }
        finish { repository.preferences.setRemoteKeys(RemoteKeys.usual) }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Tasker, MacroDroid and other apps").performScrollTo().performClick()
        waitFor("Allow automation")
        save("automation")
        compose.onNodeWithText("Allow automation").performClick()
        compose.waitUntil(5_000) { compose.waitForIdle(); runBlocking { repository.preferences.isAutomationOn.first() } }
        runBlocking { repository.preferences.setAutomation(false) }
    }

    @Test
    fun `the welcome explains the app and its permissions, offers two settings, and can be read page by page`() {
        var isDone = false
        var isFast by mutableStateOf(false)
        val phone = shadowOf(ApplicationProvider.getApplicationContext<CompanionApplication>())
        phone.denyPermissions(android.Manifest.permission.BLUETOOTH_SCAN, android.Manifest.permission.BLUETOOTH_CONNECT, android.Manifest.permission.POST_NOTIFICATIONS)
        phone.grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        compose.setContent { CompanionTheme { WelcomeScreen(FirstSettings(isFast, { isFast = it }, false, { })) { isDone = true } } }
        fun next() { compose.onNodeWithText("Next").performClick(); compose.waitForIdle() }
        waitFor("Welcome to Camera Companion")
        save("welcome")
        next()
        waitFor("What it does")
        save("welcome-features")
        next()
        waitFor("Nearby devices")
        // One is allowed already, the other one has a button. Nothing is asked before it is pressed.
        compose.onNodeWithContentDescription("Allowed").assertExists()
        compose.onNodeWithText("Allow").assertExists()
        save("welcome-permissions")
        next()
        compose.onNodeWithText("Prefer 5 GHz").performClick()
        compose.waitForIdle()
        assertTrue("is turned on", isFast)
        save("welcome-settings")
        next()
        waitFor("Connect your camera")
        save("welcome-connect")
        compose.onNodeWithText("Start").performClick()
        compose.waitUntil(5_000) { isDone }
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-xhdpi")
    fun `the welcome also fits a phone on its side`() {
        compose.setContent { CompanionTheme { WelcomeScreen(FirstSettings(false, { }, false, { })) { } } }
        repeat(2) { compose.onNodeWithText("Next").performClick(); compose.waitForIdle() }
        compose.onNodeWithText("Asked only when you use them").performScrollTo()
        save("welcome-landscape")
    }

    @Test
    fun `about and help has guides, updates and a way to report problems`() {
        show()
        openSettings("About and help")
        compose.onNodeWithText("Check for updates").assertExists()
        compose.onNodeWithText("Report a problem").performScrollTo()
        save("settings-about")
        compose.onNodeWithText("Step-by-step guides").performScrollTo().performClick()
        waitFor("Being followed")
        compose.onNodeWithText("Sony cameras").assertDoesNotExist()
    }

    @Test
    fun `adding a camera explains how to connect each kind, and what to do with another one`() {
        shadowOf(ApplicationProvider.getApplicationContext<CompanionApplication>()).grantPermissions(
            android.Manifest.permission.BLUETOOTH_SCAN, android.Manifest.permission.BLUETOOTH_CONNECT,
        )
        show()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Add a camera"))
        compose.onNodeWithText("Add a camera").performClick()
        compose.onNodeWithText("Another camera?").performScrollTo()
        save("camera-add")
        waitFor("Sony cameras")
        compose.onNodeWithText("Sony cameras").performClick()
        waitFor("choose Pairing")
        save("guides")
        compose.onNodeWithText("DJI gimbals").performScrollTo().performClick()
        waitFor("tap Search")
        compose.onNodeWithText("choose Pairing", substring = true).assertDoesNotExist()
    }

    @Test
    fun `start screen asks for permission`() {
        show()
        compose.onNodeWithText("Allow nearby devices").assertExists()
        save("start")
    }

    @Test
    @Config(qualifiers = "w411dp-h731dp-xhdpi")
    fun `on a short screen, the controls hardly cover the picture`() {
        connect()
        show()
        waitForPicture()
        waitFor("f/2.8")
        save("remote-short")
        val picture = compose.onNodeWithContentDescription("Live view from the camera").getBoundsInRoot()
        val tile = compose.onNodeWithContentDescription("Aperture").getBoundsInRoot()
        // The settings themselves are below it. Only what adjusts them may reach a little into it.
        assertTrue("$picture $tile", tile.top >= picture.bottom)
        assertTrue("$picture $tile", tile.bottom - tile.top < 56.dp)
    }

    @Test
    fun `a tap to focus is tried once more when the camera could not focus`() {
        connect()
        show()
        waitForPicture()
        client.status.value = client.status.value.copy(focus = FocusState.Failed)
        compose.onNodeWithContentDescription("Live view from the camera").performTouchInput { click(center) }
        // The time that the camera gets for it only passes when it is told to.
        var looks = 0
        while (client.focused.size < 2 && looks++ < 100) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(100))
            Thread.sleep(20)
            compose.waitForIdle()
        }
        assertEquals(2, client.focused.size)
        assertEquals(client.focused[0], client.focused[1])
    }

    @Test
    fun `remote screen shows settings and sends taps to the camera`() {
        connect()
        show()
        waitForPicture()
        waitFor("f/2.8")
        compose.onNodeWithContentDescription("Live view from the camera").performTouchInput { click(center) }
        compose.waitForIdle()
        save("remote")
        val (x, y) = client.focused.single()
        assertEquals(0.5f, x, 0.01f)
        assertEquals(0.5f, y, 0.01f)
        compose.onNodeWithContentDescription("Take photo").performClick()
        waitFor("no usable memory card")
    }

    @Test
    fun `turning the wheel sends the value it stops on`() {
        connect()
        show()
        waitFor("f/2.8")
        compose.onNodeWithContentDescription("Aperture").performClick()
        waitFor("f/4")
        save("wheel")
        compose.onNodeWithText("f/4").performClick()
        compose.waitUntil(10_000) { client.changes.isNotEmpty() }
        assertEquals(listOf(SettingKind.Aperture to 400L), client.changes)
    }

    @Test
    fun `locked mode offers to take over from the dial`() {
        connect()
        show()
        waitFor("f/2.8")
        compose.onNodeWithContentDescription("Mode").performClick()
        waitFor("Set mode from phone")
        save("mode")
        compose.onNodeWithText("Set mode from phone").performClick()
        compose.waitForIdle()
        assertEquals(listOf(SettingKind.ModeControl to 1L), client.changes)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-xhdpi")
    fun `all settings are listed in groups and open`() {
        connect()
        show()
        waitFor("f/2.8")
        compose.onNodeWithContentDescription("All settings").performClick()
        waitFor("RAW + HEIF")
        save("all-settings")
        compose.onNodeWithText("File format").performClick()
        waitFor("JPEG")
        compose.onNodeWithText("JPEG").performClick()
        compose.waitForIdle()
        assertEquals(listOf(SettingKind.PhotoFormat to 3L), client.changes)
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xhdpi")
    fun `remote screen fits in landscape`() {
        connect()
        show()
        waitForPicture()
        compose.onNodeWithContentDescription("Take photo").assertExists()
        save("remote-landscape")
        // Values are never cut off, and a message leaves the shutter button free.
        client.status.value = client.status.value.copy(zoom = 0.3f, focalLength = 133f)
        waitFor("133 mm")
        client.refusesFocus = true
        compose.onNodeWithContentDescription("Live view from the camera").performTouchInput { click(Offset(width * 0.3f, height * 0.5f)) }
        waitFor("The camera did not accept")
        val message = compose.onNode(hasText("The camera did not accept", substring = true)).fetchSemanticsNode().boundsInRoot
        val shutter = compose.onNodeWithContentDescription("Take photo").fetchSemanticsNode().boundsInRoot
        assertTrue("$message $shutter", !message.overlaps(shutter))
        save("remote-landscape-message")
        // The dial stands upright beside the settings, and turns like the lying one.
        compose.onNodeWithContentDescription("Aperture").performClick()
        waitFor("f/4")
        compose.onNodeWithText("f/4").performClick()
        compose.waitUntil(10_000) { client.changes.isNotEmpty() }
        assertEquals(listOf(SettingKind.Aperture to 400L), client.changes)
        compose.onNodeWithContentDescription("Zoom").performClick()
        compose.waitForIdle()
        save("remote-landscape-zoom")
        // It leaves by itself, so that the picture is free again.
        compose.waitUntil(6_500) { compose.onAllNodes(hasText("The camera did not accept", substring = true)).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun `monitoring tools open`() {
        connect()
        show()
        compose.onNodeWithText("Monitor").performClick()
        waitFor("Focus peaking")
        compose.onNodeWithText("Grid").performClick()
        compose.onNodeWithText("Histogram").performClick()
        compose.onNodeWithText("Waveform").performClick()
        compose.onNodeWithText("False colour").performClick()
        save("monitor")
        compose.onNodeWithText("Waveform").assertIsSelected()
        compose.onNodeWithText("Histogram").assertIsSelected()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        save("monitor-tools")
        compose.onNodeWithText("Monitor").performClick()
        listOf("Histogram", "Waveform", "False colour").forEach { compose.onNodeWithText(it).performClick() }
    }

    @Test
    fun `a recording becomes a take that can be marked and exported`() {
        connect()
        client.status.value = CameraStatus(settings = client.status.value.settings, isRecording = false)
        show()
        waitForPicture()
        compose.onNodeWithText("Good").assertDoesNotExist()
        client.status.value = client.status.value.copy(isRecording = true, recordingSeconds = 0)
        waitFor("Good")
        compose.onNodeWithText("Good").performClick()
        save("recording-marks")
        client.status.value = client.status.value.copy(recordingSeconds = 3)
        android.os.SystemClock.setCurrentTimeMillis(android.os.SystemClock.uptimeMillis() + 3_500)
        compose.onNodeWithContentDescription("Takes").performClick()
        waitFor("Recording on")
        save("takes-recording")
        client.status.value = client.status.value.copy(isRecording = false, recordingSeconds = null)
        waitFor("Marks now belong")
        compose.onNodeWithText("Favourite").performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Scene 1, take 1"))
        save("takes")
        compose.onNodeWithText("Export").performClick()
        waitFor("Which takes")
        save("takes-export")
    }

    @Test
    fun `a video opens in the player with its tools`() {
        val files = listOf("one", "two").map { Uri.fromFile(File(ApplicationProvider.getApplicationContext<CompanionApplication>().cacheDir, "$it.mp4").apply { writeBytes(ByteArray(64)) }) }
        compose.setContent { CompanionTheme { PhotoViewer(files.map { ViewerItem(it, isVideo = true) }) { } } }
        compose.onNodeWithContentDescription("Play video").performClick()
        compose.onNodeWithContentDescription("Shuttle").assertDoesNotExist()
        save("video-plain")
        compose.onNodeWithContentDescription("Tools").performClick()
        compose.onNodeWithContentDescription("Jog wheel, one notch is one frame").assertExists()
        compose.onNodeWithContentDescription("Shuttle").assertExists()
        compose.onNodeWithText("Loop from here").performScrollTo().performClick()
        compose.onNodeWithText("Loop until here").assertExists()
        save("video")
        compose.onNodeWithContentDescription("One frame forward").performClick()
        compose.onAllNodesWithContentDescription("Back").onLast().performClick()
        compose.onNodeWithContentDescription("Shuttle").assertDoesNotExist()
    }

    @Test
    fun `a setting that is only on or off switches when it is tapped again`() {
        client.status.value = CameraStatus(
            settings = listOf(
                CameraSetting(SettingKind.Protune, SettingOption(0, "Off"), listOf(SettingOption(0, "Off"), SettingOption(1, "On"))),
                CameraSetting(SettingKind.Iso, SettingOption(1, "100"), listOf(SettingOption(1, "100"), SettingOption(2, "200"), SettingOption(3, "400"))),
            ),
            quickKinds = setOf(SettingKind.Protune, SettingKind.Iso),
        )
        connect()
        show()
        compose.onNodeWithContentDescription("ISO").performClick()
        compose.onNodeWithContentDescription("Protune").performClick()
        compose.waitForIdle()
        assertTrue("the first tap only chooses it", client.changes.isEmpty())
        compose.onNodeWithContentDescription("Protune").performClick()
        compose.waitUntil(5_000) { SettingKind.Protune to 1L in client.changes }
        compose.onNodeWithContentDescription("ISO").performClick()
        compose.onNodeWithContentDescription("ISO").performClick()
        compose.waitForIdle()
        assertEquals(1, client.changes.size)
    }

    @Test
    fun `an upright picture is as wide as the phone, and accessories are always in reach`() {
        client.tilt = CameraTilt(-92, 32767, 4)
        connect()
        show()
        waitForPicture()
        compose.waitUntil(10_000) { compose.onNodeWithContentDescription("Live view from the camera").fetchSemanticsNode().boundsInRoot.run { height > width } }
        val picture = compose.onNodeWithContentDescription("Live view from the camera").fetchSemanticsNode().boundsInRoot
        assertEquals(compose.onAllNodes(isRoot()).onFirst().fetchSemanticsNode().boundsInRoot.width, picture.width, 2f)
        save("upright-large")
        compose.onNodeWithContentDescription("Accessories").performClick()
        waitFor("DJI Ronin Gimbal")
    }

    @Test
    fun `a shortcut is put together, does its steps, and says where it ended`() {
        client.result = CaptureResult.Captured
        gimbal.state.value = GimbalState.Ready
        connect()
        val repository = show()
        waitForPicture()
        fun until(isTrue: () -> Boolean) = compose.waitUntil(20_000) {
            compose.mainClock.advanceTimeBy(50)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
            isTrue()
        }
        fun tap(text: String) {
            compose.onAllNodesWithText(text).onLast().performScrollTo().performClick()
            compose.waitForIdle()
        }
        compose.onNodeWithContentDescription("Shortcuts").performClick()
        waitFor("Begin with an example")
        save("shortcuts-empty")
        tap("New shortcut")
        waitFor("Add steps below")
        compose.onNodeWithText("Name").performTextInput("Reveal")
        tap("Camera setting")
        tap("Aperture")
        tap("f/4")
        tap("Start recording")
        tap("Gimbal")
        tap("Turn the gimbal to where it points now")
        tap("Camera")
        tap("Take a photo")
        tap("Then")
        tap("Stop recording")
        // Closed steps are one line each. What can be changed shows after a tap.
        compose.onNodeWithText("Begin after").assertDoesNotExist()
        // The one that can be added has the same name, and stands below it.
        compose.onAllNodesWithText("Take a photo").onFirst().performScrollTo().performClick()
        waitFor("Begin after")
        compose.onNodeWithText("Name").performScrollTo()
        save("shortcut-editor")
        until { runBlocking { repository.preferences.shortcuts.first() }.singleOrNull()?.steps?.size == 5 }
        val kept = runBlocking { repository.preferences.shortcuts.first() }.single()
        assertEquals("Reveal", kept.name)
        assertEquals(listOf(listOf(0), listOf(1), listOf(2, 3), listOf(4)), kept.groups)
        tap("Run")
        until { client.recordings == listOf(true, false) }
        assertEquals(listOf(SettingKind.Aperture to 400L), client.changes.toList())
        assertEquals(1, client.photos)
        assertEquals(GimbalAngles(12f, -3f), gimbal.places.first())
        // Without its gimbal, it does not even begin.
        gimbal.state.value = GimbalState.Lost
        compose.onNodeWithContentDescription("Shortcuts").performClick()
        waitFor("Begin with an example")
        save("shortcuts")
        compose.onNodeWithContentDescription("Run Reveal").performClick()
        waitFor("Not started, because of step 3")
        save("shortcut-stopped")
        assertEquals(listOf(true, false), client.recordings.toList())
    }

    @Test
    fun `the gimbal copies how the phone is turned, until it is paused or stopped`() {
        connect()
        val repository = show()
        val aim = MutableStateFlow<GimbalAngles?>(GimbalAngles(100f, 0f))
        repository.phoneAim = kotlinx.coroutines.flow.flow { while (true) { emit(aim.value); delay(20) } }
        gimbal.state.value = GimbalState.Ready
        waitForPicture()
        openGimbal()
        compose.onNodeWithText("Use phone").performClick()
        waitFor("The gimbal copies your phone")
        repeat(10) { until("runs") { true }; compose.mainClock.advanceTimeBy(50); org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) }
        assertTrue("${gimbal.moves}", gimbal.moves.all { it == 0f to 0f })
        aim.value = GimbalAngles(120f, 5f)
        until("turns right and up") { gimbal.moves.any { it.first > 0.2f && it.second > 0.05f } }
        save("phone-steers")
        aim.value = GimbalAngles(120f, 5f, 25f)
        until("leans to the right") { gimbal.leans.any { it > 0.1f } }
        compose.onNodeWithContentDescription("Rotate the picture with the phone").performClick()
        until("stays level") { gimbal.leans.last() == 0f }
        compose.onNodeWithContentDescription("Rotate the picture with the phone").performClick()
        aim.value = GimbalAngles(120f, 5f)
        compose.onNodeWithText("Pause").performClick()
        until("pauses") { gimbal.moves.last() == 0f to 0f }
        gimbal.moves.clear()
        aim.value = GimbalAngles(60f, -20f)
        repeat(20) { org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) }
        // However it was held meanwhile, the gimbal goes on from where it is.
        compose.onNodeWithText("Go on").performClick()
        repeat(20) { org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) }
        assertTrue("${gimbal.moves}", gimbal.moves.all { it == 0f to 0f })
        // Back in its middle, that is where it belongs to however the phone is held by then.
        compose.onNodeWithContentDescription("Centre the gimbal").performClick()
        waitFor("Going back to the middle…")
        aim.value = GimbalAngles(10f, 30f)
        until("is centred") { gimbal.centred == 1 }
        until("goes on") { compose.onAllNodesWithText("The gimbal copies your phone").fetchSemanticsNodes().isNotEmpty() }
        gimbal.moves.clear()
        repeat(20) { org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) }
        assertTrue("${gimbal.moves}", gimbal.moves.all { it == 0f to 0f })
        aim.value = GimbalAngles(-10f, 30f)
        until("turns left") { gimbal.moves.any { it.first < -0.2f } }
        compose.onNodeWithText("Stop").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("The gimbal copies your phone").assertDoesNotExist()
    }

    @Test
    fun `a movement is recorded, repeated, and used in a shortcut`() {
        connect()
        val repository = show()
        gimbal.state.value = GimbalState.Ready
        gimbal.report.value = GimbalReport(GimbalAngles(0f, 0f), batteryPercent = 76)
        waitForPicture()
        openGimbal()
        openPage("Movements")
        compose.onNodeWithText("● Record").performScrollTo().performClick()
        fun wait(millis: Long) = repeat((millis / 50).toInt()) { compose.mainClock.advanceTimeBy(50); org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) }
        listOf(5f, 15f, 25f, 30f).forEach { wait(1_000); gimbal.report.value = GimbalReport(GimbalAngles(it, it / 5), batteryPercent = 76) }
        save("movement-recording")
        compose.onNodeWithText("Stop  0:0", substring = true).performScrollTo().performClick()
        // Its places are on the line, and can be changed like those that were put there by hand.
        until("has places") { compose.onAllNodesWithContentDescription("Position 2").fetchSemanticsNodes().isNotEmpty() }
        save("movements")
        compose.onNode(hasText("Save") and hasClickAction()).performScrollTo().performClick()
        compose.onAllNodes(hasText("Save") and hasClickAction()).onLast().performClick()
        until("saved") { runBlocking { repository.preferences.movements.first() }.isNotEmpty() }
        val kept = runBlocking { repository.preferences.movements.first() }.single()
        assertEquals("Movement 1", kept.name)
        assertEquals(0f to 30f, kept.points.first().angles.pan to kept.points.last().angles.pan)
        assertEquals(4f, kept.seconds, 1.1f)
        compose.onNodeWithText("Clear").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Position 2").assertDoesNotExist()
        compose.onNodeWithText("Movement 1").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Position 2").assertExists()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        compose.onNodeWithContentDescription("Shortcuts").performClick()
        waitFor("Begin with an example")
        compose.onNodeWithText("New shortcut").performScrollTo().performClick()
        compose.onNodeWithText("Gimbal").performScrollTo().performClick()
        compose.onNodeWithText("Repeat Movement 1").performScrollTo().performClick()
        compose.onNodeWithText("Time").performScrollTo().performClick()
        save("shortcut-time")
        compose.onNodeWithText("Repeat the steps above").performScrollTo().performClick()
        waitFor("Repeat the last step, 3 times in all")
        save("shortcut-movement")
        until("kept") { runBlocking { repository.preferences.shortcuts.first() }.any { it.steps.size == 2 && it.steps[0].action is app.jobersi10.cameracompanion.core.StepAction.Move } }
    }

    @Test
    fun `a shortcut waits for a tap, and changes a setting step by step`() {
        client.result = CaptureResult.Captured
        connect()
        val repository = show()
        waitForPicture()
        finish {
            repository.preferences.changeShortcuts {
                listOf(app.jobersi10.cameracompanion.core.Shortcut("1", "Wait", listOf(
                    app.jobersi10.cameracompanion.core.StepAction.WaitFor(app.jobersi10.cameracompanion.core.Cue.Tap), app.jobersi10.cameracompanion.core.StepAction.Photos(3, 1f),
                    app.jobersi10.cameracompanion.core.StepAction.Ramp(SettingKind.Aperture, "f/4", 2f),
                ).map { app.jobersi10.cameracompanion.core.ShortcutStep(it) }))
            }
        }
        compose.onNodeWithContentDescription("Shortcuts").performClick()
        waitFor("Begin with an example")
        compose.onNodeWithContentDescription("Run Wait").performClick()
        waitFor("Wait until I tap")
        repeat(40) { org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) }
        save("shortcut-waits")
        assertEquals(0, client.photos)
        compose.onNodeWithText("Go on").performClick()
        until("three photos") { client.photos == 3 }
        until("ends at the aperture") { client.changes.lastOrNull() == SettingKind.Aperture to 400L }
        assertTrue("through what lies between: ${client.changes}", client.changes.size >= 1)
    }

    @Test
    fun `in manual focus the dial is the ring of the lens, and marks are pulled to`() {
        connect()
        show()
        waitForPicture()
        client.status.update { it.copy(canTurnFocus = true) }
        compose.onNodeWithContentDescription("Focus").performClick()
        waitFor("Near")
        save("focus-dial")
        val ring = compose.onNodeWithContentDescription("Focus ring. Drag to focus.")
        ring.performTouchInput { swipe(centerLeft, centerRight, 300) }
        compose.waitUntil(5_000) { client.focusSteps.isNotEmpty() && client.focusSteps.all { it == 2 } }
        compose.onNodeWithContentDescription("Focus points").performClick()
        waitFor("Tap something")
        compose.waitForIdle()
        compose.onAllNodesWithContentDescription("Mark this focus").onLast().performClick()
        waitFor("Point 1, in focus now")
        val there = client.focusSteps.sum()
        compose.onAllNodesWithContentDescription("Focus ring. Drag to focus.").onLast().performTouchInput { swipe(centerRight, centerLeft, 300) }
        compose.waitUntil(5_000) { client.focusSteps.sum() < there }
        waitFor("Point 1")
        compose.onAllNodesWithContentDescription("Mark this focus").onLast().performClick()
        waitFor("Point 2, in focus now")
        save("focus-points")
        compose.onAllNodesWithContentDescription("Point 1").onLast().performClick()
        compose.onNodeWithText("Go").performClick()
        compose.waitUntil(10_000) { compose.mainClock.advanceTimeBy(50); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)); client.focusSteps.sum() == there }
        // The autofocus moves the lens without counting, so the marks go.
        client.status.update { it.copy(canTurnFocus = false) }
        compose.waitUntil(5_000) { compose.waitForIdle(); compose.onAllNodes(hasText("Point 1", substring = true)).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun `a preview goes to all places without staying anywhere, and points are made below the live view`() {
        connect()
        val repository = show()
        gimbal.state.value = GimbalState.Ready
        waitForPicture()
        client.status.update { it.copy(canTurnFocus = true) }
        compose.onNodeWithContentDescription("Focus").performClick()
        waitFor("Near")
        repeat(3) { compose.onNodeWithContentDescription("Mark this focus").performClick(); compose.waitForIdle() }
        compose.onNodeWithContentDescription("Point 3").assertExists()
        compose.onNodeWithContentDescription("Play all points").assertExists()
        save("focus-bar")
        val camera = CameraViewModel(repository)
        listOf(GimbalAngles(0f, 0f), GimbalAngles(40f, 5f), GimbalAngles(0f, 10f)).forEach { gimbal.report.value = GimbalReport(it); camera.addWaypoint() }
        camera.waypoints.value.indices.forEach { camera.changeWaypoint(it) { place -> place.copy(moveSeconds = 60, staySeconds = 30) } }
        camera.startRoute(isPreview = true)
        // In real time, and far sooner than the two minutes that the way itself takes.
        until("is at the last place") { gimbal.places.lastOrNull() == GimbalAngles(0f, 10f) }
        assertTrue("a preview is not recorded", client.recordings.isEmpty())
    }

    @Test
    fun `a tapped focus point is found again by tapping it for the user, and the ring counts on from there`() {
        connect()
        val repository = show()
        waitForPicture()
        client.status.update { it.copy(canTurnFocus = true) }
        val viewModel = CameraViewModel(repository)
        fun waitUntil(condition: () -> Boolean) = compose.waitUntil(10_000) {
            compose.mainClock.advanceTimeBy(50); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); condition()
        }
        waitUntil { viewModel.status.value.canTurnFocus }
        viewModel.focusAt(0.2f, 0.4f)
        viewModel.addFocusMark()
        viewModel.focusAt(0.8f, 0.6f)
        viewModel.turnFocus(3, isFine = false)
        waitUntil { client.focusSteps.size == 3 }
        viewModel.addFocusMark()
        client.focused.clear()
        client.focusSteps.clear()
        viewModel.pullTo(0)
        waitUntil { client.focused.toList() == listOf(0.2f to 0.4f) && viewModel.pullingTo.value == null }
        assertTrue(client.focusSteps.isEmpty())
        viewModel.pullTo(1)
        waitUntil { client.focused.last() == 0.8f to 0.6f && client.focusSteps.size == 3 && viewModel.pullingTo.value == null }
        assertEquals(6, client.focusSteps.sum())
    }

    @Test
    fun `the zoom rocker zooms while it is held and always stops`() {
        connect()
        client.status.value = client.status.value.copy(zoom = 0.3f, focalLength = 70f, zoomScale = 1.4f)
        show()
        waitForPicture()
        compose.onNodeWithContentDescription("Zoom. Hold towards one side.").assertDoesNotExist()
        compose.onNodeWithContentDescription("Zoom").performClick()
        compose.onNodeWithContentDescription("Zoom. Hold towards one side.").performTouchInput { down(center.copy(x = width * 0.95f)) }
        compose.waitUntil(5_000) { client.zooms.lastOrNull() == 1 }
        assertTrue(compose.onAllNodesWithText("70 mm · 1.4x").fetchSemanticsNodes().isNotEmpty())
        save("zoom")
        compose.onNodeWithContentDescription("Zoom. Hold towards one side.").performTouchInput { up() }
        compose.waitUntil(5_000) { client.zooms.lastOrNull() == 0 }
    }

    @Test
    fun `editing covers the whole app and goes on where it was left`() {
        val application = ApplicationProvider.getApplicationContext<CompanionApplication>()
        val file = File(application.cacheDir, "stay.jpg").apply { writeBytes(client.picture(Color.rgb(40, 50, 45))) }
        val repository = CameraRepository(application, client, gimbal, setup, hands)
        val library = LibraryViewModel(application)
        val camera = CameraViewModel(repository)
        val import = ImportViewModel(repository)
        compose.setContent { CompanionApp(camera, import, library, SetupViewModel(repository), emptyList()) { } }
        library.open(OpenViewer(listOf(ViewerItem(Uri.fromFile(file))), 0))
        waitFor("Edit")
        compose.onNodeWithText("Edit").performClick()
        waitFor("Auto")
        // Where the navigation bar is, a tap must not reach it.
        compose.onAllNodes(isRoot()).onFirst().performTouchInput { click(Offset(width * 0.6f, height - 20f)) }
        compose.waitForIdle()
        compose.onNodeWithText("Auto").assertExists()
        compose.onNodeWithText("Auto").performClick()
        waitFor("Strength")
        compose.onNodeWithContentDescription("Undo").assertIsEnabled()
        // Nothing is kept without asking. What is kept is there again, with every step.
        compose.onNodeWithContentDescription("Close").performClick()
        waitFor("Keep your edits?")
        save("editor-leave")
        compose.onNodeWithText("Keep").performClick()
        compose.onNodeWithText("Edit").performClick()
        waitFor("Auto")
        compose.onNodeWithContentDescription("Undo").assertIsEnabled()
        compose.onNodeWithText("Save").assertIsEnabled()
        // Nothing new, so nothing is asked.
        compose.onNodeWithContentDescription("Close").performClick()
        compose.onNodeWithText("Keep your edits?").assertDoesNotExist()
        compose.onNodeWithText("Edit").performClick()
        waitFor("Auto")
        compose.onNodeWithContentDescription("Undo").performClick()
        compose.onNodeWithContentDescription("Close").performClick()
        compose.onNodeWithText("Discard").performClick()
        compose.onNodeWithText("Edit").performClick()
        waitFor("Auto")
        until("the edits that were kept are still there") { compose.onAllNodes(hasText("Save") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `adding and removing are on the page for selecting from the beginning`() {
        val application = ApplicationProvider.getApplicationContext<CompanionApplication>()
        val file = File(application.cacheDir, "select.jpg").apply { writeBytes(client.picture(Color.rgb(40, 50, 45))) }
        val repository = CameraRepository(application, client, gimbal, setup, hands)
        val library = LibraryViewModel(application)
        compose.setContent { CompanionApp(CameraViewModel(repository), ImportViewModel(repository), library, SetupViewModel(repository), emptyList()) { } }
        library.open(OpenViewer(listOf(ViewerItem(Uri.fromFile(file))), 0))
        waitFor("Edit")
        compose.onNodeWithText("Edit").performClick()
        waitFor("Auto")
        compose.onNode(hasText("Select") and isSelectable()).performScrollTo().performClick()
        waitFor("+ Add")
        compose.onNodeWithText("− Remove").assertIsNotEnabled()
        save("editor-select-start")
        compose.onAllNodes(isRoot()).onFirst().performTouchInput { click(Offset(width * 0.5f, height * 0.4f)) }
        waitFor("Done")
        compose.onNodeWithText("Done").performClick()
        // What was selected is still there, and both go on with it.
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("− Remove") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        save("editor-select-more")
        compose.onNodeWithText("− Remove").performClick()
        waitFor("Tap or swipe over what should be removed")
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("+ Add").performClick()
        waitFor("Tap or swipe over what should be added")
    }

    @Test
    fun `full screen shows only the picture and one button brings the rest back`() {
        connect()
        show()
        waitForPicture()
        compose.onNodeWithContentDescription("Full screen").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Import").assertDoesNotExist()
        compose.onNodeWithContentDescription("Take photo").assertExists()
        save("full-screen")
        compose.onNodeWithContentDescription("Hide buttons").performClick()
        compose.onNodeWithContentDescription("Take photo").assertDoesNotExist()
        save("full-screen-clean")
        compose.onNodeWithContentDescription("Show buttons").performClick()
        compose.onNodeWithContentDescription("Leave full screen").performClick()
        compose.onNodeWithText("Import").assertExists()
    }

    @Test
    fun `picture turns with the camera and can be turned by hand`() {
        client.tilt = CameraTilt(-92, 32767, 4)
        connect()
        show()
        waitForPicture()
        fun isUpright() = compose.onNodeWithContentDescription("Live view from the camera").fetchSemanticsNode().size
            .let { it.height > it.width }
        compose.waitUntil(10_000) { isUpright() }
        save("upright")
        compose.onNodeWithContentDescription("Monitor").performClick()
        compose.onNodeWithText("0°").performScrollTo().performClick()
        save("rotation")
        compose.waitUntil(10_000) { !isUpright() }
        // The choice is stored, and other tests expect the default.
        compose.onAllNodes(hasText("Auto")).onLast().performClick()
        compose.waitUntil(10_000) { isUpright() }
    }

    @Test
    fun `drive modes show symbols and send the full choice`() {
        connect()
        show()
        waitFor("f/2.8")
        compose.onNodeWithContentDescription("Drive").performClick()
        waitFor("10 s")
        save("drive")
        compose.onNodeWithText("10 s").performClick()
        compose.waitUntil(10_000) { client.changes.isNotEmpty() }
        assertEquals(listOf(SettingKind.DriveMode to 229380L), client.changes)
    }

    @Test
    fun `the stick has a speed for each direction, and glides on with smoothing`() {
        connect()
        show()
        gimbal.state.value = GimbalState.Ready
        openGimbal()
        fun set(name: String, value: Float) = compose.onNodeWithContentDescription(name).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
        set("Pan", 30f)
        set("Tilt", 50f)
        // Neither change undid the other, and none of the three speeds fits any more.
        fun chosen() = compose.onAllNodes(isSelected()).fetchSemanticsNodes().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
        until("no common speed") { chosen().none { it.startsWith("Stick speed") } }
        save("gimbal-feel")
        val pad = compose.onNodeWithContentDescription("Move by hand")
        pad.performScrollTo().performTouchInput { down(center); moveTo(center.copy(x = width * 0.8f)) }
        until("turns at its own speed") { gimbal.moves.lastOrNull()?.first?.let { it in 0.28f..0.31f } == true }
        pad.performTouchInput { up() }
        until("stops") { gimbal.moves.last() == 0f to 0f }
        set("Smoothing", 60f)
        pad.performScrollTo().performTouchInput { down(center); moveTo(center.copy(x = width * 0.8f)) }
        until("gets there softly") { gimbal.moves.last().first > 0.28f }
        gimbal.moves.clear()
        pad.performTouchInput { up() }
        until("comes to rest") { gimbal.moves.lastOrNull() == 0f to 0f }
        assertTrue("${gimbal.moves}", gimbal.moves.count { it.first > 0f } >= 5)
        pad.performScrollTo().performTouchInput { down(center); moveTo(center.copy(y = height * 0.8f)) }
        until("tilts at its own speed") { gimbal.moves.last().second in -0.51f..-0.48f }
        pad.performTouchInput { up() }
        until("rests again") { gimbal.moves.last() == 0f to 0f }
    }

    @Test
    fun `whatever keeps the gimbal from moving is said, and one direction can be centred`() {
        val camera = CameraViewModel(CameraRepository(ApplicationProvider.getApplicationContext(), client, gimbal, ScriptedSetup()) { emptyList() })
        fun told(text: Int, act: () -> Unit) {
            act()
            assertEquals(text, camera.problem.value)
        }
        told(R.string.gimbal_hindrance_off) { camera.startRoute() }
        gimbal.state.value = GimbalState.Ready
        told(R.string.moves_too_few) { camera.startRoute() }
        gimbal.report.value = GimbalReport(GimbalAngles(50f, 20f, 8f), isAsleep = true)
        told(R.string.gimbal_hindrance_asleep) { camera.centerAxis(GimbalAxis.Pan) }
        gimbal.report.value = GimbalReport(GimbalAngles(50f, 20f, 8f))
        camera.setTracking(true)
        told(R.string.gimbal_hindrance_following) { camera.onController(1f, 0f, 0f) }
        camera.centerAxis(GimbalAxis.Tilt)
        assertTrue("whoever is followed waits", camera.tracking.value.run { isOn && isPaused })
        until("is centred") { gimbal.places.lastOrNull() == GimbalAngles(50f, 0f, 8f) }
    }

    @Test
    fun `the right stick of a controller rotates, but nobody takes the gimbal from whoever is followed`() {
        gimbal.state.value = GimbalState.Ready
        val camera = CameraViewModel(CameraRepository(ApplicationProvider.getApplicationContext(), client, gimbal, ScriptedSetup()) { emptyList() })
        camera.onController(0f, 0f, 1f)
        until("rotates") { gimbal.leans.lastOrNull() == 1f }
        assertTrue("${gimbal.moves}", gimbal.moves.none { it != 0f to 0f })
        camera.onController(0f, 0f, 0f)
        until("stops") { gimbal.leans.last() == 0f }
        camera.setTracking(true)
        gimbal.leans.clear()
        camera.onController(1f, 1f, 1f)
        repeat(10) { org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) }
        assertTrue("${gimbal.leans}", gimbal.leans.none { it != 0f })
    }

    @Test
    fun `the gimbal follows a path of places, each with its own time`() {
        connect()
        show()
        gimbal.state.value = GimbalState.Ready
        openGimbal()
        save("gimbal-main")
        val beside = listOf("Use phone", "Centre", "Push mode", "Sleep").map { name -> compose.onAllNodes(hasText(name) and SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)).onFirst().fetchSemanticsNode().boundsInRoot }
        beside.forEach { assertEquals("names with two lines do not push the others", beside.first().height, it.height, 1f) }
        val pad = compose.onNodeWithContentDescription("Move by hand", substring = true).fetchSemanticsNode().boundsInRoot
        assertEquals("beside the middle of the ring", pad.center.y, (beside[0].top + beside[1].bottom) / 2, 2f)
        compose.onNodeWithText("Push mode").performClick()
        assertTrue(gimbal.isPushModeOn)
        openPage("Setup")
        save("gimbal-options")
        openPage("Movements")
        val add = compose.onNodeWithContentDescription("Add the current position")
        add.performScrollTo().performClick()
        gimbal.report.value = GimbalReport(GimbalAngles(40f, 5f))
        add.performScrollTo().performClick()
        compose.onNodeWithContentDescription("Move from position 1").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        gimbal.report.value = GimbalReport(GimbalAngles(-20f, 14f))
        waitFor("Start, 2 s")
        compose.onNodeWithContentDescription("Position 1").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Hold time").assertExists()
        compose.onNodeWithContentDescription("Move to position 2").performScrollTo()
        save("gimbal-path-times")
        compose.onNodeWithText("Start, 2 s").performScrollTo()
        save("gimbal-path")
        compose.onNodeWithText("Start, 2 s").performClick()
        until("is on its way") { compose.onAllNodesWithText("Moving to the first position").fetchSemanticsNodes().isNotEmpty() }
        assertTrue("nothing is recorded yet", client.recordings.isEmpty())
        until("records") { client.recordings.toList() == listOf(true) }
        until("says how far it is") { compose.onAllNodes(hasText("/ 0:02", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        // The page lies below the picture, so that both can be seen.
        compose.onNodeWithContentDescription("Live view from the camera").assertExists()
        save("gimbal-moving")
        until("arrives") { gimbal.places.size >= 2 }
        assertEquals(listOf(GimbalAngles(12f, -3f), GimbalAngles(40f, 5f)), gimbal.places.toList())
        until("stops recording") { client.recordings.toList() == listOf(true, false) }
    }

    @Test
    fun `paused after a hand has steered, the face has the frame, and stays where it is when it goes on`() {
        client.boxes = listOf(FocusBox(BoxKind.Face, true, 0.7f, 0.5f, 0.1f, 0.2f))
        connect()
        show()
        raised = listOf(Hand(0.3f, 0.6f, 0.3f, 0.4f))
        gimbal.state.value = GimbalState.Ready
        waitForPicture()
        openGimbal()
        openPage("Follow")
        compose.onNodeWithText("Hand signs").performScrollTo().performClick()
        fun waitUntil(what: String, condition: () -> Boolean) {
            var looks = 0
            while (!condition()) {
                assertTrue(what, looks++ < 100)
                ShadowSystemClock.advanceBy(Duration.ofMillis(100))
                Thread.sleep(60)
                compose.waitForIdle()
            }
        }
        waitUntil("turns to the hand") { gimbal.moves.any { it.first < 0f } }
        raised = emptyList()
        compose.onNodeWithContentDescription("Pause following").performClick()
        waitUntil("holds on to the face") { 0.7f to 0.5f in client.focused }
        var pause = 0
        waitUntil("stays paused") { pause++ > 10 }
        gimbal.moves.clear()
        compose.onNodeWithContentDescription("Resume following").performClick()
        pause = 0
        waitUntil("goes on") { pause++ > 50 }
        assertTrue("${gimbal.moves.toSet()}", gimbal.moves.none { abs(it.first) > 0.03f })
    }

    @Test
    fun `a palm turns the gimbal, and a peace sign follows the face next to it, once hand signs are turned on`() {
        client.boxes = listOf(FocusBox(BoxKind.Face, true, 0.6f, 0.5f, 0.1f, 0.2f))
        connect()
        val repository = show()
        raised = listOf(Hand(0.3f, 0.6f, 0.3f, 0.4f))
        gimbal.state.value = GimbalState.Ready
        waitForPicture()
        openGimbal()
        assertTrue(gimbal.moves.none { it.first != 0f })
        finish { repository.preferences.setSignKeepsPlace(false) }
        openPage("Follow")
        save("gimbal-following")
        compose.onNodeWithText("Hand signs").performScrollTo().performClick()
        // The time that the hand has to be held up only passes when it is told to.
        fun waitUntil(what: String, condition: () -> Boolean) {
            var looks = 0
            while (!condition()) {
                assertTrue(what, looks++ < 100)
                ShadowSystemClock.advanceBy(Duration.ofMillis(100))
                Thread.sleep(60)
                compose.waitForIdle()
            }
        }
        // The hand is left of the middle, the face right of it.
        waitUntil("turns to the hand") { gimbal.moves.any { it.first < 0f } }
        assertTrue(gimbal.moves.none { it.first > 0f })
        save("hand-steers")
        // Once the hand is closed, it stays where it is, wherever that hand goes.
        raised = listOf(Hand(0.3f, 0.6f, 0.3f, 0.4f, HandSign.Closed))
        waitUntil("stands still") { gimbal.moves.takeLast(5).let { last -> last.size == 5 && last.all { it == 0f to 0f } } }
        gimbal.moves.clear()
        raised = listOf(Hand(0.1f, 0.6f, 0.1f, 0.4f, HandSign.Closed))
        var looks = 0
        waitUntil("a few more looks") { looks++ > 15 }
        assertTrue("${gimbal.moves.toSet()}", gimbal.moves.all { it == 0f to 0f })
        raised = emptyList()
        raised = listOf(Hand(0.75f, 0.5f, 0.75f, 0.3f, HandSign.Peace))
        gimbal.moves.clear()
        waitUntil("chooses the face") { 0.6f to 0.5f in client.focused }
        // The face is right of the middle, and that is where it belongs.
        waitUntil("turns to the face") { gimbal.moves.any { it.first > 0f } }
        save("raised-hand")
        // Taken down and shown again, it pauses. Once more, and it goes on.
        fun again(what: String, isPaused: Boolean) {
            raised = emptyList()
            var pause = 0
            waitUntil("hand down") { pause++ > 35 }
            raised = listOf(Hand(0.75f, 0.5f, 0.75f, 0.3f, HandSign.Peace))
            waitUntil(what) { compose.onAllNodesWithContentDescription("Resume following").fetchSemanticsNodes().isNotEmpty() == isPaused }
        }
        again("pauses", isPaused = true)
        again("goes on", isPaused = false)
        // Stopped is stopped, as long as no hand asks for more.
        val closes = SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)
        compose.mainClock.advanceTimeBy(12_000)
        waitUntil("the message is gone") { compose.onAllNodes(closes).fetchSemanticsNodes().size == 1 }
        compose.onNode(closes).performSemanticsAction(SemanticsActions.Dismiss)
        compose.waitForIdle()
        raised = emptyList()
        compose.onNodeWithContentDescription("Stop following").performClick()
        compose.waitForIdle()
        gimbal.moves.clear()
        looks = 0
        waitUntil("nothing happens") { looks++ > 30 }
        assertTrue("${gimbal.moves.toSet()}", gimbal.moves.none { it != 0f to 0f })
        raised = listOf(Hand(0.75f, 0.5f, 0.75f, 0.3f, HandSign.Peace))
        waitUntil("a hand sign starts it again") { gimbal.moves.any { it != 0f to 0f } }
        raised = emptyList()
        compose.onNodeWithContentDescription("Stop following").performClick()
        compose.waitForIdle()
        gimbal.moves.clear()
        compose.onNodeWithContentDescription("Follow the nearest face").performClick()
        waitUntil("the button does as well") { gimbal.moves.any { it != 0f to 0f } }
        save("follow-stop")
        finish { repository.preferences.setRaisedHand(false) }
    }

    @Test
    fun `the import page shows the card although following goes on in other menus, and following returns after it`() {
        connect()
        val repository = show()
        gimbal.state.value = GimbalState.Ready
        waitForPicture()
        finish { repository.preferences.setLeaveMode(LeaveMode.KeepGoing) }
        openGimbal()
        openPage("Follow")
        compose.onNodeWithText("Start following").performClick()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        openTab("Settings")
        compose.waitUntil(10_000) { compose.waitForIdle(); repository.unseenLive.isOn.value }
        openTab("Import")
        waitFor("Select new")
        openTab("Settings")
        compose.waitUntil(10_000) { compose.waitForIdle(); repository.unseenLive.isOn.value && !repository.isCardOpen.value }
        finish { repository.preferences.setLeaveMode(LeaveMode.Stop) }
    }

    @Test
    fun `turning the gimbal while it follows chooses a new place for the subject, which it keeps`() {
        connect()
        val repository = CameraRepository(ApplicationProvider.getApplicationContext<CompanionApplication>(), client, gimbal, setup, hands)
        val camera = CameraViewModel(repository)
        compose.setContent { CompanionApp(camera, ImportViewModel(repository), LibraryViewModel(ApplicationProvider.getApplicationContext()), SetupViewModel(repository), emptyList()) { } }
        gimbal.state.value = GimbalState.Ready
        waitForPicture()
        camera.setTracking(true)
        fun waitUntil(what: String, condition: () -> Boolean) {
            var looks = 0
            while (!condition()) {
                assertTrue("$what, place ${camera.tracking.value.framing}, subject ${camera.tracking.value.subject}", looks++ < 150)
                ShadowSystemClock.advanceBy(Duration.ofMillis(60))
                Thread.sleep(40)
                compose.waitForIdle()
            }
        }
        // The white circle sits right of the middle.
        camera.focusAt(0.625f, 0.5f)
        waitUntil("follows") { gimbal.moves.any { it.first > 0f } }
        camera.moveGimbal(-0.4f, 0f)
        gimbal.moves.clear()
        camera.moveGimbal(0f, 0f)
        waitUntil("takes the new place") { camera.tracking.value.framing.x > 0.58f }
        assertTrue("does not fight the hand: ${gimbal.moves.toSet()}", gimbal.moves.none { it.first > 0.02f })
        // The place from the menu is untouched, and returns with a tap on it.
        assertEquals(0.5f, finish { repository.preferences.framing.first() }.x)
        camera.setFraming(app.jobersi10.cameracompanion.core.Framing())
        waitUntil("goes back") { gimbal.moves.any { it.first > 0f } }
        camera.setTracking(false)
    }

    @Test
    fun `calibration asks first and shows its progress`() {
        connect()
        show()
        gimbal.state.value = GimbalState.Ready
        openGimbal()
        openPage("Setup")
        compose.onNodeWithText("Calibrate").performScrollTo().performClick()
        assertEquals(null, gimbal.report.value.calibrationPercent)
        compose.onNodeWithText("Start").performClick()
        waitFor("Calibrating, 40%")
        save("gimbal-calibrating")
        gimbal.report.value = gimbal.report.value.copy(calibrationPercent = null)
        compose.onNodeWithText("Calibrate").assertExists()
    }

    @Test
    fun `gimbal goes to sleep and wakes up again`() {
        connect()
        show()
        gimbal.state.value = GimbalState.Ready
        openGimbal()
        compose.onNodeWithText("Sleep").performClick()
        compose.onNodeWithText("Use phone").assertDoesNotExist()
        save("gimbal-asleep")
        compose.onNodeWithText("Wake up").performClick()
        compose.onNodeWithText("Use phone").assertExists()
    }

    @Test
    fun `the page of the gimbal moves with the finger, and covers everything only once it is pulled all the way up`() {
        connect()
        show()
        gimbal.state.value = GimbalState.Ready
        waitForPicture()
        val shutter = compose.onNodeWithContentDescription("Take photo").fetchSemanticsNode().boundsInRoot
        openGimbal()
        compose.waitForIdle()
        val handle = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
        fun top() = handle.fetchSemanticsNode().boundsInRoot.top
        fun bottom() = compose.onNodeWithText("Setup").fetchSemanticsNode().boundsInRoot.bottom
        val below = top()
        assertTrue("$below below the picture, ${bottom()} above the shutter button", below > compose.onNodeWithContentDescription("Live view from the camera").fetchSemanticsNode().boundsInRoot.bottom - 2 && bottom() > below)
        compose.onNodeWithContentDescription("Take photo").assertDoesNotExist()
        compose.onNodeWithContentDescription("Start recording").assertExists()
        handle.performTouchInput { down(center); moveBy(Offset(0f, -viewConfiguration.touchSlop)); moveBy(Offset(0f, -120f)) }
        compose.waitForIdle()
        assertEquals("below the finger", below - 120f, top(), 4f)
        save("gimbal-pulled")
        handle.performTouchInput { moveBy(Offset(0f, -below * 0.6f)); up() }
        compose.waitForIdle()
        assertTrue("all the way up", top() <= compose.onNodeWithContentDescription("Live view from the camera").fetchSemanticsNode().boundsInRoot.top + 2)
        save("gimbal-full")
        openPage("Follow")
        save("gimbal-full-follow")
        openPage("Movements")
        save("gimbal-full-moves")
        handle.performTouchInput { swipe(center, center + Offset(0f, below * 0.7f), 400) }
        compose.waitForIdle()
        assertEquals("below the picture again", below, top(), 2f)
        handle.performTouchInput { swipe(center, center + Offset(0f, 300f), 300) }
        compose.waitForIdle()
        handle.assertDoesNotExist()
        assertEquals("the shutter button is back", shutter, compose.onNodeWithContentDescription("Take photo").fetchSemanticsNode().boundsInRoot)
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-xhdpi")
    fun `the page of the gimbal stands beside the picture when the phone lies on its side`() {
        connect()
        show()
        gimbal.state.value = GimbalState.Ready
        waitForPicture()
        openGimbal()
        compose.waitForIdle()
        val picture = compose.onNodeWithContentDescription("Live view from the camera").fetchSemanticsNode().boundsInRoot
        assertTrue(compose.onNodeWithContentDescription("Control").fetchSemanticsNode().boundsInRoot.left > picture.center.x)
        save("gimbal-landscape")
        compose.onNodeWithContentDescription("Follow").performClick()
        save("gimbal-landscape-follow")
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performClick()
        compose.waitForIdle()
        save("gimbal-landscape-full-follow")
        openPage("Control")
        save("gimbal-landscape-full")
    }

    @Test
    fun `holding a button beside the stick shows its options, and another one can stand there`() {
        connect()
        val repository = show()
        gimbal.state.value = GimbalState.Ready
        openGimbal()
        compose.onNodeWithText("Use phone").performTouchInput { longClick() }
        waitFor("Movement ratio")
        save("gimbal-tile")
        compose.onNodeWithText("Record move").performClick()
        until("is replaced") { compose.onAllNodesWithText("Use phone").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Record move").assertExists()
        openPage("Setup")
        compose.onNodeWithText("Buttons beside the stick").performScrollTo()
        finish { repository.preferences.setGimbalTiles("") }
    }

    @Test
    fun `a shortcut has a step that keeps the subject at a spot, and asks before it is deleted`() {
        client.boxes = emptyList()
        connect()
        val repository = show()
        gimbal.state.value = GimbalState.Ready
        gimbal.report.value = GimbalReport(GimbalAngles(0f, 0f), batteryPercent = 76)
        waitForPicture()
        finish { repository.preferences.changeShortcuts { listOf(Shortcut("1", "Spot", listOf(ShortcutStep(StepAction.Place(app.jobersi10.cameracompanion.core.Framing(0.3f, 0.5f)))))) } }
        compose.onNodeWithContentDescription("Shortcuts").performClick()
        compose.onNodeWithText("Spot").performScrollTo().performClick()
        compose.onNodeWithText("Keep the subject at a spot").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Position of the subject", substring = true).performScrollTo()
        save("shortcut-place")
        compose.onNodeWithText("Delete").performScrollTo().performClick()
        compose.onNodeWithText("Really delete?").performScrollTo()
        save("shortcut-delete")
    }

    @Test
    fun `troubleshooting says what to try`() {
        show()
        openSettings("About and help")
        compose.onNodeWithText("Troubleshooting").performScrollTo().performClick()
        compose.onNodeWithText("The gimbal loses the subject").performScrollTo().performClick()
        waitFor("Choose Responsive")
        save("troubleshooting")
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-xhdpi")
    fun `every page has room when the phone lies on its side`() = everyPage("wide")

    @Test
    @Config(qualifiers = "w960dp-h540dp-xhdpi")
    fun `every page has room on a screen such as a television`() = everyPage("tv")

    private fun everyPage(shape: String) {
        val application = ApplicationProvider.getApplicationContext<CompanionApplication>()
        val file = File(application.cacheDir, "wide.jpg").apply { writeBytes(client.picture(Color.rgb(40, 50, 45))) }
        connect()
        val repository = CameraRepository(application, client, gimbal, setup, hands)
        val library = LibraryViewModel(application)
        compose.setContent { CompanionApp(CameraViewModel(repository), ImportViewModel(repository), library, SetupViewModel(repository), emptyList()) { } }
        gimbal.state.value = GimbalState.Ready
        waitForPicture()
        save("$shape-remote")
        openGimbal()
        save("$shape-gimbal")
        compose.onAllNodes(hasText("Movements") or hasContentDescription("Movements")).onFirst().performClick()
        compose.waitForIdle()
        save("$shape-movements")
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        compose.onNodeWithContentDescription("Shortcuts").performClick()
        save("$shape-shortcuts")
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).onFirst().performSemanticsAction(SemanticsActions.Dismiss)
        compose.waitForIdle()
        library.open(OpenViewer(listOf(ViewerItem(Uri.fromFile(file))), 0))
        waitFor("Edit")
        compose.onNodeWithText("Edit").performClick()
        waitFor("Auto")
        save("$shape-editor")
        compose.onNode(hasText("Curves") and isSelectable()).performScrollTo().performClick()
        save("$shape-curves")
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-xhdpi")
    fun `settings and import have room when the phone lies on its side`() {
        show()
        openTab("Settings")
        save("wide-settings")
        compose.onNodeWithText("Import and gallery").performClick()
        compose.waitForIdle()
        save("wide-settings-import")
        connect()
        openTab("Import")
        waitFor("HIF+RAW")
        save("wide-import")
    }

    @Test
    fun `gimbal says when it does not move`() {
        connect()
        show()
        gimbal.state.value = GimbalState.Ready
        gimbal.report.value = GimbalReport(GimbalAngles(12f, -3f), isStuck = true)
        waitFor("Gimbal is not moving")
        openGimbal()
        waitFor("stays still")
        save("gimbal-stuck")
    }

    @Test
    fun `circle selects without opening the photo`() {
        openImport()
        compose.onNodeWithContentDescription("Select DSC1.HIF").performClick()
        compose.onNodeWithContentDescription("Select DSC3.HIF").performClick()
        waitFor("2 selected")
        save("circles")
        compose.onNodeWithText("Import this photo").assertDoesNotExist()
    }

    private fun openImport() {
        connect()
        show()
        openTab("Import")
        waitFor("HIF+RAW")
        compose.waitUntil(10_000) { compose.onAllNodes(hasContentDescription("DSC0.HIF")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `ranges of light and colour are changed by their curves`() {
        var light by androidx.compose.runtime.mutableStateOf<MaskShape>(MaskShape.LightRange(0.5f, 1f, 0.1f))
        var color by androidx.compose.runtime.mutableStateOf<MaskShape>(MaskShape.ColorRange(200, 60, 60))
        val photo = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { for (x in 0 until 64) for (y in 0 until 64) setPixel(x, y, android.graphics.Color.rgb(x * 4, x * 4, x * 4)) }
        compose.setContent { androidx.compose.material3.MaterialTheme { androidx.compose.material3.Surface { androidx.compose.foundation.layout.Column {
            app.jobersi10.cameracompanion.ui.LightCurve(photo, light as MaskShape.LightRange) { light = it }
            app.jobersi10.cameracompanion.ui.ColorCurve(color as MaskShape.ColorRange) { color = it }
        } } } }
        fun drag(curve: String, from: Float, to: Float) {
            compose.onNodeWithContentDescription(curve).performTouchInput { down(Offset(width * from, height / 2f)); moveTo(Offset(width * (from + to) / 2, height / 2f)); moveTo(Offset(width * to, height / 2f)); up() }
            compose.waitForIdle()
        }
        drag("Light range", 0.5f, 0.3f)
        (light as MaskShape.LightRange).let { assertEquals(0.3f, it.from, 0.02f); assertEquals("as soft as before", 0.1f, it.fade, 0.001f) }
        drag("Light range", 1f, 0.7f)
        assertTrue("$light", (light as MaskShape.LightRange).run { until < 1f || fade > 0.1f })
        val reach = (color as MaskShape.ColorRange).reach
        drag("Colour range", 0.01f, 0.4f)
        (color as MaskShape.ColorRange).let { assertTrue("green now: $it", it.green > it.red && it.green > it.blue); assertEquals(reach, it.reach, 0.001f) }
        save("range-curves")
    }

    @Test
    fun `while something loads, its shape is there already`() {
        client.state.value = ConnectionState.Connecting(device, ConnectionStep.entries.last())
        show()
        waitFor("Starting remote control")
        compose.onNodeWithText("Cancel").assertExists()
        save("remote-connecting")
    }

    @Test
    fun `photos that are still looked for stand as empty tiles`() {
        compose.mainClock.autoAdvance = false
        compose.setContent { androidx.compose.material3.MaterialTheme { androidx.compose.material3.Surface { app.jobersi10.cameracompanion.ui.PhotosSkeleton(androidx.compose.foundation.layout.PaddingValues(), 4.dp, "Reading the memory card…") } } }
        compose.onNodeWithText("Reading the memory card…").assertDoesNotExist()
        compose.mainClock.advanceTimeBy(700)
        compose.onNodeWithText("Reading the memory card…").assertExists()
        save("import-reading")
    }

    @Test
    fun `tapping a photo previews it before importing`() {
        openImport()
        compose.onNodeWithContentDescription("DSC0.HIF").performClick()
        waitFor("Import this photo")
        save("preview")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Import this photo").assertDoesNotExist()
    }

    @Test
    fun `a video on the camera can be watched before it is imported`() {
        val clip = CameraFile(901, "C0001.MP4", MediaKind.Video, 900_000_000)
        client.clips = listOf(CameraShot(900, 1_766_500_000_000L, listOf(clip), preview = CameraFile(902, "C0001S03.MP4", MediaKind.Video, 9_000_000)), CameraShot(910, 1_766_490_000_000L, listOf(clip.copy(id = 911, name = "C0002.MP4"))))
        openImport()
        compose.onNodeWithContentDescription("C0001.MP4").performClick()
        waitFor("Import this video")
        save("camera-video-first")
        compose.onNodeWithContentDescription("Play video").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasContentDescription("Pause") or hasText("This cannot be played", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(hasText("The original", substring = true)).assertCountEquals(0)
        save("camera-video")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("C0002.MP4").performClick()
        compose.onNodeWithContentDescription("Play video").performClick()
        waitFor("The original, because")
    }

    @Test
    fun `photos sent from the camera are shown while they arrive`() {
        connect()
        show()
        waitForPicture()
        client.halfWay = CompletableDeferred()
        client.chosen = List(5) { CameraFile(300L + it * 4, "SENT$it.${if (it == 2) "HIF" else "JPG"}", if (it == 2) MediaKind.Heif else MediaKind.Jpeg, 2_000_000) }
        client.status.value = client.status.value.copy(hasChosenPhotos = true)
        waitFor("From your camera")
        waitFor("Importing 1 of 5")
        waitFor("SENT0.JPG")
        compose.waitUntil(10_000) { compose.onAllNodes(hasContentDescription("SENT4.JPG")).fetchSemanticsNodes().isNotEmpty() }
        save("transfer")
        // Hidden, it goes on, and the import page shows how far it is.
        compose.onNodeWithText("Hide").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("From your camera").assertDoesNotExist()
        openTab("Import")
        waitFor("Importing 1 of 5")
        save("transfer-bar")
        compose.onNodeWithText("Importing 1 of 5").performClick()
        waitFor("From your camera")
        // The other one belongs to the page behind it.
        compose.onAllNodesWithText("Cancel").onLast().performClick()
        waitFor("Done")
        save("transfer-end")
        assertEquals("the camera has to hear of it", false, client.wereAllTaken)
    }

    @Test
    fun `a burst is one tile that opens and can be selected whole`() {
        openImport()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription("Burst of 7"))
        compose.waitForIdle()
        save("burst-stack")
        compose.onNodeWithContentDescription("Select Burst of 7").performClick()
        waitFor("7 selected")
        save("burst")
        compose.onNodeWithContentDescription("Select Burst of 7").performClick()
        compose.onNodeWithContentDescription("Burst of 7").performClick()
        // It opens with one picture in full, and the others lie behind it.
        waitFor("Import this photo")
        compose.onAllNodes(hasContentDescription("Back")).onLast().performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasContentDescription("BURST3.JPG")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Select BURST3.JPG").performClick()
        waitFor("1 selected")
        save("burst-open")
        compose.onNodeWithContentDescription("Back").performClick()
        waitFor("1/7")
    }

    @Test
    fun `holding selects and dragging selects more`() {
        openImport()
        val target = compose.onNodeWithContentDescription("DSC4.HIF").fetchSemanticsNode().boundsInRoot.center
        val start = compose.onNodeWithContentDescription("DSC0.HIF").fetchSemanticsNode().boundsInRoot.center
        compose.onAllNodes(isRoot()).onFirst().performTouchInput {
            down(start)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            repeat(10) { moveTo(start + (target - start) * ((it + 1) / 10f)) }
            up()
        }
        waitFor("5 selected")
        save("import")
        compose.onNodeWithContentDescription("DSC4.HIF").performClick()
        waitFor("4 selected")
    }

    @Test
    fun `viewer opens a photo and edits it`() {
        val application = ApplicationProvider.getApplicationContext<CompanionApplication>()
        val file = File(application.cacheDir, "photo.jpg").apply { writeBytes(client.picture(Color.rgb(40, 50, 45))) }
        compose.setContent { CompanionTheme { PhotoViewer(listOf(ViewerItem(Uri.fromFile(file)))) { } } }
        save("viewer")
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Save JPEG as…").assertExists()
        save("save-menu")
        compose.onNodeWithText("Save JPEG as…").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("Edit").performClick()
        waitFor("Auto")
        compose.onNodeWithText("Auto").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Save") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        save("editor")
        fun page(name: String) = compose.onNode(hasText(name) and isSelectable()).performScrollTo().performClick()
        page("Light")
        compose.onNodeWithContentDescription("Exposure").assertExists()
        save("editor-light")
        page("Curves")
        save("editor-curves")
        page("Mixer")
        save("editor-mixer")
        page("Grading")
        save("editor-grading")
        page("Select")
        save("editor-parts")
        compose.onNodeWithText("More").performScrollTo().performClick()
        compose.onNodeWithText("Radial gradient").performClick()
        waitFor("Done")
        /** How much redder than green the photo is on average, where the gradient lies. */
        fun haze(): Int {
            save("editor-radial")
            val picture = android.graphics.BitmapFactory.decodeFile("build/screens/editor-radial.png")
            return (0 until 400).map { picture.getPixel(300 + it % 20 * 4, 660 + it / 20 * 4) }.sumOf { Color.red(it) - Color.green(it) } / 400
        }
        compose.waitUntil(10_000) { haze() > 40 }
        // Longer than it used to be shown.
        Thread.sleep(1_500)
        compose.mainClock.advanceTimeBy(5_000)
        assertTrue("it stays until something is changed", haze() > 40)
        compose.onNodeWithContentDescription("Exposure").performSemanticsAction(SemanticsActions.SetProgress) { it(0.4f) }
        compose.waitUntil(10_000) { haze() < 15 }
        compose.onNodeWithText("Done").performClick()
        page("Crop")
        compose.onNodeWithText("Rotate").performScrollTo().performClick()
        compose.onNodeWithText("4:5").performScrollTo().performClick()
        save("editor-crop")
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Export").performClick()
        waitFor("Longest side")
        save("editor-export")
        compose.onNodeWithText("Save as…").assertIsEnabled()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).onFirst().performSemanticsAction(SemanticsActions.Dismiss)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Reset").performClick()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Undo").performClick()
        compose.onNodeWithText("Save").assertIsEnabled()
    }

    @Test
    fun `the gimbal of last time connects when it is nearby, but not after it was disconnected by hand`() {
        connect()
        val repository = show()
        runBlocking { repository.preferences.setLastGimbal(GimbalDevice("1", "DJI RS4 MINI", true)) }
        waitForPicture()
        assertEquals(GimbalState.Off, gimbal.state.value)
        gimbal.isNearby.value = true
        compose.waitUntil(10_000) { gimbal.state.value == GimbalState.Ready }
        openGimbal()
        openPage("Setup")
        compose.onNodeWithText("Connect automatically").assertIsOn()
        save("gimbal-automatic")
        compose.onNodeWithText("Disconnect").performScrollTo().performClick()
        compose.waitForIdle()
        Thread.sleep(500)
        compose.waitForIdle()
        assertEquals(GimbalState.Off, gimbal.state.value)
    }

    @Test
    fun `gimbal follows the tracked subject to the chosen place`() {
        connect()
        show()
        waitForPicture()
        openGimbal()
        compose.onNodeWithText("Search").performClick()
        waitFor("DJI RS4 MINI")
        save("gimbal-picker")
        compose.onNodeWithText("DJI RS4 MINI").performClick()
        waitFor("Use phone")
        openPage("Follow")
        placeAt(1f / 3, 0.5f)
        compose.onNodeWithText("Camera autofocus").performScrollTo().performClick()
        compose.onNodeWithText("Start following").performScrollTo().performClick()
        // The scripted camera tracks something right of the middle, so the gimbal has to turn right.
        compose.waitUntil(10_000) { gimbal.moves.any { it.first > 0f } }
        save("gimbal")
        assertTrue(gimbal.moves.none { it.first < 0f })
        compose.onNodeWithText("Stop").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(0f to 0f, gimbal.moves.last())
    }

    @Test
    fun `phone follows what was tapped without the camera's help`() {
        client.boxes = emptyList()
        gimbal.state.value = GimbalState.Ready
        connect()
        show()
        waitForPicture()
        openGimbal()
        openPage("Follow")
        compose.onNodeWithText("Start following").performClick()
        save("gimbal-phone")
        compose.waitForIdle()
        assertTrue(gimbal.moves.all { it == 0f to 0f })
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        waitFor("Tap a subject")
        // The white circle sits right of the middle.
        compose.onNodeWithContentDescription("Live view from the camera")
            .performTouchInput { click(Offset(width * 0.72f, height * 0.5f)) }
        waitFor("Following")
        compose.waitUntil(10_000) { gimbal.moves.any { it.first > 0f } }
        save("following")
        compose.onNodeWithContentDescription("Pause following").performClick()
        waitFor("Following is paused")
        compose.waitForIdle()
        gimbal.moves.clear()
        repeat(20) { compose.mainClock.advanceTimeBy(50); compose.waitForIdle() }
        assertTrue(gimbal.moves.none { it.first != 0f })
        save("following-paused")
        compose.onNodeWithContentDescription("Resume following").performClick()
        // Right of the middle is where they belong from now on, so there is nothing to turn for.
        var looks = 0
        compose.waitUntil(20_000) { ShadowSystemClock.advanceBy(Duration.ofMillis(100)); Thread.sleep(60); compose.waitForIdle(); looks++ > 60 }
        assertTrue("${gimbal.moves.toSet()}", gimbal.moves.none { abs(it.first) > 0.03f })
        // It does follow, as another place shows. The same word stands above the picture.
        openGimbal()
        placeAt(1f / 3, 0.5f)
        compose.waitUntil(10_000) { compose.waitForIdle(); gimbal.moves.any { it.first > 0.03f } }
    }

    @Test
    fun `nobody is asked about photos unless the camera itself says that some were chosen`() {
        connect()
        val repository = show()
        finish { repository.knownCameras.first { known -> known.any { it.id == device.id } } }
        client.state.value = ConnectionState.Disconnected
        var asked = 0
        var answer: Boolean? = false
        repository.background.isWaitingToSend = { asked++; answer }
        fun look() {
            ShadowSystemClock.advanceBy(Duration.ofMinutes(1))
            val before = asked
            // Like a camera, it goes on announcing itself. The last answer may still be on its way to the disk.
            compose.waitUntil(10_000) { repository.background.onMayWantToSend(device.id); compose.waitForIdle(); asked > before }
            Thread.sleep(200)
            compose.waitForIdle()
        }
        look()
        assertEquals(null, repository.background.sending.value)
        // No answer is no reason to ask either.
        answer = null
        look()
        assertEquals(null, repository.background.sending.value)
        // Not again and again, and not while a camera is connected.
        val before = asked
        repository.background.onMayWantToSend(device.id)
        client.state.value = ConnectionState.Connected(device, CameraCapabilities(true, true, true, true))
        ShadowSystemClock.advanceBy(Duration.ofMinutes(1))
        repository.background.onMayWantToSend(device.id)
        Thread.sleep(200)
        compose.waitForIdle()
        assertEquals(before, asked)
        client.state.value = ConnectionState.Disconnected
        answer = true
        look()
        waitFor("Wants to send photos to this phone")
        compose.onNodeWithText("Not now").performClick()
        // The same request is not asked about twice, but the next one is.
        look()
        assertEquals(null, repository.background.sending.value)
        answer = false
        look()
        answer = true
        look()
        waitFor("Wants to send photos to this phone")
        compose.onNodeWithText("Not now").performClick()
        // The answer is saved on the main thread, which has to get its turn before anything else is saved.
        repeat(20) { Thread.sleep(20); compose.waitForIdle() }
        finish { repository.preferences.setFalseSender(null) }
    }

    @Test
    fun `a camera that wants to send photos pops up on any page, and once`() {
        connect()
        val repository = show()
        waitForPicture()
        // Only cameras that were connected before may ask, and that is saved in the background.
        finish { repository.knownCameras.first { known -> known.any { it.id == device.id } } }
        client.state.value = ConnectionState.Disconnected
        openTab("Settings")
        val question = "Wants to send photos to this phone"
        repository.background.onWantsToSend(device.id, wantsToSend = true)
        waitFor(question)
        save("sending")
        compose.onNodeWithText("Not now").performClick()
        repository.background.onWantsToSend(device.id, wantsToSend = true)
        compose.waitForIdle()
        compose.onNodeWithText(question).assertDoesNotExist()
        // Also not after a connection, or when only one message was missed.
        client.state.value = ConnectionState.Connected(device, CameraCapabilities(true, true, true, true))
        compose.waitForIdle()
        client.state.value = ConnectionState.Disconnected
        compose.waitForIdle()
        repository.background.onWantsToSend(device.id, wantsToSend = false)
        compose.waitForIdle()
        repository.background.onWantsToSend(device.id, wantsToSend = true)
        Thread.sleep(300)
        compose.waitForIdle()
        compose.onNodeWithText(question).assertDoesNotExist()
        // Nor when it stops and begins again, or after the app was started anew. It was answered.
        ShadowSystemClock.advanceBy(Duration.ofMinutes(90))
        repository.background.onWantsToSend(device.id, wantsToSend = false)
        val restarted = CameraRepository(ApplicationProvider.getApplicationContext<CompanionApplication>(), client, gimbal, setup, hands)
        listOf(repository, restarted).forEach { it.background.onWantsToSend(device.id, wantsToSend = true) }
        Thread.sleep(500)
        compose.waitForIdle()
        assertEquals(listOf(null, null), listOf(repository, restarted).map { it.background.sending.value })
        // Photos really came once, so the next time it is believed.
        client.status.value = client.status.value.copy(hasChosenPhotos = true)
        compose.waitUntil(10_000) { compose.waitForIdle(); finish { repository.preferences.falseSender.first() } == null }
        client.status.value = client.status.value.copy(hasChosenPhotos = false)
        repository.background.onWantsToSend(device.id, wantsToSend = true)
        waitFor(question)
        finish { repository.preferences.setFalseSender(null) }
    }

    @Test
    fun `every setting of the camera is in one list`() {
        connect()
        show()
        waitForPicture()
        compose.onNodeWithContentDescription("All settings").performClick()
        compose.waitForIdle()
        save("all-settings")
    }

    @Test
    fun `a recording that the camera ended is told`() {
        connect()
        show()
        waitForPicture()
        client.status.value = client.status.value.copy(isRecording = true)
        compose.waitForIdle()
        client.status.value = client.status.value.copy(isRecording = false, endedByCamera = 1)
        waitFor("The camera ended the recording")
    }

    @Test
    fun `importing over the slow band asks first, and goes on over the fast one by itself`() {
        client.state.value = ConnectionState.Connected(device, CameraCapabilities(true, true, true, true, isSlowWifi = true))
        val repository = show()
        openTab("Import")
        waitFor("Select new")
        compose.onNodeWithText("Camera is on 2.4 GHz").assertDoesNotExist()
        compose.onNodeWithText("Select new").performClick()
        compose.onNode(hasText("MB", substring = true) and hasText("Import", substring = true)).performClick()
        waitFor("Camera is on 2.4 GHz")
        save("import-slow-band")
        assertFalse(repository.importer.state.value.isRunning)
        compose.onNodeWithText("Switch to 5 GHz").performClick()
        until("changes the band") { setup.bands.toList() == listOf(WifiBand.Ghz5) }
        until("imports by itself") { repository.importer.state.value.total > 0 }
        compose.onNodeWithText("Camera is on 2.4 GHz").assertDoesNotExist()
        repository.cancelImport()
    }

    @Test
    fun `after an import that changed the band, the old one is offered, or comes back by itself`() {
        client.state.value = ConnectionState.Connected(device, CameraCapabilities(true, true, true, true, isSlowWifi = true))
        client.halfWay = CompletableDeferred(Unit)
        val repository = show()
        openTab("Import")
        waitFor("Select new")
        val import = ImportViewModel(repository)
        fun importOne(id: Long) {
            import.import(listOf(CameraFile(id, "$id.JPG", MediaKind.Jpeg, 10)))
            import.importOverFastWifi()
        }
        importOne(1)
        waitFor("Back to 2.4 GHz?")
        save("import-old-band")
        assertEquals(listOf(WifiBand.Ghz5), setup.bands.toList())
        compose.onNodeWithText("Always do this after an import").performClick()
        compose.onNodeWithText("Switch back").performClick()
        until("goes back") { setup.bands.toList() == listOf(WifiBand.Ghz5, WifiBand.Ghz24) }
        compose.onNodeWithText("Back to 2.4 GHz?").assertDoesNotExist()
        assertTrue(finish { repository.preferences.returnsToOldBand.first() })
        until("is back") { client.state.value is ConnectionState.Connected }
        client.state.value = ConnectionState.Connected(device, CameraCapabilities(true, true, true, true, isSlowWifi = true))
        importOne(2)
        until("goes back without asking") { setup.bands.size == 4 }
        assertEquals(WifiBand.Ghz24, setup.bands.last())
        compose.onNodeWithText("Back to 2.4 GHz?").assertDoesNotExist()
    }

    @Test
    fun `importing over the slow band anyway is asked only once`() {
        client.state.value = ConnectionState.Connected(device, CameraCapabilities(true, true, true, true, isSlowWifi = true))
        // Else it sends nothing, and is asked again after a pause of real time.
        client.halfWay = CompletableDeferred(Unit)
        val repository = show()
        val import = ImportViewModel(repository)
        val file = CameraFile(1, "A.JPG", MediaKind.Jpeg, 10)
        import.import(listOf(file))
        assertEquals(listOf(file), import.slowImport.value?.files)
        import.importSlowly()
        until("imports") { repository.importer.state.value.total == 1 && !repository.importer.state.value.isRunning }
        import.import(listOf(file))
        assertEquals(null, import.slowImport.value)
        assertTrue(setup.bands.isEmpty())
        until("ends") { !repository.importer.state.value.isRunning }
    }

    @Test
    fun `setup page sets clock, band and network`() {
        connect()
        val repository = show()
        openTab("Settings")
        openSetup(device, repository)
        waitFor("Date and time")
        compose.onNodeWithText("Set now").performClick()
        waitFor("clock is set")
        // It asks the camera by itself.
        waitFor("2.4 GHz")
        finish { repository.preferences.setFastWifiPreferred(true) }
        compose.onNodeWithText("2.4 GHz").performScrollTo().performClick()
        waitFor("band is changed")
        assertEquals(listOf(WifiBand.Ghz24), setup.bands)
        // Else it would be 5 GHz again with the next connection.
        assertFalse(finish { repository.preferences.isFastWifiPreferred.first() })
        compose.onNodeWithText("Add a network").performScrollTo().performClick()
        compose.onNodeWithText("Send to camera").assertIsNotEnabled()
        compose.onNodeWithText("Use this phone’s network (beta)").assertExists()
        type("Network name", "Home")
        type("Password", "12345678")
        save("setup-network")
        compose.onNodeWithText("Send to camera").performScrollTo().performClick()
        waitFor("Check the password")
        save("setup")
        assertEquals(listOf("Home" to "12345678"), setup.networks)
    }

    @Test
    fun `LUTs are kept on the phone and sent to a place in the camera`() {
        val application = ApplicationProvider.getApplicationContext<CompanionApplication>()
        val file = File(application.cacheDir, "Teal & Orange.CUBE").apply { writeText("TITLE \"x\"\nLUT_3D_SIZE 33\n0 0 0\n") }
        val store = LutStore(application)
        assertEquals(LutStore.Added.Yes, finish { store.add(Uri.fromFile(file)) })
        file.writeText("not a lut")
        assertEquals(LutStore.Added.NotACube, finish { store.add(Uri.fromFile(file)) })
        connect()
        val repository = show()
        openTab("Settings")
        openSetup(device, repository)
        compose.onNodeWithText("Manage LUTs").performScrollTo().performClick()
        waitFor("Teal _ Orange.cube")
        waitFor("33 steps")
        save("luts")
        compose.onNodeWithText("Send").performClick()
        compose.onNodeWithText("User 2").performClick()
        waitFor("stored in the camera")
        assertEquals(listOf(2 to "Teal _ Orange.cube"), client.sentLuts)
    }

    @Test
    fun `going back keeps the camera connected and offers to disconnect`() {
        val application = ApplicationProvider.getApplicationContext<CompanionApplication>()
        org.robolectric.Shadows.shadowOf(application).grantPermissions(*GpsTaggingService.permissions)
        connect()
        show()
        compose.onNodeWithContentDescription("Back").performClick()
        waitFor("Disconnect")
        compose.onNodeWithText("Connected").assertExists()
        assertTrue(client.state.value is ConnectionState.Connected)
        save("cameras")
        compose.onNodeWithText("Open").performClick()
        compose.onNodeWithContentDescription("Back").assertExists()
        client.state.value = ConnectionState.Disconnected
        waitFor("Offline")
        save("cameras-offline")
    }

    @Test
    fun `picture profile and creative look are changed on one page`() {
        connect()
        show()
        compose.onNodeWithContentDescription("Look").performClick()
        compose.onNodeWithText("PP8").performClick()
        compose.onNodeWithText("VV").performClick()
        compose.onNodeWithContentDescription("Contrast").performSemanticsAction(SemanticsActions.SetProgress) { it(12f) }
        save("look")
        assertEquals(
            listOf(SettingKind.PictureProfile to 8L, SettingKind.CreativeLook to 4L, SettingKind.LookContrast to 3L), client.changes,
        )
    }

    @Test
    fun `scopes are small, stand in the corner and take nothing from the picture`() {
        connect()
        show()
        waitForPicture()
        fun picture() = compose.onNodeWithContentDescription("Live view from the camera").fetchSemanticsNode().boundsInRoot
        val before = picture()
        compose.onNodeWithText("Monitor").performClick()
        val tools = listOf("Histogram", "Waveform", "Vectorscope")
        tools.forEach { compose.onNodeWithText(it).performClick() }
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        compose.waitUntil(10_000) { compose.onAllNodes(hasContentDescription("Vectorscope")).fetchSemanticsNodes().isNotEmpty() }
        save("scopes")
        assertEquals(before.size, picture().size)
        tools.forEach { assertTrue(compose.onNodeWithContentDescription(it).fetchSemanticsNode().boundsInRoot.height < before.height / 4) }
        compose.onNodeWithText("Monitor").performClick()
        tools.forEach { compose.onNodeWithText(it).performClick() }
    }

    /** The page names the camera only when other tests have left a second one behind. */
    private fun openSetup(camera: CameraDevice, repository: CameraRepository) {
        // The camera in use moves to the top once it is remembered. Until then, a tap could meet the row of another one.
        finish { repository.lastCamera.first { it?.id == camera.id } }
        val rows = hasText("setup", substring = true, ignoreCase = true)
        // An earlier test may still be remembering its own camera, which adds a row or changes their order. So this looks anew every time.
        fun own() = if (runBlocking { repository.knownCameras.first() }.size < 2) hasText("Camera setup") else rows and hasText(camera.name, substring = true)
        try {
            compose.waitUntil(20_000) { compose.waitForIdle(); compose.onAllNodes(own()).fetchSemanticsNodes().isNotEmpty() }
        } catch (error: ComposeTimeoutException) {
            val shown = compose.onAllNodes(rows).fetchSemanticsNodes().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            throw AssertionError("No setup for ${camera.name} among ${shown.joinToString(" | ")}", error)
        }
        compose.onAllNodes(own()).onFirst().performClick()
    }

    private fun openPhoneMode(name: String) {
        waitFor("f/2.8")
        compose.onNodeWithContentDescription("Mode").performClick()
        compose.onNodeWithText(name).performScrollTo().performClick()
    }

    @Test
    fun `time lapse takes photos on its own until it is stopped`() {
        client.result = CaptureResult.Captured
        connect()
        show()
        openPhoneMode("Time lapse")
        compose.onNodeWithText("1 s").performClick()
        save("time-lapse")
        compose.onNodeWithText("Start").performScrollTo().performClick()
        waitFor("of 120")
        compose.waitUntil(20_000) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200)); client.photos >= 2 }
        save("time-lapse-running")
        compose.onNodeWithText("Stop").performClick()
        compose.waitForIdle()
        val taken = client.photos
        compose.onNodeWithText("Stop").assertDoesNotExist()
        compose.onNodeWithContentDescription("Take photo").performClick()
        compose.waitUntil(5_000) { client.photos == taken + 1 }
    }

    @Test
    fun `panorama needs the gimbal and turns it before every photo`() {
        client.result = CaptureResult.Captured
        connect()
        show()
        openPhoneMode("Panorama")
        compose.onNodeWithText("Connect the gimbal first.").assertExists()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        gimbal.state.value = GimbalState.Ready
        openPhoneMode("Panorama")
        compose.onNodeWithText("60°").performClick()
        save("panorama")
        compose.onNodeWithText("Start").performScrollTo().performClick()
        waitFor("All photos taken")
        assertEquals(2, client.photos)
        assertEquals(2, gimbal.places.size)
    }

    @Test
    fun `locked screen takes no taps until it is held`() {
        connect()
        show()
        waitForPicture()
        compose.onNodeWithContentDescription("Lock the screen").performClick()
        save("locked")
        compose.onAllNodes(isRoot()).onFirst().performTouchInput { click(Offset(width * 0.25f, height * 0.25f)) }
        compose.waitForIdle()
        assertTrue(client.focused.isEmpty())
        compose.onNodeWithContentDescription("Hold to unlock").performTouchInput {
            down(center)
            advanceEventTime(200)
            up()
        }
        compose.onNodeWithContentDescription("Hold to unlock").assertExists()
        compose.onNodeWithContentDescription("Hold to unlock").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitUntil(5_000) { compose.onAllNodes(hasContentDescription("Hold to unlock")).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun `setup of a GoPro shows only what it can do`() {
        val goPro = CameraDevice("gopro/1", "GoPro 1", isPaired = true)
        fun choice(kind: SettingKind, vararg labels: String) =
            labels.mapIndexed { index, label -> SettingOption(index.toLong(), label) }.let { CameraSetting(kind, it.first(), it) }
        client.status.value = CameraStatus(
            settings = listOf(
                choice(SettingKind.ExposureMode, "Video", "Photo"), choice(SettingKind.SubMode, "Video", "Time Warp Video"),
                choice(SettingKind.Resolution, "4K", "1080"), choice(SettingKind.Protune, "Off", "On"),
                CameraSetting(SettingKind.Iso, SettingOption(1, "6400"), emptyList()), choice(SettingKind.LocationInVideos, "Off", "On"),
                choice(SettingKind.Beeps, "High", "Medium", "Low", "Mute"), choice(SettingKind.AutoOff, "5 min", "15 min", "Never"),
            ),
            quickKinds = setOf(SettingKind.ExposureMode, SettingKind.Resolution, SettingKind.Iso),
        )
        client.state.value = ConnectionState.Connected(goPro, CameraCapabilities(true, true, true, true, model = "HERO7 Black"))
        val repository = show()
        // The settings list one row per camera, so it changes when this one is remembered. That happens in the background.
        finish { repository.lastCamera.first { it?.id == goPro.id } }
        compose.onNodeWithContentDescription("ISO").performClick()
        compose.onNodeWithText("Turn on Protune").performClick()
        compose.waitForIdle()
        assertEquals(listOf(SettingKind.Protune to 1L), client.changes)
        save("gopro")
        openTab("Settings")
        openSetup(goPro, repository)
        waitFor("Beeps")
        save("gopro-setup")
        listOf("LUTs", "Check").forEach { compose.onNodeWithText(it).assertDoesNotExist() }
        compose.onNodeWithText("Mute").performScrollTo().performClick()
        compose.waitUntil(5_000) { SettingKind.Beeps to 3L in client.changes }
    }

    @Test
    fun `holding a camera offers its setup, and forgets it after asking`() {
        connect()
        show()
        waitFor("f/2.8")
        client.state.value = ConnectionState.Disconnected
        shadowOf(ApplicationProvider.getApplicationContext<CompanionApplication>()).grantPermissions(
            android.Manifest.permission.BLUETOOTH_SCAN, android.Manifest.permission.BLUETOOTH_CONNECT,
        )
        openTab("Import")
        openTab("Remote")
        waitFor("Test camera")
        compose.onNodeWithText("Test camera").performTouchInput { longClick() }
        compose.onNodeWithText("Camera setup").assertExists()
        save("camera-menu")
        compose.onNodeWithText("Forget this camera").performClick()
        save("camera-forget")
        compose.onNodeWithText("Forget this camera").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Test camera")).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun `photos are inspected, rated and compared`() {
        val application = ApplicationProvider.getApplicationContext<CompanionApplication>()
        val files = listOf(Color.rgb(40, 50, 45), Color.rgb(120, 60, 30), Color.rgb(30, 60, 140)).mapIndexed { index, color ->
            File(application.cacheDir, "inspect$index.jpg").apply { writeBytes(client.picture(color)) }
        }
        val rated = mutableListOf<Rating?>()
        compose.setContent { CompanionTheme { PhotoViewer(files.map { ViewerItem(Uri.fromFile(it)) }, onRate = { _, rating -> rated += rating }) { } } }
        compose.onNodeWithText("Favourite").performClick()
        assertEquals(listOf<Rating?>(Rating.Favourite), rated)
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Inspect").performClick()
        compose.onNodeWithText("Histogram").performClick()
        compose.onNodeWithText("Lost highlights and shadows").performScrollTo().performClick()
        // The white circle is lost, and fills about a tenth of the picture.
        save("inspect-clipping")
        waitFor("Lost highlights 9")
        compose.onNodeWithText("Colour picker").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onAllNodes(isRoot()).onFirst().performTouchInput { click(Offset(width * 0.3f, height * 0.5f)) }
        // Only then it is clear that no second tap follows.
        compose.mainClock.advanceTimeBy(1_000)
        save("inspect")
        waitFor("#2")
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Stop inspecting").performClick()
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Compare").performClick()
        compose.onNodeWithContentDescription("Photo 3").performClick()
        compose.waitForIdle()
        save("compare")
        compose.onNodeWithContentDescription("Details").performClick()
        waitFor("megapixels")
        save("facts")
    }

    @Test
    fun `failure explains itself`() {
        client.state.value = ConnectionState.Failed(device, CameraFailure.CameraNotFound)
        show()
        compose.onNodeWithText("Try again").assertExists()
        save("failed")
    }

    @Test
    fun `checklist shows what the camera offers`() {
        connect()
        val repository = show()
        openTab("Settings")
        openSetup(device, repository)
        compose.onNodeWithText("What this camera supports").performScrollTo().performClick()
        waitFor("Taking photos")
        save("support")
    }

    @Test
    fun `the gimbal can be paired before the camera`() {
        shadowOf(ApplicationProvider.getApplicationContext<CompanionApplication>()).grantPermissions(
            android.Manifest.permission.BLUETOOTH_SCAN, android.Manifest.permission.BLUETOOTH_CONNECT,
        )
        show()
        waitFor("Accessories")
        compose.onNodeWithText("Tap to connect it, also without a camera").performScrollTo()
        save("cameras-accessories")
        compose.onNodeWithText("Tap to connect it, also without a camera").performClick()
        gimbal.state.value = GimbalState.Ready
        waitFor("Sleep")
        save("cameras-gimbal")
    }

    @Test
    fun `the small window shows only the picture`() {
        connect()
        val repository = CameraRepository(ApplicationProvider.getApplicationContext<CompanionApplication>(), client, gimbal, setup, hands)
        val camera = CameraViewModel(repository)
        val application = ApplicationProvider.getApplicationContext<CompanionApplication>()
        compose.setContent {
            CompanionApp(camera, ImportViewModel(repository), LibraryViewModel(application), SetupViewModel(repository), emptyList(), isSmallWindow = true) { }
        }
        waitForPicture()
        compose.onAllNodes(hasText("Settings")).assertCountEquals(0)
        assertTrue(camera.isLiveViewShown)
        assertEquals(false, camera.wantsWindow.value)
        camera.setLeaveMode(LeaveMode.Window)
        compose.waitUntil(10_000) { compose.waitForIdle(); camera.wantsWindow.value }
        save("small-window")
    }

    @Test
    fun `library and settings open`() {
        show()
        openTab("Library")
        waitFor("Open photos")
        save("library")
        openTab("Settings")
        waitFor("Import and gallery")
        save("settings")
        openSettings("Background activity")
        save("settings-background")
        compose.onNodeWithText("Off").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Off") and isSelected()).fetchSemanticsNodes().isNotEmpty() }
        openSettings("Import and gallery")
        save("settings-import")
        compose.onNodeWithText("HIF and JPEG").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText("HIF and JPEG") and isSelected()).fetchSemanticsNodes().isNotEmpty()
        }
        openSettings("Appearance and feedback")
        save("settings-looks")
        compose.onNodeWithText("Dark").performScrollTo().performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Dark") and isSelected()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("System").performScrollTo().performClick()
    }
}

internal class ScriptedSetup : CameraSetup {
    val networks = java.util.concurrent.CopyOnWriteArrayList<Pair<String, String>>()
    val bands = java.util.concurrent.CopyOnWriteArrayList<WifiBand>()
    override suspend fun setClock(deviceId: String) = SetupResult.Done
    override suspend fun wifiBands(deviceId: String) = WifiBands(WifiBand.Ghz5, WifiBand.entries.toSet())
    override suspend fun setWifiBand(deviceId: String, band: WifiBand): SetupResult {
        bands += band
        return SetupResult.Done
    }
    override suspend fun addNetwork(deviceId: String, name: String, password: String): SetupResult {
        networks += name to password
        return SetupResult.WrongPassword
    }
}

internal class ScriptedGimbal : Gimbal {
    override val state = MutableStateFlow(GimbalState.Off)
    override val report = MutableStateFlow(GimbalReport(GimbalAngles(12f, -3f), batteryPercent = 76))
    val moves = java.util.concurrent.CopyOnWriteArrayList<Pair<Float, Float>>()
    override val found = MutableStateFlow(emptyList<GimbalDevice>())
    override fun search() {
        found.value = listOf(GimbalDevice("1", "DJI RS4 MINI", true), GimbalDevice("2", "DJI RS 3 Pro", false))
    }

    override fun connect(device: GimbalDevice) {
        state.value = GimbalState.Ready
    }

    val isNearby = MutableStateFlow(false)
    override suspend fun waitFor(device: GimbalDevice) {
        isNearby.first { it }
    }

    override fun disconnect() {
        if (isNearby.value) state.value = GimbalState.Off
    }
    override fun move(pan: Float, tilt: Float) {
        moves += pan to tilt
    }

    var centred = 0
    override fun center() {
        centred++
        report.value = report.value.copy(angles = GimbalAngles(0f, 0f))
    }
    val leans = java.util.concurrent.CopyOnWriteArrayList<Float>()
    override fun lean(speed: Float) {
        leans += speed
    }
    override fun calibrate() {
        report.value = report.value.copy(calibrationPercent = 40)
    }

    override fun setAsleep(isAsleep: Boolean) {
        report.value = report.value.copy(isAsleep = isAsleep)
    }
    var isPushModeOn = false
    override fun setPushMode(isOn: Boolean) {
        isPushModeOn = isOn
    }
    val places = java.util.concurrent.CopyOnWriteArrayList<GimbalAngles>()
    override fun goTo(angles: GimbalAngles, seconds: Float) {
        places += angles
        report.value = report.value.copy(angles = angles)
    }
}

internal class ScriptedClient : CameraClient {
    override val state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    override val cardChanges = MutableSharedFlow<Unit>()
    var tilt: CameraTilt? = null
    val focused = mutableListOf<Pair<Float, Float>>()
    val changes = mutableListOf<Pair<SettingKind, Long>>()

    private fun setting(kind: SettingKind, vararg options: Pair<Long, String>) =
        options.map { SettingOption(it.first, it.second) }.let { CameraSetting(kind, it.first(), it) }

    val zooms = mutableListOf<Int>()
    val focusSteps = mutableListOf<Int>()
    override suspend fun turnFocus(step: Int) = focusSteps.add(step)
    override suspend fun zoom(direction: Int) = zooms.add(direction)
    override val status = MutableStateFlow(
        CameraStatus(
            settings = listOf(
                CameraSetting(SettingKind.ExposureMode, SettingOption(1, "M"), emptyList()),
                setting(SettingKind.ModeControl, 0L to "Camera’s dial", 1L to "Phone"),
                setting(SettingKind.Metering, 0x8001L to "Multi", 0x8004L to "Spot"),
                setting(SettingKind.FocusArea, 1L to "Wide", 2L to "Zone"),
                setting(SettingKind.PhotoFormat, 4L to "RAW + HEIF", 3L to "JPEG"),
                setting(SettingKind.PictureProfile, 0L to "Off", 7L to "PP7", 8L to "PP8", 11L to "PP11"),
                setting(SettingKind.CreativeLook, 1L to "ST", 2L to "PT", 3L to "NT", 4L to "VV"),
                (-9..9).map { SettingOption(it.toLong() and 0xff, if (it > 0) "+$it" else "$it") }
                    .let { CameraSetting(SettingKind.LookContrast, it[9], it) },
                setting(SettingKind.VideoFormat, 11L to "XAVC HS 4K", 8L to "XAVC S 4K"),
                CameraSetting(SettingKind.Flash, SettingOption(2, "Off"), emptyList()),
                setting(SettingKind.ShutterSpeed, 1L to "1/250", 2L to "1/500"),
                setting(SettingKind.Aperture, 280L to "f/2.8", 400L to "f/4", 560L to "f/5.6"),
                setting(SettingKind.Iso, 1L to "Auto", 100L to "100"),
                setting(SettingKind.ExposureCompensation, 0L to "0"),
                CameraSetting(SettingKind.WhiteBalance, SettingOption(4, "Daylight", "Sun", OptionSymbol.Daylight), emptyList()),
                setting(SettingKind.FocusMode, 2L to "AF-S"),
                CameraSetting(SettingKind.DriveMode, drives[1], drives),
            ),
            batteryPercent = 64, photosLeft = 812, focus = FocusState.Focused, canTouchFocus = true, isCardReady = true, heat = Heat.Warm,
            luts = LutStatus(
                listOf(LutSlot(1, false, "s709", 1), LutSlot(1, true, "My look", 0x101), LutSlot(2, true, null, null)),
                current = 1, canImport = true, canSelect = true,
            ),
        ),
    )

    private val drives get() = listOf(
        SettingOption(1, "Single", "Single", OptionSymbol.Single), SettingOption(98320, "Continuous high+", "Hi+", OptionSymbol.Burst),
        SettingOption(229380, "Timer 10 s", "10 s", OptionSymbol.Timer),
        SettingOption(295735, "Bracket 0.3 EV, 3 shots", "3×0.3", OptionSymbol.Bracket),
    )

    /** Shown in the live view instead of the plain picture. */
    var scene: ByteArray? = null

    fun picture(color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(640, 424, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(color)
            drawCircle(400f, 212f, 90f, Paint().apply { this.color = Color.WHITE })
        }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    var boxes = listOf(
        FocusBox(BoxKind.FocusPoint, true, 0.5f, 0.5f, 0.1f, 0.15f),
        FocusBox(BoxKind.Tracking, false, 0.62f, 0.5f, 0.32f, 0.46f),
    )

    override fun liveView(): Flow<LiveViewFrame> = flow {
        val frame = LiveViewFrame(scene ?: picture(Color.rgb(60, 90, 120)), boxes, tilt)
        // Like a real camera, it shows either the live view or its card.
        cardOrView.withLock {
            while (true) {
                emit(frame)
                delay(60)
            }
        }
    }

    private val cardOrView = Mutex()

    override fun shots(): Flow<List<CameraShot>> = flow {
        cardOrView.withLock { }
        emitAll(card)
    }

    private val card get() = flowOf(
        clips + List(12) { index ->
            CameraShot(
                index.toLong(), 1_766_400_000_000L - index * 20_000_000L,
                listOf(
                    CameraFile(index * 2L, "DSC$index.HIF", MediaKind.Heif, 6_000_000),
                    CameraFile(index * 2L + 1, "DSC$index.ARW", MediaKind.Raw, 34_000_000),
                ),
            )
        } + burst,
    )

    var clips = emptyList<CameraShot>()

    /** On a day of its own, so that it is out of the way of other tests. */
    private val burst = List(7) { index ->
        CameraShot(
            100L + index, 1_766_000_000_000L - index * 100L,
            listOf(CameraFile(200L + index * 3, "BURST$index.JPG", MediaKind.Jpeg, 9_000_000)),
            ShotSeries(SeriesKind.Burst, 5, isRepresentative = index == 6),
        )
    }

    override suspend fun thumbnail(file: CameraFile, isLarge: Boolean) = picture(Color.HSVToColor(floatArrayOf(file.id * 15f % 360, 0.4f, 0.7f)))
    /** Photos that were chosen on the camera, and a transfer that stops half way until it is let go. */
    var chosen = emptyList<CameraFile>()
    var halfWay: CompletableDeferred<Unit>? = null
    var wereAllTaken: Boolean? = null
    override suspend fun takeChosenPhotos(receive: suspend (List<CameraFile>) -> Boolean): Boolean {
        return receive(chosen).also { wereAllTaken = it }
    }

    override suspend fun download(file: CameraFile, offset: Long, write: suspend (ByteArray) -> Unit) {
        val gate = halfWay ?: return
        write(ByteArray((file.size / 2).toInt()))
        gate.await()
    }

    override fun connect(device: CameraDevice) = Unit
    override fun disconnect() = Unit
    var result = CaptureResult.NotSaved
    var photos = 0
    override suspend fun capture() = result.also { photos++ }
    override suspend fun change(kind: SettingKind, option: SettingOption) = changes.add(kind to option.value)
    var refusesFocus = false
    override suspend fun focusAt(x: Float, y: Float) = focused.add(x to y) && !refusesFocus
    override suspend fun cancelFocus() = Unit
    val sentLuts = java.util.concurrent.CopyOnWriteArrayList<Pair<Int, String>>()
    override suspend fun importLut(index: Int, fileName: String, content: ByteArray): LutResult {
        sentLuts += index to fileName
        return LutResult.Done
    }
    val recordings = mutableListOf<Boolean>()
    override suspend fun setRecording(isRecording: Boolean): Boolean {
        recordings += isRecording
        status.update { it.copy(isRecording = isRecording) }
        return true
    }
}
