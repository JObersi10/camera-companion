package io.github.jobersi10.cameracompanion

import android.content.Intent
import android.os.Bundle
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import io.github.jobersi10.cameracompanion.core.CameraCapabilities
import io.github.jobersi10.cameracompanion.core.CameraDevice
import io.github.jobersi10.cameracompanion.core.CaptureResult
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.core.GimbalAngles
import io.github.jobersi10.cameracompanion.core.GimbalState
import io.github.jobersi10.cameracompanion.core.Shortcut
import io.github.jobersi10.cameracompanion.core.ShortcutStep
import io.github.jobersi10.cameracompanion.core.StepAction
import io.github.jobersi10.cameracompanion.ui.AutomationChoiceActivity
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AutomationTest {
    @get:Rule
    val saves = FinishSaves()

    private val context = ApplicationProvider.getApplicationContext<CompanionApplication>()
    private val client = ScriptedClient().apply { result = CaptureResult.Captured }
    private val gimbal = ScriptedGimbal()
    private val repository = CameraRepository(context, client, gimbal, ScriptedSetup())
    private val connected = ConnectionState.Connected(CameraDevice("AA:BB", "Somebody’s camera", isPaired = true), CameraCapabilities(true, true, true, true, model = "ILCE-6700"))

    private fun until(what: String, isTrue: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000
        while (!isTrue()) {
            check(System.nanoTime() < end) { "Never: $what. Told so far: ${told.map { it.action }}" }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
            Thread.sleep(1)
        }
    }

    private fun settle(block: suspend () -> Unit) = CoroutineScope(Dispatchers.IO).async { block() }.let { job -> until("saved") { job.isCompleted } }
    private val told get() = shadowOf(context).broadcastIntents.filter { it.action.orEmpty().contains("cameracompanion.event") }
    private fun wasTold(event: AutomationEvent) = told.any { it.action == event.action }

    @Test
    fun `nothing is done or told until it is allowed`() {
        settle { repository.preferences.setAutomation(false) }
        client.state.value = connected
        repository.automation.ask(AutomationCommand.RECORD_START, null)
        client.status.value = client.status.value.copy(isRecording = true)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        assertEquals(emptyList<Boolean>(), client.recordings.toList())
        assertTrue(told.isEmpty())
    }

    @Test
    fun `other apps work the camera, run shortcuts without the app being open, and hear about it`() {
        val move = Shortcut("id", "Reveal", listOf(ShortcutStep(StepAction.Turn(GimbalAngles(12f, -3f), 1f)), ShortcutStep(StepAction.Photo)))
        val following = Shortcut("other", "Follow", listOf(ShortcutStep(StepAction.Follow(true))))
        settle {
            repository.preferences.changeShortcuts { listOf(move, following) }
            repository.preferences.setAutomation(true)
        }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        repository.automation.ask(AutomationCommand.PHOTO, null)
        until("refused without a camera") { wasTold(AutomationEvent.COMMAND_FAILED) }
        client.state.value = connected
        gimbal.state.value = GimbalState.Ready
        until("connected") { wasTold(AutomationEvent.CONNECTED) && wasTold(AutomationEvent.GIMBAL_CONNECTED) }
        assertEquals("ILCE-6700", told.first { it.action == AutomationEvent.CONNECTED.action }.getStringExtra("model"))
        assertTrue("the name of a camera is nobody’s business", told.none { it.extras?.keySet().orEmpty().any { key -> it.getStringExtra(key).orEmpty().contains("Somebody") } })
        repository.automation.ask(AutomationCommand.RECORD_START, null)
        until("recording") { wasTold(AutomationEvent.RECORDING_STARTED) }
        // A connection that drops says nothing about the recording, which goes on.
        client.state.value = ConnectionState.Reconnecting(connected.device, 1, 3)
        client.status.value = client.status.value.copy(isRecording = false)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertTrue(!wasTold(AutomationEvent.RECORDING_STOPPED) && !wasTold(AutomationEvent.DISCONNECTED))
        client.state.value = connected
        repository.automation.ask(AutomationCommand.SHORTCUT, "reveal ")
        until("shortcut done") { wasTold(AutomationEvent.SHORTCUT_DONE) && wasTold(AutomationEvent.PHOTO_TAKEN) }
        assertEquals(1, client.photos)
        val before = told.count { it.action == AutomationEvent.COMMAND_FAILED.action }
        repository.automation.ask(AutomationCommand.SHORTCUT, "other")
        until("following needs the app") { told.count { it.action == AutomationEvent.COMMAND_FAILED.action } == before + 1 }
        settle { repository.preferences.setAutomation(false); repository.preferences.changeShortcuts { emptyList() } }
    }

    @Test
    fun `an intent is understood both ways, and nonsense is ignored`() {
        assertEquals(AutomationCommand.SHORTCUT to "Reveal", Automation.read(Intent(AutomationCommand.SHORTCUT.action).putExtra("name", "Reveal")))
        val chosen = AutomationChoiceActivity.resultFor(AutomationCommand.SHORTCUT, Shortcut("id", "Reveal"), "Reveal")
        assertEquals("Reveal", chosen.getStringExtra(Automation.PLUGIN_TEXT))
        assertEquals(AutomationCommand.SHORTCUT to "id", Automation.read(Intent(Automation.PLUGIN_FIRE).putExtra(Automation.PLUGIN_BUNDLE, chosen.getBundleExtra(Automation.PLUGIN_BUNDLE))))
        assertNull(Automation.read(Intent(Automation.PLUGIN_FIRE).putExtra(Automation.PLUGIN_BUNDLE, Bundle().apply { putString("command", "FORMAT_CARD") })))
        assertNull(Automation.read(Intent(Automation.PLUGIN_FIRE)))
    }

    @Test
    fun `every action is announced to Android`() {
        for (action in AutomationCommand.entries.map { it.action } + Automation.PLUGIN_FIRE) {
            val found = context.packageManager.queryBroadcastReceivers(Intent(action).setPackage(context.packageName), 0)
            assertEquals(action, listOf(AutomationReceiver::class.java.name), found.map { it.activityInfo.name })
        }
        assertEquals(1, context.packageManager.queryIntentActivities(Intent(Automation.PLUGIN_EDIT).setPackage(context.packageName), 0).size)
    }
}
