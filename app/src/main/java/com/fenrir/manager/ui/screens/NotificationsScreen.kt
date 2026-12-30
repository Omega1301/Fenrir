package com.fenrir.manager.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.fenrir.manager.data.model.NotificationType
import com.fenrir.manager.ui.components.EmptyVaultView
import com.fenrir.manager.ui.components.NordicCard
import com.fenrir.manager.ui.components.SecondaryRunicButton
import com.fenrir.manager.ui.state.FenrirUiState
import com.fenrir.manager.ui.theme.FenrirThemeDefaults
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun NotificationsScreen(
    uiState: FenrirUiState,
    onBack: () -> Unit,
    onMarkAllRead: () -> Unit,
    onClearAll: () -> Unit,
    onMarkRead: (String) -> Unit,
    onRequestPermission: () -> Unit
) {
    val palette = FenrirThemeDefaults.palette
    val fmt = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = palette.textPrimary)
                    }
                    Text("NOTIFICATIONS", style = MaterialTheme.typography.headlineMedium)
                }
                Row {
                    IconButton(onClick = onMarkAllRead, enabled = uiState.unreadNotificationsCount > 0) {
                        Icon(Icons.Default.DoneAll, contentDescription = "Mark all read", tint = palette.accent)
                    }
                    IconButton(onClick = onClearAll, enabled = uiState.notifications.isNotEmpty()) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "Clear", tint = palette.textMuted)
                    }
                }
            }
        }

        if (!uiState.hasNotificationPermission) {
            item {
                NordicCard(borderColor = palette.warning.copy(alpha = 0.5f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = palette.warning)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable System Alerts", style = MaterialTheme.typography.titleMedium, color = palette.warning)
                            Text("Allow notifications to get update and new release alerts.", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    SecondaryRunicButton(
                        text = "Allow Notifications",
                        onClick = onRequestPermission,
                        borderColor = palette.warning,
                        contentColor = palette.warning,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (uiState.notifications.isEmpty()) {
            item {
                EmptyVaultView(
                    title = "Quiet Across the Realms",
                    message = "New app releases, available updates, and admin announcements will appear here."
                )
            }
        } else {
            items(uiState.notifications, key = { it.id }) { item ->
                val icon = when (item.type) {
                    NotificationType.UPDATE_AVAILABLE -> Icons.Default.SystemUpdate
                    NotificationType.NEW_APP, NotificationType.RELEASE -> Icons.Default.NewReleases
                    NotificationType.ANNOUNCEMENT -> Icons.Default.Campaign
                    NotificationType.DOWNLOAD_STATUS -> Icons.Default.NotificationsActive
                }
                val tint = when (item.type) {
                    NotificationType.UPDATE_AVAILABLE -> palette.warning
                    NotificationType.NEW_APP -> palette.success
                    else -> palette.accent
                }

                NordicCard(
                    onClick = { onMarkRead(item.id) },
                    borderColor = if (!item.read) tint.copy(alpha = 0.45f) else palette.border
                ) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(item.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                if (!item.read) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(tint)
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(item.body, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(fmt.format(Date(item.timestampEpochMs)), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}
