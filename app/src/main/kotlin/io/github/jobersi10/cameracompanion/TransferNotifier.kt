package io.github.jobersi10.cameracompanion

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.delay

/** Shows how an import is going, and tells when it is finished while the user is doing something else. */
class TransferNotifier(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    suspend fun run(imports: Flow<ImportState>) {
        manager.createNotificationChannelsCompat()
        var wasRunning = false
        imports.conflate().collect { state ->
            if (state.isRunning) {
                show(PROGRESS_ID, progress(state))
            } else if (wasRunning) {
                manager.cancel(PROGRESS_ID)
                if (state.saved + state.failed.size > 0 && !isAppVisible()) show(DONE_ID, done(state))
            }
            wasRunning = state.isRunning
            // Android drops notifications that change more often than a few times a second.
            if (state.isRunning) delay(500)
        }
    }

    private fun NotificationManagerCompat.createNotificationChannelsCompat() {
        createNotificationChannel(
            NotificationChannel(PROGRESS, context.getString(R.string.channel_transfers), NotificationManager.IMPORTANCE_LOW),
        )
        createNotificationChannel(
            NotificationChannel(DONE, context.getString(R.string.channel_transfers_done), NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    private fun progress(state: ImportState) = base(PROGRESS)
        .setContentTitle(context.getString(R.string.import_progress, state.saved + state.failed.size + 1, state.total))
        .setContentText(state.current?.name)
        .setProgress(100, percent(state), false)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setCategory(NotificationCompat.CATEGORY_PROGRESS)
        .build()

    private fun done(state: ImportState) = base(DONE)
        .setContentTitle(
            if (state.failed.isEmpty()) context.getString(R.string.import_done, state.saved)
            else context.getString(R.string.import_done_failed, state.saved, state.failed.size),
        )
        .setContentText(context.getString(if (state.failed.isEmpty()) R.string.transfer_done_body else if (state.isPhoneFull) R.string.import_phone_full else R.string.transfer_failed_body))
        .setAutoCancel(true)
        .build()

    private fun base(channel: String) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_import)
        .setContentIntent(
            PendingIntent.getActivity(
                context, 1, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE,
            ),
        )

    @SuppressLint("MissingPermission")
    private fun show(id: Int, notification: android.app.Notification) {
        val isAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (isAllowed) manager.notify(id, notification)
    }

    private fun isAppVisible(): Boolean {
        val process = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        return process.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    companion object {
        private const val PROGRESS = "transfers"
        private const val DONE = "transfers done"
        private const val PROGRESS_ID = 3
        private const val DONE_ID = 4

        fun percent(state: ImportState): Int {
            val current = state.current ?: return 100
            val part = if (current.size > 0) (state.currentBytes.toFloat() / current.size).coerceAtMost(1f) else 0f
            return ((state.saved + state.failed.size + part) / state.total * 100).toInt().coerceIn(0, 100)
        }
    }
}
