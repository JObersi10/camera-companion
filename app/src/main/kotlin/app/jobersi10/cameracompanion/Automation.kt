package app.jobersi10.cameracompanion

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import app.jobersi10.cameracompanion.core.CaptureResult
import app.jobersi10.cameracompanion.core.ConnectionState
import app.jobersi10.cameracompanion.core.GimbalState
import app.jobersi10.cameracompanion.core.Shortcut
import app.jobersi10.cameracompanion.core.ShortcutRunner
import app.jobersi10.cameracompanion.core.StepAction
import app.jobersi10.cameracompanion.core.takes.MarkerKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch

/** What other apps can ask for. Its name is the end of the intent's action. */
enum class AutomationCommand(val title: Int) {
    PHOTO(R.string.key_shutter), RECORD_START(R.string.record_start), RECORD_STOP(R.string.record_stop),
    SHORTCUT(R.string.automation_run_shortcut), SHORTCUT_STOP(R.string.automation_stop_shortcut),
    CONNECT(R.string.automation_connect), DISCONNECT(R.string.disconnect),
    FOLLOW_START(R.string.step_follow), FOLLOW_STOP(R.string.step_follow_stop), CENTER(R.string.key_center),
    MARK_GOOD(R.string.key_good), MARK_BAD(R.string.key_bad), MARK_FAVOURITE(R.string.key_favourite);

    val action get() = "$AUTOMATION.action.$name"
}

/** What other apps are told. [extra] is a value that comes along. */
enum class AutomationEvent(val title: Int, val extra: String? = null) {
    CONNECTED(R.string.automation_connected, "model"), DISCONNECTED(R.string.automation_disconnected),
    PHOTO_TAKEN(R.string.automation_photo), RECORDING_STARTED(R.string.automation_recording), RECORDING_STOPPED(R.string.automation_recorded),
    IMPORT_DONE(R.string.automation_imported, "count"), IMPORT_INCOMPLETE(R.string.automation_import_incomplete, "missing"),
    GIMBAL_CONNECTED(R.string.automation_gimbal), GIMBAL_DISCONNECTED(R.string.automation_gimbal_gone),
    FOLLOWING_STARTED(R.string.automation_following), FOLLOWING_STOPPED(R.string.automation_followed),
    SHORTCUT_DONE(R.string.automation_shortcut_done, "name"), SHORTCUT_FAILED(R.string.automation_shortcut_failed, "name"),
    BATTERY_LOW(R.string.automation_battery, "percent"), COMMAND_FAILED(R.string.automation_refused, "command");

    val action get() = "$AUTOMATION.event.$name"
}

private const val AUTOMATION = "app.jobersi10.cameracompanion"

/** Lets Tasker, MacroDroid and others work the camera, and tells them what happens. Both only once the user has turned it on. */
@OptIn(ExperimentalCoroutinesApi::class)
class Automation(private val context: Context, private val scope: CoroutineScope, private val repository: CameraRepository) {
    private val client = repository.client
    private val gimbal = repository.gimbal
    private val screen get() = repository.watch.screen.value

    @Volatile
    private var isOn = false
    private var running: Job? = null

    fun begin() {
        scope.launch {
            repository.preferences.isAutomationOn.collectLatest {
                isOn = it
                if (it) watch()
            }
        }
    }

    fun tell(event: AutomationEvent, value: Any? = null) {
        if (!isOn) return
        val intent = Intent(event.action)
        // As text, because not every app that listens can read numbers.
        if (event.extra != null && value != null) intent.putExtra(event.extra, value.toString())
        context.sendBroadcast(intent)
    }

    /** What is so when it begins to look is no news. */
    private fun <T> CoroutineScope.onChange(flow: Flow<T>, tell: (T) -> Unit) = launch { flow.distinctUntilChanged().drop(1).collect { tell(it) } }

    private suspend fun watch() = coroutineScope {
        // While it reconnects, it is still the same connection.
        onChange(client.state.mapNotNull { state -> if (state is ConnectionState.Connected) true to state.capabilities.model else if (state.isOver) false to null else null }) { (isConnected, model) ->
            if (isConnected) tell(AutomationEvent.CONNECTED, model) else tell(AutomationEvent.DISCONNECTED)
        }
        // Without a connection, or before the camera has said anything, nobody knows whether it records.
        onChange(combine(client.state, client.status) { state, status -> status.isRecording.takeIf { state is ConnectionState.Connected && status.settings.isNotEmpty() } }.mapNotNull { it }) {
            tell(if (it) AutomationEvent.RECORDING_STARTED else AutomationEvent.RECORDING_STOPPED)
        }
        onChange(client.status.mapNotNull { it.batteryPercent }.map { percent -> percent.takeIf { it <= LOW_PERCENT } != null }) { isLow -> if (isLow) tell(AutomationEvent.BATTERY_LOW, client.status.value.batteryPercent) }
        onChange(gimbal.state.map { it == GimbalState.Ready }) { tell(if (it) AutomationEvent.GIMBAL_CONNECTED else AutomationEvent.GIMBAL_DISCONNECTED) }
        onChange(repository.watch.screen.flatMapLatest { shown -> shown?.following?.map { it.isOn } ?: flowOf(false) }) { tell(if (it) AutomationEvent.FOLLOWING_STARTED else AutomationEvent.FOLLOWING_STOPPED) }
        onChange(repository.importer.state.map { it.isRunning }) { isRunning ->
            val state = repository.importer.state.value
            if (!isRunning) if (state.isComplete) tell(AutomationEvent.IMPORT_DONE, state.saved) else tell(AutomationEvent.IMPORT_INCOMPLETE, state.total - state.saved)
        }
    }

    /** [shortcut] is the id or the name of one. */
    fun ask(command: AutomationCommand, shortcut: String?) {
        scope.launch {
            // Asked here and not remembered, because this may be the first thing that happens in the app.
            if (!repository.preferences.isAutomationOn.first()) return@launch Unit.also { Log.i(TAG, "$command is ignored, because automation is off") }
            isOn = true
            val isDone = act(command, shortcut)
            Log.i(TAG, "$command: ${if (isDone) "done" else "not possible"}")
            if (!isDone) tell(AutomationEvent.COMMAND_FAILED, command.name)
        }
    }

    private suspend fun act(command: AutomationCommand, shortcut: String?): Boolean = when (command) {
        AutomationCommand.PHOTO -> isConnected && shoot() == CaptureResult.Captured
        AutomationCommand.RECORD_START -> isConnected && (client.status.value.isRecording || client.setRecording(true))
        AutomationCommand.RECORD_STOP -> isConnected && (!client.status.value.isRecording || client.setRecording(false))
        AutomationCommand.CONNECT -> connect()
        AutomationCommand.DISCONNECT -> true.also { repository.disconnect() }
        AutomationCommand.FOLLOW_START -> follow(true)
        AutomationCommand.FOLLOW_STOP -> follow(false)
        AutomationCommand.CENTER -> (gimbal.state.value == GimbalState.Ready).also { if (it) screen?.press(RemoteAction.Center, isDown = true) ?: gimbal.center() }
        AutomationCommand.MARK_GOOD -> repository.takes.mark(MarkerKind.Good) != null
        AutomationCommand.MARK_BAD -> repository.takes.mark(MarkerKind.Bad) != null
        AutomationCommand.MARK_FAVOURITE -> repository.takes.mark(MarkerKind.Favourite) != null
        AutomationCommand.SHORTCUT -> {
            val all = repository.preferences.shortcuts.first()
            val found = all.find { it.id == shortcut } ?: all.find { it.name.trim().equals(shortcut?.trim(), ignoreCase = true) }
            found != null && isConnected && (screen?.run(found) ?: runUnseen(found))
        }
        AutomationCommand.SHORTCUT_STOP -> true.also {
            screen?.stopShortcut()
            running?.cancel()
        }
    }

    private val isConnected get() = client.state.value is ConnectionState.Connected

    private suspend fun shoot(): CaptureResult = client.capture().also { if (it == CaptureResult.Captured) tell(AutomationEvent.PHOTO_TAKEN) }

    private suspend fun follow(isOn: Boolean): Boolean {
        val shown = screen ?: return !isOn
        if (shown.following.first().isOn == isOn) return true
        if (isOn && gimbal.state.value != GimbalState.Ready) return false
        shown.press(RemoteAction.Follow, isDown = true)
        return shown.following.first().isOn == isOn
    }

    private suspend fun connect(): Boolean {
        if (!client.state.value.isOver) return true
        val camera = repository.lastCamera.first() ?: return false
        return try {
            repository.connect(camera)
            true
        } catch (error: IllegalStateException) {
            // Android lets nobody begin that while the app is closed, and without its service the connection would not last.
            Log.i(TAG, "Not allowed to connect from here: ${error.javaClass.simpleName}")
            client.disconnect()
            false
        }
    }

    /** Without a screen there are no focus points, and nobody can be followed. Everything else works. */
    private fun runUnseen(shortcut: Shortcut): Boolean {
        if (running?.isActive == true || repository.isShortcutRunning || repository.isSeriesRunning) return false
        val steps = ShortcutSteps(client, gimbal, object : StepHost {
            override suspend fun shoot() = this@Automation.shoot()
            override fun mark(kind: MarkerKind) = repository.takes.mark(kind) != null
        })
        if (shortcut.steps.any { it.action == StepAction.Follow(true) || it.action is StepAction.WaitFor } || steps.obstacle(shortcut, focusPoints = 0) != null) return false
        repository.isShortcutRunning = true
        running = scope.launch {
            try {
                val failure = ShortcutRunner(SystemClock::elapsedRealtime, steps::perform).run(shortcut)
                tell(if (failure == null) AutomationEvent.SHORTCUT_DONE else AutomationEvent.SHORTCUT_FAILED, shortcut.name)
            } finally {
                repository.isShortcutRunning = false
            }
        }
        return true
    }

    companion object {
        private const val TAG = "Automation"
        private const val LOW_PERCENT = 15
        const val EXTRA_SHORTCUT = "name"

        /** Tasker, MacroDroid, Automate and Locale all speak this. The app that asks for an action keeps the bundle and hands it back. */
        const val PLUGIN_EDIT = "com.twofortyfouram.locale.intent.action.EDIT_SETTING"
        const val PLUGIN_FIRE = "com.twofortyfouram.locale.intent.action.FIRE_SETTING"
        const val PLUGIN_BUNDLE = "com.twofortyfouram.locale.intent.extra.BUNDLE"
        const val PLUGIN_TEXT = "com.twofortyfouram.locale.intent.extra.BLURB"
        const val PLUGIN_COMMAND = "command"

        /** What an intent asks for, in either of the two ways. Null if it makes no sense, because any app can send one. */
        fun read(intent: Intent): Pair<AutomationCommand, String?>? = try {
            val chosen = if (intent.action == PLUGIN_FIRE) intent.getBundleExtra(PLUGIN_BUNDLE) else null
            val command = AutomationCommand.entries.find { if (chosen != null) it.name == chosen.getString(PLUGIN_COMMAND) else it.action == intent.action }
            command?.to(if (chosen != null) chosen.getString(EXTRA_SHORTCUT) else intent.getStringExtra(EXTRA_SHORTCUT))
        } catch (error: RuntimeException) {
            null.also { Log.i(TAG, "Unreadable: ${error.javaClass.simpleName}") }
        }
    }
}

/** Open for every app on this phone. [Automation.ask] does nothing unless the user has allowed it. */
class AutomationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val (command, shortcut) = Automation.read(intent) ?: return
        (context.applicationContext as CompanionApplication).cameras.automation.ask(command, shortcut)
    }
}
