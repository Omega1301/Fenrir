package com.fenrir.manager.data.model

import kotlinx.serialization.Serializable

@Serializable
data class AppRelease(
    val versionName: String,
    val versionCode: Long,
    val apkUrl: String = "",
    val apiAssetUrl: String = "",
    val localApkPath: String = "",
    val sha256: String = "",
    val signingCertSha256: String = "",
    val sizeBytes: Long = 0L,
    val minAndroidSdk: Int = 23,
    val changelog: String = "",
    val releasedAtEpochMs: Long = System.currentTimeMillis()
)

@Serializable
data class VaultApp(
    val id: String,
    val packageName: String,
    val name: String,
    val developer: String = "Omega1301",
    val category: String = "Utilities",
    val shortDescription: String = "",
    val description: String = "",
    val iconUrl: String = "",
    val localIconPath: String = "",
    val screenshotUrls: List<String> = emptyList(),
    val localScreenshotPaths: List<String> = emptyList(),
    val latestRelease: AppRelease,
    val releaseHistory: List<AppRelease> = emptyList(),
    val featured: Boolean = false,
    val published: Boolean = true,
    val addedAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
    val tags: List<String> = emptyList(),
    val sourceType: AppSource = AppSource.LOCAL
)

@Serializable
enum class AppSource {
    LOCAL,
    REMOTE
}

@Serializable
data class AppCategory(
    val id: String,
    val name: String,
    val rune: String = "ᚲ"
)

@Serializable
data class VaultAnnouncement(
    val id: String,
    val title: String,
    val message: String,
    val packageName: String = "",
    val type: NotificationType = NotificationType.ANNOUNCEMENT,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Serializable
data class CatalogueDocument(
    val schemaVersion: Int = 1,
    val vaultName: String = "FENRIR Manager",
    val generatedAtEpochMs: Long = System.currentTimeMillis(),
    val categories: List<AppCategory> = defaultCategories(),
    val apps: List<VaultApp> = emptyList(),
    val announcements: List<VaultAnnouncement> = emptyList()
)

@Serializable
enum class NotificationType {
    NEW_APP,
    UPDATE_AVAILABLE,
    RELEASE,
    ANNOUNCEMENT,
    DOWNLOAD_STATUS
}

@Serializable
data class NotificationItem(
    val id: String,
    val title: String,
    val body: String,
    val type: NotificationType,
    val packageName: String = "",
    val timestampEpochMs: Long = System.currentTimeMillis(),
    val read: Boolean = false
)

@Serializable
data class InstalledAppInfo(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val lastUpdateTimeMs: Long = 0L,
    val signingCertSha256: String = ""
)

enum class InstallState {
    NOT_INSTALLED,
    INSTALLED_UP_TO_DATE,
    UPDATE_AVAILABLE,
    INSTALLED_NEWER
}

enum class DownloadPhase {
    IDLE,
    DOWNLOADING,
    VERIFYING,
    READY_TO_INSTALL,
    FAILED,
    CANCELLED
}

enum class InstallPhase {
    IDLE,
    VERIFYING,
    INSTALLING,
    WAITING_USER_CONFIRMATION,
    SUCCEEDED,
    FAILED,
    CANCELLED
}

data class DownloadTaskState(
    val appId: String,
    val packageName: String,
    val versionCode: Long,
    val phase: DownloadPhase = DownloadPhase.IDLE,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = -1L,
    val speedBytesPerSec: Long = 0L,
    val localFilePath: String = "",
    val verifiedSha256: String = "",
    val checksumMatched: Boolean? = null,
    val resumedFromBytes: Long = 0L,
    val errorMessage: String = ""
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class InstallTaskState(
    val appId: String = "",
    val packageName: String,
    val versionCode: Long = 0L,
    val phase: InstallPhase = InstallPhase.IDLE,
    val statusMessage: String = "",
    val errorDetail: String = "",
    val apkFilePath: String = "",
    val verifiedCertSha256: String = "",
    val isRetryable: Boolean = false,
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

@Serializable
enum class BackendMode {
    LOCAL_ONLY,
    CATALOGUE_JSON,
    GITHUB_RELEASES,
    CUSTOM_API
}

@Serializable
data class BackendConfig(
    val mode: BackendMode = BackendMode.LOCAL_ONLY,
    val catalogueUrl: String = "",
    val githubRepo: String = "",
    val apiBaseUrl: String = "",
    val requireHttps: Boolean = true,
    val lastSyncEpochMs: Long = 0L,
    val lastSyncError: String = "",
    val hasAuthToken: Boolean = false
)

enum class SyncStatus {
    LOCAL_ONLY,
    SYNCING,
    CONNECTED,
    ERROR
}

enum class StoreSortOption(val label: String) {
    RECENTLY_UPDATED("Recently Updated"),
    RECENTLY_ADDED("Recently Added"),
    NAME_ASC("Name A–Z"),
    SIZE_DESC("Size")
}

fun defaultCategories(): List<AppCategory> = listOf(
    AppCategory(id = "utilities", name = "Utilities", rune = "ᚠ"),
    AppCategory(id = "media", name = "Media", rune = "ᛉ"),
    AppCategory(id = "productivity", name = "Productivity", rune = "ᛏ"),
    AppCategory(id = "tools", name = "Tools", rune = "ᚹ"),
    AppCategory(id = "security", name = "Security", rune = "ᚦ"),
    AppCategory(id = "system", name = "System", rune = "ᛟ"),
    AppCategory(id = "games", name = "Games", rune = "ᚱ")
)
