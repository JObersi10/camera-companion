package io.github.jobersi10.cameracompanion

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jobersi10.cameracompanion.ui.CameraViewModel
import io.github.jobersi10.cameracompanion.ui.CompanionApp
import io.github.jobersi10.cameracompanion.ui.ImportViewModel
import io.github.jobersi10.cameracompanion.ui.LibraryViewModel
import io.github.jobersi10.cameracompanion.ui.SetupViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val factory = viewModelFactory {
        initializer { CameraViewModel((application as CompanionApplication).cameras) }
        initializer { ImportViewModel((application as CompanionApplication).cameras) }
        initializer { LibraryViewModel(application) }
        initializer { SetupViewModel((application as CompanionApplication).cameras) }
    }
    private val camera: CameraViewModel by viewModels { factory }
    private val import: ImportViewModel by viewModels { factory }
    private val library: LibraryViewModel by viewModels { factory }
    private val setup: SetupViewModel by viewModels { factory }
    private var openedPhotos by mutableStateOf(emptyList<Uri>())

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        openedPhotos = photosIn(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) { (application as CompanionApplication).cameras.resumeLocationTagging() }
        }
        setContent {
            val theme by library.theme.collectAsStateWithLifecycle()
            val isDark = when (theme) {
                Theme.System -> isSystemInDarkTheme()
                Theme.Light -> false
                Theme.Dark -> true
            }
            CompanionApp(camera, import, library, setup, openedPhotos, isDark) {
                openedPhotos = emptyList()
                // Otherwise rotating the phone would open the same photo again.
                intent = Intent(Intent.ACTION_MAIN)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        photosIn(intent).takeIf { it.isNotEmpty() }?.let { openedPhotos = it }
    }

    /** Volume buttons work as the shutter while the live view is on screen, and normally otherwise. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!isVolumeKey(keyCode) || !camera.isLiveViewShown) return super.onKeyDown(keyCode, event)
        if (event.repeatCount == 0) camera.pressShutter()
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (!isVolumeKey(keyCode) || !camera.isLiveViewShown) return super.onKeyUp(keyCode, event)
        camera.releaseShutter()
        return true
    }

    private fun isVolumeKey(keyCode: Int) =
        keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN

    private fun photosIn(intent: Intent): List<Uri> =
        listOfNotNull(intent.data.takeIf { intent.action == Intent.ACTION_VIEW && it?.scheme == "content" })
}
