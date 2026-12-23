package io.github.jobersi10.cameracompanion

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Rational
import androidx.core.content.ContextCompat
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.core.GimbalState
import io.github.jobersi10.cameracompanion.ui.CameraViewModel

/** The buttons that Android shows on the small window. There is room for three. */
class WindowButtons(private val context: Context, private val camera: CameraViewModel) {
    private enum class Button { Photo, Record, Follow }

    val isPossible = context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (Button.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA) }) {
                Button.Photo -> camera.capture()
                Button.Record -> camera.setRecording(!camera.status.value.isRecording)
                Button.Follow -> camera.toggleFollowing()
                null -> Unit
            }
        }
    }

    fun listen() = ContextCompat.registerReceiver(context, receiver, IntentFilter(ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
    fun stopListening() = context.unregisterReceiver(receiver)

    fun params(): PictureInPictureParams {
        val capabilities = (camera.connection.value as? ConnectionState.Connected)?.capabilities
        val isRecording = camera.status.value.isRecording
        val follows = camera.tracking.value.isOn
        return PictureInPictureParams.Builder().setAspectRatio(windowShape(camera.pictureSize.value)).setActions(
            listOfNotNull(
                button(Button.Photo, R.drawable.ic_camera, R.string.shutter).takeIf { capabilities?.canCapture == true },
                button(Button.Record, if (isRecording) R.drawable.ic_stop else R.drawable.ic_video, if (isRecording) R.string.record_stop else R.string.record_start)
                    .takeIf { capabilities?.canRecord == true },
                button(Button.Follow, if (follows) R.drawable.ic_pause else R.drawable.ic_gimbal, if (follows) R.string.follow_stop else R.string.volume_follow)
                    .takeIf { camera.gimbalState.value == GimbalState.Ready },
            ),
        ).apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setAutoEnterEnabled(camera.wantsWindow.value) }.build()
    }

    private fun button(button: Button, icon: Int, title: Int): RemoteAction {
        val name = context.getString(title)
        val press = PendingIntent.getBroadcast(
            context, 20 + button.ordinal, Intent(ACTION).setPackage(context.packageName).putExtra(EXTRA, button.name), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return RemoteAction(Icon.createWithResource(context, icon), name, name, press)
    }

    private companion object {
        const val ACTION = "io.github.jobersi10.cameracompanion.WINDOW_BUTTON"
        const val EXTRA = "button"
    }
}

/** Android refuses windows that are longer than 2.39 to 1. */
internal fun windowShape(picture: Pair<Int, Int>): Rational {
    val (width, height) = picture
    return if (width <= 0 || height <= 0) Rational(3, 2) else if (width > height * 2.35) Rational(235, 100) else if (height > width * 2.35) Rational(100, 235) else Rational(width, height)
}
