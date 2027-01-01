package com.fenrir.manager.facebook

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/**
 * Outcome of evaluating a network request against the experimental Video Ad Shield.
 */
data class AdFilterDecision(
    val shouldBlock: Boolean,
    val reason: String = "",
    val mimeType: String = "text/plain"
)

/**
 * Experimental two-layer Video Ad Shield for Facebook Mobile WebView:
 *
 * Layer 1: Network request filtering for known third-party ad networks, Audience Network,
 * tracking beacons, and explicit Facebook instream/pre-roll/mid-roll video ad endpoints.
 * Conservative allowlists protect login, 2FA/checkpoint, feed pagination, Messenger, Marketplace,
 * and regular video/Reels media streams on fbcdn.net.
 *
 * Layer 2: Safe, toggleable JavaScript guard that handles client-side ad-break overlays,
 * visible "Skip Ad" buttons inside ad containers, and temporary ad-break fast-forward/mute
 * while preserving normal video playback.
 *
 * IMPORTANT: Server-side stitched ads (SSAI) embedded directly inside the video stream by Meta
 * cannot be 100% blocked by client-side filtering.
 */
object FacebookAdShield {

    private val blockedHosts = setOf(
        "an.facebook.com",
        "ads.facebook.com",
        "pixel.facebook.com",
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "imasdk.googleapis.com",
        "taboola.com",
        "outbrain.com",
        "criteo.com",
        "pubmatic.com",
        "rubiconproject.com",
        "moatads.com",
        "adnxs.com",
        "adsrvr.org",
        "scorecardresearch.com",
        "quantserve.com",
        "amazon-adsystem.com",
        "ads.yahoo.com",
        "unityads.unity3d.com",
        "applovin.com"
    )

    private val blockedPathMarkers = listOf(
        "/instream_ad",
        "/instream_video_ad",
        "/video_ad_break",
        "/video_ads/",
        "/ad_break",
        "/adbreak",
        "/midroll",
        "/mid_roll",
        "/preroll",
        "/pre_roll",
        "/ad_insertion",
        "/audience_network/",
        "/signals/iwl",
        "/signals/config",
        "/fbevents.js",
        "/tr/"
    )

    private val blockedQueryMarkers = listOf(
        "ad_break_type=",
        "instream_ad=",
        "instream_video_ad=",
        "is_ad_break=1",
        "is_ad_break=true",
        "ad_unit_id=",
        "ad_client=",
        "midroll_offset=",
        "preroll_ad="
    )

    private val protectedPathMarkers = listOf(
        "/login",
        "/checkpoint",
        "/two_step_verification",
        "/recover",
        "/security",
        "/oauth",
        "/dialog/oauth",
        "/logout",
        "/messages",
        "/marketplace"
    )

    /**
     * Pure JVM-testable request evaluation.
     */
    fun evaluateRequest(rawUrl: String?, adShieldEnabled: Boolean): AdFilterDecision {
        if (!adShieldEnabled || rawUrl.isNullOrBlank()) {
            return AdFilterDecision(shouldBlock = false)
        }

        val url = rawUrl.trim()
        val lower = url.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return AdFilterDecision(shouldBlock = false)
        }

        val afterScheme = lower.substringAfter("://")
        val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        val host = authority.substringBefore(':').trimEnd('.')
        val pathWithQuery = "/" + afterScheme.substringAfter('/', "")
        val path = pathWithQuery.substringBefore('?').substringBefore('#')
        val query = pathWithQuery.substringAfter('?', "").substringBefore('#')

        // Protect critical authentication, messaging, and marketplace routes.
        if (host.endsWith("facebook.com") || host.endsWith("meta.com") || host.endsWith("messenger.com")) {
            if (protectedPathMarkers.any { path.startsWith(it) }) {
                return AdFilterDecision(shouldBlock = false)
            }
        }

        // Check blocked hostnames (exact or subdomain).
        val matchedHost = blockedHosts.firstOrNull { blocked ->
            host == blocked || host.endsWith(".$blocked")
        }
        if (matchedHost != null) {
            return AdFilterDecision(
                shouldBlock = true,
                reason = "host:$matchedHost",
                mimeType = guessEmptyMimeType(path)
            )
        }

        // Never block standard video/image media segment hosts unless explicit ad query params exist.
        val isMediaCdn = (host.startsWith("video") && host.endsWith(".fbcdn.net")) ||
            (host.startsWith("scontent") && host.endsWith(".fbcdn.net"))

        if (isMediaCdn) {
            val adQuery = blockedQueryMarkers.firstOrNull { query.contains(it) }
            return if (adQuery != null) {
                AdFilterDecision(
                    shouldBlock = true,
                    reason = "cdn-ad-query:$adQuery",
                    mimeType = guessEmptyMimeType(path)
                )
            } else {
                AdFilterDecision(shouldBlock = false)
            }
        }

        // Check blocked path markers.
        val matchedPath = blockedPathMarkers.firstOrNull { path.contains(it) }
        if (matchedPath != null) {
            return AdFilterDecision(
                shouldBlock = true,
                reason = "path:$matchedPath",
                mimeType = guessEmptyMimeType(path)
            )
        }

        // Check blocked query markers.
        if (query.isNotEmpty()) {
            val matchedQuery = blockedQueryMarkers.firstOrNull { query.contains(it) }
            if (matchedQuery != null) {
                return AdFilterDecision(
                    shouldBlock = true,
                    reason = "query:$matchedQuery",
                    mimeType = guessEmptyMimeType(path)
                )
            }
        }

        return AdFilterDecision(shouldBlock = false)
    }

    /**
     * Builds a safe empty WebResourceResponse for blocked ad requests.
     */
    fun createEmptyResponse(decision: AdFilterDecision): WebResourceResponse {
        val body = when (decision.mimeType) {
            "application/javascript" -> "/* blocked by FENRIR Ad Shield */"
            "application/json" -> "{}"
            "text/css" -> ""
            else -> ""
        }
        return WebResourceResponse(
            decision.mimeType,
            "utf-8",
            200,
            "OK",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(body.toByteArray(Charsets.UTF_8))
        )
    }

    private fun guessEmptyMimeType(path: String): String = when {
        path.endsWith(".js") -> "application/javascript"
        path.endsWith(".json") -> "application/json"
        path.endsWith(".css") -> "text/css"
        else -> "text/plain"
    }

    /**
     * Toggle script executed live inside WebView when the user flips the Ad Shield ON/OFF button.
     */
    fun buildToggleScript(enabled: Boolean): String = """
        (function() {
            window.__fenrirAdShieldEnabled = ${if (enabled) "true" else "false"};
            if (!window.__fenrirAdShieldEnabled) {
                try {
                    document.querySelectorAll('[data-fenrir-shield-hidden="1"]').forEach(function(el) {
                        el.style.removeProperty('display');
                        el.removeAttribute('data-fenrir-shield-hidden');
                    });
                    document.querySelectorAll('video[data-fenrir-ad-muted="1"]').forEach(function(v) {
                        var prevMuted = v.getAttribute('data-fenrir-prev-muted') === '1';
                        var prevRate = parseFloat(v.getAttribute('data-fenrir-prev-rate') || '1') || 1.0;
                        v.muted = prevMuted;
                        v.playbackRate = prevRate;
                        v.removeAttribute('data-fenrir-ad-muted');
                        v.removeAttribute('data-fenrir-prev-muted');
                        v.removeAttribute('data-fenrir-prev-rate');
                    });
                } catch (_) {}
            } else if (typeof window.__fenrirAdShieldScan === 'function') {
                try { window.__fenrirAdShieldScan(); } catch (_) {}
            }
        })();
    """.trimIndent()

    /**
     * Idempotent JavaScript shield injected into Facebook mobile pages.
     * Uses conservative heuristics so regular videos, Reels, feed scrolling, and login stay healthy.
     */
    fun buildShieldScript(enabled: Boolean): String = """
        (function() {
            window.__fenrirAdShieldEnabled = ${if (enabled) "true" else "false"};
            if (window.__fenrirAdShieldInstalled) {
                if (typeof window.__fenrirAdShieldScan === 'function') {
                    try { window.__fenrirAdShieldScan(); } catch (_) {}
                }
                return;
            }
            window.__fenrirAdShieldInstalled = true;

            var AD_URL_RE = /(doubleclick\.net|googlesyndication\.com|googleadservices\.com|imasdk\.googleapis\.com|an\.facebook\.com|pixel\.facebook\.com|\/instream_ad|\/instream_video_ad|\/video_ad_break|\/ad_break|\/adbreak|\/midroll|\/mid_roll|\/preroll|\/pre_roll|\/ad_insertion|ad_break_type=|instream_ad=|is_ad_break=(1|true))/i;
            var AD_TEXT_RE = /\b(ad starting in|your video will resume after|video ad|ad break|sponsored ad|advertisement)\b/i;
            var SKIP_BTN_RE = /^\s*(skip ad|skip video|skip)\s*$/i;

            function notify(kind) {
                try {
                    if (window.FenrirShieldBridge && typeof window.FenrirShieldBridge.onBlocked === 'function') {
                        window.FenrirShieldBridge.onBlocked(kind);
                    }
                } catch (_) {}
            }

            function isAdUrl(url) {
                if (!url || typeof url !== 'string') return false;
                if (/\/(login|checkpoint|two_step_verification|oauth|messages|marketplace)/i.test(url)) return false;
                return AD_URL_RE.test(url);
            }

            // 1. Conservative fetch() interceptor for ad-break metadata
            if (typeof window.fetch === 'function') {
                var origFetch = window.fetch;
                window.fetch = function(input, init) {
                    try {
                        if (window.__fenrirAdShieldEnabled) {
                            var url = (typeof input === 'string') ? input : (input && input.url ? input.url : '');
                            if (isAdUrl(url)) {
                                notify('request');
                                return Promise.resolve(new Response('{}', {
                                    status: 200,
                                    headers: { 'Content-Type': 'application/json' }
                                }));
                            }
                        }
                    } catch (_) {}
                    return origFetch.apply(this, arguments);
                };
            }

            // 2. Conservative XMLHttpRequest interceptor for ad-break metadata
            if (typeof window.XMLHttpRequest === 'function') {
                var origOpen = XMLHttpRequest.prototype.open;
                var origSend = XMLHttpRequest.prototype.send;
                XMLHttpRequest.prototype.open = function(method, url) {
                    this.__fenrirReqUrl = (typeof url === 'string') ? url : '';
                    return origOpen.apply(this, arguments);
                };
                XMLHttpRequest.prototype.send = function() {
                    try {
                        if (window.__fenrirAdShieldEnabled && isAdUrl(this.__fenrirReqUrl)) {
                            notify('request');
                            try { this.abort(); } catch (_) {}
                            return;
                        }
                    } catch (_) {}
                    return origSend.apply(this, arguments);
                };
            }

            // 3. Detect & handle explicit ad overlays / skip buttons without breaking normal videos
            function scanVideoAndOverlays() {
                if (!window.__fenrirAdShieldEnabled) return;
                try {
                    // Auto-click explicit Skip Ad buttons inside ad-labeled containers
                    var buttons = document.querySelectorAll('button, [role="button"]');
                    for (var i = 0; i < buttons.length; i++) {
                        var btn = buttons[i];
                        var txt = (btn.innerText || btn.getAttribute('aria-label') || '').trim();
                        if (!SKIP_BTN_RE.test(txt)) continue;
                        var parent = btn.closest('[aria-label*="ad" i], [data-ad-preview], [data-testid*="ad" i], [class*="ad-break" i], [class*="adbreak" i]');
                        if (parent || txt.toLowerCase().indexOf('skip ad') === 0) {
                            try {
                                btn.click();
                                notify('overlay');
                            } catch (_) {}
                        }
                    }

                    // Check videos explicitly flagged inside ad-break containers
                    var videos = document.querySelectorAll('video');
                    for (var vIdx = 0; vIdx < videos.length; vIdx++) {
                        var video = videos[vIdx];
                        var adContainer = video.closest('[data-ad-preview], [data-testid*="instream_ad" i], [aria-label*="Advertisement" i], [aria-label*="Sponsored video" i]');
                        var isAdNow = !!adContainer;

                        if (!isAdNow && video.parentElement) {
                            var overlayText = (video.parentElement.innerText || '').slice(0, 220);
                            if (AD_TEXT_RE.test(overlayText) && overlayText.length < 180) {
                                isAdNow = true;
                            }
                        }

                        if (isAdNow && !video.ended) {
                            if (video.getAttribute('data-fenrir-ad-muted') !== '1') {
                                video.setAttribute('data-fenrir-ad-muted', '1');
                                video.setAttribute('data-fenrir-prev-muted', video.muted ? '1' : '0');
                                video.setAttribute('data-fenrir-prev-rate', String(video.playbackRate || 1.0));
                                notify('overlay');
                            }
                            video.muted = true;
                            if (isFinite(video.duration) && video.duration > 0 && video.duration < 95 && video.currentTime < video.duration - 0.5) {
                                video.playbackRate = 8.0;
                                try { video.currentTime = Math.max(0, video.duration - 0.3); } catch (_) {}
                            }
                        } else if (video.getAttribute('data-fenrir-ad-muted') === '1') {
                            var prevMuted = video.getAttribute('data-fenrir-prev-muted') === '1';
                            var prevRate = parseFloat(video.getAttribute('data-fenrir-prev-rate') || '1') || 1.0;
                            video.muted = prevMuted;
                            video.playbackRate = prevRate;
                            video.removeAttribute('data-fenrir-ad-muted');
                            video.removeAttribute('data-fenrir-prev-muted');
                            video.removeAttribute('data-fenrir-prev-rate');
                        }
                    }

                    // Soft-hide explicit video ad-break banner overlays (not regular feed posts)
                    var overlays = document.querySelectorAll('[data-testid*="ad_break" i], [data-testid*="instream_ad" i], [aria-label="Advertisement"]');
                    for (var o = 0; o < overlays.length; o++) {
                        var el = overlays[o];
                        if (el.getAttribute('data-fenrir-shield-hidden') !== '1') {
                            el.style.setProperty('display', 'none', 'important');
                            el.setAttribute('data-fenrir-shield-hidden', '1');
                            notify('overlay');
                        }
                    }
                } catch (_) {}
            }

            window.__fenrirAdShieldScan = scanVideoAndOverlays;

            var scheduled = false;
            function scheduleScan() {
                if (scheduled || !window.__fenrirAdShieldEnabled) return;
                scheduled = true;
                setTimeout(function() {
                    scheduled = false;
                    scanVideoAndOverlays();
                }, 250);
            }

            if (document.documentElement) {
                var observer = new MutationObserver(scheduleScan);
                observer.observe(document.documentElement, { childList: true, subtree: true });
            } else {
                document.addEventListener('DOMContentLoaded', function() {
                    var observer = new MutationObserver(scheduleScan);
                    observer.observe(document.documentElement, { childList: true, subtree: true });
                }, { once: true });
            }

            setInterval(scanVideoAndOverlays, 1200);
            scanVideoAndOverlays();
        })();
    """.trimIndent()
}
