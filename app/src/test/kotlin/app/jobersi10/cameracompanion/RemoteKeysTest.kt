package app.jobersi10.cameracompanion

import android.graphics.Bitmap
import android.view.KeyEvent
import app.jobersi10.cameracompanion.core.Framing
import app.jobersi10.cameracompanion.core.CameraSetting
import app.jobersi10.cameracompanion.core.SettingKind
import app.jobersi10.cameracompanion.core.SettingOption
import app.jobersi10.cameracompanion.core.Cue
import app.jobersi10.cameracompanion.core.GimbalAngles
import app.jobersi10.cameracompanion.core.Movement
import app.jobersi10.cameracompanion.core.MovementPoint
import app.jobersi10.cameracompanion.core.takes.MarkerKind
import app.jobersi10.cameracompanion.core.Shortcut
import app.jobersi10.cameracompanion.core.ShortcutStep
import app.jobersi10.cameracompanion.core.StepAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class RemoteKeysTest {
    private fun setting(kind: SettingKind, now: String, vararg all: String) =
        CameraSetting(kind, SettingOption(all.indexOf(now).toLong(), now), all.mapIndexed { index, label -> SettingOption(index.toLong(), label) })

    @Test
    fun `a step goes to the next value, in whatever order the camera lists them`() {
        val iso = arrayOf("Auto", "100", "125", "160", "12800")
        assertEquals("125", setting(SettingKind.Iso, "100", *iso).stepped(true)?.label)
        assertEquals("160", setting(SettingKind.Iso, "12800", *iso).stepped(false)?.label)
        assertNull(setting(SettingKind.Iso, "12800", *iso).stepped(true))
        assertEquals("from automatic it begins at the lowest", "100", setting(SettingKind.Iso, "Auto", *iso).stepped(true)?.label)
        val shutter = arrayOf("1/500", "1/250", "0.5\"", "1\"", "BULB")
        assertEquals("1/500", setting(SettingKind.ShutterSpeed, "1/250", *shutter).stepped(false)?.label)
        assertEquals("0.5\"", setting(SettingKind.ShutterSpeed, "1/250", *shutter).stepped(true)?.label)
        assertNull(setting(SettingKind.ShutterSpeed, "BULB", *shutter).stepped(true))
        assertEquals("f/2.8", setting(SettingKind.Aperture, "f/4", "f/2.8", "f/4", "f/5.6").stepped(false)?.label)
        assertEquals("0", setting(SettingKind.ExposureCompensation, "-0.3", "+0.3", "0", "-0.3").stepped(true)?.label)
    }

    @Test
    fun `buttons are kept, and what is unknown does not break the others`() {
        val changed = RemoteKeys.usual.next().with(KeyEvent.KEYCODE_F5, RemoteAction.IsoUp).with(KeyEvent.KEYCODE_BUTTON_B, null)
        assertEquals(changed, RemoteKeys.ofJson(changed.toJson().toString()))
        assertNull(RemoteKeys.ofJson("{"))
        val started = changed.withShortcut(KeyEvent.KEYCODE_BUTTON_A, "clip")
        assertEquals(started, RemoteKeys.ofJson(started.toJson().toString()))
        assertNull("a button does one thing only", started.keys[KeyEvent.KEYCODE_BUTTON_A])
        assertEquals(emptyMap<Int, String>(), started.with(KeyEvent.KEYCODE_BUTTON_A, RemoteAction.Record).shortcuts[started.current])
        assertEquals(emptyMap<Int, String>(), started.withoutShortcut("clip").shortcuts[started.current])
        assertEquals("from before there were shortcuts", RemoteKeys.usual, RemoteKeys.ofJson(RemoteKeys.usual.toJson().apply { remove("shortcuts") }.toString()))
        val odd = RemoteKeys.usual.toJson().apply { getJSONArray("sets").getJSONObject(0).put("99999", "FlyAway") }
        assertEquals(RemoteKeys.usual, RemoteKeys.ofJson(odd.toString()))
        assertEquals(0, RemoteKeys.usual.next().next().next().current)
    }

    @Test
    fun `shortcuts are kept, and those with an unknown step are left out`() {
        val movement = Movement("m", "Sweep", listOf(MovementPoint(0, GimbalAngles(0f, 1.5f)), MovementPoint(1_000, GimbalAngles(-190.5f, 3f, -12.5f))))
        assertEquals(listOf(movement), movementsOf(listOf(movement).toJson()))
        assertEquals(emptyList<Movement>(), movementsOf("[{\"id\":\"1\",\"points\":[0,1,2]}]"))
        val actions = listOf(
            StepAction.Setting(SettingKind.Iso, "800"), StepAction.Photo, StepAction.Record(true), StepAction.Record(false), StepAction.Wait(2.5f), StepAction.Turn(GimbalAngles(-30.5f, 4f), 6f),
            StepAction.Center, StepAction.Follow(true), StepAction.Focus(1, 3f), StepAction.Zoom(true, 0.5f), StepAction.Nudge(SettingKind.Iso, true),
            StepAction.Ramp(SettingKind.Aperture, "f/4", 9f), StepAction.Photos(5, 1.5f), StepAction.Autofocus, StepAction.Mark(MarkerKind.Good), StepAction.Beep, StepAction.Countdown(3), StepAction.WaitFor(Cue.Somebody),
            StepAction.TurnBy(-30f, 5f, 2f), StepAction.Move(movement, 6f, isBackwards = true), StepAction.Repeat(4, 3), StepAction.Push(true), StepAction.Sleep(false), StepAction.Response(2), StepAction.Place(Framing(0.25f, 0.5f), isFree = true),
        )
        assertEquals("a new step needs a line here", StepAction::class.java.declaredClasses.size, actions.map { it.javaClass }.toSet().size)
        val all = listOf(Shortcut("1", "Reveal \u201cone\u201d", actions.mapIndexed { index, action -> ShortcutStep(action, isTogether = index == 5, afterSeconds = if (index == 5) 1.5f else 0f) }, times = 3), Shortcut("2", "", times = Shortcut.ENDLESS))
        assertEquals(all, shortcutsOf(all.toJson()))
        assertEquals(all.drop(1), shortcutsOf(all.toJson().replace("\"photo\"", "\"fly\"")))
        assertEquals(emptyList<Shortcut>(), shortcutsOf("["))
    }

    @Test
    fun `beeps begin and end in silence, so that they do not click`() {
        for (signal in Signal.entries) {
            val wave = Feedback.waveOf(signal.tones)
            assertTrue(signal.name, wave.isNotEmpty() && kotlin.math.abs(wave.first().toInt()) < 400 && kotlin.math.abs(wave.last().toInt()) < 400)
            assertTrue("${signal.name} is too long", wave.size < Feedback.RATE / 3)
        }
    }

    @Test
    fun `outlines show edges and leave surfaces clear`() {
        val picture = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply {
            eraseColor(0xff202020.toInt())
            for (x in 100 until 200) for (y in 0 until 100) setPixel(x, y, 0xffe0e0e0.toInt())
        }
        val outlines = outlinesOf(picture)
        assertEquals(0, outlines.getPixel(40, 50) ushr 24)
        assertEquals(0, outlines.getPixel(160, 50) ushr 24)
        assertTrue((97..102).any { outlines.getPixel(it, 50) ushr 24 > 200 })
    }
}
