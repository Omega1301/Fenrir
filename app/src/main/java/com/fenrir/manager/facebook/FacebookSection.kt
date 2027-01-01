package com.fenrir.manager.facebook

/**
 * Primary Facebook mobile destinations supported inside the isolated FENRIR WebView module.
 */
enum class FacebookSection(
    val label: String,
    val rune: String,
    val url: String
) {
    FEED("Feed", "ᚠ", "https://m.facebook.com/"),
    REELS("Reels", "ᚱ", "https://m.facebook.com/reel/"),
    VIDEOS("Videos", "ᚹ", "https://m.facebook.com/watch/"),
    MESSENGER("Messenger", "ᛗ", "https://m.facebook.com/messages/"),
    MARKETPLACE("Market", "ᛟ", "https://m.facebook.com/marketplace/")
}

/**
 * URL classification and strict in-app navigation rules so Facebook stays inside FENRIR WebView
 * and never redirects out to Chrome, external browsers, or native Facebook apps.
 */
object FacebookUrlPolicy {

    const val HOME_URL = "https://m.facebook.com/"

    /**
     * Normalized mobile Chromium user-agent without the "; wv" token so Facebook serves the
     * full mobile web experience (Reels, Videos, Marketplace, Messenger, login) smoothly.
     */
    fun normalizeUserAgent(defaultUserAgent: String): String {
        if (defaultUserAgent.isBlank()) return defaultUserAgent
        return defaultUserAgent
            .replace("; wv", "")
            .replace("Version/4.0 ", "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
    }

    /**
     * Determines which tab/section is currently active based on the loaded URL.
     */
    fun classifySection(url: String?): FacebookSection = classifySectionPure(url)

    /**
     * Returns true when a URL belongs to Facebook / Meta login, content, or CDN infrastructure.
     */
    fun isFacebookOrMetaHost(host: String?): Boolean {
        val h = host.orEmpty().lowercase().trimEnd('.')
        if (h.isEmpty()) return false
        return h == "facebook.com" || h.endsWith(".facebook.com") ||
            h == "fb.com" || h.endsWith(".fb.com") ||
            h == "fb.watch" || h.endsWith(".fb.watch") ||
            h == "fb.me" || h.endsWith(".fb.me") ||
            h == "messenger.com" || h.endsWith(".messenger.com") ||
            h == "fbcdn.net" || h.endsWith(".fbcdn.net") ||
            h == "fbsbx.com" || h.endsWith(".fbsbx.com") ||
            h == "meta.com" || h.endsWith(".meta.com") ||
            h == "facebook.net" || h.endsWith(".facebook.net")
    }

    /**
     * Converts Android app-redirect schemes (`intent://`, `fb://`, `fb-messenger://`) into
     * in-WebView HTTPS URLs so navigation never escapes FENRIR to external apps or Chrome.
     *
     * Returns:
     * - a target `https://` URL string if the navigation should be loaded inside WebView
     * - `null` if the URL should simply be blocked/ignored (keeping user inside FENRIR)
     */
    fun resolveInAppUrl(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        val trimmed = rawUrl.trim()
        val lower = trimmed.lowercase()

        if (lower.startsWith("https://") || lower.startsWith("http://")) {
            return convertDesktopOrMbasicIfNeeded(trimmed)
        }
        if (lower == "about:blank" || lower.startsWith("blob:") || lower.startsWith("data:")) {
            return trimmed
        }

        // Handle Facebook / Messenger custom schemes internally
        if (lower.startsWith("fb-messenger://")) {
            val rest = trimmed.substringAfter("://").trimStart('/')
            return if (rest.startsWith("thread/")) {
                "https://m.facebook.com/messages/t/${rest.removePrefix("thread/")}"
            } else {
                FacebookSection.MESSENGER.url
            }
        }
        if (lower.startsWith("fb://")) {
            return mapFbSchemeToWeb(trimmed)
        }
        if (lower.startsWith("intent://")) {
            return extractFallbackFromIntentUrl(trimmed) ?: HOME_URL
        }

        // Block other external schemes (market://, mailto:, tel:, etc.) from bouncing out
        return null
    }

    /**
     * Converts `http://` Facebook URLs to `https://` to respect networkSecurityConfig.
     */
    private fun convertDesktopOrMbasicIfNeeded(url: String): String {
        val lower = url.lowercase()
        if (!lower.startsWith("http://")) return url
        val host = parseHostSimple(url)
        return if (isFacebookOrMetaHost(host)) {
            "https://" + url.substring(7)
        } else {
            url
        }
    }

    private fun mapFbSchemeToWeb(rawUrl: String): String {
        val lower = rawUrl.lowercase()
        return when {
            lower.contains("watch") || lower.contains("video") -> FacebookSection.VIDEOS.url
            lower.contains("reel") -> FacebookSection.REELS.url
            lower.contains("marketplace") -> FacebookSection.MARKETPLACE.url
            lower.contains("messaging") || lower.contains("messages") || lower.contains("thread") ->
                FacebookSection.MESSENGER.url
            lower.contains("profile") -> "https://m.facebook.com/me"
            lower.contains("notifications") -> "https://m.facebook.com/notifications/"
            lower.contains("facewebmodal") -> {
                val decoded = extractQueryParam(rawUrl, "href")
                if (decoded != null) {
                    if (decoded.startsWith("http")) decoded else "https://m.facebook.com/${decoded.trimStart('/')}"
                } else {
                    HOME_URL
                }
            }
            else -> HOME_URL
        }
    }

    /**
     * Extracts `S.browser_fallback_url=...` or reconstructs an `https://` URL from an Android
     * `intent://` URI without ever launching an external Activity.
     */
    internal fun extractFallbackFromIntentUrl(intentUrl: String): String? {
        val marker = "S.browser_fallback_url="
        val idx = intentUrl.indexOf(marker)
        if (idx >= 0) {
            val encoded = intentUrl.substring(idx + marker.length).substringBefore(';')
            val decoded = runCatching { java.net.URLDecoder.decode(encoded, "UTF-8") }.getOrNull()
            if (!decoded.isNullOrBlank() && (decoded.startsWith("https://") || decoded.startsWith("http://"))) {
                return convertDesktopOrMbasicIfNeeded(decoded)
            }
        }
        val body = intentUrl.removePrefix("intent://").substringBefore("#Intent;")
        if (body.isNotBlank()) {
            val candidate = "https://$body"
            val host = parseHostSimple(candidate)
            if (isFacebookOrMetaHost(host)) {
                return candidate
            }
        }
        return null
    }

    private fun parseHostSimple(url: String): String? {
        val afterScheme = url.substringAfter("://", "")
        if (afterScheme.isEmpty()) return null
        return afterScheme.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
    }

    private fun extractQueryParam(url: String, key: String): String? {
        val query = url.substringAfter('?', "")
        if (query.isEmpty()) return null
        for (pair in query.split('&')) {
            val k = pair.substringBefore('=')
            if (k == key) {
                val v = pair.substringAfter('=', "")
                return runCatching { java.net.URLDecoder.decode(v, "UTF-8") }.getOrNull()
            }
        }
        return null
    }

    /**
     * Pure JVM-safe variant of [classifySection] so unit tests do not depend on android.net.Uri.
     */
    internal fun classifySectionPure(url: String?): FacebookSection {
        if (url.isNullOrBlank()) return FacebookSection.FEED
        val afterScheme = url.trim().substringAfter("://", url.trim())
        val host = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':').lowercase()
        val path = ("/" + afterScheme.substringAfter('/', "")).substringBefore('?').substringBefore('#').lowercase()
        return when {
            host.contains("messenger.com") ||
                path.startsWith("/messages") ||
                path.startsWith("/messenger") ||
                path.startsWith("/t/") -> FacebookSection.MESSENGER
            path.startsWith("/reel") || path.startsWith("/reels") -> FacebookSection.REELS
            path.startsWith("/watch") || path.startsWith("/videos") || path.startsWith("/video") || host == "fb.watch" ->
                FacebookSection.VIDEOS
            path.startsWith("/marketplace") -> FacebookSection.MARKETPLACE
            else -> FacebookSection.FEED
        }
    }
}
