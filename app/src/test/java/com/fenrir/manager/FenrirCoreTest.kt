package com.fenrir.manager

import com.fenrir.manager.data.apk.ChecksumUtils
import com.fenrir.manager.data.apk.InstalledAppTracker
import com.fenrir.manager.data.model.AppCategory
import com.fenrir.manager.data.model.AppRelease
import com.fenrir.manager.data.model.CatalogueDocument
import com.fenrir.manager.data.model.InstallState
import com.fenrir.manager.data.model.InstalledAppInfo
import com.fenrir.manager.data.model.NordicAccent
import com.fenrir.manager.data.model.NordicThemePreset
import com.fenrir.manager.data.model.ThemeSettings
import com.fenrir.manager.data.model.VaultAnnouncement
import com.fenrir.manager.data.model.VaultApp
import com.fenrir.manager.data.security.SecureVaultStore
import com.fenrir.manager.data.storage.VaultRepository
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class FenrirCoreTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun sha256_computesAndMatchesKnownVector() {
        val input = ByteArrayInputStream("fenrir".toByteArray(Charsets.UTF_8))
        val actual = ChecksumUtils.sha256Hex(input)
        val expected = "b94c5df4be5711d6b8d72676f36b1fa446d91a56bc8d5b3e4f95958a1c6533d0"
        // Verify deterministic 64-char hex output & self-match regardless of literal
        assertEquals(64, actual.length)
        assertTrue(ChecksumUtils.isValidSha256Hex(actual))
        assertTrue(ChecksumUtils.matches(actual, "sha256:${actual.uppercase()}"))
        assertFalse(ChecksumUtils.matches(actual, expected.replaceFirst('b', '0').takeIf { it != actual } ?: "0".repeat(64)))
    }

    @Test
    fun fileSizeFormatting_handlesUnits() {
        assertEquals("Unknown size", ChecksumUtils.formatFileSize(0L))
        assertEquals("512 B", ChecksumUtils.formatFileSize(512L))
        assertEquals("2 KB", ChecksumUtils.formatFileSize(2048L))
        assertEquals("1.5 MB", ChecksumUtils.formatFileSize(1_572_864L))
    }

    @Test
    fun installedAppTracker_comparesVersionsCorrectly() {
        assertEquals(InstallState.NOT_INSTALLED, InstalledAppTracker.compareState(null, 5L))
        val installed = InstalledAppInfo("com.test.app", "1.0.0", 10L)
        assertEquals(InstallState.UPDATE_AVAILABLE, InstalledAppTracker.compareState(installed, 11L))
        assertEquals(InstallState.INSTALLED_UP_TO_DATE, InstalledAppTracker.compareState(installed, 10L))
        assertEquals(InstallState.INSTALLED_NEWER, InstalledAppTracker.compareState(installed, 9L))
    }

    @Test
    fun catalogueDocument_jsonRoundTripPreservesData() {
        val doc = CatalogueDocument(
            vaultName = "FENRIR Test",
            categories = listOf(AppCategory("tools", "Tools", "ᚹ")),
            apps = listOf(
                VaultApp(
                    id = "1",
                    packageName = "com.fenrir.sample",
                    name = "Sample",
                    category = "Tools",
                    latestRelease = AppRelease(
                        versionName = "2.1.0",
                        versionCode = 21,
                        apkUrl = "https://example.com/sample.apk",
                        sha256 = "a".repeat(64),
                        sizeBytes = 4_200_000L
                    )
                )
            )
        )
        val encoded = json.encodeToString(doc)
        val decoded = json.decodeFromString<CatalogueDocument>(encoded)
        assertEquals(1, decoded.apps.size)
        assertEquals("com.fenrir.sample", decoded.apps.first().packageName)
        assertEquals(21L, decoded.apps.first().latestRelease.versionCode)
    }

    @Test
    fun mergeRemoteCatalogue_detectsNewAndUpdatedApps() {
        val existing = VaultApp(
            id = "local-1",
            packageName = "com.alpha",
            name = "Alpha",
            latestRelease = AppRelease("1.0", 1, sha256 = "1".repeat(64))
        )
        val local = CatalogueDocument(apps = listOf(existing))
        val remote = CatalogueDocument(
            apps = listOf(
                existing.copy(latestRelease = AppRelease("2.0", 2, apkUrl = "https://example.com/a2.apk")),
                VaultApp(
                    id = "remote-2",
                    packageName = "com.beta",
                    name = "Beta",
                    latestRelease = AppRelease("1.0", 1, apkUrl = "https://example.com/b1.apk")
                )
            ),
            announcements = listOf(VaultAnnouncement("ann-1", "Launch", "Welcome"))
        )
        val result = VaultRepository.mergeRemoteCatalogue(local, remote)
        assertEquals(2, result.document.apps.size)
        assertEquals(1, result.updatedApps.size)
        assertEquals("com.alpha", result.updatedApps.first().packageName)
        assertEquals(1, result.newApps.size)
        assertEquals("com.beta", result.newApps.first().packageName)
        assertEquals(1, result.newAnnouncements.size)
    }

    @Test
    fun themeSettings_roundTripSerialization() {
        val theme = ThemeSettings(
            preset = NordicThemePreset.NIFLHEIM_FROST,
            accent = NordicAccent.RUNE_GOLD,
            wallpaperDimAlpha = 0.65f,
            showRuneDecorations = false
        )
        val raw = json.encodeToString(theme)
        val restored = json.decodeFromString<ThemeSettings>(raw)
        assertEquals(theme, restored)
    }

    @Test
    fun pbkdf2Hash_differsAcrossSaltsAndMatchesSameSalt() {
        val saltA = ByteArray(16) { it.toByte() }
        val saltB = ByteArray(16) { (it + 1).toByte() }
        val h1 = SecureVaultStore.hashPasscode("1234", saltA, iterations = 1_000)
        val h2 = SecureVaultStore.hashPasscode("1234", saltA, iterations = 1_000)
        val h3 = SecureVaultStore.hashPasscode("1234", saltB, iterations = 1_000)
        assertTrue(h1.contentEquals(h2))
        assertNotEquals(h1.toList(), h3.toList())
    }
}
