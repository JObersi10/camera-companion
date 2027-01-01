package app.jobersi10.cameracompanion.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewTest {
    @Test
    fun `a preview of a shortcut only goes to its places, and never records or waits`() {
        val turn = StepAction.Turn(GimbalAngles(35f, 0f), 20f)
        val shortcut = Shortcut(
            "1", "Reveal", times = Shortcut.ENDLESS,
            steps = listOf(
                StepAction.Countdown(3), StepAction.Record(true), turn, StepAction.Focus(1, 6f), StepAction.Wait(10f), StepAction.Photo, StepAction.WaitFor(Cue.Tap),
                StepAction.Nudge(SettingKind.Aperture, true), StepAction.Center, StepAction.Repeat(2, 9), StepAction.Record(false),
            ).map { ShortcutStep(it, isTogether = it is StepAction.Focus, afterSeconds = 2f) },
        )
        val preview = shortcut.preview()
        assertEquals(listOf(turn.copy(seconds = 1.5f), StepAction.Focus(1, 0.5f), StepAction.Center), preview.steps.map { it.action })
        assertEquals(1, preview.times)
        assertEquals("still together", listOf(listOf(0, 1), listOf(2)), preview.groups)
        assertTrue(preview.steps.all { it.afterSeconds == 0f })
        // Nothing to look at without places.
        assertTrue(shortcut.copy(steps = listOf(ShortcutStep(StepAction.Photo))).preview().steps.isEmpty())
    }

    @Test
    fun `a preview turns briskly, but never like a swing`() {
        assertEquals(1f, previewSecondsFor(GimbalAngles(0f, 0f), GimbalAngles(10f, 0f)))
        assertEquals(3f, previewSecondsFor(GimbalAngles(-60f, 0f), GimbalAngles(60f, 20f)))
        assertEquals(1f, previewSecondsFor(null, GimbalAngles(60f, 20f)))
    }
}
