package io.github.jobersi10.cameracompanion.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jobersi10.cameracompanion.BackgroundCameras
import io.github.jobersi10.cameracompanion.BackgroundMode
import io.github.jobersi10.cameracompanion.ImportChoice
import io.github.jobersi10.cameracompanion.ImportSize
import io.github.jobersi10.cameracompanion.LeaveMode
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.ShutterMode
import io.github.jobersi10.cameracompanion.Theme
import io.github.jobersi10.cameracompanion.VolumeKeys
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.saveOriginalTo
import io.github.jobersi10.cameracompanion.shareableUri
import io.github.jobersi10.cameracompanion.writeLogFile
import java.io.File
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: LibraryViewModel, camera: CameraViewModel, setup: SetupViewModel, onOpenSetup: () -> Unit) {
    val choice by viewModel.importChoice.collectAsStateWithLifecycle()
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val importSize by viewModel.importSize.collectAsStateWithLifecycle()
    val shutterMode by viewModel.shutterMode.collectAsStateWithLifecycle()
    val connection by camera.connection.collectAsStateWithLifecycle()
    var isSupportOpen by rememberSaveable { mutableStateOf(false) }
    var areKeysOpen by rememberSaveable { mutableStateOf(false) }
    var isAutomationOpen by rememberSaveable { mutableStateOf(false) }
    if (isAutomationOpen) return AutomationScreen(camera.preferences) { isAutomationOpen = false }
    var areGuidesOpen by rememberSaveable { mutableStateOf(false) }
    if (areGuidesOpen) return GuidesScreen { areGuidesOpen = false }
    if (areKeysOpen) return KeysScreen(camera) { areKeysOpen = false }
    if (isSupportOpen) {
        val status by camera.status.collectAsStateWithLifecycle()
        return SupportScreen(connection, status) { isSupportOpen = false }
    }
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.tab_settings)) }) }) { insets ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(insets).padding(bottom = 24.dp)) {
            Group(R.string.settings_camera) {
                val cameras by setup.cameras.collectAsStateWithLifecycle()
                if (cameras.size < 2) SetupRow(setupTitle(null), onOpenSetup)
                else cameras.forEach { device ->
                    SetupRow(setupTitle(device)) {
                        setup.choose(device)
                        onOpenSetup()
                    }
                }
            }
            Group(R.string.settings_background) { BackgroundSettings(viewModel) }
            Group(R.string.settings_theme) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(16.dp)) {
                    Theme.entries.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = option == theme,
                            onClick = { viewModel.setTheme(option) },
                            shape = SegmentedButtonDefaults.itemShape(index, Theme.entries.size),
                        ) {
                            val title = when (option) {
                                Theme.System -> R.string.theme_system
                                Theme.Light -> R.string.theme_light
                                Theme.Dark -> R.string.theme_dark
                            }
                            Text(stringResource(title))
                        }
                    }
                }
            }
            Group(R.string.settings_import) {
                Choices(ImportChoice.entries, choice, viewModel::setImportChoice) {
                    when (it) {
                        ImportChoice.All -> R.string.import_all to R.string.import_all_body
                        ImportChoice.Photos -> R.string.import_photos to R.string.import_photos_body
                        ImportChoice.Raw -> R.string.import_raw to R.string.import_raw_body
                    }
                }
            }
            Group(R.string.settings_size) {
                Choices(ImportSize.entries, importSize, viewModel::setImportSize) {
                    when (it) {
                        ImportSize.Full -> R.string.size_full to R.string.size_full_body
                        ImportSize.Preview -> R.string.size_preview to R.string.size_preview_body
                    }
                }
            }
            Group(R.string.settings_import_page) {
                val areGrouped by viewModel.areBurstsGrouped.collectAsStateWithLifecycle()
                SwitchRow(R.string.group_bursts, R.string.group_bursts_body, areGrouped, viewModel::setBurstsGrouped)
                val areMomentsGrouped by viewModel.areMomentsGrouped.collectAsStateWithLifecycle()
                val verifies by viewModel.verifiesImports.collectAsStateWithLifecycle()
                SwitchRow(R.string.verify_imports, R.string.verify_imports_body, verifies, viewModel::setVerifiesImports)
                SwitchRow(R.string.group_moments, R.string.group_moments_body, areMomentsGrouped, viewModel::setMomentsGrouped)
            }
            Group(R.string.settings_shutter) {
                Choices(ShutterMode.entries, shutterMode, viewModel::setShutterMode) {
                    when (it) {
                        ShutterMode.Click -> R.string.shutter_click to R.string.shutter_click_body
                        ShutterMode.Focus -> R.string.shutter_focus to R.string.shutter_focus_body
                        ShutterMode.Burst -> R.string.shutter_burst to R.string.shutter_burst_body
                    }
                }
            }
            Group(R.string.settings_following) {
                val isLocked by camera.isSubjectLocked.collectAsStateWithLifecycle()
                SwitchRow(R.string.subject_lock, R.string.subject_lock_body, isLocked, camera::setSubjectLocked)
            }
            Group(R.string.settings_leave) {
                val leave by camera.leaveMode.collectAsStateWithLifecycle()
                Choices(LeaveMode.entries, leave, camera::setLeaveMode) {
                    when (it) {
                        LeaveMode.Stop -> R.string.leave_stop to R.string.leave_stop_body
                        LeaveMode.Window -> R.string.leave_window to R.string.leave_window_body
                        LeaveMode.KeepGoing -> R.string.leave_go_on to R.string.leave_go_on_body
                    }
                }
            }
            Group(R.string.settings_volume_keys) {
                val keys by camera.volumeKeys.collectAsStateWithLifecycle()
                Choices(VolumeKeys.entries, keys, camera::setVolumeKeys) {
                    when (it) {
                        VolumeKeys.Shutter -> R.string.volume_shutter to R.string.volume_shutter_body
                        VolumeKeys.Follow -> R.string.volume_follow to R.string.volume_follow_body
                        VolumeKeys.Volume -> R.string.volume_volume to R.string.volume_volume_body
                    }
                }
            }
            Group(R.string.settings_keys) {
                LinkRow(R.string.keys_open, R.string.keys_open_body) { areKeysOpen = true }
                LinkRow(R.string.automation, R.string.automation_body) { isAutomationOpen = true }
            }
            Group(R.string.settings_feedback) {
                val (sound, vibration) = camera.feedbackOptions.collectAsStateWithLifecycle().value
                SwitchRow(R.string.feedback_sound, R.string.feedback_sound_body, sound, camera::setSound)
                SwitchRow(R.string.feedback_vibration, R.string.feedback_vibration_body, vibration, camera::setVibration)
            }
            Group(R.string.settings_help) {
                LinkRow(R.string.guides, R.string.guides_body) { areGuidesOpen = true }
                LinkRow(R.string.support_title, R.string.support_summary) { isSupportOpen = true }
                LogRow(connection)
            }
            Group(R.string.settings_about) {
                listOf(
                    stringResource(R.string.version, version),
                    stringResource(R.string.about_body),
                    stringResource(R.string.about_libraries),
                ).forEach {
                    Text(it, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium)
                }
                QuietButton({ links.openUri(SOURCE_URL) }, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text(stringResource(R.string.about_source))
                }
            }
        }
    }
}

/** What happens while the app is closed. */
@Composable
private fun BackgroundSettings(viewModel: LibraryViewModel) {
    val context = LocalContext.current
    val mode by viewModel.backgroundMode.collectAsStateWithLifecycle()
    val imports by viewModel.isBackgroundImportOn.collectAsStateWithLifecycle()
    val wantsLocation by viewModel.wantsLocation.collectAsStateWithLifecycle()
    Choices(listOf(BackgroundMode.Dynamic, BackgroundMode.Always, BackgroundMode.Never), mode, viewModel::setBackgroundMode) {
        when (it) {
            BackgroundMode.Always -> R.string.background_always to R.string.background_always_body
            BackgroundMode.Dynamic -> R.string.background_dynamic to R.string.background_dynamic_body
            BackgroundMode.Never -> R.string.background_never to R.string.background_never_body
        }
    }
    if (mode == BackgroundMode.Dynamic) SwitchRow(R.string.background_import, R.string.background_import_body, imports, viewModel::setBackgroundImport)
    var isAllowed by remember { mutableStateOf(BackgroundCameras.canLocateInBackground(context)) }
    LifecycleResumeEffect(Unit) {
        isAllowed = BackgroundCameras.canLocateInBackground(context)
        onPauseOrDispose { }
    }
    val request = rememberLauncherForActivityResult(RequestPermission()) { isAllowed = BackgroundCameras.canLocateInBackground(context) }
    // Before Android 12, looking for Bluetooth devices counts as location too.
    val needsIt = wantsLocation || Build.VERSION.SDK_INT < Build.VERSION_CODES.S
    if (mode != BackgroundMode.Never && needsIt && !isAllowed) {
        LinkRow(R.string.background_location, R.string.background_location_body) { request.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }
    }
}

@Composable
private fun SetupRow(title: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Icon(painterResource(R.drawable.ic_camera), null)
    Column {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(
            stringResource(R.string.setup_summary),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Options of which one is always chosen, each with a title and an explanation. */
@Composable
private fun <T> Choices(options: List<T>, chosen: T, onChoose: (T) -> Unit, texts: (T) -> Pair<Int, Int>) =
    Column(Modifier.selectableGroup()) {
        options.forEach { option ->
            val (title, body) = texts(option)
            Row(
                Modifier.fillMaxWidth().selectable(option == chosen, role = Role.RadioButton) { onChoose(option) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(option == chosen, onClick = null)
                Column(Modifier.padding(start = 16.dp)) {
                    Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(body),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

@Composable
private fun LinkRow(title: Int, body: Int, onClick: () -> Unit) = Column(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
) {
    Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
    Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun LogRow(connection: ConnectionState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val camera = (connection as? ConnectionState.Connected)?.device?.name
    fun withLog(use: suspend (File) -> Unit) {
        scope.launch {
            val file = writeLogFile(context, camera)
            if (file == null) Toast.makeText(context, R.string.log_failed, Toast.LENGTH_LONG).show() else use(file)
        }
    }
    val saver = rememberLauncherForActivityResult(CreateDocument("text/plain")) { target ->
        if (target != null) withLog { file ->
            val isSaved = saveOriginalTo(context, shareableUri(context, file), target)
            Toast.makeText(context, if (isSaved) R.string.saved_there else R.string.log_failed, Toast.LENGTH_LONG).show()
        }
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(stringResource(R.string.log_title), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.log_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton({ saver.launch("camera-companion-log.txt") }) { Text(stringResource(R.string.save)) }
            QuietButton({
                withLog { file ->
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, shareableUri(context, file))
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(Intent.createChooser(send, null))
                }
            }) { Text(stringResource(R.string.share)) }
        }
    }
}

/** Things that belong together, on one rounded card. */
@Composable
private fun Group(title: Int, content: @Composable ColumnScope.() -> Unit) {
    SectionHeading(title)
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp), MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainer,
    ) { Column(Modifier.padding(vertical = 8.dp), content = content) }
}

@Composable
private fun SectionHeading(text: Int) = Text(
    stringResource(text),
    Modifier.padding(start = 28.dp, end = 16.dp, top = 24.dp, bottom = 8.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium,
    color = MaterialTheme.colorScheme.primary,
)

private const val SOURCE_URL = "https://github.com/JObersi10/sony-creators"
