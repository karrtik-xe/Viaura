package com.example.util.media

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.Locale

/**
 * Stealth ad, popunder, tracker, and click-hijack blocker for the in-app provider browser (`openWebView`).
 * Returns valid `200 OK` dummy stubs instead of network errors, keeps anti-adblock bait geometry intact,
 * and spoofs common detector globals (`canRunAds`, `FuckAdBlock`, `BlockAdBlock`) so anti-adblock checks
 * do not detect that blocking is active while keeping Cloudflare / Turnstile / hCaptcha / reCAPTCHA intact.
 * Feature: Media Provider Browser. Used by: [PluginWebViewSolver]. Documented in: brain/categories/providers-and-cloudstream.md.
 */
internal object PluginStealthAdBlocker {

    private val SAFE_CHALLENGE_AND_CDN_HOSTS = arrayOf(
        "challenges.cloudflare.com",
        "cloudflare.com",
        "hcaptcha.com",
        "recaptcha.net",
        "recaptcha.google.com",
        "gstatic.com",
        "googleapis.com",
        "accounts.google.com",
        "jsdelivr.net",
        "unpkg.com",
        "cdnjs.cloudflare.com"
    )

    private val AD_DOMAINS = arrayOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.",
        "googletagservices.com",
        "googletagmanager.com",
        "adnxs.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "onclickalgo.com",
        "onclickperformance.com",
        "onclickmax.com",
        "exoclick.com",
        "juicyads.com",
        "trafficjunky.",
        "adsterra.",
        "highperformanceformat.com",
        "effectivegatecpm.com",
        "profitablegatecpm.com",
        "a-ads.com",
        "bidvertiser.com",
        "mgid.com",
        "taboola.com",
        "outbrain.com",
        "criteo.com",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "scorecardresearch.com",
        "quantserve.com",
        "mc.yandex.ru",
        "hilltopads.net",
        "monetag.",
        "alwingulla.com",
        "acscdn.com",
        "tsyndicate.com",
        "realsrv.com",
        "magsrv.com",
        "dolohen.com",
        "pushwhy.com",
        "native-stats.com",
        "richpush.",
        "megapush.",
        "admaven",
        "ad-maven",
        "trafficstars.",
        "ero-advertising.",
        "plugrush.",
        "clickadu.",
        "galaksion.",
        "adtng.",
        "betteradsystem.",
        "revenuehits.",
        "adcash.",
        "yllix.",
        "ads-twitter.",
        "connect.facebook.net",
        "bat.bing.com",
        "hotjar.com",
        "clarity.ms",
        "histats.com",
        "amung.us",
        "statcounter.com",
        "adskeeper.",
        "trafficforce.",
        "zergnet.",
        "revcontent.",
        "sharethrough.",
        "33across.",
        "smartadserver.",
        "casalemedia.",
        "indexww.",
        "lijit.",
        "sovrn.",
        "contextweb.",
        "rhythmone.",
        "spotxchange.",
        "springserve.",
        "teads.tv",
        "triplelift.",
        "yieldmo.",
        "mediavine.",
        "adthrive.",
        "ezoic.",
        "1xbet",
        "1win",
        "melbet",
        "mostbet",
        "parimatch"
    )

    private val AD_PATH_MARKERS = arrayOf(
        "/pagead/",
        "/adsbygoogle",
        "/popunder",
        "/prebid",
        "/ads/ga-audiences",
        "/adserver/",
        "/vast.xml",
        "/vmap.xml"
    )

    // 1x1 transparent PNG bytes so <img> / tracking pixel onload handlers succeed silently
    private val TRANSPARENT_1X1_PNG = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
        0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
        0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, 0xC4.toByte(),
        0x89.toByte(), 0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41,
        0x54, 0x78, 0x9C.toByte(), 0x63, 0x00, 0x01, 0x00, 0x00,
        0x05, 0x00, 0x01, 0x0D, 0x0A, 0x2D, 0xB4.toByte(), 0x00,
        0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(),
        0x42, 0x60, 0x82.toByte()
    )

    private val STEALTH_JS_STUB = (
        "/* ok */\n" +
            "(function(){try{" +
            "window.canRunAds=true;window.isAdBlockActive=false;window.adBlockDetected=false;" +
            "window.adblock=false;window.hasAdblock=false;" +
            "var g=window.adsbygoogle=window.adsbygoogle||[];g.loaded=true;" +
            "if(typeof g.push!=='function'){g.push=function(){return 1;};}" +
            "}catch(e){}})();"
        ).toByteArray(Charsets.UTF_8)

    private val STEALTH_CSS_STUB = "/* ok */\n".toByteArray(Charsets.UTF_8)
    private val STEALTH_HTML_STUB = "<!doctype html><html><body style=\"margin:0;background:transparent\"></body></html>".toByteArray(Charsets.UTF_8)

    private val CORS_HEADERS = mapOf(
        "Access-Control-Allow-Origin" to "*",
        "Access-Control-Allow-Methods" to "GET, POST, OPTIONS",
        "Cache-Control" to "no-store"
    )

    private fun hostMatches(host: String, domain: String): Boolean =
        if (domain.endsWith('.')) host.contains(domain)
        else host == domain || host.endsWith(".$domain") || host.contains(domain)

    private fun rootDomain(host: String): String {
        val parts = host.split('.').filter { it.isNotBlank() }
        return if (parts.size >= 2) "${parts[parts.size - 2]}.${parts[parts.size - 1]}" else host
    }

    fun isAdOrTrackerUrl(url: String, pageHost: String?): Boolean {
        val uri = try { Uri.parse(url) } catch (_: Throwable) { return false }
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false

        // Never block challenge/captcha/CDN infrastructure or the active site itself
        if (SAFE_CHALLENGE_AND_CDN_HOSTS.any { hostMatches(host, it) }) return false
        val activePage = pageHost?.lowercase(Locale.ROOT).orEmpty()
        val sameSite = activePage.isNotBlank() && (host == activePage || rootDomain(host) == rootDomain(activePage))

        if (!sameSite && AD_DOMAINS.any { hostMatches(host, it) }) return true

        val path = (uri.encodedPath ?: "").lowercase(Locale.ROOT)
        if (AD_PATH_MARKERS.any { path.contains(it) }) return true
        // Common anti-adblock bait filenames served from third-party hosts
        if (!sameSite && (path.endsWith("/ads.js") || path.endsWith("/ad.js") || path.endsWith("/pop.js"))) return true
        return false
    }

    fun maybeBlock(url: String, pageHost: String?): WebResourceResponse? {
        if (!isAdOrTrackerUrl(url, pageHost)) return null
        val low = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        return when {
            low.endsWith(".js") || low.contains("script") || low.contains("pagead") ->
                WebResourceResponse("application/javascript", "utf-8", 200, "OK", CORS_HEADERS, ByteArrayInputStream(STEALTH_JS_STUB))
            low.endsWith(".css") ->
                WebResourceResponse("text/css", "utf-8", 200, "OK", CORS_HEADERS, ByteArrayInputStream(STEALTH_CSS_STUB))
            low.endsWith(".png") || low.endsWith(".jpg") || low.endsWith(".jpeg") ||
                low.endsWith(".gif") || low.endsWith(".webp") || low.endsWith(".svg") ||
                low.endsWith(".ico") || low.contains("/pixel") || low.contains("/beacon") ->
                WebResourceResponse("image/png", null, 200, "OK", CORS_HEADERS, ByteArrayInputStream(TRANSPARENT_1X1_PNG))
            else ->
                WebResourceResponse("text/html", "utf-8", 200, "OK", CORS_HEADERS, ByteArrayInputStream(STEALTH_HTML_STUB))
        }
    }

    /**
     * Injected into WebView pages when Ad Block is ON:
     * 1) Spoofs common adblock detector flags/APIs so "disable adblock" gates do not trigger.
     * 2) Keeps bait elements (`adsbox`, `ad-banner`) measurable (`offsetHeight > 0`).
     * 3) Defuses invisible full-screen click-hijack overlays & popup `window.open` traps
     *    without touching Turnstile / hCaptcha / reCAPTCHA elements.
     */
    const val STEALTH_DOM_SCRIPT = """
        (function(){
            try {
                if (window.__viauraStealthApplied) return;
                window.__viauraStealthApplied = true;

                var defineTrue = function(k){
                    try { Object.defineProperty(window, k, { get: function(){ return true; }, set: function(){}, configurable: true }); } catch(e){}
                };
                var defineFalse = function(k){
                    try { Object.defineProperty(window, k, { get: function(){ return false; }, set: function(){}, configurable: true }); } catch(e){}
                };
                defineTrue('canRunAds');
                defineFalse('isAdBlockActive');
                defineFalse('adBlockDetected');
                defineFalse('adblock');
                defineFalse('hasAdblock');
                window.adsbygoogle = window.adsbygoogle || [];
                window.adsbygoogle.loaded = true;
                if (typeof window.adsbygoogle.push !== 'function') {
                    window.adsbygoogle.push = function(){ return 1; };
                }

                // Neutralize BlockAdBlock / FuckAdBlock without breaking page scripts
                var fakeDetector = function(){
                    return {
                        on: function(detected, fn){ if (!detected && typeof fn === 'function') { try { setTimeout(fn, 10); } catch(e){} } return this; },
                        onDetected: function(){ return this; },
                        onNotDetected: function(fn){ if (typeof fn === 'function') { try { setTimeout(fn, 10); } catch(e){} } return this; },
                        check: function(){ return false; },
                        setOption: function(){ return this; }
                    };
                };
                try {
                    window.BlockAdBlock = fakeDetector;
                    window.FuckAdBlock = fakeDetector;
                    window.blockAdBlock = fakeDetector();
                    window.fuckAdBlock = fakeDetector();
                    window.sniffAdBlock = fakeDetector();
                } catch(e){}

                // Intercept window.open popup ads while returning a harmless proxy so popup-blocker checks pass
                var origOpen = window.open;
                var adRx = /(doubleclick|googlesyndication|popads|popcash|propeller|adsterra|highperformanceformat|effectivegatecpm|exoclick|juicyads|hilltopads|monetag|onclick|tsyndicate|1win|1xbet|melbet|admaven|clickadu)/i;
                window.open = function(u){
                    var s = u ? String(u) : '';
                    if (!s || s === 'about:blank' || adRx.test(s)) {
                        try { ViauraWafHost.post(JSON.stringify({__adBlocked: true})); } catch(e){}
                        return { closed: false, focus: function(){}, blur: function(){}, close: function(){}, location: { href: '' }, document: { write: function(){}, close: function(){} } };
                    }
                    if (/^https?:\/\//i.test(s)) {
                        window.location.href = s;
                        return window;
                    }
                    return origOpen ? origOpen.apply(window, arguments) : null;
                };

                // Remove click-jack invisible full-screen overlays & collapse third-party ad iframes (never hide captcha!)
                var cleanDom = function(){
                    try {
                        var safeRx = /(cloudflare|turnstile|hcaptcha|recaptcha|gstatic)/i;
                        var iframes = document.querySelectorAll('iframe');
                        for (var i = 0; i < iframes.length; i++) {
                            var f = iframes[i];
                            var src = (f.getAttribute('src') || '') + ' ' + (f.id || '') + ' ' + (f.className || '');
                            if (safeRx.test(src)) continue;
                            if (adRx.test(src)) {
                                f.style.setProperty('width', '1px', 'important');
                                f.style.setProperty('height', '1px', 'important');
                                f.style.setProperty('opacity', '0.01', 'important');
                                f.style.setProperty('pointer-events', 'none', 'important');
                            }
                        }
                        var vw = window.innerWidth || 360;
                        var vh = window.innerHeight || 640;
                        var all = document.querySelectorAll('div,a,section,aside');
                        var limit = Math.min(all.length, 350);
                        for (var j = 0; j < limit; j++) {
                            var el = all[j];
                            if (!el || el.tagName === 'BODY' || el.tagName === 'HTML') continue;
                            var idCls = ((el.id || '') + ' ' + (el.className || '')).toString();
                            if (safeRx.test(idCls)) continue;
                            var cs = window.getComputedStyle(el);
                            if (!cs) continue;
                            if ((cs.position === 'fixed' || cs.position === 'absolute') && parseInt(cs.zIndex || '0', 10) >= 999) {
                                var r = el.getBoundingClientRect();
                                if (r.width >= vw * 0.65 && r.height >= vh * 0.55) {
                                    var op = parseFloat(cs.opacity || '1');
                                    var bg = cs.backgroundColor || '';
                                    var transparentBg = (bg === 'transparent' || bg === 'rgba(0, 0, 0, 0)');
                                    if ((op < 0.05 || (transparentBg && el.innerText.trim().length === 0)) && !el.querySelector('input,button,iframe')) {
                                        el.style.setProperty('pointer-events', 'none', 'important');
                                    }
                                }
                            }
                        }
                    } catch(e){}
                };
                cleanDom();
                if (document.readyState === 'loading') {
                    document.addEventListener('DOMContentLoaded', cleanDom);
                }
                setInterval(cleanDom, 1200);
            } catch(e){}
        })();
    """
}
