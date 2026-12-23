package io.github.jobersi10.cameracompanion

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.ui.describe
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Keeps the camera connected, and able to reconnect, while the app is in the background. */
class ConnectionService : LifecycleService() {
    private val cameras get() = (application as CompanionApplication).cameras
    private var watcher: Job? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.notification_channel), NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        show(cameras.client.state.value)
        if (intent?.action == ACTION_DISCONNECT) cameras.disconnect()
        // Restarted per command, so a finished watcher never leaves the service running.
        watcher?.cancel()
        watcher = lifecycleScope.launch { watchConnection() }
        return START_NOT_STICKY
    }

    private suspend fun watchConnection() {
        cameras.client.state.collect { state ->
            val isFinished = state is ConnectionState.Disconnected || state is ConnectionState.Failed
            if (isFinished) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            } else {
                show(state)
            }
        }
    }

    private fun show(state: ConnectionState) = ServiceCompat.startForeground(
        this, NOTIFICATION_ID, notification(state), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
    )

    private fun notification(state: ConnectionState): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val disconnect = PendingIntent.getService(
            this, 0, Intent(this, ConnectionService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val device = when (state) {
            is ConnectionState.Connecting -> state.device
            is ConnectionState.Connected -> state.device
            is ConnectionState.Reconnecting -> state.device
            is ConnectionState.Failed -> state.device
            ConnectionState.Disconnected -> null
        }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_camera)
            .setContentTitle(device?.name ?: getString(R.string.app_name))
            .setContentText(state.describe(resources))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, getString(R.string.disconnect), disconnect)
            .build()
    }

    private companion object {
        const val CHANNEL = "connection"
        const val NOTIFICATION_ID = 1
        const val ACTION_DISCONNECT = "disconnect"
    }
}
