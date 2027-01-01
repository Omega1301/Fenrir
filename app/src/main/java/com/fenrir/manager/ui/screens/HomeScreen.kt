package com.fenrir.manager.ui.screens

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fenrir.manager.data.apk.ChecksumUtils
import com.fenrir.manager.data.model.BackendMode
import com.fenrir.manager.data.model.SyncStatus
import com.fenrir.manager.data.model.VaultApp
import com.fenrir.manager.ui.components.AppIconView
import com.fenrir.manager.ui.components.EmptyVaultView
import com.fenrir.manager.ui.components.FenrirWolfLogo
import com.fenrir.manager.ui.components.InstallStateBadge
import com.fenrir.manager.ui.components.NordicCard
import com.fenrir.manager.ui.components.RuneDivider
import com.fenrir.manager.ui.components.SectionHeader
import com.fenrir.manager.ui.components.StatusPill
import com.fenrir.manager.ui.state.FenrirUiState
import com.fenrir.manager.ui.theme.FenrirThemeDefaults

@Composable
fun HomeScreen(
    uiState: FenrirUiState,
    onOpenApp: (String) -> Unit,
    onOpenStoreWithCategory: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenAdmin: () -> Unit,
    onSync: () -> Unit,
    onOpenFacebook: () -> Unit = {},
    facebookAdShieldEnabled: Boolean = true
) {
    val palette = FenrirThemeDefaults.palette
    val published = uiState.publishedApps
    val featured = published.filter { it.featured }.ifEmpty { published.take(3) }
    val recentlyUpdated = published.sortedByDescending { it.updatedAtEpochMs }.take(6)
    val recentlyAdded = published.sortedByDescending { it.addedAtEpochMs }.take(6)
    val updates = uiState.availableUpdates

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Brand Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FenrirWolfLogo(size = 42.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "FENRIR",
                            style = MaterialTheme.typography.headlineMedium,
                            letterSpacing = 3.sp,
                            color = palette.textPrimary
                        )
                        Text(
                            text = if (palette.showRunes) "ᚹᚨᚢᛚᛏ • PRIVATE STORE" else "PRIVATE APP VAULT",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textMuted
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Default.Search, contentDescription = "Search", tint = palette.textPrimary)
                    }
                    Box {
                        IconButton(onClick = onOpenNotifications) {
                            Icon(
                                Icons.Default.Notifications,
                                contentDescription = "Notifications",
                                tint = palette.textPrimary
                            )
                        }
                        if (uiState.unreadNotificationsCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 8.dp, end = 8.dp)
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(palette.warning)
                            )
                        }
                    }
                }
            }
        }

        // Vault Status Overview Card
        item {
            NordicCard(
                containerColor = palette.surface.copy(alpha = 0.94f),
                borderColor = palette.accent.copy(alpha = 0.25f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        val isConnected = uiState.backendConfig.mode != BackendMode.LOCAL_ONLY &&
                            uiState.syncStatus == SyncStatus.CONNECTED
                        Icon(
                            imageVector = if (isConnected) Icons.Default.CloudDone else Icons.Default.CloudOff,
                            contentDescription = null,
                            tint = when (uiState.syncStatus) {
                                SyncStatus.CONNECTED -> palette.success
                                SyncStatus.ERROR -> palette.danger
                                SyncStatus.SYNCING -> palette.accent
                                SyncStatus.LOCAL_ONLY -> palette.textMuted
                            },
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = when (uiState.backendConfig.mode) {
                                    BackendMode.LOCAL_ONLY -> "Local Vault Mode"
                                    BackendMode.CATALOGUE_JSON -> "Remote JSON Vault"
                                    BackendMode.GITHUB_RELEASES -> "GitHub Releases Feed"
                                    BackendMode.CUSTOM_API -> "Custom API Backend"
                                },
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = when (uiState.syncStatus) {
                                    SyncStatus.SYNCING -> "Synchronizing catalogue..."
                                    SyncStatus.ERROR -> uiState.backendConfig.lastSyncError.ifBlank { "Sync failed" }
                                    SyncStatus.CONNECTED -> "Synced with remote source"
                                    SyncStatus.LOCAL_ONLY -> "Connect backend or import APKs in Admin"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (uiState.syncStatus == SyncStatus.SYNCING) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = palette.accent
                        )
                    } else if (uiState.backendConfig.mode != BackendMode.LOCAL_ONLY) {
                        IconButton(onClick = onSync) {
                            Icon(Icons.Default.Refresh, contentDescription = "Sync", tint = palette.accent)
                        }
                    } else {
                        IconButton(onClick = onOpenAdmin) {
                            Icon(Icons.Default.Shield, contentDescription = "Admin", tint = palette.accent)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                RuneDivider(runeText = "ᚦ")
                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    VaultStatCell(value = "${published.size}", label = "IN VAULT")
                    VaultStatCell(value = "${uiState.installedVaultApps.size}", label = "INSTALLED")
                    VaultStatCell(
                        value = "${updates.size}",
                        label = "UPDATES",
                        highlight = updates.isNotEmpty(),
                        onClick = onOpenUpdates
                    )
                }
            }
        }

        // Isolated Facebook WebView Module Card
        item {
            NordicCard(
                onClick = onOpenFacebook,
                borderColor = palette.accent.copy(alpha = 0.30f),
                containerColor = palette.card.copy(alpha = 0.96f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.accentDim)
                            .border(1.dp, palette.accent.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Public,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (palette.showRunes) "ᛉ Facebook Web" else "Facebook Web",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Feed • Reels • Videos • Messenger • Market",
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    StatusPill(
                        text = if (facebookAdShieldEnabled) "SHIELD ON" else "SHIELD OFF",
                        color = if (facebookAdShieldEnabled) palette.success else palette.textMuted
                    )
                }
            }
        }

        // Available Updates Highlight Banner
        if (updates.isNotEmpty()) {
            item {
                NordicCard(
                    onClick = onOpenUpdates,
                    borderColor = palette.warning.copy(alpha = 0.55f),
                    containerColor = palette.warning.copy(alpha = 0.10f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.warning.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.SystemUpdate,
                                contentDescription = null,
                                tint = palette.warning
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${updates.size} Update(s) Available",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.warning
                            )
                            Text(
                                text = updates.joinToString(", ") { it.name },
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        StatusPill("REVIEW", palette.warning)
                    }
                }
            }
        }

        // Categories Row
        item {
            SectionHeader(title = "Categories", rune = "ᚲ", actionLabel = "Browse", onAction = { onOpenStoreWithCategory("All") })
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    CategoryChip(
                        name = "All",
                        rune = "ᛟ",
                        onClick = { onOpenStoreWithCategory("All") }
                    )
                }
                items(uiState.catalogue.categories, key = { it.id }) { cat ->
                    CategoryChip(
                        name = cat.name,
                        rune = cat.rune,
                        onClick = { onOpenStoreWithCategory(cat.name) }
                    )
                }
            }
        }

        // Empty State when no apps yet
        if (published.isEmpty()) {
            item {
                EmptyVaultView(
                    title = "The Vault Awaits",
                    message = "No applications are in your FENRIR vault yet. Import a real APK directly inside Admin Panel, or connect a remote catalogue.json / GitHub Releases feed.",
                    primaryActionLabel = "Open Admin Panel",
                    onPrimaryAction = onOpenAdmin,
                    secondaryActionLabel = "Open Store Catalogue",
                    onSecondaryAction = { onOpenStoreWithCategory("All") }
                )
            }
        } else {
            // Featured Apps
            if (featured.isNotEmpty()) {
                item {
                    SectionHeader(title = "Featured", rune = "ᚠ")
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(featured, key = { "feat_${it.id}" }) { app ->
                            FeaturedAppCard(
                                app = app,
                                uiState = uiState,
                                onClick = { onOpenApp(app.id) }
                            )
                        }
                    }
                }
            }

            // Recently Updated
            item {
                SectionHeader(
                    title = "Recently Updated",
                    rune = "ᛏ",
                    actionLabel = "See All",
                    onAction = { onOpenStoreWithCategory("All") }
                )
            }
            items(recentlyUpdated, key = { "upd_${it.id}" }) { app ->
                AppListCard(app = app, uiState = uiState, onClick = { onOpenApp(app.id) })
            }

            // Recently Added
            if (recentlyAdded.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(4.dp))
                    SectionHeader(title = "Recently Added", rune = "ᚱ")
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(recentlyAdded, key = { "new_${it.id}" }) { app ->
                            CompactVaultTile(app = app, onClick = { onOpenApp(app.id) })
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun VaultStatCell(
    value: String,
    label: String,
    highlight: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val palette = FenrirThemeDefaults.palette
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = if (onClick != null) {
            Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 4.dp)
        } else {
            Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
        }
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = if (highlight) palette.warning else palette.textPrimary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlight) palette.warning else palette.textMuted
        )
    }
}

@Composable
private fun CategoryChip(name: String, rune: String, onClick: () -> Unit) {
    val palette = FenrirThemeDefaults.palette
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(palette.card)
            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (palette.showRunes) {
            Text(text = rune, color = palette.accent, fontSize = 13.sp)
            Spacer(Modifier.width(6.dp))
        }
        Text(text = name, style = MaterialTheme.typography.labelLarge, color = palette.textPrimary)
    }
}

@Composable
private fun FeaturedAppCard(
    app: VaultApp,
    uiState: FenrirUiState,
    onClick: () -> Unit
) {
    val palette = FenrirThemeDefaults.palette
    NordicCard(
        modifier = Modifier.width(250.dp),
        onClick = onClick,
        borderColor = palette.accent.copy(alpha = 0.28f),
        containerColor = palette.card
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(
                    Brush.horizontalGradient(listOf(palette.accent.copy(alpha = 0.8f), palette.border))
                )
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIconView(app = app, size = 50.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "v${app.latestRelease.versionName} • ${app.category}",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = app.shortDescription.ifBlank { app.description.ifBlank { app.packageName } },
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            InstallStateBadge(uiState.installStateFor(app))
            Text(
                text = ChecksumUtils.formatFileSize(app.latestRelease.sizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = palette.textMuted
            )
        }
    }
}

@Composable
fun AppListCard(
    app: VaultApp,
    uiState: FenrirUiState,
    onClick: () -> Unit
) {
    val palette = FenrirThemeDefaults.palette
    val state = uiState.installStateFor(app)
    val installed = uiState.installedApps[app.packageName]

    NordicCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconView(app = app, size = 52.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (installed != null) {
                        "${app.category} • v${installed.versionName} → v${app.latestRelease.versionName}"
                    } else {
                        "${app.category} • v${app.latestRelease.versionName} • ${ChecksumUtils.formatFileSize(app.latestRelease.sizeBytes)}"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (app.shortDescription.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = app.shortDescription,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textMuted.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            InstallStateBadge(state)
        }
    }
}

@Composable
private fun CompactVaultTile(app: VaultApp, onClick: () -> Unit) {
    NordicCard(
        modifier = Modifier.width(118.dp),
        onClick = onClick,
        contentPadding = PaddingValues(12.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            AppIconView(app = app, size = 48.dp)
            Spacer(Modifier.height(8.dp))
            Text(
                text = app.name,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "v${app.latestRelease.versionName}",
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        }
    }
}
