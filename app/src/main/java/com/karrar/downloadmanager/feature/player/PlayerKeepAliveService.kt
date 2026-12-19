package com.karrar.downloadmanager.feature.player

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.karrar.downloadmanager.R

/**
 * Keeps process audio/video playback alive while the app is in the background.
 * Rendering stays in PlayerScreen; this service owns only Android's foreground
 * requirement and a truthful ongoing playback notification. It neither starts
 * playback nor takes audio focus itself.
 */
class PlayerKeepAliveService : Service() {
    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notification_title),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply { setSound(null, null); enableVibration(false) }
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val title = intent?.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() }
                ?: getString(R.string.notification_title)
            val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_notify)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(title)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                .build()
            startForeground(NOTIFICATION_ID, notification)
        } catch (_: Throwable) {
            // Never leave a started foreground service without startForeground().
            val fallback = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_notify)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.notification_title))
                .setOngoing(true)
                .setSilent(true)
                .build()
            try { startForeground(NOTIFICATION_ID, fallback) } catch (_: Throwable) {}
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "playback"
        private const val NOTIFICATION_ID = 3001
        private const val EXTRA_TITLE = "title"

        fun intent(context: android.content.Context, title: String): Intent =
            Intent(context, PlayerKeepAliveService::class.java).putExtra(EXTRA_TITLE, title)
    }
}

