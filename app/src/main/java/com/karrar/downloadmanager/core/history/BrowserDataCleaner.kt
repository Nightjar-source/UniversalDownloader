package com.karrar.downloadmanager.core.history

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The single explicit wipe for everything a browser accumulated. Called only
 * from the Settings privacy button — nothing in the app clears any of this
 * automatically, and logins made by the user persist until this runs.
 *
 * What is NOT touched: downloaded files and the downloads database; nothing
 * about `Downloads/KarrarTubeDownload`.
 */
object BrowserDataCleaner {

    suspend fun clear(context: Context, historyRepository: BrowserHistoryRepository) {
        historyRepository.clear()
        withContext(Dispatchers.Main.immediate) {
            runCatching {
                val cookies = CookieManager.getInstance()
                cookies.removeAllCookies { _ ->
                    // Persist the removal as soon as the async purge finishes.
                    runCatching { cookies.flush() }
                }
                cookies.flush()
            }
            runCatching { WebStorage.getInstance().deleteAllData() }
            runCatching { CookieManager.getInstance().flush() }
            val db = runCatching { WebViewDatabase.getInstance(context.applicationContext) }.getOrNull()
            if (db != null) {
                @Suppress("DEPRECATION")
                runCatching { db.clearFormData() }
                @Suppress("DEPRECATION")
                runCatching { db.clearHttpAuthUsernamePassword() }
            }
            val webView = runCatching { WebView(context.applicationContext) }.getOrNull()
            if (webView != null) {
                runCatching { webView.clearCache(true) }
                @Suppress("DEPRECATION")
                runCatching { webView.clearFormData() }
                runCatching { webView.clearHistory() }
                runCatching { webView.stopLoading() }
                runCatching { webView.loadUrl("about:blank") }
                runCatching { webView.destroy() }
            }
        }
    }
}
