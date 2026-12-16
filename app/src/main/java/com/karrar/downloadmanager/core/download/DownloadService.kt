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
import java.util.Collections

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
        /** Guards against stale async progress replacing a terminal notification. */
        private val terminalNotifications: MutableSet<Long> =
            Collections.synchronizedSet(mutableSetOf())

        /** Last progress update timestamp per download, for rate limiting. */
        private val lastProgressUpdateAt = java.util.concurrent.ConcurrentHashMap<Long, Long>()
        private const val MIN_PROGRESS_UPDATE_MS = 900L

        private const val CHANNEL_ID = "downloads"
        /**
         * Separate channel for success / failure results. It is intentionally a
         * different channel from live progress so the user can keep heads-up
         * result cards while muting the progress rail, and so a result card is
         * never swept away by the foreground summary.
         */
        private const val CHANNEL_RESULT_ID = "downloads_result"
        const val NOTIFICATION_ID = 1001
        private const val PROGRESS_ID_BASE = 20000
        /**
         * Result cards live in their own numeric range so a result can never
         * land on a progress id. The modulo only wraps after 900k entries, far
         * beyond the ~50 notifications Android keeps alive per app, so two live
         * result cards cannot collide.
         */
        private const val RESULT_ID_BASE = 1_000_000
        private const val ID_SPAN = 900_000L

        /** Android notification group: one per-download child + one summary. */
        const val GROUP_KEY = "com.karrar.downloadmanager.DOWNLOADS"
        const val EXTRA_DOWNLOAD_ID = "com.karrar.downloadmanager.DOWNLOAD_ID"

        const val ACTION_PAUSE = "com.karrar.downloadmanager.ACTION_PAUSE_DOWNLOAD"
        const val ACTION_RESUME = "com.karrar.downloadmanager.ACTION_RESUME_DOWNLOAD"
        const val ACTION_CANCEL = "com.karrar.downloadmanager.ACTION_CANCEL_DOWNLOAD"
        const val ACTION_STOP = "com.karrar.downloadmanager.ACTION_STOP_DOWNLOAD"
        const val ACTION_DISMISS = "com.karrar.downloadmanager.ACTION_DISMISS_DOWNLOAD"
        /** Removes only the posted result notification; never touches the library. */
        const val ACTION_DISMISS_NOTIFICATION =
            "com.karrar.downloadmanager.ACTION_DISMISS_NOTIFICATION"
        const val ACTION_RETRY = "com.karrar.downloadmanager.ACTION_RETRY_DOWNLOAD"
        const val ACTION_PAUSE_ALL = "com.karrar.downloadmanager.ACTION_PAUSE_ALL"
        const val ACTION_RESUME_ALL = "com.karrar.downloadmanager.ACTION_RESUME_ALL"
        const val ACTION_CANCEL_ALL = "com.karrar.downloadmanager.ACTION_CANCEL_ALL"
        const val ACTION_STOP_ALL = "com.karrar.downloadmanager.ACTION_STOP_ALL"
        const val ACTION_DISMISS_ALL = "com.karrar.downloadmanager.ACTION_DISMISS_ALL"

        /** Extra understood by [MainActivity]: open the Downloads tab. */
        const val EXTRA_OPEN_DOWNLOADS = "com.karrar.downloadmanager.OPEN_DOWNLOADS"

        /** Extra understood by [MainActivity]: open the Library tab. */
        const val EXTRA_OPEN_LIBRARY = "com.karrar.downloadmanager.OPEN_LIBRARY"

        /**
         * The full-color app emblem for one-shot notifications and the header
         * slot on skins that prefer a branded bitmap. Decoded once at a small
         * size; never re-decoded per progress tick. The *small* icon stays a
         * monochrome silhouette for status bar + promoted rendering.
         */
        @Volatile
        private var cachedAppIcon: android.graphics.Bitmap? = null

        private fun appLargeIcon(context: Context): android.graphics.Bitmap? {
            cachedAppIcon?.let { return it }
            return runCatching {
                val density = context.resources.displayMetrics.density
                val targetPx = (96 * density).toInt().coerceAtLeast(96)
                val source = android.graphics.BitmapFactory.decodeResource(
                    context.resources,
                    R.drawable.ic_app_foreground_transparent,
                ) ?: return null
                val scaled = if (source.width > targetPx * 2) {
                    android.graphics.Bitmap.createScaledBitmap(source, targetPx, targetPx, true)
                        .also { source.recycle() }
                } else {
                    source
                }
                cachedAppIcon = scaled
                scaled
            }.getOrNull()
        }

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
            // Result cards: heads-up, sound allowed, never auto-removed.
            val resultChannel = NotificationChannel(
                CHANNEL_RESULT_ID,
                context.getString(R.string.notification_result_channel),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.notification_result_channel_desc)
                setShowBadge(true)
                enableVibration(true)
            }
            runCatching { manager.createNotificationChannel(channel) }
            runCatching { manager.createNotificationChannel(resultChannel) }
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
            if (downloadId in terminalNotifications) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            // Rate limit: Live Update / progress updates at most ~1/sec per
            // download; extra ticks are dropped instead of spamming the
            // notification service on every chunk.
            val now = android.os.SystemClock.elapsedRealtime()
            val lastUpdate = lastProgressUpdateAt[downloadId] ?: 0L
            if (now - lastUpdate < MIN_PROGRESS_UPDATE_MS) return
            lastProgressUpdateAt[downloadId] = now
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
                .setContentIntent(openDownloadsIntent(context))
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setSilent(true)
                .setGroup(GROUP_KEY)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .addAction(
                    R.drawable.ic_notify_pause,
                    context.getString(R.string.notification_pause),
                    actionPendingIntent(context, ACTION_PAUSE, downloadId, 1),
                )
                .addAction(
                    R.drawable.ic_notify_cancel,
                    context.getString(R.string.notification_cancel),
                    actionPendingIntent(context, ACTION_CANCEL, downloadId, 2),
                )
                // "Cancel" and "Stop" were the same call. One cancel action is
                // enough; the receiver still understands the old STOP intent so
                // notifications posted by an older build keep working.
                .addAction(
                    R.drawable.ic_notify_dismiss,
                    context.getString(R.string.notification_dismiss),
                    actionPendingIntent(context, ACTION_DISMISS, downloadId, 4),
                )
            val hasKnownProgress = knownTotal != null && percent != null
            if (Build.VERSION.SDK_INT >= 36) {
                // Android 16+ progress-centric Live Update: real progress bar,
                // short status chip text, requested promotion, no custom views,
                // no large icon, no colorizing. Falls back to BigTextStyle on
                // older releases without changing a single action.
                val progressStyle = NotificationCompat.ProgressStyle()
                    .setStyledByProgress(true)
                if (hasKnownProgress) progressStyle.setProgress(percent) else progressStyle.setProgressIndeterminate(true)
                builder.setStyle(progressStyle)
                if (hasKnownProgress) builder.setShortCriticalText("$percent%")
                builder.setRequestPromotedOngoing(true)
            } else {
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(detail))
                if (hasKnownProgress) {
                    builder.setProgress(100, percent, false)
                } else {
                    builder.setProgress(0, 0, true)
                }
            }
            runCatching { manager.notify(progressId(downloadId), builder.build()) }
        }

        fun notifyPaused(
            context: Context,
            downloadId: Long,
            fileName: String?,
            bytesDownloaded: Long,
            totalBytes: Long?,
        ) {
            terminalNotifications.remove(downloadId)
            lastProgressUpdateAt.remove(downloadId)
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val name = fileName?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.notification_title)
            val knownTotal = totalBytes?.takeIf { it > 0L }
            val percent = knownTotal?.let {
                ((bytesDownloaded.coerceAtLeast(0L) * 100L) / it).toInt().coerceIn(0, 100)
            }
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_notify)
                // Paused transfers are not Live Updates; keep only the
                // monochrome silhouette + app icon on skins that show it.
                .setContentTitle(name)
                .setContentText(context.getString(R.string.notification_paused))
                .setContentIntent(openDownloadsIntent(context))
                .setOnlyAlertOnce(true)
                .setOngoing(false)
                .setSilent(true)
                .setGroup(GROUP_KEY)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .addAction(
                    R.drawable.ic_notify_resume,
                    context.getString(R.string.notification_resume),
                    actionPendingIntent(context, ACTION_RESUME, downloadId, 1),
                )
                .addAction(
                    R.drawable.ic_notify_cancel,
                    context.getString(R.string.notification_cancel),
                    actionPendingIntent(context, ACTION_CANCEL, downloadId, 2),
                )
                .addAction(
                    R.drawable.ic_notify_dismiss,
                    context.getString(R.string.notification_dismiss),
                    actionPendingIntent(context, ACTION_DISMISS, downloadId, 3),
                )
            if (knownTotal != null && percent != null) builder.setProgress(100, percent, false)
            runCatching { manager.notify(progressId(downloadId), builder.build()) }
        }

        fun cancelProgress(context: Context, downloadId: Long) {
            terminalNotifications.add(downloadId)
            lastProgressUpdateAt.remove(downloadId)
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            runCatching { manager.cancel(progressId(downloadId)) }
        }

        fun resetProgress(downloadId: Long) {
            terminalNotifications.remove(downloadId)
            lastProgressUpdateAt.remove(downloadId)
        }

        fun cancelSummary(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            runCatching { manager.cancel(NOTIFICATION_ID) }
        }

        fun cancelAllNotifications(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            runCatching {
                val active = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    manager.activeNotifications.filter { it.notification.group == GROUP_KEY }
                } else emptyList()
                active.forEach { manager.cancel(it.id) }
                manager.cancel(NOTIFICATION_ID)
            }
        }

        fun notifyComplete(
            context: Context,
            downloadId: Long,
            fileName: String?,
            contentText: String? = null,
        ) {
            terminalNotifications.add(downloadId)
            lastProgressUpdateAt.remove(downloadId)
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            // The live progress card and the result card are different
            // notifications; retire the former so only one card remains.
            runCatching { manager.cancel(progressId(downloadId)) }
            val name = fileName?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.notification_title)
            val message = contentText ?: context.getString(R.string.notification_complete_text, name)
            val builder = NotificationCompat.Builder(context, CHANNEL_RESULT_ID)
                .setSmallIcon(R.drawable.ic_stat_notify)
                .setLargeIcon(appLargeIcon(context))
                .setContentTitle(context.getString(R.string.notification_complete_title))
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setContentIntent(openLibraryIntent(context))
                // Result cards stay until the user removes them, even after a
                // hundred other downloads finish. Swiping or the action both
                // remove only the card, never the downloaded file.
                .setAutoCancel(false)
                .setOngoing(false)
                .setOnlyAlertOnce(false)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .addAction(
                    R.drawable.ic_notify_dismiss,
                    context.getString(R.string.notification_dismiss),
                    actionPendingIntent(context, ACTION_DISMISS_NOTIFICATION, downloadId, 5),
                )
            runCatching { manager.notify(resultId(downloadId), builder.build()) }
            ResultOverlay.show(
                context = context,
                title = context.getString(R.string.notification_complete_title),
                message = message,
                success = true,
                openLibrary = true,
            )
        }

        fun notifyFailed(context: Context, downloadId: Long, fileName: String?, reason: String?) {
            terminalNotifications.add(downloadId)
            lastProgressUpdateAt.remove(downloadId)
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            runCatching { manager.cancel(progressId(downloadId)) }
            val name = fileName?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.notification_title)
            val builder = NotificationCompat.Builder(context, CHANNEL_RESULT_ID)
                .setSmallIcon(R.drawable.ic_stat_notify)
                .setLargeIcon(appLargeIcon(context))
                .setContentTitle(context.getString(R.string.notification_failed_title))
                .setContentText(context.getString(R.string.notification_failed_text, name))
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .bigText(reason?.takeIf { it.isNotBlank() }
                            ?: context.getString(R.string.notification_failed_text, name))
                )
                .setContentIntent(openDownloadsIntent(context))
                .setAutoCancel(false)
                .setOngoing(false)
                .setOnlyAlertOnce(false)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ERROR)
                .addAction(
                    R.drawable.ic_notify_retry,
                    context.getString(R.string.retry),
                    actionPendingIntent(context, ACTION_RETRY, downloadId, 6),
                )
                .addAction(
                    R.drawable.ic_notify_dismiss,
                    context.getString(R.string.notification_dismiss),
                    actionPendingIntent(context, ACTION_DISMISS_NOTIFICATION, downloadId, 7),
                )
            runCatching { manager.notify(resultId(downloadId), builder.build()) }
            ResultOverlay.show(
                context = context,
                title = context.getString(R.string.notification_failed_title),
                message = reason?.takeIf { it.isNotBlank() }
                    ?: context.getString(R.string.notification_failed_text, name),
                success = false,
                openLibrary = false,
            )
        }

        /** Removes the result card for one download; the file and row are kept. */
        fun cancelResult(context: Context, downloadId: Long) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            runCatching { manager.cancel(resultId(downloadId)) }
        }

        fun progressId(downloadId: Long): Int =
            (PROGRESS_ID_BASE + (downloadId % ID_SPAN)).toInt()

        fun resultId(downloadId: Long): Int =
            (RESULT_ID_BASE + (downloadId % ID_SPAN)).toInt()

        private fun buildSummary(context: Context, activeCount: Int): Notification {
            val title = context.getString(R.string.notification_title)
            val text = if (activeCount > 0) {
                context.getString(R.string.notification_summary, activeCount)
            } else {
                context.getString(R.string.state_downloading)
            }
            val style = NotificationCompat.InboxStyle().setBigContentTitle(title)
            if (activeCount > 0) style.addLine(text)
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_notify)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(style)
                .setContentIntent(openDownloadsIntent(context))
                .setOngoing(activeCount > 0)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setGroup(GROUP_KEY)
                .setGroupSummary(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .addAction(
                    R.drawable.ic_notify_pause,
                    context.getString(R.string.notification_pause_all),
                    actionPendingIntent(context, ACTION_PAUSE_ALL, null, 11),
                )
                .addAction(
                    R.drawable.ic_notify_resume,
                    context.getString(R.string.notification_resume_all),
                    actionPendingIntent(context, ACTION_RESUME_ALL, null, 12),
                )
                .addAction(
                    R.drawable.ic_notify_cancel,
                    context.getString(R.string.notification_cancel_all),
                    actionPendingIntent(context, ACTION_CANCEL_ALL, null, 13),
                )
                .build()
        }

        private fun actionPendingIntent(
            context: Context,
            action: String,
            downloadId: Long?,
            slot: Int,
        ): PendingIntent {
            val intent = Intent(context, DownloadNotificationReceiver::class.java).apply {
                this.action = action
                if (downloadId != null) putExtra(EXTRA_DOWNLOAD_ID, downloadId)
            }
            val requestCode = ((downloadId ?: -1L).toInt() * 32 + slot)
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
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

        /** Success cards open the Library, where the finished file actually lives. */
        private fun openLibraryIntent(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_OPEN_LIBRARY, true)
            }
            return PendingIntent.getActivity(
                context,
                1002,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}

