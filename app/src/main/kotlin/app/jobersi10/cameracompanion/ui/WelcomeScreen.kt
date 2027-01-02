package app.jobersi10.cameracompanion.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.link.bluetoothPermissions
import kotlinx.coroutines.launch

private enum class WelcomePage { Hello, Features, Permissions, Settings, Connect }

/** What is worth setting up at the beginning. */
class FirstSettings(val isFastWifiPreferred: Boolean, val onFastWifi: (Boolean) -> Unit, val looksForUpdates: Boolean, val onUpdates: (Boolean) -> Unit)

@Composable
fun WelcomeScreen(viewModel: LibraryViewModel) {
    val isFast by viewModel.isFastWifiPreferred.collectAsStateWithLifecycle()
    val looks by viewModel.looksForUpdates.collectAsStateWithLifecycle()
    WelcomeScreen(FirstSettings(isFast, viewModel::setFastWifiPreferred, looks, viewModel::setLooksForUpdates), viewModel::endWelcome)
}

/** Shown once, before anything else. Everything on it can be skipped and found again later. */
@Composable
fun WelcomeScreen(settings: FirstSettings, onDone: () -> Unit) {
    val pages = WelcomePage.entries
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val isLast = pager.currentPage == pages.lastIndex
    BackHandler(pager.currentPage > 0) { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.systemBarsPadding().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            HorizontalPager(pager, Modifier.weight(1f)) { index ->
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Column(Modifier.widthIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                        when (pages[index]) {
                            WelcomePage.Hello -> Hello()
                            WelcomePage.Features -> Features()
                            WelcomePage.Permissions -> Permissions()
                            WelcomePage.Settings -> Recommended(settings)
                            WelcomePage.Connect -> Connect()
                        }
                    }
                }
            }
            val place = stringResource(R.string.welcome_page, pager.currentPage + 1, pages.size)
            Row(Modifier.padding(16.dp).semantics { contentDescription = place }, Arrangement.spacedBy(8.dp)) {
                pages.indices.forEach {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (it == pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!isLast) QuietButton(onDone) { Text(stringResource(R.string.welcome_skip)) }
                Spacer(Modifier.weight(1f))
                Button({ if (isLast) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }) { Text(stringResource(if (isLast) R.string.welcome_start else R.string.welcome_next)) }
            }
        }
    }
}

@Composable
private fun Hello() {
    // The picture of an app icon is half as large again as what is seen of it.
    Box(Modifier.size(128.dp).clip(MaterialTheme.shapes.extraLarge), Alignment.Center) {
        Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.requiredSize(192.dp))
        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(192.dp))
    }
    Spacer(Modifier.size(8.dp))
    Text(stringResource(R.string.welcome_hello), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
    Text(stringResource(R.string.welcome_hello_body), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    Text(stringResource(R.string.welcome_hello_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}

@Composable
private fun Title(title: Int, body: Int) = Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(6.dp)) {
    Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
    Text(stringResource(body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Item(icon: Int, title: String, body: String, after: @Composable () -> Unit = { }) = SoftCard(Modifier.fillMaxWidth()) {
    Row(Modifier.padding(16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        after()
    }
}

@Composable
private fun ColumnScope.Features() {
    Title(R.string.welcome_does, R.string.welcome_does_body)
    Item(R.drawable.ic_camera, stringResource(R.string.welcome_control), stringResource(R.string.welcome_control_body))
    Item(R.drawable.ic_gimbal, stringResource(R.string.welcome_follow), stringResource(R.string.welcome_follow_body))
    Item(R.drawable.ic_import, stringResource(R.string.welcome_photos), stringResource(R.string.welcome_photos_body))
    Item(R.drawable.ic_look, stringResource(R.string.welcome_edit), stringResource(R.string.welcome_edit_body))
}

@Composable
private fun ColumnScope.Permissions() {
    val isNew = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    Title(R.string.welcome_permissions, R.string.welcome_permissions_body)
    Permission(
        if (isNew) R.drawable.ic_camera else R.drawable.ic_location, if (isNew) R.string.welcome_nearby else R.string.welcome_location,
        if (isNew) R.string.welcome_nearby_body else R.string.permission_body_location, bluetoothPermissions,
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Permission(R.drawable.ic_bell, R.string.welcome_notifications, R.string.welcome_notifications_body, listOf(Manifest.permission.POST_NOTIFICATIONS))
    Item(R.drawable.ic_lock, stringResource(R.string.welcome_later), stringResource(if (isNew) R.string.welcome_later_body else R.string.welcome_later_body_microphone))
}

/** Explains a permission, and asks for it only when its button is pressed. */
@Composable
private fun Permission(icon: Int, title: Int, body: Int, permissions: List<String>) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    fun isGranted() = permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    var isAllowed by remember { mutableStateOf(isGranted()) }
    var isBlocked by rememberSaveable { mutableStateOf(false) }
    // It may have been allowed in the settings of Android meanwhile.
    LifecycleResumeEffect(Unit) {
        isAllowed = isGranted()
        onPauseOrDispose { }
    }
    val request = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        isAllowed = isGranted()
        // After a permanent refusal, Android shows nothing any more.
        isBlocked = !isAllowed && permissions.none { activity?.shouldShowRequestPermissionRationale(it) == true }
    }
    Item(icon, stringResource(title), stringResource(body)) {
        if (isAllowed) Icon(Icons.Default.Check, stringResource(R.string.welcome_allowed), Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        else QuietButton({
            if (isBlocked) activity?.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${activity.packageName}".toUri()))
            else request.launch(permissions.toTypedArray())
        }) { Text(stringResource(if (isBlocked) R.string.open_settings else R.string.permission_allow)) }
    }
}

@Composable
private fun ColumnScope.Recommended(settings: FirstSettings) {
    Title(R.string.welcome_settings, R.string.welcome_settings_body)
    SoftCard(Modifier.fillMaxWidth()) { SwitchRow(R.string.fast_wifi, R.string.welcome_fast_body, settings.isFastWifiPreferred, R.drawable.ic_wifi, settings.onFastWifi) }
    SoftCard(Modifier.fillMaxWidth()) { SwitchRow(R.string.welcome_updates, R.string.welcome_updates_body, settings.looksForUpdates, R.drawable.ic_bell, settings.onUpdates) }
}

@Composable
private fun ColumnScope.Connect() {
    Title(R.string.welcome_connect, R.string.welcome_connect_body)
    SoftCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(16.dp)) {
            stringArrayResource(R.array.welcome_connect_steps).forEachIndexed { index, step ->
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.size(28.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), Alignment.Center) { Text("${index + 1}", color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.labelLarge) }
                    Text(step, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
    Text(stringResource(R.string.welcome_connect_note), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
