package io.github.jobersi10.cameracompanion.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.jobersi10.cameracompanion.AppPreferences
import io.github.jobersi10.cameracompanion.Automation
import io.github.jobersi10.cameracompanion.AutomationCommand
import io.github.jobersi10.cameracompanion.AutomationEvent
import io.github.jobersi10.cameracompanion.CompanionApplication
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.Shortcut
import kotlinx.coroutines.launch

/** Turns on what other apps may do, and lists the names they need for it. A tap copies one. */
@Composable
fun AutomationScreen(preferences: AppPreferences, onClose: () -> Unit) = Page(R.string.automation, onClose) {
    val context = LocalContext.current
    AutomationSwitch(preferences)
    Heading(R.string.automation_how)
    Text(stringResource(R.string.automation_plugin), style = MaterialTheme.typography.bodyMedium)
    Text(stringResource(R.string.automation_intents, context.packageName), style = MaterialTheme.typography.bodyMedium)
    Heading(R.string.automation_actions)
    AutomationCommand.entries.forEach { command ->
        Name(stringResource(command.title), command.action, if (command == AutomationCommand.SHORTCUT) stringResource(R.string.automation_extra, Automation.EXTRA_SHORTCUT) else null)
    }
    Heading(R.string.automation_events)
    AutomationEvent.entries.forEach { event -> Name(stringResource(event.title), event.action, event.extra?.let { stringResource(R.string.automation_extra, it) }) }
}

@Composable
private fun AutomationSwitch(preferences: AppPreferences) {
    val scope = rememberCoroutineScope()
    val isOn by preferences.isAutomationOn.collectAsState(false)
    SoftCard(Modifier.fillMaxWidth()) { SwitchRow(R.string.automation_allow, R.string.automation_allow_body, isOn) { scope.launch { preferences.setAutomation(it) } } }
}

@Composable
private fun Heading(title: Int) = Text(stringResource(title), Modifier.padding(top = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

@Composable
private fun Name(title: String, action: String, extra: String?) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxWidth().clickable(role = Role.Button) {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(title, action))
            // Newer versions of Android say so themselves.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(context, R.string.automation_copied, Toast.LENGTH_SHORT).show()
        }.padding(vertical = 6.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(action, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (extra != null) Text(extra, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Page(title: Int, onClose: () -> Unit, content: @Composable () -> Unit) {
    BackHandler(onBack = onClose)
    Scaffold(
        topBar = { TopAppBar({ Text(stringResource(title)) }, navigationIcon = { IconButton(onClose) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) } }) },
    ) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp), Arrangement.spacedBy(8.dp)) { content() }
    }
}

/** What Tasker or MacroDroid opens to ask what this app should do. */
@Composable
fun AutomationChoice(preferences: AppPreferences, onClose: () -> Unit, onChoose: (command: AutomationCommand, shortcut: Shortcut?, text: String) -> Unit) = Page(R.string.automation_choose, onClose) {
    val shortcuts by preferences.shortcuts.collectAsState(emptyList())
    AutomationSwitch(preferences)
    if (shortcuts.isNotEmpty()) Heading(R.string.shortcuts)
    shortcuts.forEach { shortcut ->
        val name = nameOf(shortcut)
        Choice(name) { onChoose(AutomationCommand.SHORTCUT, shortcut, name) }
    }
    Heading(R.string.automation_actions)
    AutomationCommand.entries.filter { it != AutomationCommand.SHORTCUT }.forEach { command ->
        val text = stringResource(command.title)
        Choice(text) { onChoose(command, null, text) }
    }
}

@Composable
private fun Choice(text: String, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 12.dp)) { Text(text, style = MaterialTheme.typography.bodyLarge) }

class AutomationChoiceActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val preferences = (application as CompanionApplication).cameras.preferences
        setContent {
            CompanionTheme(isSystemInDarkTheme()) {
                AutomationChoice(preferences, ::finish) { command, shortcut, text ->
                    setResult(RESULT_OK, resultFor(command, shortcut, text))
                    finish()
                }
            }
        }
    }

    companion object {
        internal fun resultFor(command: AutomationCommand, shortcut: Shortcut?, text: String) = Intent()
            .putExtra(Automation.PLUGIN_BUNDLE, Bundle().apply {
                putString(Automation.PLUGIN_COMMAND, command.name)
                if (shortcut != null) putString(Automation.EXTRA_SHORTCUT, shortcut.id)
            })
            .putExtra(Automation.PLUGIN_TEXT, text)
    }
}
