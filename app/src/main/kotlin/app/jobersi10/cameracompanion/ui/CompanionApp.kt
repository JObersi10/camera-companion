package app.jobersi10.cameracompanion.ui

import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.core.ConnectionState

@Composable
fun CompanionTheme(isDark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    MaterialTheme(
        colorScheme = when {
            // Colours from the wallpaper came with Android 12.
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> if (isDark) darkColorScheme() else lightColorScheme()
            isDark -> dynamicDarkColorScheme(context)
            else -> dynamicLightColorScheme(context)
        },
        shapes = roundShapes,
        typography = boldType,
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
private fun TabIcon(tab: Tab, isSelected: Boolean) {
    val scale by animateFloatAsState(if (isSelected) 1.15f else 1f, bouncy(), label = "tab icon")
    val modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale }
    if (tab.icon == null) Icon(Icons.Default.Settings, null, modifier) else Icon(painterResource(tab.icon), null, modifier)
}

/** [openedPhotos] were handed over by another app and are shown on top of everything else. */
@Composable
fun CompanionApp(
    camera: CameraViewModel,
    import: ImportViewModel,
    library: LibraryViewModel,
    setup: SetupViewModel,
    openedPhotos: List<Uri>,
    isDark: Boolean = isSystemInDarkTheme(),
    isSmallWindow: Boolean = false,
    onCloseOpened: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(Tab.Remote) }
    var isSetupOpen by rememberSaveable { mutableStateOf(false) }
    var isSupportOpen by rememberSaveable { mutableStateOf(false) }
    val states = rememberSaveableStateHolder()
    val connection by camera.connection.collectAsStateWithLifecycle()
    LifecycleStartEffect(camera) {
        camera.setOpen(true)
        onStopOrDispose { camera.setOpen(false) }
    }
    val transfer by import.progress.collectAsStateWithLifecycle()
    var isTransferOpen by rememberSaveable { mutableStateOf(false) }
    // Whoever sent photos from the camera wants to see them arrive, on whatever page they are.
    LaunchedEffect(transfer.isRunning && transfer.isFromCamera, transfer.files) { if (transfer.isRunning && transfer.isFromCamera) isTransferOpen = true }
    // The cameras page can be opened while a camera stays connected.
    var isListOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(connection) { if (connection is ConnectionState.Connecting) isListOpen = false }
    // A tap on Remote while its list of cameras is open goes back to the connected camera.
    val select = { it: Tab ->
        if (tab == it) isListOpen = false
        tab = it
    }
    val areTakesOpen by camera.areTakesOpen.collectAsStateWithLifecycle()
    val isShooting = !areTakesOpen && tab == Tab.Remote && connection is ConnectionState.Connected && !isListOpen

    // Always dark while shooting, so that the app does not distort how bright the picture looks.
    val showsDark = isDark || isShooting || areTakesOpen && connection is ConnectionState.Connected
    val activity = LocalActivity.current
    val wantsFullScreen by camera.isFullScreen.collectAsStateWithLifecycle()
    val isFullScreen = isShooting && wantsFullScreen && !isSmallWindow
    val isWidePicture = camera.isPictureWide.collectAsStateWithLifecycle().value
    DisposableEffect(activity, isFullScreen, isWidePicture) {
        if (activity == null || !isFullScreen) return@DisposableEffect onDispose { }
        // The phone turns to where the picture is largest, even while its rotation is locked.
        activity.requestedOrientation = if (isWidePicture) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            bars.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    LaunchedEffect(activity, showsDark) {
        val window = activity?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !showsDark
            isAppearanceLightNavigationBars = !showsDark
        }
    }

    CompanionTheme(showsDark) { Surface(Modifier.fillMaxSize()) {
        if (isSmallWindow) return@Surface SmallWindow(camera)
        // Nothing runs behind the setup page, so live view stops while it is open.
        if (isSupportOpen) {
            val status by camera.status.collectAsStateWithLifecycle()
            Box(Modifier.arriving("support")) { SupportScreen(connection, status) { isSupportOpen = false } }
        } else if (isSetupOpen) Box(Modifier.arriving("setup")) { SetupScreen(setup, onSupport = { isSupportOpen = true }) { isSetupOpen = false } }
        else if (areTakesOpen) Box(Modifier.arriving("takes")) { TakesScreen(camera) { camera.setTakesOpen(false) } } else BoxWithConstraints {
            val isWide = maxWidth > maxHeight
            // In landscape the live view gets the whole screen.
            val showsNavigation = !(isWide && isShooting)
            BackHandler(enabled = tab != Tab.Remote) { tab = Tab.Remote }
            val content = @Composable {
                var before by remember { mutableStateOf(tab) }
                val way = remember(tab) { (tab.ordinal - before.ordinal).coerceIn(-1, 1).also { before = tab } }
                Box(Modifier.arriving(tab, way)) { states.SaveableStateProvider(tab) {
                    when (tab) {
                        Tab.Remote ->
                            if (connection == ConnectionState.Disconnected || isListOpen) {
                                CamerasScreen(camera, connection, onSetup = { setup.choose(it); isSetupOpen = true }) { isListOpen = false }
                            } else {
                                RemoteScreen(camera, connection) { isListOpen = true }
                            }
                        Tab.Import -> ImportScreen(import) { isTransferOpen = true }
                        Tab.Library -> LibraryScreen(library)
                        Tab.Settings -> SettingsScreen(library, camera, setup) { isSetupOpen = true }
                    }
                } }
            }
            if (isWide) {
                Row {
                    if (showsNavigation) {
                        NavigationRail {
                            Spacer(Modifier.weight(1f))
                            Tab.entries.forEach {
                                NavigationRailItem(
                                    selected = tab == it,
                                    onClick = { select(it) },
                                    icon = { TabIcon(it, tab == it) },
                                    label = { Text(stringResource(it.title)) },
                                )
                            }
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    Box(Modifier.weight(1f)) { content() }
                }
            } else {
                Column {
                    Box(Modifier.weight(1f).consumeWindowInsets(NavigationBarDefaults.windowInsets)) { content() }
                    if (!isFullScreen) NavigationBar {
                        Tab.entries.forEach {
                            NavigationBarItem(
                                selected = tab == it,
                                onClick = { select(it) },
                                icon = { TabIcon(it, tab == it) },
                                label = { Text(stringResource(it.title)) },
                            )
                        }
                    }
                }
            }
        }
        OldBandQuestion(import)
        if (isTransferOpen && transfer.total > 0) TransferSheet(import, transfer, onOpenLibrary = { isTransferOpen = false; import.dismissProgress(); camera.setTakesOpen(false); isSetupOpen = false; tab = Tab.Library }) {
            isTransferOpen = false
            import.dismissProgress()
        }
        val sending by camera.sendingCamera.collectAsStateWithLifecycle()
        sending?.let { SendingDialog(it.name, camera::answerSending) }
        val isLocked by camera.isLocked.collectAsStateWithLifecycle()
        LaunchedEffect(isShooting) { if (!isShooting) camera.setLocked(false) }
        if (isLocked && isShooting) LockedScreen { camera.setLocked(false) }
        val viewer by library.viewer.collectAsStateWithLifecycle()
        viewer?.let { open ->
            val ratings by library.ratings.collectAsStateWithLifecycle()
            PhotoViewer(open.items, open.startIndex, library::delete, ratings, library::rate, open.stars) { library.open(null) }
        }
        if (openedPhotos.isNotEmpty()) {
            // Its own buttons are all that can be pressed while it is open.
            PhotoViewer(openedPhotos.map { ViewerItem(it) }, startIndex = 0, onClose = onCloseOpened)
        }
    } }
}
