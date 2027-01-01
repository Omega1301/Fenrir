package com.fenrir.manager

import com.fenrir.manager.facebook.FacebookAdShield
import com.fenrir.manager.facebook.FacebookSection
import com.fenrir.manager.facebook.FacebookUrlPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FacebookModuleTest {

    @Test
    fun userAgentNormalization_stripsWebViewMarker() {
        val raw = "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/UQ1A; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/130.0.0.0 Mobile Safari/537.36"
        val normalized = FacebookUrlPolicy.normalizeUserAgent(raw)
        assertFalse(normalized.contains("; wv"))
        assertFalse(normalized.contains("Version/4.0"))
        assertTrue(normalized.contains("Chrome/130.0.0.0"))
        assertTrue(normalized.contains("Mobile Safari/537.36"))
    }

    @Test
    fun classifySection_mapsAllFacebookDestinations() {
        assertEquals(FacebookSection.FEED, FacebookUrlPolicy.classifySection("https://m.facebook.com/"))
        assertEquals(FacebookSection.FEED, FacebookUrlPolicy.classifySection("https://m.facebook.com/home.php"))
        assertEquals(FacebookSection.REELS, FacebookUrlPolicy.classifySection("https://m.facebook.com/reel/123456789/"))
        assertEquals(FacebookSection.REELS, FacebookUrlPolicy.classifySection("https://m.facebook.com/reels/"))
        assertEquals(FacebookSection.VIDEOS, FacebookUrlPolicy.classifySection("https://m.facebook.com/watch/?v=9988"))
        assertEquals(FacebookSection.VIDEOS, FacebookUrlPolicy.classifySection("https://fb.watch/abc123/"))
        assertEquals(FacebookSection.MESSENGER, FacebookUrlPolicy.classifySection("https://m.facebook.com/messages/t/10001"))
        assertEquals(FacebookSection.MESSENGER, FacebookUrlPolicy.classifySection("https://www.messenger.com/t/42"))
        assertEquals(FacebookSection.MARKETPLACE, FacebookUrlPolicy.classifySection("https://m.facebook.com/marketplace/item/55"))
    }

    @Test
    fun resolveInAppUrl_keepsAllAppAndIntentRedirectsInsideWebView() {
        assertEquals(
            "https://m.facebook.com/watch/",
            FacebookUrlPolicy.resolveInAppUrl("fb://watch")
        )
        assertEquals(
            "https://m.facebook.com/reel/",
            FacebookUrlPolicy.resolveInAppUrl("fb://reels")
        )
        assertEquals(
            "https://m.facebook.com/messages/t/12345",
            FacebookUrlPolicy.resolveInAppUrl("fb-messenger://thread/12345")
        )
        assertEquals(
            "https://m.facebook.com/marketplace/",
            FacebookUrlPolicy.resolveInAppUrl("fb://marketplace")
        )
        assertEquals(
            "https://m.facebook.com/watch/?v=123",
            FacebookUrlPolicy.resolveInAppUrl(
                "intent://watch/?v=123#Intent;scheme=fb;package=com.facebook.katana;S.browser_fallback_url=https%3A%2F%2Fm.facebook.com%2Fwatch%2F%3Fv%3D123;end"
            )
        )
        assertEquals(
            "https://m.facebook.com/login/",
            FacebookUrlPolicy.resolveInAppUrl("http://m.facebook.com/login/")
        )
        assertNull(FacebookUrlPolicy.resolveInAppUrl("market://details?id=com.facebook.katana"))
        assertNull(FacebookUrlPolicy.resolveInAppUrl("tel:+1234567890"))
    }

    @Test
    fun isFacebookOrMetaHost_recognizesCoreDomainsAndRejectsImpostors() {
        assertTrue(FacebookUrlPolicy.isFacebookOrMetaHost("m.facebook.com"))
        assertTrue(FacebookUrlPolicy.isFacebookOrMetaHost("video.fdel1-2.fna.fbcdn.net"))
        assertTrue(FacebookUrlPolicy.isFacebookOrMetaHost("accounts.meta.com"))
        assertTrue(FacebookUrlPolicy.isFacebookOrMetaHost("m.messenger.com"))
        assertFalse(FacebookUrlPolicy.isFacebookOrMetaHost("evilfacebook.com"))
        assertFalse(FacebookUrlPolicy.isFacebookOrMetaHost("example.com"))
    }

    @Test
    fun adShield_blocksKnownAdHostsAndVideoAdEndpointsWhenEnabled() {
        assertTrue(FacebookAdShield.evaluateRequest("https://an.facebook.com/v2/ad", true).shouldBlock)
        assertTrue(FacebookAdShield.evaluateRequest("https://pixel.facebook.com/track", true).shouldBlock)
        assertTrue(FacebookAdShield.evaluateRequest("https://googleads.g.doubleclick.net/pagead/ads", true).shouldBlock)
        assertTrue(FacebookAdShield.evaluateRequest("https://imasdk.googleapis.com/js/sdkloader/ima3.js", true).shouldBlock)
        assertTrue(FacebookAdShield.evaluateRequest("https://m.facebook.com/api/instream_ad/fetch", true).shouldBlock)
        assertTrue(FacebookAdShield.evaluateRequest("https://m.facebook.com/video/ad_break?id=7", true).shouldBlock)
        assertTrue(FacebookAdShield.evaluateRequest("https://m.facebook.com/tr/?ev=PageView", true).shouldBlock)
        assertTrue(FacebookAdShield.evaluateRequest("https://m.facebook.com/graphql?ad_break_type=midroll", true).shouldBlock)
    }

    @Test
    fun adShield_returnsAllowForAllRequestsWhenDisabled() {
        assertFalse(FacebookAdShield.evaluateRequest("https://an.facebook.com/v2/ad", false).shouldBlock)
        assertFalse(FacebookAdShield.evaluateRequest("https://doubleclick.net/ads.js", false).shouldBlock)
        assertFalse(FacebookAdShield.evaluateRequest("https://m.facebook.com/api/instream_ad/fetch", false).shouldBlock)
    }

    @Test
    fun adShield_preservesLoginReelsVideosMessengerMarketplaceAndMediaCdn() {
        assertFalse(FacebookAdShield.evaluateRequest("https://m.facebook.com/login/?next=/", true).shouldBlock)
        assertFalse(FacebookAdShield.evaluateRequest("https://m.facebook.com/checkpoint/12345", true).shouldBlock)
        assertFalse(FacebookAdShield.evaluateRequest("https://m.facebook.com/two_step_verification/code", true).shouldBlock)
        assertFalse(FacebookAdShield.evaluateRequest("https://m.facebook.com/messages/t/1001", true).shouldBlock)
        assertFalse(FacebookAdShield.evaluateRequest("https://m.facebook.com/marketplace/item/2002", true).shouldBlock)
        assertFalse(FacebookAdShield.evaluateRequest("https://m.facebook.com/reel/3003", true).shouldBlock)
        assertFalse(FacebookAdShield.evaluateRequest("https://video.fdel1-1.fna.fbcdn.net/v/t42.1790-2/1234.mp4", true).shouldBlock)
        assertFalse(FacebookAdShield.evaluateRequest("https://scontent.fdel1-1.fna.fbcdn.net/v/t39.30808-6/img.jpg", true).shouldBlock)
        assertFalse(FacebookAdShield.evaluateRequest("https://m.facebook.com/api/graphql/", true).shouldBlock)
    }

    @Test
    fun adShield_generatesToggleAndShieldScripts() {
        val onScript = FacebookAdShield.buildShieldScript(true)
        val offToggle = FacebookAdShield.buildToggleScript(false)
        assertTrue(onScript.contains("__fenrirAdShieldEnabled = true"))
        assertTrue(onScript.contains("FenrirShieldBridge"))
        assertTrue(onScript.contains("data-fenrir-prev-muted"))
        assertTrue(offToggle.contains("__fenrirAdShieldEnabled = false"))
        assertNotNull(FacebookAdShield.evaluateRequest("https://an.facebook.com/script.js", true).mimeType)
    }
}
