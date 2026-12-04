package com.karrar.downloadmanager.downloader

import android.content.Context

/**
 * Public mergeable facade for Android apps. Use from a service/ViewModel; this
 * class does not own a queue or lifecycle. No second download queue is created.
 */
class KarrarDownloader(context: Context) {
    val engine: KarrarYtDlpEngine = KarrarYtDlpEngine(context.applicationContext)

    suspend fun initialize(): Result<Unit> = engine.initialize()
    suspend fun getInfo(url: String): KarrarMediaInfo = engine.getInfo(url)
    suspend fun getFormats(url: String): List<KarrarMediaFormat> = engine.getFormats(url)
    suspend fun download(
        request: KarrarDownloadRequest,
        onProgress: (KarrarDownloadProgress) -> Unit = {},
    ): KarrarDownloadResult = engine.download(request, onProgress)
    suspend fun cancel(downloadId: String) = engine.cancel(downloadId)
    suspend fun supportedSites(): List<String> = engine.supportedSites()
    suspend fun updateEngine(): Result<String> = engine.updateEngine()
    suspend fun versionName(): String? = engine.versionName()
}
