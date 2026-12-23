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

            fun addSniffed(rawUrl: String, mimeType: String?): Boolean {
                val info = BrowserMediaSniffer.sniff(
                    rawUrl = rawUrl,
                    mimeType = mimeType,
                    pageUrl = url,
                    pageTitle = pageTitle.get(),
                    userAgent = identity.userAgent,
                ) ?: return false
                val format = info.formats.firstOrNull() ?: return false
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
                return added
            }

            fun collectDomMedia(target: WebView) {
                if (finished.get()) return
                runCatching {
                    target.evaluateJavascript(MEDIA_DOM_SCRIPT) { raw ->
                        if (finished.get() || raw.isNullOrBlank() || raw == "null") {
                            return@evaluateJavascript
                        }
                        runCatching {
                            val array = org.json.JSONArray(raw)
                            for (i in 0 until array.length()) {
                                val mediaUrl = array.optString(i)
                                if (mediaUrl.isNotBlank()) addSniffed(mediaUrl, null)
                            }
                        }
                    }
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
            view.settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                view.settings.safeBrowsingEnabled = true
            }
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)

            view.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    webView: WebView?,
                    request: WebResourceRequest?,
                ): android.webkit.WebResourceResponse? {
                    val req = request ?: return null
                    if (req.isForMainFrame || req.method != "GET") return null
                    addSniffed(req.url.toString(), null)
                    return null
                }

                override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                    if (finished.get() || view == null) return
                    pageTitle.set(view.title ?: pageTitle.get())
                    // Give lazy players a small nudge so they fetch their media
                    // (muted video / SoundCloud play control), then let the grace
                    // timer or page load collect what was requested.
                    view.evaluateJavascript(MEDIA_TRIGGER_SCRIPT, null)
                    // Also read media URLs already present in the rendered DOM
                    // (SPA players, meta tags): no waiting for a matching network
                    // request when the source is already exposed.
                    collectDomMedia(view)
                    if (firstFoundAt.get() == 0L) {
                        handler.postDelayed({
                            if (!finished.get() && firstFoundAt.get() == 0L) {
                                runCatching {
                                    webView?.evaluateJavascript(MEDIA_TRIGGER_SCRIPT, null)
                                    webView?.let { collectDomMedia(it) }
                                }
                            }
                        }, RETRIGGER_MS)
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: android.webkit.WebResourceError?,
                ) {
                    // A dead main frame can never request media; finish early
                    // instead of leaving the share flow waiting for timeout.
                    if (request?.isForMainFrame == true && !finished.get()) {
                        handler.post { if (!finished.get()) finish(buildInfo()) }
                    }
                }

                override fun onReceivedHttpError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    errorResponse: android.webkit.WebResourceResponse?,
                ) {
                    val code = errorResponse?.statusCode ?: return
                    if (request?.isForMainFrame == true &&
                        code in listOf(401, 403, 404, 410) &&
                        !finished.get()
                    ) {
                        handler.post { if (!finished.get()) finish(buildInfo()) }
                    }
                }
            }
            runCatching { view.loadUrl(url) }.onFailure { finish(null) }
        }

    private companion object {
        const val DEFAULT_TIMEOUT_MS = 8_000L
        const val GRACE_AFTER_FIRST_MS = 900L
        const val RETRIGGER_MS = 900L

        const val MEDIA_DOM_SCRIPT = """
(function () {
  try {
    var out = [];
    var add = function (u) {
      if (u && typeof u === 'string' && u.indexOf('http') === 0 && out.indexOf(u) < 0) out.push(u);
    };
    var nodes = document.querySelectorAll('video, audio, source');
    for (var i = 0; i < nodes.length; i++) {
      var n = nodes[i];
      add(n.currentSrc);
      add(n.src);
    }
    var metas = document.querySelectorAll(
      'meta[property="og:video"], meta[property="og:video:url"], ' +
      'meta[property="og:video:secure_url"], meta[name="twitter:player:stream"]'
    );
    for (var j = 0; j < metas.length; j++) add(metas[j].content);
    return out.slice(0, 24);
  } catch (e) { return []; }
})();
"""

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
