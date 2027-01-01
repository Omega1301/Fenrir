package com.fenrir.manager.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.fenrir.manager.data.apk.ChecksumUtils
import com.fenrir.manager.data.model.DownloadPhase
import com.fenrir.manager.data.model.InstallPhase
import com.fenrir.manager.data.model.InstallState
import com.fenrir.manager.data.model.VaultApp
import com.fenrir.manager.ui.components.AppIconView
import com.fenrir.manager.ui.components.FullscreenScreenshotViewer
import com.fenrir.manager.ui.components.InstallStateBadge
import com.fenrir.manager.ui.components.NordicCard
import com.fenrir.manager.ui.components.PrimaryRunicButton
import com.fenrir.manager.ui.components.RuneDivider
import com.fenrir.manager.ui.components.RunicProgressBar
import com.fenrir.manager.ui.components.SecondaryRunicButton
import com.fenrir.manager.ui.components.SectionHeader
import com.fenrir.manager.ui.components.StatusPill
import com.fenrir.manager.ui.state.FenrirUiState
import com.fenrir.manager.ui.theme.FenrirThemeDefaults
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AppDetailScreen(
    app: VaultApp,
    uiState: FenrirUiState,
    hasLocalApk: Boolean,
    onBack: () -> Unit,
    onDownloadOrRetry: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstall: () -> Unit,
    onOpenInstalled: () -> Unit,
    onUninstall: () -> Unit,
    onVerifyChecksum: () -> Unit,
    onOpenInstallPermission: () -> Unit,
    onCopiedMessage: (String) -> Unit
) {
    val palette = FenrirThemeDefaults.palette
    val context = LocalContext.current
    val installState = uiState.installStateFor(app)
    val installed = uiState.installedApps[app.packageName]
    val dl = uiState.downloads[app.id]
    val release = app.latestRelease
    var fullscreenImage by remember { mutableStateOf<Any?>(null) }

    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }

    val screenshots: List<Any> = remember(app) {
        val local = app.localScreenshotPaths
            .map { File(it) }
            .filter { it.exists() }
            .map { Uri.fromFile(it) }
        val remote = app.screenshotUrls.filter { it.isNotBlank() }
        local + remote
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = palette.textPrimary)
                }
                Text(
                    text = "APP DETAILS",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textMuted
                )
            }
        }

        // Hero Header
        item {
            NordicCard(borderColor = palette.accent.copy(alpha = 0.25f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIconView(app = app, size = 72.dp, cornerRadius = 18.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(app.name, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(app.developer, style = MaterialTheme.typography.bodyMedium, color = palette.accent)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            InstallStateBadge(installState)
                            StatusPill(app.category.uppercase(), palette.textMuted)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                RuneDivider(runeText = "ᚹ")
                Spacer(Modifier.height(12.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    MetaMini("VERSION", "v${release.versionName}")
                    MetaMini("SIZE", ChecksumUtils.formatFileSize(release.sizeBytes))
                    MetaMini("UPDATED", dateFormat.format(Date(app.updatedAtEpochMs)))
                    MetaMini("MIN SDK", "API ${release.minAndroidSdk}")
                }
            }
        }

        // Install Permission Warning if needed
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
                            Text("Install Permission Needed", style = MaterialTheme.typography.titleMedium, color = palette.warning)
                            Text("Allow 'Install unknown apps' in Android settings to install APKs from FENRIR.", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    SecondaryRunicButton(
                        text = "Grant Permission",
                        onClick = onOpenInstallPermission,
                        borderColor = palette.warning,
                        contentColor = palette.warning,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Action & Download Progress Card
        item {
            NordicCard {
                when (dl?.phase) {
                    DownloadPhase.DOWNLOADING -> {
                        val pct = (dl.progressFraction * 100).toInt()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Downloading APK...", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (dl.totalBytes > 0) "$pct%" else ChecksumUtils.formatFileSize(dl.bytesDownloaded),
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.accent
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        RunicProgressBar(
                            progress = dl.progressFraction,
                            indeterminate = dl.totalBytes <= 0L
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = buildString {
                                append(ChecksumUtils.formatFileSize(dl.bytesDownloaded))
                                if (dl.totalBytes > 0) append(" / ${ChecksumUtils.formatFileSize(dl.totalBytes)}")
                                if (dl.speedBytesPerSec > 0) append(" • ${ChecksumUtils.formatFileSize(dl.speedBytesPerSec)}/s")
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(12.dp))
                        SecondaryRunicButton(
                            text = "Cancel Download",
                            onClick = onCancelDownload,
                            borderColor = palette.danger.copy(alpha = 0.6f),
                            contentColor = palette.danger,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    DownloadPhase.VERIFYING -> {
                        Text("Verifying SHA-256 Checksum...", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        RunicProgressBar(progress = 1f, indeterminate = true)
                    }

                    else -> {
                        val installTask = uiState.installStates[app.id] ?: uiState.installStates[app.packageName]
                        if (installTask != null && installTask.phase != InstallPhase.IDLE) {
                            val tint = when (installTask.phase) {
                                InstallPhase.SUCCEEDED -> palette.success
                                InstallPhase.FAILED, InstallPhase.CANCELLED -> palette.danger
                                InstallPhase.WAITING_USER_CONFIRMATION -> palette.warning
                                else -> palette.accent
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(tint.copy(alpha = 0.12f))
                                    .border(1.dp, tint.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                    .padding(10.dp)
                            ) {
                                Text(
                                    installTask.statusMessage.ifBlank { installTask.phase.name },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = tint
                                )
                                if (installTask.verifiedCertSha256.isNotBlank()) {
                                    Text(
                                        "Cert: ${installTask.verifiedCertSha256.take(16)}…",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = palette.textMuted
                                    )
                                }
                                if (installTask.phase == InstallPhase.FAILED) {
                                    Text(
                                        "Existing app and user data remain safe.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.textMuted
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                        }

                        if (dl?.phase == DownloadPhase.FAILED && dl.errorMessage.isNotBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.danger.copy(alpha = 0.12f))
                                    .border(1.dp, palette.danger.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = palette.danger, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(dl.errorMessage, style = MaterialTheme.typography.bodyMedium, color = palette.danger)
                            }
                            Spacer(Modifier.height(10.dp))
                        }

                        if (installState == InstallState.INSTALLED_UP_TO_DATE || installState == InstallState.INSTALLED_NEWER) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                PrimaryRunicButton(
                                    text = "Open App",
                                    onClick = onOpenInstalled,
                                    modifier = Modifier.weight(1f)
                                )
                                SecondaryRunicButton(
                                    text = "Reinstall",
                                    onClick = if (hasLocalApk) onInstall else onDownloadOrRetry,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        } else if (hasLocalApk || dl?.phase == DownloadPhase.READY_TO_INSTALL) {
                            PrimaryRunicButton(
                                text = if (installState == InstallState.UPDATE_AVAILABLE) "Install Update" else "Install APK",
                                onClick = onInstall,
                                modifier = Modifier.fillMaxWidth(),
                                containerColor = if (installState == InstallState.UPDATE_AVAILABLE) palette.warning else palette.accent
                            )
                        } else {
                            PrimaryRunicButton(
                                text = when {
                                    dl?.phase == DownloadPhase.FAILED -> "Retry Download"
                                    installState == InstallState.UPDATE_AVAILABLE -> "Download Update (v${release.versionName})"
                                    else -> "Download APK"
                                },
                                onClick = onDownloadOrRetry,
                                modifier = Modifier.fillMaxWidth(),
                                enabled = release.apkUrl.isNotBlank() || release.localApkPath.isNotBlank()
                            )
                        }

                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (hasLocalApk || dl?.phase == DownloadPhase.READY_TO_INSTALL) {
                                SecondaryRunicButton(
                                    text = "Verify SHA-256",
                                    onClick = onVerifyChecksum,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (installed != null) {
                                SecondaryRunicButton(
                                    text = "Uninstall",
                                    onClick = onUninstall,
                                    borderColor = palette.danger.copy(alpha = 0.5f),
                                    contentColor = palette.danger,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Screenshots Carousel
        if (screenshots.isNotEmpty()) {
            item {
                SectionHeader(title = "Screenshots", rune = "ᛉ")
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(screenshots) { model ->
                        AsyncImage(
                            model = model,
                            contentDescription = "Screenshot",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .width(170.dp)
                                .height(300.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                                .clickable { fullscreenImage = model }
                        )
                    }
                }
            }
        }

        // About & Changelog
        item {
            SectionHeader(title = "About", rune = "ᚠ")
            Spacer(Modifier.height(6.dp))
            NordicCard {
                Text(
                    text = app.description.ifBlank { app.shortDescription.ifBlank { "No description provided yet." } },
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }

        if (release.changelog.isNotBlank()) {
            item {
                SectionHeader(title = "What's New in v${release.versionName}", rune = "ᛏ")
                Spacer(Modifier.height(6.dp))
                NordicCard(borderColor = palette.accent.copy(alpha = 0.2f)) {
                    Text(text = release.changelog, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }

        // Version History
        if (app.releaseHistory.isNotEmpty()) {
            item {
                SectionHeader(title = "Release History", rune = "ᚱ")
                Spacer(Modifier.height(6.dp))
                NordicCard {
                    app.releaseHistory.forEachIndexed { idx, old ->
                        if (idx > 0) {
                            Spacer(Modifier.height(10.dp))
                            RuneDivider(runeText = "·")
                            Spacer(Modifier.height(10.dp))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("v${old.versionName} (${old.versionCode})", style = MaterialTheme.typography.titleMedium)
                            Text(dateFormat.format(Date(old.releasedAtEpochMs)), style = MaterialTheme.typography.labelSmall)
                        }
                        if (old.changelog.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(old.changelog, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        // Technical / Integrity Card
        item {
            SectionHeader(title = "Package & Integrity", rune = "ᚦ")
            Spacer(Modifier.height(6.dp))
            NordicCard {
                TechRow("Package ID", app.packageName)
                TechRow("Version Code", "${release.versionCode}")
                TechRow("Installed Version", installed?.let { "v${it.versionName} (${it.versionCode})" } ?: "Not installed")
                TechRow("Source", if (app.sourceType.name == "LOCAL") "Local Vault APK" else "Remote Backend")
                if (release.sha256.isNotBlank() || dl?.verifiedSha256?.isNotBlank() == true) {
                    val hash = release.sha256.ifBlank { dl?.verifiedSha256.orEmpty() }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val icon = when (dl?.checksumMatched) {
                                true -> Icons.Default.VerifiedUser
                                false -> Icons.Default.ErrorOutline
                                null -> Icons.Default.CheckCircle
                            }
                            val tint = when (dl?.checksumMatched) {
                                true -> palette.success
                                false -> palette.danger
                                null -> palette.textMuted
                            }
                            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = when (dl?.checksumMatched) {
                                    true -> "SHA-256 VERIFIED"
                                    false -> "SHA-256 MISMATCH"
                                    null -> "SHA-256 CHECKSUM"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = tint
                            )
                        }
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("SHA-256", hash))
                                onCopiedMessage("SHA-256 copied.")
                            },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy SHA-256", tint = palette.accent, modifier = Modifier.size(16.dp))
                        }
                    }
                    Text(
                        text = hash,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textPrimary.copy(alpha = 0.85f)
                    )
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    fullscreenImage?.let { img ->
        FullscreenScreenshotViewer(imageModel = img, onDismiss = { fullscreenImage = null })
    }
}

@Composable
private fun MetaMini(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.labelLarge)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun TechRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
