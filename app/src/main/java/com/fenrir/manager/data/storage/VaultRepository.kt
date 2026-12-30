package com.fenrir.manager.data.storage

import android.content.Context
import android.net.Uri
import com.fenrir.manager.data.model.AppCategory
import com.fenrir.manager.data.model.BackendConfig
import com.fenrir.manager.data.model.CatalogueDocument
import com.fenrir.manager.data.model.NotificationItem
import com.fenrir.manager.data.model.NotificationSettings
import com.fenrir.manager.data.model.ThemeSettings
import com.fenrir.manager.data.model.VaultAnnouncement
import com.fenrir.manager.data.model.VaultApp
import com.fenrir.manager.data.model.defaultCategories
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

class VaultRepository(private val context: Context) {
    val json: Json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    private val dataDir = File(context.filesDir, "vault_data").apply { mkdirs() }
    val apksDir = File(context.filesDir, "apks").apply { mkdirs() }
    val iconsDir = File(context.filesDir, "icons").apply { mkdirs() }
    val screenshotsDir = File(context.filesDir, "screenshots").apply { mkdirs() }
    val wallpapersDir = File(context.filesDir, "wallpapers").apply { mkdirs() }
    val exportsDir = File(context.filesDir, "exports").apply { mkdirs() }

    private val catalogueFile = File(dataDir, "catalogue.json")
    private val notificationsFile = File(dataDir, "notifications.json")
    private val themeFile = File(dataDir, "theme_settings.json")
    private val notifSettingsFile = File(dataDir, "notification_settings.json")
    private val backendConfigFile = File(dataDir, "backend_config.json")

    fun loadCatalogue(): CatalogueDocument {
        return readJson(catalogueFile) ?: CatalogueDocument(categories = defaultCategories())
    }

    fun saveCatalogue(document: CatalogueDocument) {
        writeAtomic(catalogueFile, json.encodeToString(document.copy(generatedAtEpochMs = System.currentTimeMillis())))
    }

    fun loadNotifications(): List<NotificationItem> =
        readJson(notificationsFile) ?: emptyList()

    fun saveNotifications(items: List<NotificationItem>) {
        writeAtomic(notificationsFile, json.encodeToString(items.take(200)))
    }

    fun loadThemeSettings(): ThemeSettings =
        readJson(themeFile) ?: ThemeSettings()

    fun saveThemeSettings(settings: ThemeSettings) {
        writeAtomic(themeFile, json.encodeToString(settings))
    }

    fun loadNotificationSettings(): NotificationSettings =
        readJson(notifSettingsFile) ?: NotificationSettings()

    fun saveNotificationSettings(settings: NotificationSettings) {
        writeAtomic(notifSettingsFile, json.encodeToString(settings))
    }

    fun loadBackendConfig(): BackendConfig =
        readJson(backendConfigFile) ?: BackendConfig()

    fun saveBackendConfig(config: BackendConfig) {
        writeAtomic(backendConfigFile, json.encodeToString(config))
    }

    fun copyUriToFile(uri: Uri, destinationDir: File, prefix: String, extension: String): File {
        destinationDir.mkdirs()
        val safeExt = extension.trimStart('.').ifBlank { "bin" }
        val target = File(destinationDir, "${prefix}_${UUID.randomUUID().toString().take(8)}.$safeExt")
        val temp = File(destinationDir, "${target.name}.tmp")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output ->
                    input.copyTo(output, bufferSize = DEFAULT_BUFFER_SIZE * 2)
                }
            } ?: error("Could not open selected file.")
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            return target
        } catch (t: Throwable) {
            temp.delete()
            throw t
        }
    }

    fun getCachedApksTotalBytes(): Long =
        apksDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun getCachedApkCount(): Int =
        apksDir.listFiles()?.count { it.isFile && it.extension.equals("apk", ignoreCase = true) } ?: 0

    fun clearCachedApk(path: String): Boolean {
        if (path.isBlank()) return false
        val file = File(path)
        return file.exists() && file.delete()
    }

    fun clearAllCachedApks(): Int {
        var deleted = 0
        apksDir.listFiles()?.forEach { file ->
            if (file.isFile && file.extension.equals("apk", ignoreCase = true) && file.delete()) {
                deleted++
            }
        }
        return deleted
    }

    fun exportCatalogueJson(document: CatalogueDocument): File {
        val out = File(exportsDir, "fenrir_catalogue.json")
        writeAtomic(out, json.encodeToString(document.copy(generatedAtEpochMs = System.currentTimeMillis())))
        return out
    }

    fun exportThemeJson(settings: ThemeSettings): String = json.encodeToString(settings)

    fun parseThemeJson(raw: String): ThemeSettings = json.decodeFromString<ThemeSettings>(raw)

    fun parseCatalogueJson(raw: String): CatalogueDocument = json.decodeFromString<CatalogueDocument>(raw)

    fun encodeCatalogueJson(doc: CatalogueDocument): String = json.encodeToString(doc)

    private inline fun <reified T> readJson(file: File): T? {
        if (!file.exists()) return null
        return runCatching {
            json.decodeFromString<T>(file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeAtomic(target: File, content: String) {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "${target.name}.tmp")
        temp.writeText(content, Charsets.UTF_8)
        if (target.exists()) target.delete()
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
    }

    companion object {
        fun mergeRemoteCatalogue(
            local: CatalogueDocument,
            remote: CatalogueDocument
        ): MergeResult {
            val localByPkg = local.apps.associateBy { it.packageName }.toMutableMap()
            val newApps = mutableListOf<VaultApp>()
            val updatedApps = mutableListOf<VaultApp>()

            for (remoteApp in remote.apps) {
                val existing = localByPkg[remoteApp.packageName]
                if (existing == null) {
                    localByPkg[remoteApp.packageName] = remoteApp
                    newApps.add(remoteApp)
                } else {
                    val preservedLocalApk = if (
                        remoteApp.latestRelease.versionCode == existing.latestRelease.versionCode &&
                        existing.latestRelease.localApkPath.isNotBlank() &&
                        File(existing.latestRelease.localApkPath).exists()
                    ) existing.latestRelease.localApkPath else remoteApp.latestRelease.localApkPath

                    val merged = remoteApp.copy(
                        latestRelease = remoteApp.latestRelease.copy(localApkPath = preservedLocalApk),
                        localIconPath = existing.localIconPath.takeIf { it.isNotBlank() && File(it).exists() } ?: remoteApp.localIconPath,
                        localScreenshotPaths = existing.localScreenshotPaths.filter { File(it).exists() }
                            .ifEmpty { remoteApp.localScreenshotPaths }
                    )
                    if (remoteApp.latestRelease.versionCode > existing.latestRelease.versionCode) {
                        updatedApps.add(merged)
                    }
                    localByPkg[remoteApp.packageName] = merged
                }
            }

            val mergedCategories = (local.categories + remote.categories)
                .distinctBy { it.name.lowercase() }
                .ifEmpty { defaultCategories() }

            val mergedAnnouncements: List<VaultAnnouncement> =
                (remote.announcements + local.announcements).distinctBy { it.id }.take(50)

            val knownAnnouncementIds = local.announcements.map { it.id }.toSet()
            val newAnnouncements = remote.announcements.filter { it.id !in knownAnnouncementIds }

            val mergedDoc = CatalogueDocument(
                schemaVersion = maxOf(local.schemaVersion, remote.schemaVersion),
                vaultName = remote.vaultName.ifBlank { local.vaultName },
                generatedAtEpochMs = System.currentTimeMillis(),
                categories = mergedCategories,
                apps = localByPkg.values.sortedByDescending { it.updatedAtEpochMs },
                announcements = mergedAnnouncements
            )

            return MergeResult(
                document = mergedDoc,
                newApps = newApps,
                updatedApps = updatedApps,
                newAnnouncements = newAnnouncements
            )
        }
    }

    data class MergeResult(
        val document: CatalogueDocument,
        val newApps: List<VaultApp>,
        val updatedApps: List<VaultApp>,
        val newAnnouncements: List<VaultAnnouncement>
    )
}
