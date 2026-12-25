package app.jobersi10.cameracompanion.wear

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.MaterialTheme
import app.jobersi10.cameracompanion.core.WatchAction
import app.jobersi10.cameracompanion.core.WatchSetting
import app.jobersi10.cameracompanion.core.WatchState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws the watch into `wear/build/screens`, round, as it looks on the wrist. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w192dp-h192dp-small-notlong-round-watch-xhdpi-keyshidden-nonav")
class WatchScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val asked = mutableListOf<String>()
    private val asking = object : Asking {
        override fun ask(action: WatchAction) { asked += action.name }
        override fun step(setting: WatchSetting, isUp: Boolean) { asked += setting.kind + if (isUp) "+" else "-" }
        override fun run(shortcutId: String) { asked += "run $shortcutId" }
        override fun turn(pan: Float, tilt: Float) { asked += if (pan == 0f && tilt == 0f) "still" else if (pan > 0) "right" else "left" }
    }
    private var state by mutableStateOf(
        WatchState(
            "Test camera", isConnected = true, battery = 64, gimbalBattery = 80, hasGimbal = true, scene = "2", take = 4, canFollow = true, photosLeft = 812, canZoom = true, focusPoints = 2,
            settings = listOf(WatchSetting("Iso", "ISO", "800"), WatchSetting("ShutterSpeed", "Shutter", "1/250"), WatchSetting("Aperture", "Aperture", "f/2.8"), WatchSetting("WhiteBalance", "White balance", "Sun")),
            shortcuts = listOf("1" to "Reveal", "2" to "Group photo", "3" to "All around"),
        ),
    )

    /** A drawn picture, not a photo. */
    private val picture = Bitmap.createBitmap(320, 213, Bitmap.Config.ARGB_8888).apply {
        val canvas = Canvas(this)
        fun paint(value: Long) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = value.toInt() }
        fun hill(color: Long, vararg points: Float) = canvas.drawPath(android.graphics.Path().apply { moveTo(0f, 213f); points.toList().chunked(2).forEach { (x, y) -> lineTo(x, y) }; lineTo(320f, 213f); close() }, paint(color))
        canvas.drawPaint(Paint().apply { shader = android.graphics.LinearGradient(0f, 0f, 0f, 150f, 0xff4a5f8c.toInt(), 0xfff2b98a.toInt(), android.graphics.Shader.TileMode.CLAMP) })
        canvas.drawCircle(215f, 105f, 17f, paint(0xfffff0cf))
        hill(0xff7d7fa3, 0f, 120f, 60f, 70f, 110f, 115f, 175f, 60f, 250f, 125f, 320f, 90f)
        hill(0xff3f5a5c, 0f, 150f, 90f, 125f, 200f, 150f, 320f, 130f)
        hill(0xff2c4038, 0f, 185f, 160f, 170f, 320f, 190f)
        canvas.drawCircle(150f, 110f, 11f, paint(0xffd9a27e))
        canvas.drawRoundRect(134f, 121f, 166f, 172f, 10f, 10f, paint(0xffc8503c))
    }

    private fun show() = compose.setContent { MaterialTheme { AppScaffold { WatchApp(Phone.Found, state, picture, asking) } } }

    private fun save(name: String) {
        compose.waitForIdle()
        val view = (compose.onAllNodes(isRoot()).onFirst().fetchSemanticsNode().root as ViewRootForTest).view.rootView
        val whole = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(whole)) }
        val round = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        Canvas(round).run {
            drawCircle(view.width / 2f, view.height / 2f, view.width / 2f, paint.apply { color = Color.BLACK })
            drawBitmap(whole, 0f, 0f, paint.apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) })
        }
        File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream().use { round.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun openMenu(entry: String) {
        compose.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText(entry))
        compose.onNodeWithText(entry).performClick()
        compose.waitForIdle()
    }

    /** Time only passes on the screen when it is told to, and then only in small steps. */
    private fun pass(millis: Long) = repeat((millis / 50).toInt()) { compose.mainClock.advanceTimeBy(50); compose.waitForIdle() }

    private fun back() {
        compose.onAllNodes(isRoot()).onFirst().performTouchInput { swipeRight() }
        compose.waitForIdle()
    }

    @Test
    fun `one button on the picture does what the camera is set to`() {
        show()
        save("watch-photo")
        compose.onNodeWithContentDescription("Take a photo").performClick()
        state = state.copy(isMovie = true)
        save("watch-movie")
        compose.onNodeWithContentDescription("Record").performClick()
        state = state.copy(isRecording = true, recordingSeconds = 75)
        save("watch-recording")
        compose.onNodeWithContentDescription("Stop recording").performClick()
        assertEquals(listOf("Shutter", "Record", "Record"), asked)
        // A tap on the picture leaves only the picture, and brings the button back.
        compose.onNodeWithContentDescription("Live picture").performTouchInput { down(center); up() }
        save("watch-bare")
        compose.onNodeWithContentDescription("Stop recording").assertDoesNotExist()
    }

    @Test
    fun `the menu leads to a page of its own for everything`() {
        show()
        compose.onAllNodes(isRoot()).onFirst().performTouchInput { swipeLeft() }
        save("watch-menu")
        openMenu("Settings")
        save("watch-settings")
        compose.onNodeWithText("ISO").performClick()
        save("watch-iso")
        compose.onNodeWithContentDescription("ISO, more").performClick()
        compose.onNodeWithContentDescription("ISO, less").performClick()
        assertEquals(listOf("Iso+", "Iso-"), asked)
        asked.clear()
        back()
        back()
        openMenu("Gimbal")
        save("watch-gimbal")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Drag to turn the gimbal").performTouchInput { down(center); moveTo(Offset(right - 5f, centerY)) }
        pass(400)
        assertTrue("$asked", asked.count { it == "right" } >= 2)
        compose.onNodeWithContentDescription("Drag to turn the gimbal").performTouchInput { up() }
        pass(200)
        compose.mainClock.autoAdvance = true
        assertEquals("still", asked.last())
        state = state.copy(isFollowing = true)
        save("watch-following")
        asked.clear()
        compose.onNodeWithContentDescription("Stop").performClick()
        assertEquals(listOf("Follow"), asked)
        back()
        openMenu("Shortcuts")
        save("watch-shortcuts")
        asked.clear()
        compose.onNodeWithText("Reveal").performClick()
        assertEquals(listOf("run 1"), asked)
        back()
        openMenu("Takes")
        save("watch-takes")
        back()
        openMenu("Zoom")
        save("watch-zoom")
    }

    @Test
    fun `the timer counts down on the wrist, and a tap ends it`() {
        show()
        compose.onAllNodes(isRoot()).onFirst().performTouchInput { swipeLeft() }
        openMenu("Timer")
        compose.onAllNodes(isRoot()).onFirst().performTouchInput { swipeRight() }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Take a photo").performClick()
        pass(1_100)
        assertEquals(emptyList<String>(), asked)
        pass(2_600)
        assertEquals(listOf("Shutter"), asked)
        compose.onNodeWithContentDescription("Take a photo").performClick()
        pass(1_100)
        compose.onNodeWithContentDescription("Take a photo").performClick()
        pass(5_000)
        assertEquals(listOf("Shutter"), asked)
    }
}
