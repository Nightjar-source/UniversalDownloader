package com.karrar.downloadmanager.core.download

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.karrar.downloadmanager.KarrarDownloadApp

/** Handles per-download and grouped actions posted by [DownloadService]. */
class DownloadNotificationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        try {
            val container = (context.applicationContext as? KarrarDownloadApp)?.container
            if (container == null) return
            val manager = container.downloadsViewModel
            val id = intent.getLongExtra(DownloadService.EXTRA_DOWNLOAD_ID, -1L)

            if (intent.action == DownloadService.ACTION_DISMISS_NOTIFICATION) {
                if (id >= 0L) DownloadService.cancelResult(context, id)
                return
            }

            when (intent.action) {
                DownloadService.ACTION_PAUSE -> if (id >= 0L) manager.pause(id)
                DownloadService.ACTION_RESUME -> if (id >= 0L) manager.resume(id)
                DownloadService.ACTION_CANCEL,
                DownloadService.ACTION_STOP -> if (id >= 0L) manager.cancel(id)
                DownloadService.ACTION_RETRY -> if (id >= 0L) manager.retry(id)
                DownloadService.ACTION_DISMISS -> if (id >= 0L) manager.dismiss(id)
                DownloadService.ACTION_PAUSE_ALL -> manager.pauseAll()
                DownloadService.ACTION_RESUME_ALL -> manager.resumeAll()
                DownloadService.ACTION_CANCEL_ALL,
                DownloadService.ACTION_STOP_ALL -> manager.stopAll()
                DownloadService.ACTION_DISMISS_ALL -> manager.dismissAll()
            }

            if (intent.action == DownloadService.ACTION_DISMISS && id >= 0L) {
                DownloadService.cancelProgress(context, id)
            } else if (intent.action == DownloadService.ACTION_DISMISS_ALL) {
                DownloadService.cancelAllNotifications(context)
            }
        } finally {
            pending.finish()
        }
    }
}
