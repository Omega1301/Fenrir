package com.fenrir.manager.ui.state

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fenrir.manager.BuildConfig
import com.fenrir.manager.FenrirApplication
import com.fenrir.manager.data.apk.ApkVerifier
import com.fenrir.manager.data.apk.ChecksumUtils
import com.fenrir.manager.data.apk.InspectedApk
import com.fenrir.manager.data.apk.InstallLaunchResult
import com.fenrir.manager.data.apk.InstalledAppTracker
import com.fenrir.manager.data.apk.PackageInstallBus
import com.fenrir.manager.data.apk.VerificationResult
import com.fenrir.manager.data.model.AppCategory
import com.fenrir.manager.data.model.AppRelease
import com.fenrir.manager.data.model.AppSource
import com.fenrir.manager.data.model.BackendConfig
import com.fenrir.manager.data.model.BackendMode
import com.fenrir.manager.data.model.CatalogueDocument
import com.fenrir.manager.data.model.DownloadPhase
import com.fenrir.manager.data.model.DownloadTaskState
import com.fenrir.manager.data.model.InstallPhase
import com.fenrir.manager.data.model.InstallState
import com.fenrir.manager.data.model.InstallTaskState
import com.fenrir.manager.data.model.InstalledAppInfo
import com.fenrir.manager.data.model.LauncherIconStyle
import com.fenrir.manager.data.model.NotificationItem
import com.fenrir.manager.data.model.NotificationSettings
import com.fenrir.manager.data.model.NotificationType
import com.fenrir.manager.data.model.StoreSortOption
import com.fenrir.manager.data.model.SyncStatus
import com.fenrir.manager.data.model.ThemeSettings
import com.fenrir.manager.data.model.VaultAnnouncement
import com.fenrir.manager.data.model.VaultApp
import com.fenrir.manager.data.notifications.NotificationHelper
import com.fenrir.manager.data.notifications.VaultSyncWorker
import com.fenrir.manager.data.remote.FenrirRemoteClient
import com.fenrir.manager.data.remote.RemoteErrorKind
import com.fenrir.manager.data.remote.RemoteFetchResult
import com.fenrir.manager.data.security.SecureVaultStore
import com.fenrir.manager.data.storage.VaultRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class FenrirUiState(
    val catalogue: CatalogueDocument = CatalogueDocument(),
    val installedApps: Map<String, InstalledAppInfo> = emptyMap(),
    val downloads: Map<String, DownloadTaskState> = emptyMap(),
    val installStates: Map<String, InstallTaskState> = emptyMap(),
    val notifications: List<NotificationItem> = emptyList(),
    val themeSettings: ThemeSettings = ThemeSettings(),
    val notificationSettings: NotificationSettings = NotificationSettings(),
    val backendConfig: BackendConfig = BackendConfig(),
    val syncStatus: SyncStatus = SyncStatus.LOCAL_ONLY,
    val syncMessage: String = "",
    val syncErrorKind: RemoteErrorKind? = null,
    val searchQuery: String = "",
    val selectedCategory: String = "All",
    val sortOption: StoreSortOption = StoreSortOption.RECENTLY_UPDATED,
    val isAdminPasscodeSet: Boolean = false,
    val isAdminUnlocked: Boolean = false,
    val adminLockoutSeconds: Int = 0,
    val adminAuthError: String = "",
    val canInstallPackages: Boolean = true,
    val hasNotificationPermission: Boolean = true,
    val cachedApkCount: Int = 0,
    val cachedApkBytes: Long = 0L,
    val pendingPermissionPrompt: Boolean = false,
    val lastExportedCatalogueFile: File? = null
) {
    val publishedApps: List<VaultApp>
        get() = catalogue.apps.filter { it.published }

    val fenrirAlgizApp: VaultApp?
        get() = catalogue.apps.firstOrNull { it.packageName == FenrirRemoteClient.DEFAULT_FENRIR_PACKAGE }

    val unreadNotificationsCount: Int
        get() = notifications.count { !it.read }

    val availableUpdates: List<VaultApp>
        get() = publishedApps.filter { app ->
            InstalledAppTracker.compareState(
                installedApps[app.packageName],
                app.latestRelease.versionCode
            ) == InstallState.UPDATE_AVAILABLE
        }

    val installedVaultApps: List<VaultApp>
        get() = publishedApps.filter { installedApps.containsKey(it.packageName) }

    fun installStateFor(app: VaultApp): InstallState =
        InstalledAppTracker.compareState(installedApps[app.packageName], app.latestRelease.versionCode)
}

class FenrirViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as FenrirApplication
    private val repo = app.repository
    private val secureStore = app.secureStore
    private val inspector = app.apkInspector
    private val downloader = app.apkDownloader
    private val installer = app.apkInstaller
    private val tracker = app.installedTracker
    private val remoteClient = app.remoteClient

    private val _uiState = MutableStateFlow(FenrirUiState())
    val uiState: StateFlow<FenrirUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val downloadJobs = mutableMapOf<String, Job>()

    init {
        loadInitialState()
        observeInstallEvents()
    }

    private val lastNotifiedInstallPhase = mutableMapOf<String, Pair<InstallPhase, String>>()

    private fun observeInstallEvents() {
        viewModelScope.launch {
            PackageInstallBus.installStates.collect { map ->
                _uiState.update { it.copy(installStates = map) }
                map.forEach { (appId, task) ->
                    val marker = task.phase to task.statusMessage
                    if (lastNotifiedInstallPhase[appId] != marker) {
                        lastNotifiedInstallPhase[appId] = marker
                        when (task.phase) {
                            InstallPhase.SUCCEEDED -> {
                                refreshDeviceState()
                                emitMessage(task.statusMessage.ifBlank { "Updated successfully. All user data preserved." })
                            }
                            InstallPhase.FAILED, InstallPhase.CANCELLED -> {
                                if (task.statusMessage.isNotBlank()) {
                                    emitMessage(task.statusMessage)
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }

    private fun loadInitialState() {
        viewModelScope.launch {
            val catalogue = withContext(Dispatchers.IO) { repo.loadCatalogue() }
            val notifications = withContext(Dispatchers.IO) { repo.loadNotifications() }
            val theme = withContext(Dispatchers.IO) { repo.loadThemeSettings() }
            val notifSettings = withContext(Dispatchers.IO) { repo.loadNotificationSettings() }
            val loadedBackend = withContext(Dispatchers.IO) { repo.loadBackendConfig() }
            val hasToken = secureStore.hasApiToken()
            val proxyCandidate = preferredProxyConfig(loadedBackend, hasToken)
            val updatedBackend = (proxyCandidate ?: loadedBackend).copy(hasAuthToken = hasToken)
            if (proxyCandidate != null) {
                withContext(Dispatchers.IO) { repo.saveBackendConfig(proxyCandidate) }
                VaultSyncWorker.schedule(app, notifSettings.backgroundCheckHours)
            }
            val trackedPackages = (catalogue.apps.map { it.packageName } + FenrirRemoteClient.DEFAULT_FENRIR_PACKAGE).distinct()
            val installed = withContext(Dispatchers.IO) {
                tracker.getInstalledMap(trackedPackages)
            }
            val cachedCount = withContext(Dispatchers.IO) { repo.getCachedApkCount() }
            val cachedBytes = withContext(Dispatchers.IO) { repo.getCachedApksTotalBytes() }
            val restoredSession = secureStore.isAdminSessionRestorable()

            val initialSyncStatus = when {
                updatedBackend.mode == BackendMode.LOCAL_ONLY -> SyncStatus.LOCAL_ONLY
                updatedBackend.lastSyncError.isNotBlank() -> SyncStatus.ERROR
                updatedBackend.lastSyncEpochMs > 0L -> SyncStatus.CONNECTED
                else -> SyncStatus.LOCAL_ONLY
            }

            _uiState.update {
                it.copy(
                    catalogue = catalogue,
                    installedApps = installed,
                    notifications = notifications,
                    themeSettings = theme,
                    notificationSettings = notifSettings,
                    backendConfig = updatedBackend,
                    syncStatus = initialSyncStatus,
                    isAdminPasscodeSet = secureStore.isAdminPasscodeSet(),
                    isAdminUnlocked = restoredSession,
                    adminLockoutSeconds = secureStore.getLockoutRemainingSeconds(),
                    canInstallPackages = installer.canRequestPackageInstalls(),
                    hasNotificationPermission = NotificationHelper.hasNotificationPermission(app),
                    cachedApkCount = cachedCount,
                    cachedApkBytes = cachedBytes
                )
            }

            // Automatically check for updates on Manager open (throttled to 15 min to save battery).
            val now = System.currentTimeMillis()
            val stale = (now - updatedBackend.lastSyncEpochMs) > AUTO_CHECK_THROTTLE_MS
            if (updatedBackend.mode != BackendMode.LOCAL_ONLY && stale) {
                syncWithBackend()
            }
        }
    }

    fun refreshDeviceState() {
        viewModelScope.launch {
            val pkgs = (_uiState.value.catalogue.apps.map { it.packageName } + FenrirRemoteClient.DEFAULT_FENRIR_PACKAGE).distinct()
            val installed = withContext(Dispatchers.IO) { tracker.getInstalledMap(pkgs) }
            val cachedCount = withContext(Dispatchers.IO) { repo.getCachedApkCount() }
            val cachedBytes = withContext(Dispatchers.IO) { repo.getCachedApksTotalBytes() }
            _uiState.update {
                it.copy(
                    installedApps = installed,
                    canInstallPackages = installer.canRequestPackageInstalls(),
                    hasNotificationPermission = NotificationHelper.hasNotificationPermission(app),
                    adminLockoutSeconds = secureStore.getLockoutRemainingSeconds(),
                    cachedApkCount = cachedCount,
                    cachedApkBytes = cachedBytes
                )
            }
        }
    }

    fun emitMessage(message: String) {
        _events.tryEmit(message)
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setSelectedCategory(category: String) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun setSortOption(option: StoreSortOption) {
        _uiState.update { it.copy(sortOption = option) }
    }

    fun filteredStoreApps(): List<VaultApp> {
        val state = _uiState.value
        val q = state.searchQuery.trim().lowercase()
        val cat = state.selectedCategory
        val base = state.publishedApps.filter { item ->
            val matchCat = cat.equals("All", ignoreCase = true) || item.category.equals(cat, ignoreCase = true)
            val matchQuery = q.isBlank() ||
                item.name.lowercase().contains(q) ||
                item.packageName.lowercase().contains(q) ||
                item.shortDescription.lowercase().contains(q) ||
                item.description.lowercase().contains(q) ||
                item.category.lowercase().contains(q) ||
                item.tags.any { it.lowercase().contains(q) }
            matchCat && matchQuery
        }
        return when (state.sortOption) {
            StoreSortOption.RECENTLY_UPDATED -> base.sortedByDescending { it.updatedAtEpochMs }
            StoreSortOption.RECENTLY_ADDED -> base.sortedByDescending { it.addedAtEpochMs }
            StoreSortOption.NAME_ASC -> base.sortedBy { it.name.lowercase() }
            StoreSortOption.SIZE_DESC -> base.sortedByDescending { it.latestRelease.sizeBytes }
        }
    }

    // ---- Download & Install ----

    fun startDownload(vaultApp: VaultApp, autoInstall: Boolean = false) {
        val existingJob = downloadJobs[vaultApp.id]
        if (existingJob?.isActive == true) return

        // If local APK already exists on disk, verify and proceed immediately
        val localPath = vaultApp.latestRelease.localApkPath
        if (localPath.isNotBlank() && File(localPath).exists()) {
            viewModelScope.launch {
                val sha = withContext(Dispatchers.IO) { ChecksumUtils.sha256Hex(File(localPath)) }
                val expected = vaultApp.latestRelease.sha256
                val matched = if (expected.isNotBlank()) ChecksumUtils.matches(sha, expected) else null
                _uiState.update {
                    it.copy(
                        downloads = it.downloads + (
                            vaultApp.id to DownloadTaskState(
                                appId = vaultApp.id,
                                packageName = vaultApp.packageName,
                                versionCode = vaultApp.latestRelease.versionCode,
                                phase = if (matched == false) DownloadPhase.FAILED else DownloadPhase.READY_TO_INSTALL,
                                localFilePath = localPath,
                                verifiedSha256 = sha,
                                checksumMatched = matched,
                                errorMessage = if (matched == false) "Local APK SHA-256 mismatch!" else ""
                            )
                        )
                    )
                }
                if (matched != false) installApp(vaultApp)
            }
            return
        }

        val job = viewModelScope.launch {
            val token = secureStore.getApiToken()
            val config = _uiState.value.backendConfig
            val result = downloader.downloadAndVerify(
                app = vaultApp,
                requireHttps = config.requireHttps,
                authToken = token
            ) { progressState ->
                _uiState.update { s ->
                    s.copy(downloads = s.downloads + (vaultApp.id to progressState))
                }
            }

            if (result.phase == DownloadPhase.READY_TO_INSTALL) {
                refreshCacheStats()
                if (_uiState.value.notificationSettings.downloadAlerts) {
                    NotificationHelper.postNotification(
                        app,
                        NotificationHelper.CHANNEL_DOWNLOADS,
                        vaultApp.packageName.hashCode() + 7,
                        "Ready to install: ${vaultApp.name}",
                        "v${vaultApp.latestRelease.versionName} downloaded and verified."
                    )
                }
                updateLocalApkPath(vaultApp.id, result.localFilePath, result.verifiedSha256)
                if (autoInstall) {
                    val updatedApp = vaultApp.copy(
                        latestRelease = vaultApp.latestRelease.copy(
                            localApkPath = result.localFilePath,
                            sha256 = vaultApp.latestRelease.sha256.ifBlank { result.verifiedSha256 }
                        )
                    )
                    installApp(updatedApp)
                } else {
                    emitMessage("${vaultApp.name} ready to install.")
                }
            } else if (result.phase == DownloadPhase.FAILED && result.errorMessage.isNotBlank()) {
                emitMessage(result.errorMessage)
            }
        }
        downloadJobs[vaultApp.id] = job
    }

    fun cancelDownload(appId: String) {
        downloader.cancel(appId)
        downloadJobs.remove(appId)?.cancel()
    }

    fun verifyLocalApkChecksum(vaultApp: VaultApp) {
        viewModelScope.launch {
            val path = getAvailableApkPath(vaultApp)
            if (path.isBlank() || !File(path).exists()) {
                emitMessage("No downloaded APK found to verify.")
                return@launch
            }
            val sha = withContext(Dispatchers.IO) { ChecksumUtils.sha256Hex(File(path)) }
            val expected = vaultApp.latestRelease.sha256
            val matched = if (expected.isNotBlank()) ChecksumUtils.matches(sha, expected) else null
            _uiState.update {
                it.copy(
                    downloads = it.downloads + (
                        vaultApp.id to DownloadTaskState(
                            appId = vaultApp.id,
                            packageName = vaultApp.packageName,
                            versionCode = vaultApp.latestRelease.versionCode,
                            phase = if (matched == false) DownloadPhase.FAILED else DownloadPhase.READY_TO_INSTALL,
                            localFilePath = path,
                            verifiedSha256 = sha,
                            checksumMatched = matched,
                            errorMessage = if (matched == false) "SHA-256 mismatch! Do not install." else ""
                        )
                    )
                )
            }
            val msg = when (matched) {
                true -> "SHA-256 verified cleanly."
                false -> "Integrity check FAILED! Checksum mismatch."
                null -> "Calculated SHA-256: ${sha.take(16)}..."
            }
            emitMessage(msg)
        }
    }

    fun getAvailableApkPath(vaultApp: VaultApp): String {
        val taskPath = _uiState.value.downloads[vaultApp.id]?.localFilePath.orEmpty()
        if (taskPath.isNotBlank() && File(taskPath).exists()) return taskPath
        val releasePath = vaultApp.latestRelease.localApkPath
        if (releasePath.isNotBlank() && File(releasePath).exists()) return releasePath
        val safePkg = vaultApp.packageName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val guessed = File(repo.apksDir, "${safePkg}-${vaultApp.latestRelease.versionCode}.apk")
        return if (guessed.exists()) guessed.absolutePath else ""
    }

    fun installApp(vaultApp: VaultApp, allowSameVersionReinstall: Boolean = false) {
        val path = getAvailableApkPath(vaultApp)
        if (path.isBlank()) {
            startDownload(vaultApp)
            return
        }
        val task = _uiState.value.downloads[vaultApp.id]
        if (task?.checksumMatched == false) {
            emitMessage("Installation blocked: SHA-256 integrity mismatch.")
            return
        }

        viewModelScope.launch {
            PackageInstallBus.update(
                InstallTaskState(
                    appId = vaultApp.id,
                    packageName = vaultApp.packageName,
                    versionCode = vaultApp.latestRelease.versionCode,
                    phase = InstallPhase.VERIFYING,
                    statusMessage = "Verifying package ID, SHA-256, version & signing certificate...",
                    apkFilePath = path
                )
            )
            val verification = withContext(Dispatchers.IO) {
                ApkVerifier.verifyApkFile(
                    context = app,
                    apkFile = File(path),
                    expectedPackageName = vaultApp.packageName,
                    expectedRelease = vaultApp.latestRelease,
                    allowSameVersionReinstall = allowSameVersionReinstall
                )
            }
            when (verification) {
                is VerificationResult.Rejected -> {
                    PackageInstallBus.update(
                        InstallTaskState(
                            appId = vaultApp.id,
                            packageName = vaultApp.packageName,
                            versionCode = vaultApp.latestRelease.versionCode,
                            phase = InstallPhase.FAILED,
                            statusMessage = verification.userMessage,
                            errorDetail = verification.detail.ifBlank { verification.code },
                            apkFilePath = path,
                            isRetryable = verification.code == "SHA256_MISMATCH" || verification.code == "CORRUPT_ARCHIVE"
                        )
                    )
                    emitMessage(verification.userMessage)
                }
                is VerificationResult.Valid -> {
                    when (
                        val result = installer.installWithSession(
                            apkFile = File(path),
                            appId = vaultApp.id,
                            packageName = vaultApp.packageName,
                            versionCode = verification.versionCode,
                            verifiedCertSha256 = verification.signingCertSha256
                        )
                    ) {
                        InstallLaunchResult.Launched -> {
                            emitMessage(
                                if (verification.isUpgrade) {
                                    "Update verified. Confirm in Android's installer to upgrade in-place (data preserved)."
                                } else {
                                    "APK verified. Confirm in Android's installer to install."
                                }
                            )
                        }
                        InstallLaunchResult.NeedsUnknownSourcesPermission -> {
                            _uiState.update { it.copy(pendingPermissionPrompt = true, canInstallPackages = false) }
                            PackageInstallBus.update(
                                InstallTaskState(
                                    appId = vaultApp.id,
                                    packageName = vaultApp.packageName,
                                    versionCode = verification.versionCode,
                                    phase = InstallPhase.FAILED,
                                    statusMessage = "Allow 'Install unknown apps' permission for FENRIR Manager to continue.",
                                    apkFilePath = path,
                                    verifiedCertSha256 = verification.signingCertSha256,
                                    isRetryable = true
                                )
                            )
                            emitMessage("Allow 'Install unknown apps' permission for FENRIR Manager.")
                        }
                        is InstallLaunchResult.Error -> {
                            emitMessage(result.message)
                        }
                    }
                }
            }
        }
    }

    private fun preferredProxyConfig(current: BackendConfig, hasToken: Boolean): BackendConfig? {
        val rawProxy = BuildConfig.RELEASE_PROXY_URL.trim().trimEnd('/')
        if (rawProxy.isBlank()) return null
        val catalogueUrl = if (rawProxy.endsWith("/catalogue.json")) rawProxy else "$rawProxy/catalogue.json"
        val isUnauthDefaultGitHub = current.mode == BackendMode.GITHUB_RELEASES &&
            (current.githubRepo.isBlank() || current.githubRepo.equals(FenrirRemoteClient.DEFAULT_FENRIR_REPO, ignoreCase = true)) &&
            !hasToken
        return if (current.mode == BackendMode.LOCAL_ONLY || isUnauthDefaultGitHub) {
            current.copy(
                mode = BackendMode.CATALOGUE_JSON,
                catalogueUrl = catalogueUrl,
                requireHttps = true,
                lastSyncError = ""
            )
        } else {
            null
        }
    }

    fun connectFenrirAlgizFeed() {
        val current = _uiState.value.backendConfig
        val next = preferredProxyConfig(current.copy(mode = BackendMode.LOCAL_ONLY), secureStore.hasApiToken())
            ?: current.copy(
                mode = BackendMode.GITHUB_RELEASES,
                githubRepo = FenrirRemoteClient.DEFAULT_FENRIR_REPO,
                lastSyncError = ""
            )
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.saveBackendConfig(next) }
            VaultSyncWorker.schedule(app, _uiState.value.notificationSettings.backgroundCheckHours)
            _uiState.update { it.copy(backendConfig = next, syncErrorKind = null) }
            syncWithBackend()
        }
    }

    fun dismissPermissionPrompt() {
        _uiState.update { it.copy(pendingPermissionPrompt = false) }
    }

    fun openInstallPermissionSettings() {
        _uiState.update { it.copy(pendingPermissionPrompt = false) }
        installer.openInstallPermissionSettings()
    }

    fun openInstalledApp(packageName: String) {
        if (!installer.launchApp(packageName)) {
            emitMessage("App does not have a launchable screen or is not installed.")
        }
    }

    fun uninstallApp(packageName: String) {
        if (!installer.launchUninstall(packageName)) {
            emitMessage("Could not launch Android uninstall screen.")
        }
    }

    fun clearAllCachedApks() {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) { repo.clearAllCachedApks() }
            refreshCacheStats()
            emitMessage("Cleared $count cached APK file(s).")
        }
    }

    private fun refreshCacheStats() {
        viewModelScope.launch {
            val cachedCount = withContext(Dispatchers.IO) { repo.getCachedApkCount() }
            val cachedBytes = withContext(Dispatchers.IO) { repo.getCachedApksTotalBytes() }
            _uiState.update { it.copy(cachedApkCount = cachedCount, cachedApkBytes = cachedBytes) }
        }
    }

    private fun updateLocalApkPath(appId: String, filePath: String, sha256: String) {
        viewModelScope.launch {
            val current = _uiState.value.catalogue
            val updatedApps = current.apps.map { item ->
                if (item.id == appId) {
                    item.copy(
                        latestRelease = item.latestRelease.copy(
                            localApkPath = filePath,
                            sha256 = item.latestRelease.sha256.ifBlank { sha256 }
                        )
                    )
                } else item
            }
            val newDoc = current.copy(apps = updatedApps)
            withContext(Dispatchers.IO) { repo.saveCatalogue(newDoc) }
            _uiState.update { it.copy(catalogue = newDoc) }
        }
    }

    // ---- Remote Sync ----

    fun syncWithBackend() {
        val currentConfig = _uiState.value.backendConfig
        val upgraded = preferredProxyConfig(currentConfig, secureStore.hasApiToken())
        val config = upgraded ?: currentConfig
        if (config.mode == BackendMode.LOCAL_ONLY) {
            emitMessage("Configure a release proxy URL in Admin → Backend (or deploy render.yaml).")
            return
        }
        viewModelScope.launch {
            if (upgraded != null) {
                withContext(Dispatchers.IO) { repo.saveBackendConfig(upgraded) }
                _uiState.update { it.copy(backendConfig = upgraded) }
            }
            _uiState.update {
                it.copy(
                    syncStatus = SyncStatus.SYNCING,
                    syncMessage = "Checking for updates...",
                    syncErrorKind = null
                )
            }
            val result = remoteClient.fetchCatalogue(config, secureStore.getApiToken())
            when (result) {
                is RemoteFetchResult.Failure -> {
                    val failedConfig = config.copy(lastSyncError = result.message)
                    withContext(Dispatchers.IO) { repo.saveBackendConfig(failedConfig) }
                    _uiState.update {
                        it.copy(
                            backendConfig = failedConfig,
                            syncStatus = SyncStatus.ERROR,
                            syncMessage = result.message,
                            syncErrorKind = result.errorKind
                        )
                    }
                    emitMessage(result.message)
                }
                is RemoteFetchResult.Success -> {
                    val merged = VaultRepository.mergeRemoteCatalogue(_uiState.value.catalogue, result.document)
                    val okConfig = config.copy(lastSyncEpochMs = System.currentTimeMillis(), lastSyncError = "")
                    val installed = withContext(Dispatchers.IO) {
                        repo.saveCatalogue(merged.document)
                        repo.saveBackendConfig(okConfig)
                        val pkgs = (merged.document.apps.map { it.packageName } + FenrirRemoteClient.DEFAULT_FENRIR_PACKAGE).distinct()
                        tracker.getInstalledMap(pkgs)
                    }
                    _uiState.update { it.copy(syncErrorKind = null) }

                    val notifItems = _uiState.value.notifications.toMutableList()
                    val prefs = _uiState.value.notificationSettings
                    if (prefs.newAppAlerts) {
                        merged.newApps.take(5).forEach { newApp ->
                            val item = NotificationItem(
                                id = UUID.randomUUID().toString(),
                                title = "New App: ${newApp.name}",
                                body = "Version ${newApp.latestRelease.versionName} added to your vault.",
                                type = NotificationType.NEW_APP,
                                packageName = newApp.packageName
                            )
                            notifItems.add(0, item)
                            NotificationHelper.postNotification(app, NotificationHelper.CHANNEL_RELEASES, newApp.packageName.hashCode(), item.title, item.body)
                        }
                    }
                    if (prefs.updateAlerts) {
                        merged.updatedApps.take(5).forEach { upd ->
                            val inst = installed[upd.packageName]
                            if (InstalledAppTracker.compareState(inst, upd.latestRelease.versionCode) == InstallState.UPDATE_AVAILABLE) {
                                val item = NotificationItem(
                                    id = UUID.randomUUID().toString(),
                                    title = "Update: ${upd.name}",
                                    body = "v${inst?.versionName} → v${upd.latestRelease.versionName}",
                                    type = NotificationType.UPDATE_AVAILABLE,
                                    packageName = upd.packageName
                                )
                                notifItems.add(0, item)
                                NotificationHelper.postNotification(app, NotificationHelper.CHANNEL_UPDATES, (upd.packageName + "_u").hashCode(), item.title, item.body)
                            }
                        }
                    }
                    if (prefs.releaseAnnouncements) {
                        merged.newAnnouncements.take(5).forEach { ann ->
                            val item = NotificationItem(
                                id = UUID.randomUUID().toString(),
                                title = ann.title,
                                body = ann.message,
                                type = ann.type,
                                packageName = ann.packageName
                            )
                            notifItems.add(0, item)
                            NotificationHelper.postNotification(app, NotificationHelper.CHANNEL_RELEASES, ann.id.hashCode(), item.title, item.body)
                        }
                    }
                    withContext(Dispatchers.IO) { repo.saveNotifications(notifItems) }

                    _uiState.update {
                        it.copy(
                            catalogue = merged.document,
                            installedApps = installed,
                            notifications = notifItems,
                            backendConfig = okConfig,
                            syncStatus = SyncStatus.CONNECTED,
                            syncMessage = result.summary
                        )
                    }
                    emitMessage(result.summary)
                }
            }
        }
    }

    fun saveBackendConfig(config: BackendConfig, newTokenOrNull: String?) {
        viewModelScope.launch {
            if (newTokenOrNull != null) {
                secureStore.saveApiToken(newTokenOrNull)
            }
            val updated = config.copy(hasAuthToken = secureStore.hasApiToken(), lastSyncError = "")
            withContext(Dispatchers.IO) { repo.saveBackendConfig(updated) }
            if (updated.mode == BackendMode.LOCAL_ONLY) {
                VaultSyncWorker.schedule(app, 0)
            } else {
                VaultSyncWorker.schedule(app, _uiState.value.notificationSettings.backgroundCheckHours)
            }
            _uiState.update {
                it.copy(
                    backendConfig = updated,
                    syncStatus = if (updated.mode == BackendMode.LOCAL_ONLY) SyncStatus.LOCAL_ONLY else SyncStatus.CONNECTED,
                    syncMessage = "Backend configuration saved."
                )
            }
            emitMessage("Backend settings saved.")
        }
    }

    // ---- Notifications ----

    fun markAllNotificationsRead() {
        viewModelScope.launch {
            val updated = _uiState.value.notifications.map { it.copy(read = true) }
            withContext(Dispatchers.IO) { repo.saveNotifications(updated) }
            _uiState.update { it.copy(notifications = updated) }
        }
    }

    fun clearNotifications() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.saveNotifications(emptyList()) }
            _uiState.update { it.copy(notifications = emptyList()) }
            emitMessage("Notifications cleared.")
        }
    }

    fun markNotificationRead(id: String) {
        viewModelScope.launch {
            val updated = _uiState.value.notifications.map { if (it.id == id) it.copy(read = true) else it }
            withContext(Dispatchers.IO) { repo.saveNotifications(updated) }
            _uiState.update { it.copy(notifications = updated) }
        }
    }

    fun updateNotificationSettings(settings: NotificationSettings) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.saveNotificationSettings(settings) }
            if (_uiState.value.backendConfig.mode != BackendMode.LOCAL_ONLY) {
                VaultSyncWorker.schedule(app, settings.backgroundCheckHours)
            }
            _uiState.update { it.copy(notificationSettings = settings) }
        }
    }

    fun sendTestNotification() {
        val item = NotificationItem(
            id = UUID.randomUUID().toString(),
            title = "FENRIR Watch Active",
            body = "Notifications are configured and working on your device.",
            type = NotificationType.ANNOUNCEMENT
        )
        viewModelScope.launch {
            val updated = listOf(item) + _uiState.value.notifications
            withContext(Dispatchers.IO) { repo.saveNotifications(updated) }
            _uiState.update { it.copy(notifications = updated) }
            NotificationHelper.postNotification(
                app,
                NotificationHelper.CHANNEL_RELEASES,
                9901,
                item.title,
                item.body
            )
            emitMessage("Test notification sent.")
        }
    }

    // ---- Customization ----

    fun updateThemeSettings(settings: ThemeSettings) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.saveThemeSettings(settings) }
            _uiState.update { it.copy(themeSettings = settings) }
        }
    }

    fun importCustomWallpaper(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val file = withContext(Dispatchers.IO) {
                    repo.copyUriToFile(uri, repo.wallpapersDir, "wallpaper", "jpg")
                }
                val updated = _uiState.value.themeSettings.copy(
                    wallpaperStyle = com.fenrir.manager.data.model.WallpaperStyle.CUSTOM_IMAGE,
                    customWallpaperPath = file.absolutePath
                )
                withContext(Dispatchers.IO) { repo.saveThemeSettings(updated) }
                _uiState.update { it.copy(themeSettings = updated) }
                emitMessage("Custom wallpaper applied.")
            }.onFailure {
                emitMessage("Failed to load image: ${it.message}")
            }
        }
    }

    fun applyLauncherIcon(style: LauncherIconStyle) {
        runCatching {
            val pm = app.packageManager
            LauncherIconStyle.entries.forEach { option ->
                val state = if (option == style) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                }
                pm.setComponentEnabledSetting(
                    ComponentName(app.packageName, option.aliasClassName),
                    state,
                    PackageManager.DONT_KILL_APP
                )
            }
            updateThemeSettings(_uiState.value.themeSettings.copy(launcherIcon = style))
            emitMessage("Launcher icon set to ${style.displayName}. Your launcher may take a moment to refresh.")
        }.onFailure {
            emitMessage("Could not switch launcher icon: ${it.message}")
        }
    }

    fun exportThemePresetJson(): String = repo.exportThemeJson(_uiState.value.themeSettings)

    fun restoreThemeFromJson(raw: String): Boolean {
        return runCatching {
            val parsed = repo.parseThemeJson(raw)
            updateThemeSettings(parsed)
            emitMessage("Theme settings restored.")
            true
        }.getOrElse {
            emitMessage("Invalid theme preset JSON.")
            false
        }
    }

    // ---- Admin Authentication ----

    fun setupAdminPasscode(passcode: String, confirm: String) {
        when {
            passcode.length < 4 -> _uiState.update { it.copy(adminAuthError = "Use at least 4 characters or digits.") }
            passcode != confirm -> _uiState.update { it.copy(adminAuthError = "Passcodes do not match.") }
            else -> {
                secureStore.setAdminPasscode(passcode)
                secureStore.saveAdminSessionActive()
                _uiState.update {
                    it.copy(
                        isAdminPasscodeSet = true,
                        isAdminUnlocked = true,
                        adminAuthError = "",
                        adminLockoutSeconds = 0
                    )
                }
                emitMessage("Admin vault key created.")
            }
        }
    }

    fun unlockAdmin(passcode: String) {
        when (val result = secureStore.verifyAdminPasscode(passcode)) {
            SecureVaultStore.VerifyResult.Success -> {
                secureStore.saveAdminSessionActive()
                _uiState.update {
                    it.copy(isAdminUnlocked = true, adminAuthError = "", adminLockoutSeconds = 0)
                }
            }
            SecureVaultStore.VerifyResult.NotConfigured -> {
                _uiState.update { it.copy(isAdminPasscodeSet = false, adminAuthError = "") }
            }
            is SecureVaultStore.VerifyResult.Invalid -> {
                _uiState.update {
                    it.copy(adminAuthError = "Incorrect passcode. ${result.remainingAttempts} attempt(s) left.")
                }
            }
            is SecureVaultStore.VerifyResult.LockedOut -> {
                _uiState.update {
                    it.copy(
                        adminLockoutSeconds = result.secondsRemaining,
                        adminAuthError = "Too many attempts. Locked for ${result.secondsRemaining}s."
                    )
                }
            }
        }
    }

    fun lockAdmin() {
        secureStore.clearAdminSession()
        _uiState.update { it.copy(isAdminUnlocked = false, adminAuthError = "") }
    }

    fun changeAdminPasscode(current: String, next: String) {
        when {
            next.length < 4 -> emitMessage("New passcode must be at least 4 characters.")
            secureStore.verifyAdminPasscode(current) !is SecureVaultStore.VerifyResult.Success ->
                emitMessage("Current passcode is incorrect.")
            else -> {
                secureStore.setAdminPasscode(next)
                emitMessage("Admin passcode updated.")
            }
        }
    }

    // ---- Admin Catalogue Management ----

    suspend fun inspectImportedApk(uri: Uri): Result<InspectedApk> = withContext(Dispatchers.IO) {
        runCatching {
            val copied = repo.copyUriToFile(uri, repo.apksDir, "import", "apk")
            val inspected = inspector.inspect(copied, repo.iconsDir)
            val safePkg = inspected.packageName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val finalFile = File(repo.apksDir, "${safePkg}-${inspected.versionCode}.apk")
            if (copied.absolutePath != finalFile.absolutePath) {
                if (finalFile.exists()) finalFile.delete()
                if (!copied.renameTo(finalFile)) {
                    copied.copyTo(finalFile, overwrite = true)
                    copied.delete()
                }
            }
            inspected.copy(apkPath = finalFile.absolutePath)
        }
    }

    suspend fun copyIconImage(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            repo.copyUriToFile(uri, repo.iconsDir, "icon", "png").absolutePath
        }
    }

    suspend fun copyScreenshotImages(uris: List<Uri>): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            uris.map { repo.copyUriToFile(it, repo.screenshotsDir, "shot", "jpg").absolutePath }
        }
    }

    fun saveVaultApp(vaultApp: VaultApp, isNewReleaseForExisting: Boolean = false) {
        viewModelScope.launch {
            val current = _uiState.value.catalogue
            val now = System.currentTimeMillis()
            val existing = current.apps.firstOrNull { it.id == vaultApp.id || it.packageName == vaultApp.packageName }

            val savedApp = if (existing != null) {
                val mergedHistory = if (isNewReleaseForExisting && existing.latestRelease.versionCode != vaultApp.latestRelease.versionCode) {
                    (listOf(existing.latestRelease) + existing.releaseHistory)
                        .distinctBy { it.versionCode }
                        .take(15)
                } else {
                    vaultApp.releaseHistory.ifEmpty { existing.releaseHistory }
                }
                vaultApp.copy(
                    id = existing.id,
                    addedAtEpochMs = existing.addedAtEpochMs,
                    updatedAtEpochMs = now,
                    releaseHistory = mergedHistory
                )
            } else {
                vaultApp.copy(addedAtEpochMs = now, updatedAtEpochMs = now)
            }

            val updatedApps = if (existing != null) {
                current.apps.map { if (it.id == existing.id) savedApp else it }
            } else {
                listOf(savedApp) + current.apps
            }

            val newDoc = current.copy(apps = updatedApps.sortedByDescending { it.updatedAtEpochMs })
            val installed = withContext(Dispatchers.IO) {
                repo.saveCatalogue(newDoc)
                tracker.getInstalledMap(newDoc.apps.map { it.packageName })
            }

            if (savedApp.published) {
                val prefs = _uiState.value.notificationSettings
                val shouldNotify = (existing == null && prefs.newAppAlerts) || (isNewReleaseForExisting && prefs.updateAlerts)
                if (shouldNotify) {
                    val title = if (existing == null) "Added: ${savedApp.name}" else "New Release: ${savedApp.name}"
                    val body = "Version ${savedApp.latestRelease.versionName} is now available."
                    val type = if (existing == null) NotificationType.NEW_APP else NotificationType.RELEASE
                    val notif = NotificationItem(UUID.randomUUID().toString(), title, body, type, savedApp.packageName)
                    val list = listOf(notif) + _uiState.value.notifications
                    withContext(Dispatchers.IO) { repo.saveNotifications(list) }
                    _uiState.update { it.copy(notifications = list) }
                    NotificationHelper.postNotification(app, NotificationHelper.CHANNEL_RELEASES, savedApp.packageName.hashCode(), title, body)
                }
            }

            _uiState.update {
                it.copy(
                    catalogue = newDoc,
                    installedApps = installed,
                    cachedApkCount = repo.getCachedApkCount(),
                    cachedApkBytes = repo.getCachedApksTotalBytes()
                )
            }
            emitMessage("${savedApp.name} saved to vault.")
        }
    }

    fun toggleAppPublished(appId: String) {
        viewModelScope.launch {
            val current = _uiState.value.catalogue
            val updated = current.copy(
                apps = current.apps.map { if (it.id == appId) it.copy(published = !it.published, updatedAtEpochMs = System.currentTimeMillis()) else it }
            )
            withContext(Dispatchers.IO) { repo.saveCatalogue(updated) }
            _uiState.update { it.copy(catalogue = updated) }
            emitMessage("Publication status updated.")
        }
    }

    fun deleteVaultApp(appId: String, deleteCachedApk: Boolean) {
        viewModelScope.launch {
            val current = _uiState.value.catalogue
            val target = current.apps.firstOrNull { it.id == appId }
            if (deleteCachedApk && target != null && target.latestRelease.localApkPath.isNotBlank()) {
                withContext(Dispatchers.IO) { repo.clearCachedApk(target.latestRelease.localApkPath) }
            }
            val updated = current.copy(apps = current.apps.filterNot { it.id == appId })
            withContext(Dispatchers.IO) { repo.saveCatalogue(updated) }
            _uiState.update {
                it.copy(
                    catalogue = updated,
                    downloads = it.downloads - appId,
                    cachedApkCount = repo.getCachedApkCount(),
                    cachedApkBytes = repo.getCachedApksTotalBytes()
                )
            }
            emitMessage("Application removed from vault.")
        }
    }

    fun addCategory(name: String, rune: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            val current = _uiState.value.catalogue
            if (current.categories.any { it.name.equals(clean, ignoreCase = true) }) {
                emitMessage("Category '$clean' already exists.")
                return@launch
            }
            val newCat = AppCategory(
                id = clean.lowercase().replace(Regex("[^a-z0-9]+"), "_"),
                name = clean,
                rune = rune.trim().ifBlank { "ᚲ" }
            )
            val updated = current.copy(categories = current.categories + newCat)
            withContext(Dispatchers.IO) { repo.saveCatalogue(updated) }
            _uiState.update { it.copy(catalogue = updated) }
            emitMessage("Category '$clean' added.")
        }
    }

    fun removeCategory(id: String) {
        viewModelScope.launch {
            val current = _uiState.value.catalogue
            val updated = current.copy(categories = current.categories.filterNot { it.id == id })
            withContext(Dispatchers.IO) { repo.saveCatalogue(updated) }
            _uiState.update { it.copy(catalogue = updated) }
            emitMessage("Category removed.")
        }
    }

    fun publishAnnouncement(title: String, message: String, packageName: String = "") {
        val t = title.trim()
        val m = message.trim()
        if (t.isBlank() || m.isBlank()) {
            emitMessage("Enter both a title and message.")
            return
        }
        viewModelScope.launch {
            val ann = VaultAnnouncement(
                id = UUID.randomUUID().toString(),
                title = t,
                message = m,
                packageName = packageName.trim(),
                type = NotificationType.ANNOUNCEMENT
            )
            val current = _uiState.value.catalogue
            val updatedDoc = current.copy(announcements = listOf(ann) + current.announcements)
            val notif = NotificationItem(
                id = ann.id,
                title = t,
                body = m,
                type = NotificationType.ANNOUNCEMENT,
                packageName = packageName.trim()
            )
            val updatedNotifs = listOf(notif) + _uiState.value.notifications
            withContext(Dispatchers.IO) {
                repo.saveCatalogue(updatedDoc)
                repo.saveNotifications(updatedNotifs)
            }
            _uiState.update { it.copy(catalogue = updatedDoc, notifications = updatedNotifs) }
            if (_uiState.value.notificationSettings.releaseAnnouncements) {
                NotificationHelper.postNotification(app, NotificationHelper.CHANNEL_RELEASES, ann.id.hashCode(), t, m)
            }
            emitMessage("Announcement published.")
        }
    }

    fun exportCatalogueToUri(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val payload = repo.encodeCatalogueJson(_uiState.value.catalogue)
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                    } ?: error("Could not write to selected location.")
                }
                emitMessage("Catalogue exported as catalogue.json.")
            }.onFailure {
                emitMessage("Export failed: ${it.message}")
            }
        }
    }

    fun importCatalogueFromUri(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val raw = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: error("Could not read file.")
                }
                val parsed = repo.parseCatalogueJson(raw)
                val merged = VaultRepository.mergeRemoteCatalogue(_uiState.value.catalogue, parsed)
                val installed = withContext(Dispatchers.IO) {
                    repo.saveCatalogue(merged.document)
                    tracker.getInstalledMap(merged.document.apps.map { it.packageName })
                }
                _uiState.update { it.copy(catalogue = merged.document, installedApps = installed) }
                emitMessage("Imported ${parsed.apps.size} app(s) into vault.")
            }.onFailure {
                emitMessage("Invalid catalogue JSON: ${it.message}")
            }
        }
    }

    companion object {
        private const val AUTO_CHECK_THROTTLE_MS = 15 * 60 * 1000L
    }
}
