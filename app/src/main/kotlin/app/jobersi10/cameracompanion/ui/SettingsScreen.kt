package app.jobersi10.cameracompanion.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.key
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.BackgroundCameras
import app.jobersi10.cameracompanion.BackgroundMode
import app.jobersi10.cameracompanion.GalleryMode
import app.jobersi10.cameracompanion.ImportChoice
import app.jobersi10.cameracompanion.ImportSize
import app.jobersi10.cameracompanion.LeaveMode
import app.jobersi10.cameracompanion.BuildConfig
import app.jobersi10.cameracompanion.R
import java.text.DateFormat
import java.util.Date
import app.jobersi10.cameracompanion.SOURCE_URL
import app.jobersi10.cameracompanion.ShutterMode
import app.jobersi10.cameracompanion.Theme
import app.jobersi10.cameracompanion.UpdateState
import app.jobersi10.cameracompanion.VolumeKeys
import app.jobersi10.cameracompanion.core.ConnectionState
import app.jobersi10.cameracompanion.installedVersion
import app.jobersi10.cameracompanion.saveOriginalTo
import app.jobersi10.cameracompanion.shareableUri
import app.jobersi10.cameracompanion.writeLogFile
import java.io.File
import kotlinx.coroutines.launch

/** What belongs together in the settings. Each has a page of its own. */
private enum class SettingsPage(val icon: Int, val title: Int, val body: Int) {
    Import(R.drawable.ic_import, R.string.settings_page_import, R.string.settings_page_import_body),
    Shooting(R.drawable.ic_aperture, R.string.settings_page_shooting, R.string.settings_page_shooting_body),
    Controls(R.drawable.ic_shortcut, R.string.settings_page_controls, R.string.settings_page_controls_body),
    Background(R.drawable.ic_bell, R.string.settings_background, R.string.settings_page_background_body),
    Looks(R.drawable.ic_tune, R.string.settings_page_looks, R.string.settings_page_looks_body),
    About(R.drawable.ic_heart, R.string.settings_about, R.string.settings_page_about_body),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: LibraryViewModel, camera: CameraViewModel, setup: SetupViewModel, onOpenSetup: () -> Unit) {
    val connection by camera.connection.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    var areKeysOpen by rememberSaveable { mutableStateOf(false) }
    var isAutomationOpen by rememberSaveable { mutableStateOf(false) }
    var areGuidesOpen by rememberSaveable { mutableStateOf(false) }
    if (isAutomationOpen) return AutomationScreen(camera.preferences) { isAutomationOpen = false }
    if (areGuidesOpen) return GuidesScreen { areGuidesOpen = false }
    if (areKeysOpen) return KeysScreen(camera) { areKeysOpen = false }
    val opened = page
    BackHandler(opened != null) { page = null }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(opened?.title ?: R.string.tab_settings)) },
            navigationIcon = { if (opened != null) IconButton({ page = null }) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) } },
        )
    }) { insets ->
        // Every page begins at its top.
        key(opened) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(insets).padding(bottom = 24.dp)) {
                when (opened) {
                    null -> Overview(setup, onOpenSetup) { page = it }
                    SettingsPage.Import -> ImportSettings(viewModel)
                    SettingsPage.Shooting -> ShootingSettings(viewModel, camera)
                    SettingsPage.Controls -> {
                        Card {
                            LinkRow(R.string.keys_open, R.string.keys_open_body) { areKeysOpen = true }
                            LinkRow(R.string.automation, R.string.automation_body) { isAutomationOpen = true }
                        }
                        VolumeKeySettings(camera)
                    }
                    SettingsPage.Background -> Card { BackgroundSettings(viewModel) }
                    SettingsPage.Looks -> LooksSettings(viewModel, camera)
                    SettingsPage.About -> AboutSettings(viewModel, connection) { areGuidesOpen = true }
                }
            }
        }
    }
}

/** The cameras, and below them where to find everything else. */
@Composable
private fun Overview(setup: SetupViewModel, onOpenSetup: () -> Unit, onOpen: (SettingsPage) -> Unit) {
    val cameras by setup.cameras.collectAsStateWithLifecycle()
    Card {
        if (cameras.size < 2) PageRow(R.drawable.ic_camera, setupTitle(null), stringResource(R.string.setup_summary), onOpenSetup)
        else cameras.forEach { device ->
            PageRow(R.drawable.ic_camera, setupTitle(device), stringResource(R.string.setup_summary)) {
                setup.choose(device)
                onOpenSetup()
            }
        }
    }
    // What is changed often comes first, and what is only read at the end.
    for (group in listOf(SettingsPage.entries.take(4), SettingsPage.entries.drop(4))) Card {
        group.forEach { page -> PageRow(page.icon, stringResource(page.title), stringResource(page.body)) { onOpen(page) } }
    }
}

@Composable
private fun PageRow(icon: Int, title: String, body: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
    }
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ImportSettings(viewModel: LibraryViewModel) {
    val choice by viewModel.importChoice.collectAsStateWithLifecycle()
    val importSize by viewModel.importSize.collectAsStateWithLifecycle()
    Group(R.string.settings_gallery) {
        val gallery by viewModel.galleryMode.collectAsStateWithLifecycle()
        Choices(GalleryMode.entries, gallery ?: GalleryMode.Nothing, viewModel::setGalleryMode) {
            when (it) {
                GalleryMode.Nothing -> R.string.gallery_nothing to R.string.gallery_nothing_body
                GalleryMode.Jpeg -> R.string.gallery_jpeg to R.string.gallery_jpeg_body
                GalleryMode.Originals -> R.string.gallery_originals to R.string.gallery_originals_body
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
}

@Composable
private fun ShootingSettings(viewModel: LibraryViewModel, camera: CameraViewModel) {
    val shutterMode by viewModel.shutterMode.collectAsStateWithLifecycle()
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
}

@Composable
private fun VolumeKeySettings(camera: CameraViewModel) {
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
}

@Composable
private fun LooksSettings(viewModel: LibraryViewModel, camera: CameraViewModel) {
    val theme by viewModel.theme.collectAsStateWithLifecycle()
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
    Group(R.string.settings_feedback) {
        val (sound, vibration) = camera.feedbackOptions.collectAsStateWithLifecycle().value
        SwitchRow(R.string.feedback_sound, R.string.feedback_sound_body, sound, camera::setSound)
        SwitchRow(R.string.feedback_vibration, R.string.feedback_vibration_body, vibration, camera::setVibration)
    }
}

@Composable
private fun AboutSettings(viewModel: LibraryViewModel, connection: ConnectionState, onGuides: () -> Unit) {
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val version = remember { installedVersion(context) }
    val update by viewModel.update.collectAsStateWithLifecycle()
    val isAutomatic by viewModel.looksForUpdates.collectAsStateWithLifecycle()
    Card {
        Text(stringResource(R.string.version, version), Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
        val wantsBetas by viewModel.wantsBetas.collectAsStateWithLifecycle()
        val found = update.news
        if (found == null) LinkRow(R.string.update_look, update.text) { viewModel.lookForUpdate() }
        else Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
            Text(found.first, style = MaterialTheme.typography.bodyLarge)
            // Android only updates an app with one that carries the same signature.
            if (update is UpdateState.Beta && !BuildConfig.IS_TEST_BUILD) Text(stringResource(R.string.update_beta_key), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button({ links.openUri(found.second) }) { Text(stringResource(R.string.update_open)) }
        }
        SwitchRow(R.string.update_beta, R.string.update_beta_body, wantsBetas, viewModel::setWantsBetas)
        SwitchRow(R.string.update_automatic, R.string.update_automatic_body, isAutomatic, viewModel::setLooksForUpdates)
    }
    Card {
        LinkRow(R.string.report_problem, R.string.report_problem_body) { links.openUri("$SOURCE_URL/issues/new/choose") }
        LogRow(connection)
        LinkRow(R.string.guides, R.string.guides_body, onGuides)
    }
    Card {
        listOf(R.string.about_body, R.string.about_libraries).forEach {
            Text(stringResource(it), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium)
        }
        QuietButton({ links.openUri(SOURCE_URL) }, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { Text(stringResource(R.string.about_source)) }
    }
}

/** What there is, and where. Null if there is nothing new. */
internal val UpdateState.news: Pair<String, String>?
    @Composable get() = when (this) {
        is UpdateState.Available -> stringResource(R.string.update_available, version) to page
        is UpdateState.Beta -> stringResource(R.string.update_beta_available, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))) to page
        else -> null
    }

private val UpdateState.text
    get() = when (this) {
        UpdateState.Unknown, is UpdateState.Available, is UpdateState.Beta -> R.string.update_look_body
        UpdateState.Looking -> R.string.update_looking
        UpdateState.Newest -> R.string.update_newest
        UpdateState.Unreachable -> R.string.update_unreachable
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
    Card(0.dp, content)
}

@Composable
private fun Card(above: Dp = 12.dp, content: @Composable ColumnScope.() -> Unit) = Surface(
    Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = above), MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainer,
) { Column(Modifier.padding(vertical = 8.dp), content = content) }

@Composable
private fun SectionHeading(text: Int) = Text(
    stringResource(text),
    Modifier.padding(start = 28.dp, end = 16.dp, top = 24.dp, bottom = 8.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium,
    color = MaterialTheme.colorScheme.primary,
)

