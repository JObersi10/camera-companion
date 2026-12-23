package io.github.jobersi10.cameracompanion.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jobersi10.cameracompanion.ImportChoice
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.Theme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: LibraryViewModel, onOpenSetup: () -> Unit) {
    val choice by viewModel.importChoice.collectAsStateWithLifecycle()
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.tab_settings)) }) }) { insets ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(insets)) {
            SectionHeading(R.string.setup_title)
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpenSetup).padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_camera), null)
                Column {
                    Text(stringResource(R.string.setup_open), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.setup_summary),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SectionHeading(R.string.settings_theme)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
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
            SectionHeading(R.string.settings_import)
            Column(Modifier.selectableGroup()) {
                ImportChoice.entries.forEach { option ->
                    val (title, body) = when (option) {
                        ImportChoice.All -> R.string.import_all to R.string.import_all_body
                        ImportChoice.Photos -> R.string.import_photos to R.string.import_photos_body
                        ImportChoice.Raw -> R.string.import_raw to R.string.import_raw_body
                    }
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(option == choice, role = Role.RadioButton) { viewModel.setImportChoice(option) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(option == choice, onClick = null)
                        Column(Modifier.padding(start = 16.dp)) {
                            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            SectionHeading(R.string.settings_gps)
            GpsSetting()
            SectionHeading(R.string.settings_about)
            listOf(
                stringResource(R.string.version, version),
                stringResource(R.string.about_body),
                stringResource(R.string.about_libraries),
            ).forEach {
                Text(it, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium)
            }
            TextButton({ links.openUri(SOURCE_URL) }, Modifier.padding(horizontal = 4.dp)) {
                Text(stringResource(R.string.about_source))
            }
        }
    }
}

@Composable
private fun SectionHeading(text: Int) = Text(
    stringResource(text),
    Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp).semantics { heading() },
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.primary,
)

private const val SOURCE_URL = "https://github.com/JObersi10/sony-creators"
