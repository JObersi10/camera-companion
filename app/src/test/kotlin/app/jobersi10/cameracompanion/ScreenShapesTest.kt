package app.jobersi10.cameracompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.core.app.ApplicationProvider
import app.jobersi10.cameracompanion.core.CameraCapabilities
import app.jobersi10.cameracompanion.core.CameraDevice
import app.jobersi10.cameracompanion.core.CameraTilt
import app.jobersi10.cameracompanion.core.ConnectionState
import app.jobersi10.cameracompanion.core.GimbalState
import app.jobersi10.cameracompanion.ui.CameraViewModel
import app.jobersi10.cameracompanion.ui.CompanionApp
import app.jobersi10.cameracompanion.ui.ImportViewModel
import app.jobersi10.cameracompanion.ui.LibraryViewModel
import app.jobersi10.cameracompanion.ui.SetupViewModel
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The live view on phones, folding phones and tablets of every shape, while everything is on. Nothing may be cut off or lie on something else. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ScreenShapesTest {
    @get:Rule(order = 0)
    val saves = FinishSaves()

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val client = ScriptedClient()
    private val gimbal = ScriptedGimbal()

    private fun check(name: String, isUpright: Boolean = false) {
        if (isUpright) client.tilt = CameraTilt(-92, 32767, 4)
        val application = ApplicationProvider.getApplicationContext<CompanionApplication>()
        val repository = CameraRepository(application, client, gimbal, ScriptedSetup()) { emptyList() }
        client.state.value = ConnectionState.Connected(CameraDevice("id", "Test camera", isPaired = true), CameraCapabilities(true, true, true, true))
        client.status.value = client.status.value.copy(isRecording = true, recordingSeconds = 75, zoom = 0.3f, focalLength = 50f)
        gimbal.state.value = GimbalState.Ready
        val camera = CameraViewModel(repository)
        compose.setContent { CompanionApp(camera, ImportViewModel(repository), LibraryViewModel(application), SetupViewModel(repository), emptyList()) { } }
        compose.waitUntil(20_000) { compose.onAllNodes(hasContentDescription(PICTURE)).fetchSemanticsNodes().isNotEmpty() }
        if (isUpright) compose.waitUntil(20_000) { picture().run { height > width } }
        val problems = mutableListOf<String>()
        fun look(what: String) {
            compose.waitForIdle()
            compose.waitUntil(20_000) { compose.onAllNodes(hasContentDescription(PICTURE)).fetchSemanticsNodes().isNotEmpty() }
            if (isUpright) compose.waitUntil(20_000) { picture().run { height > width } }
            save("shape-$name-$what")
            problems += problems().map { "$what: $it" }
        }
        look("fill")
        camera.setMonitor(camera.monitor.value.copy(isFitted = true))
        compose.waitUntil(5_000) { camera.monitor.value.isFitted }
        look("fit")
        val picture = picture()
        // Everything beside or below the picture, such as the shutter, has to keep off it.
        buttons().filter { it.first in CONTROLS }.forEach { (title, place) -> if (place.deflate(1f).overlaps(picture)) problems += "fit: $title $place lies on the picture $picture" }
        if (picture.width * picture.height < MOST_SMALL * compose.onNodeWithContentDescription(PICTURE).fetchSemanticsNode().root!!.let { root -> (root as ViewRootForTest).view.run { width * height } }) problems += "fit: the picture is tiny, $picture"
        camera.setFullScreen(true)
        look("full-fit")
        camera.setMonitor(camera.monitor.value.copy(isFitted = false))
        compose.waitUntil(5_000) { !camera.monitor.value.isFitted }
        look("full-fill")
        assertTrue("$name\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    private fun picture() = compose.onNodeWithContentDescription(PICTURE).fetchSemanticsNode().boundsInRoot

    private fun buttons(): List<Pair<String, Rect>> = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes().map { titleOf(it) to it.boundsInRoot }.filter { it.first != PICTURE }

    private fun titleOf(node: SemanticsNode): String = node.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() ?: node.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text
        ?: node.children.firstNotNullOfOrNull { titleOf(it).takeIf { title -> title != "?" } } ?: "?"

    private fun problems(): List<String> {
        val nodes = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes().filter { titleOf(it) != PICTURE }
        val cut = nodes.mapNotNull { node ->
            val shown = node.boundsInRoot
            val scrolls = generateSequence(node.parent) { it.parent }.any { it.config.contains(SemanticsProperties.HorizontalScrollAxisRange) || it.config.contains(SemanticsProperties.VerticalScrollAxisRange) }
            if (!scrolls && (shown.width < node.size.width - 1 || shown.height < node.size.height - 1)) "${titleOf(node)} is cut off: $shown of ${node.size}" else null
        }
        val seen = nodes.filter { it.boundsInRoot.run { width > 1 && height > 1 } }
        val covered = seen.flatMapIndexed { index, one ->
            seen.drop(index + 1).mapNotNull { other ->
                val isInside = generateSequence(one.parent) { it.parent }.any { it.id == other.id } || generateSequence(other.parent) { it.parent }.any { it.id == one.id }
                if (!isInside && one.boundsInRoot.deflate(1f).overlaps(other.boundsInRoot.deflate(1f))) "${titleOf(one)} ${one.boundsInRoot} and ${titleOf(other)} ${other.boundsInRoot} lie on each other" else null
            }
        }
        return cut + covered
    }

    private fun save(name: String) {
        val view = (compose.onNodeWithContentDescription(PICTURE).fetchSemanticsNode().root as ViewRootForTest).view.rootView
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(picture)) }
        File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-xhdpi") fun `tall phone`() = check("tall")
    @Test @Config(qualifiers = "w411dp-h891dp-port-xhdpi") fun `tall phone, upright picture`() = check("tall-upright", isUpright = true)
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun `small phone`() = check("small")
    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi") fun `small phone, upright picture`() = check("small-upright", isUpright = true)
    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") fun `tall phone in landscape`() = check("tall-landscape")
    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") fun `tall phone in landscape, upright picture`() = check("tall-landscape-upright", isUpright = true)
    @Test @Config(qualifiers = "w640dp-h360dp-land-xhdpi") fun `small phone in landscape`() = check("small-landscape")
    @Test @Config(qualifiers = "w344dp-h882dp-port-xhdpi") fun `folded phone`() = check("folded")
    @Test @Config(qualifiers = "w674dp-h841dp-port-xhdpi") fun `unfolded phone`() = check("unfolded")
    @Test @Config(qualifiers = "w841dp-h674dp-land-xhdpi") fun `unfolded phone in landscape`() = check("unfolded-landscape")
    @Test @Config(qualifiers = "w800dp-h1280dp-port-xhdpi") fun `tablet`() = check("tablet")
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun `tablet in landscape`() = check("tablet-landscape")
    @Test @Config(qualifiers = "w411dp-h445dp-port-xhdpi") fun `half of the screen`() = check("half")

    private companion object {
        const val PICTURE = "Live view from the camera"
        val CONTROLS = setOf("Take photo", "Stop recording", "Accessories", "Aperture", "ISO", "Monitor", "Good", "Zoom")
        const val MOST_SMALL = 0.05f
    }
}
