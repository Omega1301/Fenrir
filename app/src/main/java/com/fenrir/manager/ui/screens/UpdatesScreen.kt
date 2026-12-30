package com.fenrir.manager.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fenrir.manager.data.apk.ChecksumUtils
import com.fenrir.manager.data.model.DownloadPhase
import com.fenrir.manager.data.model.VaultApp
import com.fenrir.manager.ui.components.AppIconView
import com.fenrir.manager.ui.components.EmptyVaultView
import com.fenrir.manager.ui.components.NordicCard
import com.fenrir.manager.ui.components.PrimaryRunicButton
import com.fenrir.manager.ui.components.RunicProgressBar
import com.fenrir.manager.ui.components.SecondaryRunicButton
import com.fenrir.manager.ui.components.SectionHeader
import com.fenrir.manager.ui.state.FenrirUiState
import com.fenrir.manager.ui.theme.FenrirThemeDefaults

@Composable
fun UpdatesScreen(
    uiState: FenrirUiState,
    onOpenApp: (String) -> Unit,
    onUpdateApp: (VaultApp) -> Unit,
    onSync: () -> Unit,
    onClearCache: () -> Unit
) {
    val palette = FenrirThemeDefaults.palette
    val updates = uiState.availableUpdates
    val installed = uiState.installedVaultApps
    val activeDownloads = uiState.downloads.values.filter {
        it.phase == DownloadPhase.DOWNLOADING || it.phase == DownloadPhase.VERIFYING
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
                Column {
                    Text("UPDATES & VAULT", style = MaterialTheme.typography.headlineMedium)
                    Text("${updates.size} update(s) • ${installed.size} installed", style = MaterialTheme.typography.bodyMedium)
                }
                IconButton(onClick = onSync) {
                    Icon(Icons.Default.Refresh, contentDescription = "Check Updates", tint = palette.accent)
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

        if (activeDownloads.isNotEmpty()) {
            item { SectionHeader(title = "Active Downloads", rune = "ᚹ") }
            items(activeDownloads, key = { "dl_${it.appId}" }) { task ->
                val app = uiState.catalogue.apps.firstOrNull { it.id == task.appId }
                NordicCard {
                    Text(app?.name ?: task.packageName, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    RunicProgressBar(
                        progress = task.progressFraction,
                        indeterminate = task.phase == DownloadPhase.VERIFYING || task.totalBytes <= 0L
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (task.phase == DownloadPhase.VERIFYING) "Verifying SHA-256..."
                        else "${(task.progressFraction * 100).toInt()}% • ${ChecksumUtils.formatFileSize(task.speedBytesPerSec)}/s",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        item { SectionHeader(title = "Available Updates", rune = "ᛏ") }
        if (updates.isEmpty()) {
            item {
                EmptyVaultView(
                    title = "All Apps Up to Date",
                    message = "When a newer version is published in your vault or remote feed, it will appear here with one-tap update."
                )
            }
        } else {
            items(updates, key = { "upd_row_${it.id}" }) { app ->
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

        if (installed.isNotEmpty()) {
            item {
                Spacer(Modifier.height(6.dp))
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
                            Text("Installed v${inst?.versionName}", style = MaterialTheme.typography.bodyMedium)
                        }
                        SecondaryRunicButton(text = "Open", onClick = { onOpenApp(app.id) })
                    }
                }
            }
        }
    }
}
