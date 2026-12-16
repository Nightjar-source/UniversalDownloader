package com.karrar.downloadmanager.core.download

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.karrar.downloadmanager.core.model.MediaFormat
import com.karrar.downloadmanager.core.model.MediaInfo
import com.karrar.downloadmanager.core.model.SupportStatus
import com.karrar.downloadmanager.core.network.RequestIdentities
import com.karrar.downloadmanager.feature.browser.BrowserMediaSniffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

/**
 * Silent fallback extractor: when every HTTP/JSON extractor fails (JavaScript
 * login walls, token-gated CDNs, SoundCloud/Twitter/Bandcamp pages that only
 * expose media to a real browser) this loads the page in an off-screen WebView
 * on the main thread, observes the media requests the page itself makes and
 * turns them into real direct formats via [BrowserMediaSniffer].
 *
 * It uses the app's live WebView cookie jar (the same session the user signed
 * into in the in-app browser), never stores credentials, and is always
 * destroyed before returning. It is bounded by a hard timeout so analysis can
 * never hang. Nothing is fabricated: only requests the page actually issued
 * become formats.
 */
class WebViewMediaSniffer(private val context: Context) {

    private val appContext = context.applicationContext

    suspend fun sniff(url: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): MediaInfo? {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return null
        return withContext(Dispatchers.Main.immediate) {
            try {
                sniffOnMain(url, timeoutMs)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun sniffOnMain(url: String, timeoutMs: Long): MediaInfo? =
        suspendCancellableCoroutine { continuation ->
            val handler = Handler(Looper.getMainLooper())
            val finished = AtomicBoolean(false)
            val formats = LinkedHashMap<String, MediaFormat>()
            val pageTitle = AtomicReference<String?>(null)
            val firstFoundAt = AtomicLong(0L)
            val host = runCatching { android.net.Uri.parse(url).host }.getOrNull()
            val identity = RequestIdentities.browserForHost(host)
            var webView: WebView? = null
            var graceTask: Runnable? = null

            fun cleanup() {
                webView?.let { view ->
                    runCatching { view.stopLoading() }
                    runCatching { view.loadUrl("about:blank") }
                    runCatching { view.removeAllViews() }
                    runCatching { view.destroy() }
                }
                webView = null
                runCatching { handler.removeCallbacksAndMessages(null) }
            }

            fun finish(result: MediaInfo?) {
                if (!finished.compareAndSet(false, true)) return
                cleanup()
                if (continuation.isActive) continuation.resume(result)
            }

            fun buildInfo(): MediaInfo? {
                val list = synchronized(formats) { formats.values.toList() }
                if (list.isEmpty()) return null
                val title = pageTitle.get()?.trim()?.takeIf { it.isNotBlank() } ?: (host ?: "media")
                return MediaInfo(
                    platformId = BrowserMediaSniffer.PLATFORM_ID,
                    title = title.take(120),
                    sourceUrl = url,
                    formats = list,
                    status = SupportStatus.EXPERIMENTAL,
                    extractor = "webview-sniff",
                )
            }

            fun scheduleGraceFinish() {
                val current = graceTask
                if (current != null) handler.removeCallbacks(current)
                val task = Runnable {
                    if (finished.get()) return@Runnable
                    finish(buildInfo())
                }
                graceTask = task
                handler.postDelayed(task, GRACE_AFTER_FIRST_MS)
            }

            fun noteMediaFound() {
                if (firstFoundAt.get() == 0L) {
                    firstFoundAt.set(System.currentTimeMillis())
                    scheduleGraceFinish()
                }
            }

            // Hard ceiling: the page might never request media (login wall). It
            // still resolves with whatever was observed, or null.
            handler.postDelayed({
                if (!finished.get()) finish(buildInfo())
            }, timeoutMs)

            continuation.invokeOnCancellation {
                handler.post {
                    if (finished.compareAndSet(false, true)) cleanup()
                }
            }

            val view = try {
                WebView(appContext)
            } catch (_: Throwable) {
                finish(null)
                return@suspendCancellableCoroutine
            }
            webView = view
            view.settings.javaScriptEnabled = true
            view.settings.domStorageEnabled = true
            view.settings.databaseEnabled = true
            view.settings.loadsImagesAutomatically = false
            view.settings.mediaPlaybackRequiresUserGesture = false
            view.settings.userAgentString = identity.userAgent
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)

            view.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    webView: WebView?,
                    request: WebResourceRequest?,
                ): android.webkit.WebResourceResponse? {
                    val req = request ?: return null
                    if (req.isForMainFrame || req.method != "GET") return null
                    val info = BrowserMediaSniffer.sniff(
                        rawUrl = req.url.toString(),
                        mimeType = null,
                        pageUrl = url,
                        pageTitle = pageTitle.get(),
                        userAgent = identity.userAgent,
                    ) ?: return null
                    val format = info.formats.firstOrNull() ?: return null
                    val added = synchronized(formats) {
                        if (formats.containsKey(format.directUrl)) false
                        else {
                            formats[format.directUrl] = format
                            true
                        }
                    }
                    if (added) {
                        handler.post {
                            if (!finished.get()) noteMediaFound()
                        }
                    }
                    return null
                }

                override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                    if (finished.get() || view == null) return
                    pageTitle.set(view.title ?: pageTitle.get())
                    // Give lazy players a small nudge so they fetch their media
                    // (muted video / SoundCloud play control), then let the grace
                    // timer or page load collect what was requested.
                    view.evaluateJavascript(MEDIA_TRIGGER_SCRIPT, null)
                    if (firstFoundAt.get() == 0L) {
                        handler.postDelayed({
                            if (!finished.get() && firstFoundAt.get() == 0L) {
                                runCatching {
                                    webView?.evaluateJavascript(MEDIA_TRIGGER_SCRIPT, null)
                                }
                            }
                        }, RETRIGGER_MS)
                    }
                }
            }
            runCatching { view.loadUrl(url) }.onFailure { finish(null) }
        }

    private companion object {
        const val DEFAULT_TIMEOUT_MS = 9_000L
        const val GRACE_AFTER_FIRST_MS = 1_400L
        const val RETRIGGER_MS = 1_600L

        const val MEDIA_TRIGGER_SCRIPT = """
(function () {
  try {
    var videos = document.querySelectorAll('video');
    for (var i = 0; i < videos.length; i++) {
      try {
        videos[i].preload = 'auto';
        videos[i].muted = true;
        if (videos[i].readyState < 1) videos[i].load();
        var p = videos[i].play();
        if (p && p.catch) p.catch(function () {});
      } catch (e) {}
    }
    var audios = document.querySelectorAll('audio');
    for (var j = 0; j < audios.length; j++) {
      try {
        audios[j].preload = 'auto';
        if (audios[j].readyState < 1) audios[j].load();
      } catch (e) {}
    }
    if (!videos.length && !audios.length) {
      var selectors = ['.playButton', '.sc-button-play', 'button[aria-label="Play"]', '[class*="playButton"]'];
      for (var s = 0; s < selectors.length; s++) {
        var el = document.querySelector(selectors[s]);
        if (el) { el.click(); break; }
      }
    }
  } catch (e) {}
})();
"""
    }
}
