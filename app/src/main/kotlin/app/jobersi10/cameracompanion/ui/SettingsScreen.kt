package app.jobersi10.cameracompanion.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import app.jobersi10.cameracompanion.R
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
import java.text.DateFormat
import java.util.Date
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

@Composable
fun SettingsScreen(viewModel: LibraryViewModel, camera: CameraViewModel, setup: SetupViewModel, onOpenSetup: () -> Unit) {
    val connection by camera.connection.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    var areKeysOpen by rememberSaveable { mutableStateOf(false) }
    var isAutomationOpen by rememberSaveable { mutableStateOf(false) }
    var areGuidesOpen by rememberSaveable { mutableStateOf(false) }
    var isTroubleOpen by rememberSaveable { mutableStateOf(false) }
    // A page that was opened from another one comes from the right, and goes back there.
    val place = if (isAutomationOpen) "automation" else if (areGuidesOpen) "guides" else if (isTroubleOpen) "trouble" else if (areKeysOpen) "keys" else page?.name.orEmpty()
    Sliding(place, { if (it.isEmpty()) 0 else if (it.first().isUpperCase()) 1 else 2 }) { shown ->
        when (shown) {
            "automation" -> AutomationScreen(camera.preferences) { isAutomationOpen = false }
            "guides" -> GuidesScreen { areGuidesOpen = false }
            "trouble" -> TroubleScreen { isTroubleOpen = false }
            "keys" -> KeysScreen(camera) { areKeysOpen = false }
            else -> SettingsList(
                SettingsPage.entries.find { it.name == shown }, viewModel, camera, setup, connection, onOpenSetup, { page = it }, onKeys = { areKeysOpen = true }, onAutomation = { isAutomationOpen = true },
                onTrouble = { isTroubleOpen = true }, onGuides = { areGuidesOpen = true },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsList(
    opened: SettingsPage?, viewModel: LibraryViewModel, camera: CameraViewModel, setup: SetupViewModel, connection: ConnectionState, onOpenSetup: () -> Unit, onPage: (SettingsPage?) -> Unit,
    onKeys: () -> Unit, onAutomation: () -> Unit, onTrouble: () -> Unit, onGuides: () -> Unit,
) {
    BackHandler(opened != null) { onPage(null) }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(opened?.title ?: R.string.tab_settings)) },
            navigationIcon = { if (opened != null) IconButton({ onPage(null) }) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) } },
        )
    }) { insets ->
        // Every page begins at its top.
        key(opened) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(insets).padding(bottom = 24.dp)) {
                when (opened) {
                    null -> Overview(setup, onOpenSetup, onPage)
                    SettingsPage.Import -> ImportSettings(viewModel)
                    SettingsPage.Shooting -> ShootingSettings(viewModel, camera)
                    SettingsPage.Controls -> {
                        Card {
                            LinkRow(R.drawable.ic_accessories, R.string.keys_open, R.string.keys_open_body, onKeys)
                            LinkRow(R.drawable.ic_repeat, R.string.automation, R.string.automation_body, onAutomation)
                        }
                        VolumeKeySettings(camera)
                    }
                    SettingsPage.Background -> Card { BackgroundSettings(viewModel) }
                    SettingsPage.Looks -> LooksSettings(viewModel, camera)
                    SettingsPage.About -> AboutSettings(viewModel, connection, onTrouble, onGuides)
                }
            }
        }
    }
}

/** The cameras, and below them where to find everything else. */
@Composable
private fun Overview(setup: SetupViewModel, onOpenSetup: () -> Unit, onOpen: (SettingsPage) -> Unit) = BoxWithConstraints {
    val cameras by setup.cameras.collectAsStateWithLifecycle()
    val camera = @Composable {
        Card {
            if (cameras.size < 2) PageRow(R.drawable.ic_camera, setupTitle(null), stringResource(R.string.setup_summary), onOpenSetup)
            else cameras.forEach { device ->
                PageRow(R.drawable.ic_camera, setupTitle(device), stringResource(R.string.setup_summary)) {
                    setup.choose(device)
                    onOpenSetup()
                }
            }
        }
    }
    val pages = @Composable { group: List<SettingsPage> -> Card { group.forEach { page -> PageRow(page.icon, stringResource(page.title), stringResource(page.body)) { onOpen(page) } } } }
    // What is changed often comes first, and what is only read at the end.
    val often = SettingsPage.entries.take(4)
    val seldom = SettingsPage.entries.drop(4)
    // On its side, a phone shows all of it at once.
    if (maxWidth > 640.dp) Row { Column(Modifier.weight(1f)) { pages(often) }; Column(Modifier.weight(1f)) { camera(); pages(seldom) } }
    else Column { camera(); pages(often); pages(seldom) }
}

@Composable
private fun PageRow(icon: Int, title: String, body: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Box(Modifier.size(44.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(14.dp)), Alignment.Center) { Icon(painterResource(icon), null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary) }
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Icon(Icons.AutoMirrored.Default.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ImportSettings(viewModel: LibraryViewModel) {
    val choice by viewModel.importChoice.collectAsStateWithLifecycle()
    val importSize by viewModel.importSize.collectAsStateWithLifecycle()
    Section(R.string.settings_transfer) {
        val imports by viewModel.isAutoImportOn.collectAsStateWithLifecycle()
        val isFast by viewModel.isFastWifiPreferred.collectAsStateWithLifecycle()
        val returns by viewModel.returnsToOldBand.collectAsStateWithLifecycle()
        val verifies by viewModel.verifiesImports.collectAsStateWithLifecycle()
        SwitchRow(R.string.auto_import, R.string.auto_import_body, imports, R.drawable.ic_import, viewModel::setAutoImport)
        SwitchRow(R.string.fast_wifi, R.string.fast_wifi_body, isFast, R.drawable.ic_wifi, viewModel::setFastWifiPreferred)
        if (!isFast) SwitchRow(R.string.band_returns, R.string.band_returns_body, returns, R.drawable.ic_undo, viewModel::setReturnsToOldBand)
        SwitchRow(R.string.verify_imports, R.string.verify_imports_body, verifies, R.drawable.ic_save, viewModel::setVerifiesImports)
    }
    Section(R.string.settings_gallery) {
        val gallery by viewModel.galleryMode.collectAsStateWithLifecycle()
        Choices(GalleryMode.entries, gallery ?: GalleryMode.Nothing, viewModel::setGalleryMode) {
            when (it) {
                GalleryMode.Nothing -> Option(R.string.gallery_nothing, R.string.gallery_nothing_body, R.drawable.ic_buttons_hide)
                GalleryMode.Jpeg -> Option(R.string.gallery_jpeg, R.string.gallery_jpeg_body, R.drawable.ic_library)
                GalleryMode.Originals -> Option(R.string.gallery_originals, R.string.gallery_originals_body, R.drawable.ic_camera)
            }
        }
    }
    Section(R.string.settings_import) {
        Choices(ImportChoice.entries, choice, viewModel::setImportChoice) {
            when (it) {
                ImportChoice.All -> Option(R.string.import_all, R.string.import_all_body, R.drawable.ic_card)
                ImportChoice.Photos -> Option(R.string.import_photos, R.string.import_photos_body, R.drawable.ic_library)
                ImportChoice.Raw -> Option(R.string.import_raw, R.string.import_raw_body, R.drawable.ic_aperture)
            }
        }
    }
    Section(R.string.settings_size) {
        Choices(ImportSize.entries, importSize, viewModel::setImportSize) {
            when (it) {
                ImportSize.Full -> Option(R.string.size_full, R.string.size_full_body, R.drawable.ic_full_screen)
                ImportSize.Preview -> Option(R.string.size_preview, R.string.size_preview_body, R.drawable.ic_single)
            }
        }
    }
    Section(R.string.settings_import_page) {
        val areGrouped by viewModel.areBurstsGrouped.collectAsStateWithLifecycle()
        SwitchRow(R.string.group_bursts, R.string.group_bursts_body, areGrouped, R.drawable.ic_burst, viewModel::setBurstsGrouped)
        val areMomentsGrouped by viewModel.areMomentsGrouped.collectAsStateWithLifecycle()
        SwitchRow(R.string.group_moments, R.string.group_moments_body, areMomentsGrouped, R.drawable.ic_scene, viewModel::setMomentsGrouped)
    }
}

@Composable
private fun ShootingSettings(viewModel: LibraryViewModel, camera: CameraViewModel) {
    val shutterMode by viewModel.shutterMode.collectAsStateWithLifecycle()
    Section(R.string.settings_shutter) {
        Choices(ShutterMode.entries, shutterMode, viewModel::setShutterMode) {
            when (it) {
                ShutterMode.Click -> Option(R.string.shutter_click, R.string.shutter_click_body, R.drawable.ic_tap)
                ShutterMode.Focus -> Option(R.string.shutter_focus, R.string.shutter_focus_body, R.drawable.ic_focus)
                ShutterMode.Burst -> Option(R.string.shutter_burst, R.string.shutter_burst_body, R.drawable.ic_burst)
            }
        }
    }
    Section(R.string.settings_following) {
        val isLocked by camera.isSubjectLocked.collectAsStateWithLifecycle()
        SwitchRow(R.string.subject_lock, R.string.subject_lock_body, isLocked, R.drawable.ic_lock, camera::setSubjectLocked)
    }
    Section(R.string.settings_leave) {
        val leave by camera.leaveMode.collectAsStateWithLifecycle()
        Choices(LeaveMode.entries, leave, camera::setLeaveMode) {
            when (it) {
                LeaveMode.Stop -> Option(R.string.leave_stop, R.string.leave_stop_body, R.drawable.ic_stop)
                LeaveMode.Window -> Option(R.string.leave_window, R.string.leave_window_body, R.drawable.ic_monitor)
                LeaveMode.KeepGoing -> Option(R.string.leave_go_on, R.string.leave_go_on_body, R.drawable.ic_person)
            }
        }
    }
}

@Composable
private fun VolumeKeySettings(camera: CameraViewModel) {
    Section(R.string.settings_volume_keys) {
        val keys by camera.volumeKeys.collectAsStateWithLifecycle()
        Choices(VolumeKeys.entries, keys, camera::setVolumeKeys) {
            when (it) {
                VolumeKeys.Shutter -> Option(R.string.volume_shutter, R.string.volume_shutter_body, R.drawable.ic_camera)
                VolumeKeys.Follow -> Option(R.string.volume_follow, R.string.volume_follow_body, R.drawable.ic_person)
                VolumeKeys.Volume -> Option(R.string.volume_volume, R.string.volume_volume_body, R.drawable.ic_bell)
            }
        }
    }
}

@Composable
private fun LooksSettings(viewModel: LibraryViewModel, camera: CameraViewModel) {
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    Section(R.string.settings_theme) {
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
    Section(R.string.settings_feedback) {
        val (sound, vibration) = camera.feedbackOptions.collectAsStateWithLifecycle().value
        SwitchRow(R.string.feedback_sound, R.string.feedback_sound_body, sound, R.drawable.ic_bell, camera::setSound)
        SwitchRow(R.string.feedback_vibration, R.string.feedback_vibration_body, vibration, R.drawable.ic_phone_steer, camera::setVibration)
    }
}

@Composable
private fun AboutSettings(viewModel: LibraryViewModel, connection: ConnectionState, onTrouble: () -> Unit, onGuides: () -> Unit) {
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val version = remember { installedVersion(context) }
    val update by viewModel.update.collectAsStateWithLifecycle()
    val isAutomatic by viewModel.looksForUpdates.collectAsStateWithLifecycle()
    Card {
        Text(stringResource(R.string.version, version), Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
        val wantsBetas by viewModel.wantsBetas.collectAsStateWithLifecycle()
        val found = update.news
        if (found == null) LinkRow(R.drawable.ic_redo, R.string.update_look, update.text) { viewModel.lookForUpdate() }
        else Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
            Text(found.first, style = MaterialTheme.typography.bodyLarge)
            if (update.hasOtherKey) Text(stringResource(R.string.update_other_key), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button({ links.openUri(found.second) }) { Text(stringResource(R.string.update_open)) }
        }
        SwitchRow(R.string.update_beta, R.string.update_beta_body, wantsBetas, R.drawable.ic_bulb, viewModel::setWantsBetas)
        SwitchRow(R.string.update_automatic, R.string.update_automatic_body, isAutomatic, R.drawable.ic_interval, viewModel::setLooksForUpdates)
    }
    Card {
        LinkRow(R.drawable.ic_inspect, R.string.trouble, R.string.trouble_body, onTrouble)
        LinkRow(R.drawable.ic_share, R.string.report_problem, R.string.report_problem_body) { links.openUri("$SOURCE_URL/issues/new/choose") }
        LogRow(connection)
        LinkRow(R.drawable.ic_library, R.string.guides, R.string.guides_body, onGuides)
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
    val wantsLocation by viewModel.wantsLocation.collectAsStateWithLifecycle()
    Choices(listOf(BackgroundMode.Dynamic, BackgroundMode.Always, BackgroundMode.Never), mode, viewModel::setBackgroundMode) {
        when (it) {
            BackgroundMode.Always -> Option(R.string.background_always, R.string.background_always_body, R.drawable.ic_battery)
            BackgroundMode.Dynamic -> Option(R.string.background_dynamic, R.string.background_dynamic_body, R.drawable.ic_clock)
            BackgroundMode.Never -> Option(R.string.background_never, R.string.background_never_body, R.drawable.ic_reject)
        }
    }
    var isAllowed by remember { mutableStateOf(BackgroundCameras.canLocateInBackground(context)) }
    LifecycleResumeEffect(Unit) {
        isAllowed = BackgroundCameras.canLocateInBackground(context)
        onPauseOrDispose { }
    }
    val request = rememberLauncherForActivityResult(RequestPermission()) { isAllowed = BackgroundCameras.canLocateInBackground(context) }
    // Before Android 12, looking for Bluetooth devices counts as location too.
    val needsIt = wantsLocation || Build.VERSION.SDK_INT < Build.VERSION_CODES.S
    if (mode != BackgroundMode.Never && needsIt && !isAllowed) {
        LinkRow(R.drawable.ic_location, R.string.background_location, R.string.background_location_body) { request.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }
    }
}

private class Option(val title: Int, val body: Int, val icon: Int)

/** Options of which one is always chosen. Only the chosen one explains itself, so that a page does not become a wall of text. */
@Composable
private fun <T> Choices(options: List<T>, chosen: T, onChoose: (T) -> Unit, looks: (T) -> Option) =
    Column(Modifier.selectableGroup().padding(horizontal = 8.dp), Arrangement.spacedBy(4.dp)) {
        val colors = MaterialTheme.colorScheme
        options.forEach { option ->
            val look = looks(option)
            val isChosen = option == chosen
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(if (isChosen) colors.secondaryContainer else Color.Transparent)
                    .selectable(isChosen, role = Role.RadioButton) { onChoose(option) }.animateContentSize().padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RowIcon(look.icon, isChosen)
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(look.title), style = MaterialTheme.typography.titleMedium, color = if (isChosen) colors.onSecondaryContainer else colors.onSurface)
                    if (isChosen) Text(stringResource(look.body), style = MaterialTheme.typography.bodyMedium, color = colors.onSecondaryContainer)
                }
                if (isChosen) Icon(Icons.Default.Check, null, Modifier.padding(horizontal = 8.dp), tint = colors.primary)
            }
        }
    }

@Composable
private fun LinkRow(icon: Int, title: Int, body: Int, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
) {
    RowIcon(icon, false)
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Icon(Icons.AutoMirrored.Default.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            RowIcon(R.drawable.ic_takes, false)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.log_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.log_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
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
private fun Section(title: Int, content: @Composable ColumnScope.() -> Unit) {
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

