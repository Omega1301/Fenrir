package com.fenrir.manager.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fenrir.manager.data.apk.ApkVerifier
import com.fenrir.manager.data.apk.ChecksumUtils
import com.fenrir.manager.data.model.BackendMode
import com.fenrir.manager.data.model.DownloadPhase
import com.fenrir.manager.data.model.DownloadTaskState
import com.fenrir.manager.data.model.InstallPhase
import com.fenrir.manager.data.model.InstallState
import com.fenrir.manager.data.model.InstallTaskState
import com.fenrir.manager.data.model.InstalledAppInfo
import com.fenrir.manager.data.model.SyncStatus
import com.fenrir.manager.data.model.VaultApp
import com.fenrir.manager.data.remote.FenrirRemoteClient
import com.fenrir.manager.ui.components.AppIconView
import com.fenrir.manager.ui.components.EmptyVaultView
import com.fenrir.manager.ui.components.NordicCard
import com.fenrir.manager.ui.components.PrimaryRunicButton
import com.fenrir.manager.ui.components.RuneDivider
import com.fenrir.manager.ui.components.RunicProgressBar
import com.fenrir.manager.ui.components.SecondaryRunicButton
import com.fenrir.manager.ui.components.SectionHeader
import com.fenrir.manager.ui.components.StatusPill
import com.fenrir.manager.ui.state.FenrirUiState
import com.fenrir.manager.ui.theme.FenrirThemeDefaults
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun UpdatesScreen(
    uiState: FenrirUiState,
    onOpenApp: (String) -> Unit,
    onUpdateApp: (VaultApp) -> Unit,
    onCancelDownload: (String) -> Unit,
    onRetryInstall: (VaultApp) -> Unit,
    onOpenInstalled: (String) -> Unit,
    onOpenInstallPermission: () -> Unit,
    onConnectFenrirAlgizFeed: () -> Unit,
    onOpenAdmin: () -> Unit,
    onSync: () -> Unit,
    onClearCache: () -> Unit
) {
    val palette = FenrirThemeDefaults.palette
    val fenrirApp = uiState.fenrirAlgizApp
    val fenrirInstalled = uiState.installedApps[FenrirRemoteClient.DEFAULT_FENRIR_PACKAGE]
    val fenrirDownload = fenrirApp?.let { uiState.downloads[it.id] }
    val fenrirInstallTask = fenrirApp?.let {
        uiState.installStates[it.id] ?: uiState.installStates[it.packageName]
    }
    val updates = uiState.availableUpdates
    val otherUpdates = updates.filterNot { it.packageName == FenrirRemoteClient.DEFAULT_FENRIR_PACKAGE }
    val installed = uiState.installedVaultApps
    val activeDownloads = uiState.downloads.values.filter {
        (it.phase == DownloadPhase.DOWNLOADING || it.phase == DownloadPhase.VERIFYING) &&
            it.packageName != FenrirRemoteClient.DEFAULT_FENRIR_PACKAGE
    }
    val timeFormat = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }
    val lastCheckText = remember(uiState.backendConfig.lastSyncEpochMs, uiState.syncStatus) {
        when {
            uiState.syncStatus == SyncStatus.SYNCING -> "Checking for updates..."
            uiState.backendConfig.lastSyncEpochMs > 0L ->
                "Last checked: ${timeFormat.format(Date(uiState.backendConfig.lastSyncEpochMs))}"
            uiState.backendConfig.mode == BackendMode.LOCAL_ONLY -> "Feed not connected yet"
            else -> "Not checked yet"
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("UPDATES & VAULT", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "${updates.size} update(s) • ${installed.size} installed",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        lastCheckText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (uiState.syncStatus == SyncStatus.ERROR) palette.danger else palette.textMuted
                    )
                }
                IconButton(
                    onClick = onSync,
                    enabled = uiState.syncStatus != SyncStatus.SYNCING
                ) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = "Check Updates",
                        tint = if (uiState.syncStatus == SyncStatus.SYNCING) palette.textMuted else palette.accent
                    )
                }
            }
        }

        // Install Permission Warning
        if (!uiState.canInstallPackages) {
            item {
                NordicCard(
                    borderColor = palette.warning.copy(alpha = 0.5f),
                    containerColor = palette.warning.copy(alpha = 0.1f)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = palette.warning)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Install Permission Required",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.warning
                            )
                            Text(
                                "Enable 'Install unknown apps' so Android lets FENRIR Manager open verified in-place updates.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    SecondaryRunicButton(
                        text = "Allow in Android Settings",
                        onClick = onOpenInstallPermission,
                        borderColor = palette.warning,
                        contentColor = palette.warning,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Sync Error Banner (distinct messaging for proxy unavailable, auth failure, empty catalogue)
        if (uiState.syncStatus == SyncStatus.ERROR && uiState.backendConfig.lastSyncError.isNotBlank()) {
            item {
                val (errTitle, errColor) = when (uiState.syncErrorKind) {
                    com.fenrir.manager.data.remote.RemoteErrorKind.PROXY_UNAVAILABLE ->
                        "Release Proxy Unavailable" to palette.warning
                    com.fenrir.manager.data.remote.RemoteErrorKind.EMPTY_CATALOGUE,
                    com.fenrir.manager.data.remote.RemoteErrorKind.NO_RELEASES ->
                        "Catalogue Is Empty" to palette.accent
                    com.fenrir.manager.data.remote.RemoteErrorKind.AUTH_REQUIRED,
                    com.fenrir.manager.data.remote.RemoteErrorKind.AUTH_INVALID,
                    com.fenrir.manager.data.remote.RemoteErrorKind.PERMISSION_DENIED ->
                        "Authentication Required" to palette.danger
                    com.fenrir.manager.data.remote.RemoteErrorKind.RATE_LIMITED ->
                        "Rate Limit Reached" to palette.warning
                    com.fenrir.manager.data.remote.RemoteErrorKind.NETWORK_ERROR ->
                        "Network Error" to palette.warning
                    else -> "Update Check Failed" to palette.danger
                }
                NordicCard(
                    borderColor = errColor.copy(alpha = 0.5f),
                    containerColor = errColor.copy(alpha = 0.1f)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = errColor, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(errTitle, style = MaterialTheme.typography.titleMedium, color = errColor)
                            Text(uiState.backendConfig.lastSyncError, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryRunicButton(
                            text = "Retry Check",
                            onClick = onSync,
                            borderColor = errColor.copy(alpha = 0.65f),
                            contentColor = errColor,
                            modifier = Modifier.weight(1f)
                        )
                        SecondaryRunicButton(
                            text = "Backend Settings",
                            onClick = onOpenAdmin,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Play Store-style Hero Dashboard Card for FENRIR ᛉ
        item {
            FenrirAlgizHeroCard(
                vaultApp = fenrirApp,
                installedInfo = fenrirInstalled,
                installState = fenrirApp?.let { uiState.installStateFor(it) }
                    ?: if (fenrirInstalled != null) InstallState.INSTALLED_UP_TO_DATE else InstallState.NOT_INSTALLED,
                downloadTask = fenrirDownload,
                installTask = fenrirInstallTask,
                backendMode = uiState.backendConfig.mode,
                hasAuthToken = uiState.backendConfig.hasAuthToken,
                isSyncing = uiState.syncStatus == SyncStatus.SYNCING,
                onConnectFeed = onConnectFenrirAlgizFeed,
                onCheckNow = onSync,
                onUpdate = { app -> onUpdateApp(app) },
                onCancelDownload = { appId -> onCancelDownload(appId) },
                onRetryInstall = { app -> onRetryInstall(app) },
                onOpenInstalled = { onOpenInstalled(FenrirRemoteClient.DEFAULT_FENRIR_PACKAGE) },
                onOpenDetails = { appId -> onOpenApp(appId) },
                onOpenAdmin = onOpenAdmin
            )
        }

        // Zero Data Loss & Platform Honesty Notice
        item {
            NordicCard(
                borderColor = palette.accent.copy(alpha = 0.2f),
                containerColor = palette.surface.copy(alpha = 0.72f)
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        Icons.Default.Shield,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Zero Data Loss Guarantee", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Updates install in-place via Android's official PackageInstaller without uninstalling or clearing app data. Login sessions, settings, files, and WebView cookies stay intact whenever the APK shares the same package ID and signing certificate. Standard Android requires your confirmation tap on each update.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textMuted
                        )
                    }
                }
            }
        }

        if (activeDownloads.isNotEmpty()) {
            item { SectionHeader(title = "Active Downloads", rune = "ᚹ") }
            items(activeDownloads, key = { "dl_${it.appId}" }) { task ->
                val app = uiState.catalogue.apps.firstOrNull { it.id == task.appId }
                NordicCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(app?.name ?: task.packageName, style = MaterialTheme.typography.titleMedium)
                        if (task.phase == DownloadPhase.DOWNLOADING) {
                            SecondaryRunicButton(text = "Cancel", onClick = { onCancelDownload(task.appId) })
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    RunicProgressBar(
                        progress = task.progressFraction,
                        indeterminate = task.phase == DownloadPhase.VERIFYING || task.totalBytes <= 0L
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (task.phase == DownloadPhase.VERIFYING) "Verifying SHA-256 & archive..."
                        else buildString {
                            append("${(task.progressFraction * 100).toInt()}%")
                            if (task.speedBytesPerSec > 0L) append(" • ${ChecksumUtils.formatFileSize(task.speedBytesPerSec)}/s")
                            if (task.resumedFromBytes > 0L) append(" • Resumed")
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        item { SectionHeader(title = "Other Available Updates", rune = "ᛏ") }
        if (otherUpdates.isEmpty()) {
            item {
                EmptyVaultView(
                    title = if (updates.isEmpty()) "All Apps Up to Date" else "No Other Updates",
                    message = if (updates.isEmpty()) {
                        "When a newer version is published in your vault or GitHub Releases feed, it will appear here with verified in-place update."
                    } else {
                        "FENRIR ᛉ update is shown in the featured panel above."
                    }
                )
            }
        } else {
            items(otherUpdates, key = { "upd_row_${it.id}" }) { app ->
                val inst = uiState.installedApps[app.packageName]
                NordicCard(onClick = { onOpenApp(app.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIconView(app = app, size = 48.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "v${inst?.versionName ?: "?"} → v${app.latestRelease.versionName}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.warning
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        PrimaryRunicButton(
                            text = "Update",
                            onClick = { onUpdateApp(app) },
                            containerColor = palette.warning
                        )
                    }
                }
            }
        }

        // Cache Storage Card
        item {
            NordicCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Cached APK Storage", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${uiState.cachedApkCount} file(s) • ${ChecksumUtils.formatFileSize(uiState.cachedApkBytes)}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    IconButton(
                        onClick = onClearCache,
                        enabled = uiState.cachedApkCount > 0
                    ) {
                        Icon(
                            Icons.Default.DeleteSweep,
                            contentDescription = "Clear APK Cache",
                            tint = if (uiState.cachedApkCount > 0) palette.warning else palette.textMuted
                        )
                    }
                }
            }
        }

        if (installed.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                SectionHeader(title = "Installed from Vault", rune = "ᛟ")
            }
            items(installed, key = { "inst_${it.id}" }) { app ->
                val inst = uiState.installedApps[app.packageName]
                NordicCard(onClick = { onOpenApp(app.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIconView(app = app, size = 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Installed v${inst?.versionName} (${inst?.versionCode})",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        SecondaryRunicButton(text = "Open", onClick = { onOpenApp(app.id) })
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun FenrirAlgizHeroCard(
    vaultApp: VaultApp?,
    installedInfo: InstalledAppInfo?,
    installState: InstallState,
    downloadTask: DownloadTaskState?,
    installTask: InstallTaskState?,
    backendMode: BackendMode,
    hasAuthToken: Boolean,
    isSyncing: Boolean,
    onConnectFeed: () -> Unit,
    onCheckNow: () -> Unit,
    onUpdate: (VaultApp) -> Unit,
    onCancelDownload: (String) -> Unit,
    onRetryInstall: (VaultApp) -> Unit,
    onOpenInstalled: () -> Unit,
    onOpenDetails: (String) -> Unit,
    onOpenAdmin: () -> Unit
) {
    val palette = FenrirThemeDefaults.palette

    val (statusLabel, statusColor) = when {
        downloadTask?.phase == DownloadPhase.DOWNLOADING -> "DOWNLOADING" to palette.accent
        downloadTask?.phase == DownloadPhase.VERIFYING -> "VERIFYING" to palette.accent
        installTask?.phase == InstallPhase.VERIFYING -> "VERIFYING CERT" to palette.accent
        installTask?.phase == InstallPhase.INSTALLING -> "INSTALLING" to palette.accent
        installTask?.phase == InstallPhase.WAITING_USER_CONFIRMATION -> "CONFIRM UPDATE" to palette.warning
        installTask?.phase == InstallPhase.FAILED -> "INSTALL BLOCKED" to palette.danger
        downloadTask?.phase == DownloadPhase.FAILED -> "DOWNLOAD FAILED" to palette.danger
        installTask?.phase == InstallPhase.SUCCEEDED -> "UPDATED" to palette.success
        installState == InstallState.UPDATE_AVAILABLE -> "UPDATE AVAILABLE" to palette.warning
        installState == InstallState.INSTALLED_UP_TO_DATE || installState == InstallState.INSTALLED_NEWER ->
            "UP TO DATE" to palette.success
        vaultApp != null && installedInfo == null -> "READY TO INSTALL" to palette.accent
        else -> "FEED UNLINKED" to palette.textMuted
    }

    NordicCard(
        borderColor = statusColor.copy(alpha = 0.45f),
        onClick = vaultApp?.let { { onOpenDetails(it.id) } }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (vaultApp != null) {
                AppIconView(app = vaultApp, size = 56.dp, cornerRadius = 14.dp)
            } else {
                Icon(
                    Icons.Default.SystemUpdate,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.accentDim)
                        .padding(12.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("FENRIR ᛉ", style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    FenrirRemoteClient.DEFAULT_FENRIR_PACKAGE,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textMuted,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    "Pinned cert: ${ApkVerifier.PINNED_FENRIR_ALGIZ_CERT_SHA256.take(16)}…",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.accent.copy(alpha = 0.85f),
                    fontFamily = FontFamily.Monospace
                )
                Spacer(Modifier.height(6.dp))
                StatusPill(statusLabel, statusColor)
            }
        }

        Spacer(Modifier.height(12.dp))
        RuneDivider(runeText = "ᛉ")
        Spacer(Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            VersionStat(
                label = "INSTALLED",
                value = installedInfo?.let { "v${it.versionName} (${it.versionCode})" } ?: "Not installed"
            )
            VersionStat(
                label = "LATEST",
                value = vaultApp?.let { "v${it.latestRelease.versionName} (${it.latestRelease.versionCode})" } ?: "—"
            )
            VersionStat(
                label = "SIZE",
                value = vaultApp?.latestRelease?.sizeBytes?.takeIf { it > 0L }?.let {
                    ChecksumUtils.formatFileSize(it)
                } ?: "—"
            )
        }

        // Download progress state
        if (downloadTask?.phase == DownloadPhase.DOWNLOADING || downloadTask?.phase == DownloadPhase.VERIFYING) {
            Spacer(Modifier.height(12.dp))
            val pct = (downloadTask.progressFraction * 100).toInt()
            RunicProgressBar(
                progress = downloadTask.progressFraction,
                indeterminate = downloadTask.phase == DownloadPhase.VERIFYING || downloadTask.totalBytes <= 0L
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (downloadTask.phase == DownloadPhase.VERIFYING) {
                    "Checking APK integrity (SHA-256)..."
                } else {
                    buildString {
                        append(if (downloadTask.totalBytes > 0L) "$pct% • " else "")
                        append(ChecksumUtils.formatFileSize(downloadTask.bytesDownloaded))
                        if (downloadTask.totalBytes > 0L) append(" / ${ChecksumUtils.formatFileSize(downloadTask.totalBytes)}")
                        if (downloadTask.speedBytesPerSec > 0L) append(" • ${ChecksumUtils.formatFileSize(downloadTask.speedBytesPerSec)}/s")
                        if (downloadTask.resumedFromBytes > 0L) append(" • Resumed")
                    }
                },
                style = MaterialTheme.typography.bodyMedium
            )
        }

        // Verification / Install status feedback banner
        if (installTask != null && installTask.phase != InstallPhase.IDLE) {
            Spacer(Modifier.height(10.dp))
            val (bgColor, icon, textColor) = when (installTask.phase) {
                InstallPhase.SUCCEEDED -> Triple(palette.success.copy(alpha = 0.12f), Icons.Default.CheckCircle, palette.success)
                InstallPhase.FAILED, InstallPhase.CANCELLED -> Triple(palette.danger.copy(alpha = 0.12f), Icons.Default.ErrorOutline, palette.danger)
                InstallPhase.WAITING_USER_CONFIRMATION -> Triple(palette.warning.copy(alpha = 0.12f), Icons.Default.SystemUpdate, palette.warning)
                else -> Triple(palette.accent.copy(alpha = 0.12f), Icons.Default.VerifiedUser, palette.accent)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(bgColor)
                    .border(1.dp, textColor.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .padding(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, contentDescription = null, tint = textColor, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        installTask.statusMessage.ifBlank { installTask.phase.name },
                        style = MaterialTheme.typography.bodyMedium,
                        color = textColor
                    )
                }
                if (installTask.verifiedCertSha256.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Cert SHA-256: ${installTask.verifiedCertSha256.take(16)}…",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = palette.textMuted
                    )
                }
                if (installTask.phase == InstallPhase.FAILED) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Existing app and all user data remain untouched.",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted
                    )
                }
            }
        } else if (downloadTask?.phase == DownloadPhase.FAILED && downloadTask.errorMessage.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.danger.copy(alpha = 0.12f))
                    .border(1.dp, palette.danger.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = palette.danger, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(downloadTask.errorMessage, style = MaterialTheme.typography.bodyMedium, color = palette.danger)
            }
        }

        // Release notes preview
        val notes = vaultApp?.latestRelease?.changelog.orEmpty()
        if (notes.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                "Release Notes • v${vaultApp?.latestRelease?.versionName}",
                style = MaterialTheme.typography.labelLarge,
                color = palette.accent
            )
            Spacer(Modifier.height(2.dp))
            Text(
                notes,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Private repository hint when unlinked or missing token
        if (vaultApp == null && backendMode == BackendMode.LOCAL_ONLY) {
            Spacer(Modifier.height(10.dp))
            Text(
                "Connect to ${FenrirRemoteClient.DEFAULT_FENRIR_REPO} to check automatically for new FENRIR ᛉ releases. If the repo is private, add a GitHub token in Admin → Backend.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textMuted
            )
        } else if (vaultApp == null && !hasAuthToken) {
            Spacer(Modifier.height(10.dp))
            Text(
                "If ${FenrirRemoteClient.DEFAULT_FENRIR_REPO} is private, add a read-only GitHub token in Admin → Backend so Manager can download releases securely.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.warning
            )
        }

        Spacer(Modifier.height(12.dp))

        // Primary action row
        when {
            vaultApp == null -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryRunicButton(
                        text = if (isSyncing) "Checking..." else if (backendMode == BackendMode.LOCAL_ONLY) "Connect Feed" else "Check Now",
                        onClick = if (backendMode == BackendMode.LOCAL_ONLY) onConnectFeed else onCheckNow,
                        enabled = !isSyncing,
                        modifier = Modifier.weight(1f)
                    )
                    if (installedInfo != null) {
                        SecondaryRunicButton(
                            text = "Open",
                            onClick = onOpenInstalled
                        )
                    } else {
                        SecondaryRunicButton(
                            text = "Token",
                            onClick = onOpenAdmin
                        )
                    }
                }
            }
            downloadTask?.phase == DownloadPhase.DOWNLOADING -> {
                SecondaryRunicButton(
                    text = "Cancel Download",
                    onClick = { onCancelDownload(vaultApp.id) },
                    borderColor = palette.danger.copy(alpha = 0.6f),
                    contentColor = palette.danger,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            installTask?.phase == InstallPhase.FAILED && installTask.isRetryable -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryRunicButton(
                        text = "Retry Install",
                        onClick = { onRetryInstall(vaultApp) },
                        containerColor = palette.warning,
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryRunicButton(
                        text = "Details",
                        onClick = { onOpenDetails(vaultApp.id) }
                    )
                }
            }
            downloadTask?.phase == DownloadPhase.FAILED -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryRunicButton(
                        text = "Retry / Resume",
                        onClick = { onUpdate(vaultApp) },
                        containerColor = palette.warning,
                        modifier = Modifier.weight(1f)
                    )
                    if (installedInfo != null) {
                        SecondaryRunicButton(text = "Open", onClick = onOpenInstalled)
                    }
                }
            }
            downloadTask?.phase == DownloadPhase.READY_TO_INSTALL && installState == InstallState.UPDATE_AVAILABLE -> {
                PrimaryRunicButton(
                    text = "Install Update (v${vaultApp.latestRelease.versionName})",
                    onClick = { onRetryInstall(vaultApp) },
                    containerColor = palette.warning,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            installState == InstallState.UPDATE_AVAILABLE -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryRunicButton(
                        text = "Update to v${vaultApp.latestRelease.versionName}",
                        onClick = { onUpdate(vaultApp) },
                        containerColor = palette.warning,
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryRunicButton(text = "Notes", onClick = { onOpenDetails(vaultApp.id) })
                }
            }
            installedInfo == null -> {
                PrimaryRunicButton(
                    text = "Install FENRIR ᛉ",
                    onClick = { onUpdate(vaultApp) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            else -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryRunicButton(
                        text = "Open App",
                        onClick = onOpenInstalled,
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryRunicButton(
                        text = if (isSyncing) "Checking..." else "Check",
                        onClick = onCheckNow,
                        enabled = !isSyncing
                    )
                }
            }
        }
    }
}

@Composable
private fun VersionStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = FenrirThemeDefaults.palette.textMuted)
        Text(value, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
