package com.karrar.downloadmanager.core.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.karrar.downloadmanager.R

/** Keeps user-initiated transfers alive while the app is backgrounded. */
class DownloadService : Service() {

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onDestroy() {
        // The notification is only meaningful while the service is alive; remove
        // it explicitly so a stopped service never leaves a stale foreground entry.
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notification_channel),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle(getString(R.string.notification_title))
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "downloads"
        const val NOTIFICATION_ID = 1001
        private const val PROGRESS_ID_BASE = 20000

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, DownloadService::class.java))
        }

        fun updateProgress(context: Context, downloadId: Long, title: String?, percent: Int?, indeterminate: Boolean) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
            }
            builder.setSmallIcon(R.drawable.ic_stat_notify)
                .setContentTitle(title ?: context.getString(R.string.notification_title))
                .setContentText(if (percent != null) "$percent%" else context.getString(R.string.state_downloading))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_PROGRESS)
            if (indeterminate || percent == null) {
                builder.setProgress(0, 0, true)
            } else {
                builder.setProgress(100, percent.coerceIn(0, 100), false)
            }
            val notifId = (downloadId % 10000 + PROGRESS_ID_BASE).toInt()
            runCatching { manager.notify(notifId, builder.build()) }
        }

        fun notifyComplete(context: Context, downloadId: Long, title: String?) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val notifId = (downloadId % 10000 + PROGRESS_ID_BASE).toInt()
            runCatching { manager.cancel(notifId) }
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
            }
            builder.setSmallIcon(R.drawable.ic_stat_notify)
                .setContentTitle(context.getString(R.string.notification_title))
                .setContentText(title ?: context.getString(R.string.state_completed))
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_STATUS)
            runCatching { manager.notify(notifId, builder.build()) }
        }
    }
}
