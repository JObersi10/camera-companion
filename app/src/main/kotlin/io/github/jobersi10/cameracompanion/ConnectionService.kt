package io.github.jobersi10.cameracompanion

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import io.github.jobersi10.cameracompanion.core.CameraDevice
import io.github.jobersi10.cameracompanion.core.ConnectionState
import io.github.jobersi10.cameracompanion.ui.describe
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Keeps the camera connected, and able to reconnect, while the app is in the background. */
class ConnectionService : LifecycleService() {
    private val cameras get() = (application as CompanionApplication).cameras
    private var watcher: Job? = null
    private var importing: Job? = null
    private var lastCamera: CameraDevice? = null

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
        if (intent?.action == ACTION_STOP_LIVE) cameras.unseenLive.stop()
        intent?.getStringExtra(EXTRA_IMPORT)?.let { id -> if (importing?.isActive != true) importing = lifecycleScope.launch { importFrom(id) } }
        // Restarted per command, so a finished watcher never leaves the service running.
        watcher?.cancel()
        watcher = lifecycleScope.launch { watchConnection() }
        return START_NOT_STICKY
    }

    private suspend fun watchConnection() {
        combine(cameras.client.state, cameras.unseenLive.isOn) { state, _ -> state }.collect { state ->
            val isFinished = state is ConnectionState.Disconnected || state is ConnectionState.Failed
            if (state is ConnectionState.Connected) lastCamera = state.device
            // Before an import, the connection has yet to begin.
            if (isFinished && importing?.isActive == true) show(state)
            else if (isFinished) {
                if (importing == null) lastCamera?.let { cameras.background.onDisconnected(it) }
                importing = null
                lastCamera = null
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            } else {
                show(state)
            }
        }
    }

    private suspend fun importFrom(id: String) {
        val count = cameras.importNew(id)
        if (count == null) cameras.background.onImportFailed()
        val text = if (count == null) R.string.background_import_failed else if (count == 0) R.string.background_import_nothing else null
        // Finished imports have a notification of their own.
        if (text != null) Toast.makeText(this, text, Toast.LENGTH_LONG).show()
        if (cameras.client.state.value.isOver) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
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
        val goesOn = cameras.unseenLive.isOn.value
        val stopLive = PendingIntent.getService(this, 1, Intent(this, ConnectionService::class.java).setAction(ACTION_STOP_LIVE), PendingIntent.FLAG_IMMUTABLE)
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
            .setContentText(if (state.isOver) getString(R.string.background_import_running) else if (goesOn) getString(R.string.leave_running) else state.describe(resources))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .apply { if (goesOn) addAction(0, getString(R.string.leave_stop_now), stopLive) }
            .addAction(0, getString(R.string.disconnect), disconnect)
            .build()
    }

    companion object {
        private const val CHANNEL = "connection"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_DISCONNECT = "disconnect"
        private const val ACTION_STOP_LIVE = "stop_live"
        private const val EXTRA_IMPORT = "import"

        fun importIntent(context: Context, id: String): Intent = Intent(context, ConnectionService::class.java).putExtra(EXTRA_IMPORT, id)
    }
}
