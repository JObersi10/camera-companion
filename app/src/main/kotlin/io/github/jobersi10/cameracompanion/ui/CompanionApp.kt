package io.github.jobersi10.cameracompanion.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.core.ConnectionState

@Composable
fun CompanionTheme(isDark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    MaterialTheme(
        colorScheme = if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context),
        content = content,
    )
}

private enum class Tab(@get:StringRes val title: Int, @get:DrawableRes val icon: Int?) {
    Remote(R.string.tab_remote, R.drawable.ic_camera),
    Import(R.string.tab_import, R.drawable.ic_import),
    Library(R.string.tab_library, R.drawable.ic_library),
    Settings(R.string.tab_settings, null),
}

@Composable
private fun TabIcon(tab: Tab) =
    if (tab.icon == null) Icon(Icons.Default.Settings, null) else Icon(painterResource(tab.icon), null)

/** [openedPhotos] were handed over by another app and are shown on top of everything else. */
@Composable
fun CompanionApp(
    camera: CameraViewModel,
    import: ImportViewModel,
    library: LibraryViewModel,
    setup: SetupViewModel,
    openedPhotos: List<Uri>,
    isDark: Boolean = isSystemInDarkTheme(),
    onCloseOpened: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(Tab.Remote) }
    var isSetupOpen by rememberSaveable { mutableStateOf(false) }
    val shouldOfferSetup by setup.shouldOfferSetup.collectAsStateWithLifecycle()
    val states = rememberSaveableStateHolder()
    val connection by camera.connection.collectAsStateWithLifecycle()

    // Always dark while shooting, so that the app does not distort how bright the picture looks.
    val showsDark = isDark || (tab == Tab.Remote && connection is ConnectionState.Connected)
    val activity = LocalActivity.current
    LaunchedEffect(activity, showsDark) {
        val window = activity?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !showsDark
            isAppearanceLightNavigationBars = !showsDark
        }
    }

    CompanionTheme(showsDark) { Surface(Modifier.fillMaxSize()) {
        // Nothing runs behind the setup page, so live view stops while it is open.
        if (isSetupOpen) SetupScreen(setup) { isSetupOpen = false } else BoxWithConstraints {
            val isWide = maxWidth > maxHeight
            // In landscape the live view gets the whole screen.
            val showsNavigation = !(isWide && tab == Tab.Remote && connection is ConnectionState.Connected)
            BackHandler(enabled = tab != Tab.Remote) { tab = Tab.Remote }
            val content = @Composable {
                states.SaveableStateProvider(tab) {
                    when (tab) {
                        Tab.Remote -> RemoteTab(camera, connection)
                        Tab.Import -> ImportScreen(import)
                        Tab.Library -> LibraryScreen(library)
                        Tab.Settings -> SettingsScreen(library) { isSetupOpen = true }
                    }
                }
            }
            if (isWide) {
                Row {
                    if (showsNavigation) {
                        NavigationRail {
                            Tab.entries.forEach {
                                NavigationRailItem(
                                    selected = tab == it,
                                    onClick = { tab = it },
                                    icon = { TabIcon(it) },
                                    label = { Text(stringResource(it.title)) },
                                )
                            }
                        }
                    }
                    Box(Modifier.weight(1f)) { content() }
                }
            } else {
                Column {
                    Box(Modifier.weight(1f).consumeWindowInsets(NavigationBarDefaults.windowInsets)) { content() }
                    NavigationBar {
                        Tab.entries.forEach {
                            NavigationBarItem(
                                selected = tab == it,
                                onClick = { tab = it },
                                icon = { TabIcon(it) },
                                label = { Text(stringResource(it.title)) },
                            )
                        }
                    }
                }
            }
        }
        if (shouldOfferSetup) {
            SetupOffer(
                onOpen = {
                    setup.dismissOffer()
                    isSetupOpen = true
                },
                onDismiss = setup::dismissOffer,
            )
        }
        if (openedPhotos.isNotEmpty()) {
            PhotoViewer(openedPhotos.map { ViewerItem(it) }, startIndex = 0, onClose = onCloseOpened)
        }
    } }
}

@Composable
private fun RemoteTab(viewModel: CameraViewModel, connection: ConnectionState) {
    if (connection == ConnectionState.Disconnected) CamerasScreen(viewModel) else RemoteScreen(viewModel, connection)
}
