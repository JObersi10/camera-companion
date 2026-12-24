package io.github.jobersi10.cameracompanion

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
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
import kotlin.math.abs
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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
    private var isSmallWindow by mutableStateOf(false)
    private val windowButtons by lazy { WindowButtons(this, camera) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        openedPhotos = photosIn(intent)
        if (savedInstanceState == null) connectFrom(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) { (application as CompanionApplication).cameras.resumeLocationTagging() }
        }
        if (windowButtons.isPossible) {
            windowButtons.listen()
            lifecycleScope.launch {
                combine(camera.wantsWindow, camera.pictureSize, camera.status.map { it.isRecording }, camera.tracking.map { it.isOn }, camera.gimbalState) { parts -> parts.toList() }
                    .distinctUntilChanged().collect { setPictureInPictureParams(windowButtons.params()) }
            }
        }
        isSmallWindow = isInPictureInPictureMode
        setContent {
            val theme by library.theme.collectAsStateWithLifecycle()
            val isDark = when (theme) {
                Theme.System -> isSystemInDarkTheme()
                Theme.Light -> false
                Theme.Dark -> true
            }
            CompanionApp(camera, import, library, setup, openedPhotos, isDark, isSmallWindow) {
                openedPhotos = emptyList()
                // Otherwise rotating the phone would open the same photo again.
                intent = Intent(Intent.ACTION_MAIN)
            }
        }
    }

    override fun onDestroy() {
        if (windowButtons.isPossible) windowButtons.stopListening()
        super.onDestroy()
    }

    /** From Android 12 on, the system does this by itself, and smoother. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && windowButtons.isPossible && camera.wantsWindow.value) enterPictureInPictureMode(windowButtons.params())
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isSmallWindow = isInPictureInPictureMode
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        connectFrom(intent)
        photosIn(intent).takeIf { it.isNotEmpty() }?.let { openedPhotos = it }
    }

    /** Buttons work the camera while the live view is on screen, and normally otherwise. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val action = actionOf(keyCode) ?: return super.onKeyDown(keyCode, event)
        if (event.repeatCount == 0) when (action) {
            KeyAction.Shutter -> camera.pressShutter()
            KeyAction.Follow -> camera.toggleFollowing()
            KeyAction.Record -> camera.setRecording(!camera.status.value.isRecording)
        }
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val action = actionOf(keyCode) ?: return super.onKeyUp(keyCode, event)
        if (action == KeyAction.Shutter) camera.releaseShutter()
        return true
    }

    private enum class KeyAction { Shutter, Follow, Record }

    /** Buttons of the phone, of headsets, and of game controllers. */
    private fun actionOf(keyCode: Int): KeyAction? = if (!camera.isLiveViewShown) null else when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN -> when (camera.volumeKeys.value) {
            VolumeKeys.Shutter -> KeyAction.Shutter
            VolumeKeys.Follow -> KeyAction.Follow
            VolumeKeys.Volume -> null
        }
        KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
        KeyEvent.KEYCODE_BUTTON_X -> KeyAction.Follow
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_R1 -> KeyAction.Shutter
        KeyEvent.KEYCODE_BUTTON_Y -> KeyAction.Record
        else -> null
    }

    /** The left stick of a game controller turns the gimbal. */
    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (!camera.isLiveViewShown || !event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.action != MotionEvent.ACTION_MOVE) {
            return super.onGenericMotionEvent(event)
        }
        fun stick(axis: Int) = event.getAxisValue(axis).let { if (abs(it) < DEAD_ZONE) 0f else it }
        camera.steerGimbal(stick(MotionEvent.AXIS_X), -stick(MotionEvent.AXIS_Y))
        return true
    }

    private fun connectFrom(intent: Intent) {
        val id = intent.getStringExtra(CameraNotifier.EXTRA_CONNECT) ?: return
        val cameras = (application as CompanionApplication).cameras
        // The notification was the answer already, so the app does not ask again.
        cameras.background.answerSending(isWanted = false)
        lifecycleScope.launch { cameras.connectKnown(id) }
    }

    private fun photosIn(intent: Intent): List<Uri> =
        listOfNotNull(intent.data.takeIf { intent.action == Intent.ACTION_VIEW && it?.scheme == "content" })

    private companion object {
        /** Sticks never rest exactly in the middle. */
        const val DEAD_ZONE = 0.15f
    }
}
