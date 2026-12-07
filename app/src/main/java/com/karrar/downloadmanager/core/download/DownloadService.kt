package com.karrar.downloadmanager.core.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.karrar.downloadmanager.MainActivity
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.designsystem.formatBytes
import com.karrar.downloadmanager.core.designsystem.formatEta
import com.karrar.downloadmanager.core.designsystem.formatSpeed

/**
 * Keeps user-initiated transfers alive while the app is backgrounded and posts
 * a live, per-file progress notification (name + bytes + speed + bar) for both
 * the direct HTTP path and the yt-dlp engine path.
 */
class DownloadService : Service() {

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
        startForeground(NOTIFICATION_ID, buildSummary(this, activeCount = 0))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onDestroy() {
        // The notification is only meaningful while the service is alive; remove
        // it explicitly so a stopped service never leaves a stale foreground entry.
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "downloads"
        const val NOTIFICATION_ID = 1001
        private const val PROGRESS_ID_BASE = 20000

        /** Extra understood by [MainActivity]: open the Downloads tab. */
        const val EXTRA_OPEN_DOWNLOADS = "com.karrar.downloadmanager.OPEN_DOWNLOADS"

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, DownloadService::class.java))
        }

        /**
         * Creates or refreshes the channel. Re-creating with the same id is the
         * supported way to update the localized name after a language change.
         */
        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notification_channel),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.notification_channel_desc)
                setShowBadge(false)
                enableVibration(false)
            }
            runCatching { manager.createNotificationChannel(channel) }
        }

        /** Foreground summary: how many transfers are running right now. */
        fun updateSummary(context: Context, activeCount: Int) {
            if (activeCount <= 0) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            runCatching { manager.notify(NOTIFICATION_ID, buildSummary(context, activeCount)) }
        }

        fun updateProgress(
            context: Context,
            downloadId: Long,
            fileName: String?,
            bytesDownloaded: Long,
            totalBytes: Long?,
            speedBps: Long?,
            etaSeconds: Long?,
        ) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val knownTotal = totalBytes?.takeIf { it > 0L }
            val percent = knownTotal?.let {
                ((bytesDownloaded.coerceAtLeast(0L) * 100L) / it).toInt().coerceIn(0, 100)
            }

            val transferred = if (knownTotal != null) {
                "${formatBytes(bytesDownloaded)} / ${formatBytes(knownTotal)}"
            } else {
                formatBytes(bytesDownloaded)
            }
            val detail = listOfNotNull(
                transferred,
                speedBps?.takeIf { it > 0L }?.let { formatSpeed(it) },
                etaSeconds?.takeIf { it > 0L }?.let {
                    context.getString(R.string.remaining, formatEta(it))
                },
            ).joinToString(" · ")

            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_notify)
                .setContentTitle(fileName?.takeIf { it.isNotBlank() }
                    ?: context.getString(R.string.notification_title))
                .setContentText(detail)
                .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
                .setContentIntent(openDownloadsIntent(context))
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setPriority(NotificationCompat.PRIORITY_LOW)
            if (knownTotal != null && percent != null) {
                builder.setProgress(100, percent, false)
            } else {
                builder.setProgress(0, 0, true)
            }
            runCatching { manager.notify(progressId(downloadId), builder.build()) }
        }

        fun notifyComplete(context: Context, downloadId: Long, fileName: String?) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val id = progressId(downloadId)
            val name = fileName?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.notification_title)
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_notify)
                .setContentTitle(context.getString(R.string.notification_complete_title))
                .setContentText(context.getString(R.string.notification_complete_text, name))
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .bigText(context.getString(R.string.notification_complete_text, name))
                )
                .setContentIntent(openDownloadsIntent(context))
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
            runCatching { manager.notify(id, builder.build()) }
        }

        fun notifyFailed(context: Context, downloadId: Long, fileName: String?, reason: String?) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val id = progressId(downloadId)
            val name = fileName?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.notification_title)
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_notify)
                .setContentTitle(context.getString(R.string.notification_failed_title))
                .setContentText(context.getString(R.string.notification_failed_text, name))
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .bigText(reason?.takeIf { it.isNotBlank() }
                            ?: context.getString(R.string.notification_failed_text, name))
                )
                .setContentIntent(openDownloadsIntent(context))
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_ERROR)
            runCatching { manager.notify(id, builder.build()) }
        }

        private fun progressId(downloadId: Long): Int =
            (downloadId % 10000L + PROGRESS_ID_BASE).toInt()

        private fun buildSummary(context: Context, activeCount: Int): Notification {
            val text = if (activeCount > 0) {
                context.getString(R.string.notification_summary, activeCount)
            } else {
                context.getString(R.string.state_downloading)
            }
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_notify)
                .setContentTitle(context.getString(R.string.notification_title))
                .setContentText(text)
                .setContentIntent(openDownloadsIntent(context))
                .setOngoing(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setProgress(0, 0, true)
                .build()
        }

        private fun openDownloadsIntent(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_OPEN_DOWNLOADS, true)
            }
            return PendingIntent.getActivity(
                context,
                1001,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
