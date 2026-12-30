package com.karrar.downloadmanager.feature.browser

import android.webkit.JavascriptInterface
import android.webkit.WebView

/**
 * What the page says its chrome should look like. The browser uses it to tint
 * the status-bar strip and to pick light or dark system icons, so a pink site
 * gets a pink (not app-coloured) bar and a dark site gets white icons.
 *
 * [barColor] is opaque ARGB, or null when the page has no colour we trust
 * (e.g. the top of the page is a photo). In that case the strip stays
 * transparent and the page paints itself under the status bar.
 */
data class SiteChrome(
    val barColor: Int?,
    val lightStatusIcons: Boolean,
)

private val SITE_HEX = Regex("^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6})$")

/**
 * Parses only `#rgb` / `#rrggbb` — the format our injected script produces.
 * Everything else is rejected, so a hostile page cannot inject a colour we
 * would misread.
 */
fun parseSiteColor(raw: String?): Int? {
    val value = raw?.trim()?.take(16) ?: return null
    if (!SITE_HEX.matches(value)) return null
    val hex = value.substring(1)
    val expanded = if (hex.length == 3) {
        buildString { hex.forEach { append(it).append(it) } }
    } else {
        hex
    }
    val rgb = expanded.toLong(16)
    return (0xFF000000L or rgb).toInt()
}

private fun linearChannel(value: Int): Double {
    val s = value / 255.0
    return if (s <= 0.04045) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
}

/** WCAG relative luminance, only used to choose icon contrast. */
fun relativeLuminance(argb: Int): Double {
    val r = (argb shr 16) and 0xFF
    val g = (argb shr 8) and 0xFF
    val b = argb and 0xFF
    return 0.2126 * linearChannel(r) + 0.7152 * linearChannel(g) + 0.0722 * linearChannel(b)
}

/**
 * Icon colour flips where black icons start to win the contrast race:
 * (L + 0.05)² > 0.0525, i.e. L > ~0.179. A fixed 0.5 would put white icons on
 * mid-tone pinks and blues at ~3:1 contrast; the crossover keeps them readable.
 */
private const val ICON_CONTRAST_THRESHOLD = 0.179

/**
 * Resolves the three values the page reports. `theme` is `<meta name="theme-color">`,
 * `top` is the solid colour actually painted under the status bar, `scheme` is the
 * page's `color-scheme` (or the OS preference). Returns null when nothing usable
 * is known, so the app keeps its own theme.
 */
fun resolveSiteChrome(theme: String?, top: String?, scheme: String?): SiteChrome? {
    val themeColor = parseSiteColor(theme)
    val topColor = parseSiteColor(top)
    val bar = themeColor ?: topColor
    if (bar != null) {
        return SiteChrome(
            barColor = bar,
            lightStatusIcons = relativeLuminance(bar) > ICON_CONTRAST_THRESHOLD,
        )
    }
    return when (scheme?.trim()?.lowercase()) {
        "dark" -> SiteChrome(barColor = null, lightStatusIcons = false)
        "light" -> SiteChrome(barColor = null, lightStatusIcons = true)
        else -> null
    }
}

/**
 * JavaScript bridge. The page can only ever hand us three short strings; a
 * malicious page cannot reach app data through it.
 */
internal class SiteThemeBridge(
    private val view: WebView,
    private val onResolved: (SiteChrome) -> Unit,
) {
    @JavascriptInterface
    fun report(theme: String?, top: String?, scheme: String?) {
        val chrome = resolveSiteChrome(theme, top, scheme) ?: return
        view.post { onResolved(chrome) }
    }
}

/**
 * Navigation bridge for single-page feeds (Shorts, Reels, TikTok). Only the
 * current URL and document title cross the bridge, both validated on Kotlin
 * side; no page data or credentials are exposed.
 */
internal class BrowserNavBridge(
    private val view: WebView,
    private val onChanged: (String, String?) -> Unit,
) {
    @JavascriptInterface
    fun nav(url: String?, title: String?) {
        val clean = url?.take(2048)?.trim() ?: return
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) return
        val safeTitle = title?.take(300)?.takeIf { it.isNotBlank() }
        view.post { onChanged(clean, safeTitle) }
    }
}

/**
 * Mirrors pushState/replaceState/popstate and periodic location/title checks
 * to [BrowserNavBridge]. The 250 ms check catches players that keep a captured
 * reference to the original history methods; it is a string compare and stops
 * reporting when nothing changed.
 */
const val SITE_NAV_SCRIPT: String = """
(function () {
  function report() {
    try {
      var href = String(location.href || '');
      if (href.indexOf('http') !== 0) return;
      var title = String(document.title || '');
      if (window.__karrarLastHref === href && window.__karrarLastTitle === title) return;
      window.__karrarLastHref = href;
      window.__karrarLastTitle = title;
      if (window.KarrarNav) window.KarrarNav.nav(href, title);
    } catch (e) {}
  }
  if (!window.__karrarNavHooked) {
    window.__karrarNavHooked = true;
    var wrap = function (name) {
      var original = history[name];
      if (!original) return;
      history[name] = function () {
        var result = original.apply(this, arguments);
        setTimeout(report, 0);
        return result;
      };
    };
    try { wrap('pushState'); wrap('replaceState'); } catch (e) {}
    try { window.addEventListener('popstate', function () { setTimeout(report, 0); }); } catch (e) {}
    try { window.addEventListener('hashchange', function () { setTimeout(report, 0); }); } catch (e) {}
    try { setInterval(report, 250); } catch (e) {}
  }
  report();
})();
"""

/**
 * Runs inside the page. The page itself is not trusted, so receipts are
 * parsed defensively on the Kotlin side.
 *
 * Reads, in order: the matching `theme-color` meta tag, the solid background
 * of the element under the status bar, and the document colour scheme. Reports
 * only when the result changes, and re-checks on SPA navigation and on theme
 * mutations — never on a timer, so it stays cheap.
 */
const val SITE_CHROME_SCRIPT: String = """
(function () {
  if (window.__karrarChromeHooked) {
    try { window.__karrarChromeReport && window.__karrarChromeReport(); } catch (e) {}
    return;
  }
  window.__karrarChromeHooked = true;

  function toHex(value) {
    if (!value) return '';
    var probe = document.createElement('span');
    probe.style.color = value;
    probe.style.display = 'none';
    probe.style.position = 'fixed';
    probe.style.pointerEvents = 'none';
    (document.body || document.documentElement).appendChild(probe);
    var resolved = '';
    try { resolved = getComputedStyle(probe).color; } catch (e) {}
    probe.remove();
    var match = resolved && resolved.match(/^rgba?\(([^)]+)\)$/);
    if (!match) return '';
    var parts = match[1].split(',');
    if (parts.length > 3 && parseFloat(parts[3]) === 0) return '';
    var hex = '#';
    for (var i = 0; i < 3; i++) {
      var n = Math.max(0, Math.min(255, Math.round(parseFloat(parts[i]))));
      var s = n.toString(16);
      hex += s.length < 2 ? '0' + s : s;
    }
    return hex;
  }

  function metaTheme() {
    var metas = document.querySelectorAll('meta[name="theme-color"]');
    var fallback = '';
    for (var i = 0; i < metas.length; i++) {
      var content = (metas[i].getAttribute('content') || '').trim();
      if (!content) continue;
      var media = metas[i].getAttribute('media');
      if (media) {
        try { if (window.matchMedia(media).matches) return content; } catch (e) {}
      } else if (!fallback) {
        fallback = content;
      }
    }
    return fallback;
  }

  function topColor() {
    // Never trust an empty loading document: about:blank is white and would
    // flash a white bar before the real page paints.
    if (document.readyState === 'loading') return '';
    if (!document.body || document.body.childElementCount === 0) return '';
    try {
      var el = document.elementFromPoint(8, 8);
      if (!el) return '';
      // Walk up through transparent wrappers until a solid painted surface
      // is found; sites often put the header colour on a parent container.
      var guard = 0;
      while (el && el.nodeType === 1 && guard < 24) {
        var own = toHex(getComputedStyle(el).backgroundColor);
        if (own) return own;
        if (el === document.body || el === document.documentElement) break;
        el = el.parentElement;
        guard++;
      }
      return toHex(getComputedStyle(document.body).backgroundColor) ||
             toHex(getComputedStyle(document.documentElement).backgroundColor);
    } catch (e) {}
    return '';
  }

  function scheme() {
    try {
      var cs = (getComputedStyle(document.documentElement).colorScheme || '').toLowerCase();
      var hasDark = cs.indexOf('dark') >= 0;
      var hasLight = cs.indexOf('light') >= 0;
      if (hasDark && !hasLight) return 'dark';
      if (hasLight && !hasDark) return 'light';
    } catch (e) {}
    try {
      return window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light';
    } catch (e) {
      return '';
    }
  }

  var last = '';
  window.__karrarChromeReport = function () {
    var href = String(location.href || '');
    if (href.indexOf('http') !== 0) return;
    var ready = document.readyState !== 'loading';
    var theme = metaTheme() || '';
    // During the first moments of a load only the declared theme-color is
    // trusted; the painted colour and the colour scheme are read after the
    // document is ready, so the app theme stays in charge until then.
    var top = ready ? (topColor() || '') : '';
    var mode = ready ? (scheme() || '') : '';
    var payload = theme + '|' + top + '|' + mode;
    if (payload === last) return;
    last = payload;
    try { window.KarrarTheme.report(theme, top, mode); } catch (e) {}
  };

  var pending = false;
  function schedule() {
    if (pending) return;
    pending = true;
    var run = function () { pending = false; window.__karrarChromeReport(); };
    if (window.requestAnimationFrame) window.requestAnimationFrame(run);
    else setTimeout(run, 32);
  }

  try {
    var observer = new MutationObserver(schedule);
    observer.observe(document.documentElement, {
      attributes: true,
      attributeFilter: ['style', 'class', 'data-theme', 'color-scheme']
    });
    if (document.head) {
      observer.observe(document.head, {
        childList: true,
        subtree: true,
        attributes: true,
        attributeFilter: ['content', 'media']
      });
    }
    if (document.body) {
      observer.observe(document.body, { attributes: true, attributeFilter: ['style', 'class'] });
    }
  } catch (e) {}

  try {
    var wrap = function (name) {
      var original = history[name];
      if (!original) return;
      history[name] = function () {
        var result = original.apply(this, arguments);
        schedule();
        return result;
      };
    };
    wrap('pushState');
    wrap('replaceState');
  } catch (e) {}

  window.addEventListener('popstate', schedule);
  window.addEventListener('pageshow', schedule);
  document.addEventListener('DOMContentLoaded', schedule);
  window.addEventListener('load', function () { schedule(); setTimeout(schedule, 700); });
  try {
    var dark = window.matchMedia('(prefers-color-scheme: dark)');
    if (dark && dark.addEventListener) dark.addEventListener('change', schedule);
  } catch (e) {}

  window.__karrarChromeReport();
})();
"""
