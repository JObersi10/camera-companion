package io.github.jobersi10.cameracompanion

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.jobersi10.cameracompanion.ui.CameraViewModel
import io.github.jobersi10.cameracompanion.ui.CompanionApp
import io.github.jobersi10.cameracompanion.ui.CompanionTheme
import io.github.jobersi10.cameracompanion.ui.ImportViewModel
import io.github.jobersi10.cameracompanion.ui.LibraryViewModel

class MainActivity : ComponentActivity() {
    private val factory = viewModelFactory {
        initializer { CameraViewModel((application as CompanionApplication).cameras) }
        initializer { ImportViewModel((application as CompanionApplication).cameras) }
        initializer { LibraryViewModel(application) }
    }
    private val camera: CameraViewModel by viewModels { factory }
    private val import: ImportViewModel by viewModels { factory }
    private val library: LibraryViewModel by viewModels { factory }
    private var openedPhotos by mutableStateOf(emptyList<Uri>())

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        openedPhotos = photosIn(intent)
        setContent {
            CompanionTheme {
                CompanionApp(camera, import, library, openedPhotos) {
                    openedPhotos = emptyList()
                    // Otherwise rotating the phone would open the same photo again.
                    intent = Intent(Intent.ACTION_MAIN)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        photosIn(intent).takeIf { it.isNotEmpty() }?.let { openedPhotos = it }
    }

    private fun photosIn(intent: Intent): List<Uri> =
        listOfNotNull(intent.data.takeIf { intent.action == Intent.ACTION_VIEW && it?.scheme == "content" })
}
