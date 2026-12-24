package io.github.jobersi10.cameracompanion

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.jobersi10.cameracompanion.core.CameraDevice

/** Tells that a camera is there, with buttons for what one may want from it. */
class CameraNotifier(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)
    private var shown: String? = null

    fun nearby(camera: CameraDevice, offersLocation: Boolean) {
        shown = camera.id
        // If Android never says that the camera is gone, it still ends some day.
        show(base(camera).setContentText(context.getString(R.string.nearby_body)).setTimeoutAfter(LONGEST_MILLIS), camera, offersLocation)
    }

    /** Stays for half an hour, in case the camera comes back. */
    fun gone(camera: CameraDevice, isOnlyUpdate: Boolean) {
        if (isOnlyUpdate && shown != camera.id) return
        shown = camera.id
        show(base(camera).setContentText(context.getString(R.string.nearby_gone)).setSilent(true).setTimeoutAfter(BackgroundCameras.IDLE_MINUTES * 60_000L), camera, offersLocation = false)
    }

    private var sending: String? = null

    /** Says so once, and returns whether it did. [isQuiet] keeps it from popping up over the app, which asks by itself. */
    fun wantsToSend(camera: CameraDevice, isQuiet: Boolean = false): Boolean {
        if (sending == camera.id) return false
        sending = camera.id
        val builder = NotificationCompat.Builder(context, SENDING_CHANNEL).setSmallIcon(R.drawable.ic_import).setContentTitle(camera.name).setContentText(context.getString(R.string.sending_body))
            .setContentIntent(connect(context, camera.id)).setAutoCancel(true).setTimeoutAfter(SENDING_MILLIS).setPriority(NotificationCompat.PRIORITY_HIGH).setSilent(isQuiet)
            .addAction(0, context.getString(R.string.sending_receive), connect(context, camera.id))
        show(builder, camera, offersLocation = false, id = SENDING_ID, channel = SENDING_CHANNEL, channelName = R.string.channel_sending)
        return true
    }

    fun clearSending() {
        sending = null
        hideSending()
    }

    /** It can still be there from before the app was started anew. */
    fun hideSending() = manager.cancel(SENDING_ID)

    fun clear() {
        shown = null
        manager.cancel(NOTIFICATION_ID)
    }

    private fun base(camera: CameraDevice) = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.ic_camera).setContentTitle(camera.name).setContentIntent(connect(context, camera.id)).setOnlyAlertOnce(true).setAutoCancel(true)
        .addAction(0, context.getString(R.string.connect), connect(context, camera.id))
        .addAction(0, context.getString(R.string.nearby_import), import(context, camera.id))

    @SuppressLint("MissingPermission")
    private fun show(builder: NotificationCompat.Builder, camera: CameraDevice, offersLocation: Boolean, id: Int = NOTIFICATION_ID, channel: String = CHANNEL, channelName: Int = R.string.channel_nearby) {
        val isAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!isAllowed) return
        manager.createNotificationChannel(
            NotificationChannel(channel, context.getString(channelName), NotificationManager.IMPORTANCE_HIGH).apply {
                // It appears on the screen, but makes no sound.
                setSound(null, null)
                enableVibration(false)
            },
        )
        if (offersLocation) builder.addAction(0, context.getString(R.string.nearby_location), location(context))
        manager.notify(id, builder.build())
    }

    companion object {
        private const val CHANNEL = "nearby"

        /** Of its own, so that it can be allowed to appear during Do Not Disturb. */
        private const val SENDING_CHANNEL = "sending"
        private const val NOTIFICATION_ID = 5
        private const val SENDING_ID = 7

        /** The camera does not wait longer than a few minutes. */
        const val SENDING_MILLIS = 3 * 60_000L
        private const val LONGEST_MILLIS = 4 * 60 * 60_000L
        const val EXTRA_CONNECT = "connect"

        /** Joining a camera's Wi-Fi may need an answer from the user, so this opens the app. */
        fun connect(context: Context, id: String): PendingIntent = PendingIntent.getActivity(
            context, 10, Intent(context, MainActivity::class.java).putExtra(EXTRA_CONNECT, id).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        fun import(context: Context, id: String): PendingIntent =
            PendingIntent.getForegroundService(context, 11, ConnectionService.importIntent(context, id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        /** After a tap, Android allows the location even if it does not in the background. */
        private fun location(context: Context): PendingIntent =
            PendingIntent.getForegroundService(context, 12, Intent(context, GpsTaggingService::class.java), PendingIntent.FLAG_IMMUTABLE)
    }
}
