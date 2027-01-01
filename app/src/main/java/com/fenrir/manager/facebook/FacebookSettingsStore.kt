package com.fenrir.manager.facebook

import android.content.Context
import android.content.SharedPreferences

/**
 * Isolated SharedPreferences store dedicated strictly to the Facebook WebView module.
 * Does not touch FENRIR's VaultRepository or existing app settings.
 */
class FacebookSettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isAdShieldEnabled(): Boolean =
        prefs.getBoolean(KEY_AD_SHIELD_ENABLED, true)

    fun setAdShieldEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AD_SHIELD_ENABLED, enabled).apply()
    }

    fun getLastVisitedUrl(): String =
        prefs.getString(KEY_LAST_URL, FacebookUrlPolicy.HOME_URL)
            ?.takeIf { it.startsWith("https://") }
            ?: FacebookUrlPolicy.HOME_URL

    fun setLastVisitedUrl(url: String) {
        if (url.startsWith("https://") && FacebookUrlPolicy.isFacebookOrMetaHost(extractHost(url))) {
            prefs.edit().putString(KEY_LAST_URL, url).apply()
        }
    }

    fun getBlockedRequestsTotal(): Long =
        prefs.getLong(KEY_BLOCKED_REQUESTS, 0L)

    fun incrementBlockedRequests(delta: Long = 1L): Long {
        val next = (getBlockedRequestsTotal() + delta).coerceAtLeast(0L)
        prefs.edit().putLong(KEY_BLOCKED_REQUESTS, next).apply()
        return next
    }

    fun getBlockedOverlaysTotal(): Long =
        prefs.getLong(KEY_BLOCKED_OVERLAYS, 0L)

    fun incrementBlockedOverlays(delta: Long = 1L): Long {
        val next = (getBlockedOverlaysTotal() + delta).coerceAtLeast(0L)
        prefs.edit().putLong(KEY_BLOCKED_OVERLAYS, next).apply()
        return next
    }

    fun resetCounters() {
        prefs.edit()
            .putLong(KEY_BLOCKED_REQUESTS, 0L)
            .putLong(KEY_BLOCKED_OVERLAYS, 0L)
            .apply()
    }

    fun resetLastUrl() {
        prefs.edit().remove(KEY_LAST_URL).apply()
    }

    private fun extractHost(url: String): String =
        url.substringAfter("://", "")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringBefore(':')

    companion object {
        private const val PREFS_NAME = "fenrir_facebook_module"
        private const val KEY_AD_SHIELD_ENABLED = "ad_shield_enabled"
        private const val KEY_LAST_URL = "last_visited_url"
        private const val KEY_BLOCKED_REQUESTS = "blocked_requests_total"
        private const val KEY_BLOCKED_OVERLAYS = "blocked_overlays_total"
    }
}
