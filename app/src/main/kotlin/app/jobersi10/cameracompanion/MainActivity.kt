package app.jobersi10.cameracompanion

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Configuration
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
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
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.jobersi10.cameracompanion.ui.CameraViewModel
import app.jobersi10.cameracompanion.ui.CompanionApp
import app.jobersi10.cameracompanion.ui.CompanionTheme
import app.jobersi10.cameracompanion.ui.WelcomeScreen
import app.jobersi10.cameracompanion.ui.ImportViewModel
import app.jobersi10.cameracompanion.ui.LibraryViewModel
import app.jobersi10.cameracompanion.ui.SetupViewModel
import kotlin.math.abs
import kotlinx.coroutines.flow.collectLatest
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
        // Android begins with the last intent again after the app was ended, and that photo may be gone by then. Turning the phone is no beginning.
        // After an update it does not even say that it is an old one.
        val isTurned = lastNonConfigurationInstance != null
        if (isTurned || savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) openedPhotos = photosIn(intent).filter { isStillThere(it, contentResolver::getType) }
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
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                camera.isCleanOutputOn.collectLatest { isOn ->
                    if (isOn) CleanOutput(this@MainActivity).run(camera.liveView.map { it.picture.asAndroidBitmap() to camera.tracking.value.turn.quarters })
                }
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
            val needsWelcome by library.needsWelcome.collectAsStateWithLifecycle()
            if (needsWelcome == true) return@setContent CompanionTheme(isDark) { WelcomeScreen(library::endWelcome) }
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
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // The page where buttons are assigned wants to know which one it was.
        keyListener?.let { listener -> if (event.isAssignable) return (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0 || listener(event.keyCode)) }
        if (actionOf(event.keyCode) == null && shortcutOf(event.keyCode) == null) return super.dispatchKeyEvent(event)
        if (event.repeatCount == 0) press(event.keyCode, isDown = event.action == KeyEvent.ACTION_DOWN)
        return true
    }

    private fun press(keyCode: Int, isDown: Boolean) {
        val shortcut = shortcutOf(keyCode)
        if (shortcut == null) actionOf(keyCode)?.let { camera.press(it, isDown) } else if (isDown) camera.toggleShortcut(shortcut)
    }

    private fun shortcutOf(keyCode: Int): String? = if (camera.isLiveViewShown) camera.remoteKeys.value.run { shortcuts[current][keyCode] } else null

    private fun actionOf(keyCode: Int): RemoteAction? = if (!camera.isLiveViewShown) null else when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN -> when (camera.volumeKeys.value) {
            VolumeKeys.Shutter -> RemoteAction.Shutter
            VolumeKeys.Follow -> RemoteAction.Follow
            VolumeKeys.Volume -> null
        }
        else -> camera.remoteKeys.value.keys[keyCode]
    }

    /** Everything but the buttons that the phone itself needs. */
    private val KeyEvent.isAssignable get() = keyCode !in listOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN)

    /** Set by the page where buttons are assigned. Returns whether it took the key. */
    var keyListener: ((Int) -> Boolean)? = null

    private var heldCross = emptySet<Int>()

    /** Most controllers report their cross like a stick, and not as buttons. */
    private fun crossKeys(event: MotionEvent) {
        val x = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val y = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val held = setOfNotNull(
            if (x < -0.5f) KeyEvent.KEYCODE_DPAD_LEFT else if (x > 0.5f) KeyEvent.KEYCODE_DPAD_RIGHT else null,
            if (y < -0.5f) KeyEvent.KEYCODE_DPAD_UP else if (y > 0.5f) KeyEvent.KEYCODE_DPAD_DOWN else null,
        )
        val before = heldCross
        heldCross = held
        (before - held).forEach { press(it, isDown = false) }
        (held - before).forEach { press(it, isDown = true) }
    }

    /** The left stick of a game controller turns the gimbal, and the right one rotates the picture. */
    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (!camera.isLiveViewShown || !event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.action != MotionEvent.ACTION_MOVE) {
            return super.onGenericMotionEvent(event)
        }
        crossKeys(event)
        fun stick(axis: Int) = event.getAxisValue(axis).let { if (abs(it) < DEAD_ZONE) 0f else it }
        // The cross reports its place together with the stick, and must not be stopped by it.
        val stick = Triple(stick(MotionEvent.AXIS_X), -stick(MotionEvent.AXIS_Y), stick(MotionEvent.AXIS_Z))
        if (stick != lastStick) camera.onController(stick.first, stick.second, stick.third)
        lastStick = stick
        return true
    }

    private var lastStick = Triple(0f, 0f, 0f)

    private fun connectFrom(intent: Intent) {
        val cameras = (application as CompanionApplication).cameras
        if (intent.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            lifecycleScope.launch { cameras.connectCable() }
            return
        }
        val id = intent.getStringExtra(CameraNotifier.EXTRA_CONNECT) ?: return
        // The notification was the answer already, so the app does not ask again.
        cameras.background.answerSending(isWanted = null)
        lifecycleScope.launch { cameras.connectKnown(id) }
    }

    private fun photosIn(intent: Intent): List<Uri> =
        listOfNotNull(intent.data.takeIf { intent.action == Intent.ACTION_VIEW && it?.scheme == "content" })

    private companion object {
        /** Sticks never rest exactly in the middle. */
        const val DEAD_ZONE = 0.15f
    }
}

/** Whether the phone still knows this photo. Other apps may not tell the type of theirs, so only the phone's own list is asked. */
internal fun isStillThere(photo: Uri, typeOf: (Uri) -> String?) = photo.authority != MediaStore.AUTHORITY || typeOf(photo) != null
