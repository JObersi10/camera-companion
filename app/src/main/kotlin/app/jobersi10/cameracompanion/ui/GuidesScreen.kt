package app.jobersi10.cameracompanion.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.SOURCE_URL

/** [steps] is a list of texts, in order. [note] says what to do when it does not work. */
/** [help] is the page of the maker with pictures and instructions for every model. They belong to them, so they are not part of this app. */
private enum class Guide(val icon: Int, @get:StringRes val title: Int, val steps: Int, @get:StringRes val note: Int, val help: String? = null, val isTrouble: Boolean = false) {
    NoCamera(R.drawable.ic_camera, R.string.trouble_camera, R.array.trouble_camera_steps, R.string.trouble_camera_note, isTrouble = true),
    NoPicture(R.drawable.ic_monitor, R.string.trouble_picture, R.array.trouble_picture_steps, R.string.trouble_picture_note, isTrouble = true),
    SlowImport(R.drawable.ic_import, R.string.trouble_import, R.array.trouble_import_steps, R.string.trouble_import_note, isTrouble = true),
    NoGimbal(R.drawable.ic_gimbal, R.string.trouble_gimbal, R.array.trouble_gimbal_steps, R.string.trouble_gimbal_note, isTrouble = true),
    LosesMe(R.drawable.ic_person, R.string.trouble_follow, R.array.trouble_follow_steps, R.string.trouble_follow_note, isTrouble = true),
    NoPhotos(R.drawable.ic_library, R.string.trouble_gallery, R.array.trouble_gallery_steps, R.string.trouble_gallery_note, isTrouble = true),
    Sony(R.drawable.ic_camera, R.string.guide_sony, R.array.guide_sony_steps, R.string.guide_sony_note, "https://www.sony.com/electronics/support"),
    Cable(R.drawable.ic_import, R.string.guide_cable, R.array.guide_cable_steps, R.string.guide_cable_note, "https://www.libraw.org/supported-cameras"),
    GoPro(R.drawable.ic_camera, R.string.guide_gopro, R.array.guide_gopro_steps, R.string.guide_gopro_note, "https://community.gopro.com/"),
    Blackmagic(R.drawable.ic_video, R.string.guide_blackmagic, R.array.guide_blackmagic_steps, R.string.guide_blackmagic_note, "https://www.blackmagicdesign.com/support"),
    Dji(R.drawable.ic_gimbal, R.string.guide_dji, R.array.guide_dji_steps, R.string.guide_dji_note, "https://www.dji.com/support"),
    Follow(R.drawable.ic_focus, R.string.guide_follow, R.array.guide_follow_steps, R.string.guide_follow_note),
    Monitor(R.drawable.ic_monitor, R.string.guide_monitor, R.array.guide_monitor_steps, R.string.guide_monitor_note),
    Shortcuts(R.drawable.ic_shortcut, R.string.guide_shortcuts, R.array.guide_shortcuts_steps, R.string.guide_shortcuts_note),
    Buttons(R.drawable.ic_accessories, R.string.guide_buttons, R.array.guide_buttons_steps, R.string.guide_buttons_note),
}

/** How to use what is more than connecting a camera, step by step. */
@Composable
fun GuidesScreen(onClose: () -> Unit) = GuideList(R.string.guides, Guide.entries.filter { it.help == null && !it.isTrouble }, onClose) { }

/** What to try when something does not work, and where to ask if that does not help. */
@Composable
fun TroubleScreen(onClose: () -> Unit) = GuideList(R.string.trouble, Guide.entries.filter { it.isTrouble }, onClose) {
    val links = LocalUriHandler.current
    Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.large, MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.trouble_more), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.trouble_more_body), style = MaterialTheme.typography.bodyMedium)
            QuietButton({ links.openUri("$SOURCE_URL/issues/new/choose") }) { Text(stringResource(R.string.report_problem)) }
        }
    }
}

/** Every kind of camera with how to connect it, and what those who have another one can do. */
@Composable
fun AddCameraScreen(onClose: () -> Unit) = GuideList(R.string.camera_add, Guide.entries.filter { it.help != null }, onClose) {
    val links = LocalUriHandler.current
    Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.large, MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.camera_other), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.camera_other_body), style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuietButton({ links.openUri("$SOURCE_URL/issues/new?template=new_brand.yml") }) { Text(stringResource(R.string.camera_other_ask)) }
                QuietButton({ links.openUri("$SOURCE_URL/blob/main/CONTRIBUTING.md") }) { Text(stringResource(R.string.camera_other_contribute)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GuideList(title: Int, guides: List<Guide>, onClose: () -> Unit, more: @Composable () -> Unit) {
    val links = LocalUriHandler.current
    var opened by rememberSaveable { mutableStateOf<Guide?>(null) }
    BackHandler(onBack = onClose)
    Scaffold(
        topBar = {
            TopAppBar(
                { Text(stringResource(title)) },
                navigationIcon = { IconButton(onClose) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) } },
            )
        },
    ) { insets ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(insets).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
            guides.forEach { guide ->
                Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.large, MaterialTheme.colorScheme.surfaceContainer) {
                    Column(Modifier.animateContentSize()) {
                        Row(
                            Modifier.fillMaxWidth().clickable(role = Role.Button) { opened = guide.takeIf { opened != guide } }.padding(16.dp),
                            Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
                        ) {
                            Icon(painterResource(guide.icon), null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(stringResource(guide.title), style = MaterialTheme.typography.titleMedium)
                        }
                        if (opened == guide) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
                            stringArrayResource(guide.steps).forEachIndexed { index, step ->
                                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    Text((index + 1).toString(), Modifier.size(24.dp), MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                                    Text(step, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                            Text(stringResource(guide.note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            guide.help?.let { address -> QuietButton({ links.openUri(address) }) { Text(stringResource(R.string.guide_makers_help)) } }
                        }
                    }
                }
            }
            more()
        }
    }
}
