package com.fenrir.manager.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fenrir.manager.data.model.CardDensity
import com.fenrir.manager.data.model.FontStyle
import com.fenrir.manager.data.model.LauncherIconStyle
import com.fenrir.manager.data.model.NordicAccent
import com.fenrir.manager.data.model.NordicThemePreset
import com.fenrir.manager.data.model.NotificationSettings
import com.fenrir.manager.data.model.TextScaleOption
import com.fenrir.manager.data.model.ThemeSettings
import com.fenrir.manager.data.model.WallpaperStyle
import com.fenrir.manager.ui.components.NordicCard
import com.fenrir.manager.ui.components.PrimaryRunicButton
import com.fenrir.manager.ui.components.RuneDivider
import com.fenrir.manager.ui.components.SecondaryRunicButton
import com.fenrir.manager.ui.components.SectionHeader
import com.fenrir.manager.ui.state.FenrirUiState
import com.fenrir.manager.ui.theme.FenrirThemeDefaults

@Composable
fun CustomizeScreen(
    uiState: FenrirUiState,
    onUpdateTheme: (ThemeSettings) -> Unit,
    onImportWallpaper: (android.net.Uri) -> Unit,
    onSelectLauncherIcon: (LauncherIconStyle) -> Unit,
    onUpdateNotificationSettings: (NotificationSettings) -> Unit,
    onTestNotification: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onExportThemeJson: () -> String,
    onRestoreThemeJson: (String) -> Boolean,
    onShowMessage: (String) -> Unit
) {
    val palette = FenrirThemeDefaults.palette
    val theme = uiState.themeSettings
    val notif = uiState.notificationSettings
    val context = LocalContext.current
    var showRestoreDialog by remember { mutableStateOf(false) }
    var restoreText by remember { mutableStateOf("") }

    val wallpaperPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportWallpaper(uri)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("FORGE & STYLE", style = MaterialTheme.typography.headlineMedium)
            Text("Customize theme, wallpaper, icons, typography & alerts.", style = MaterialTheme.typography.bodyMedium)
        }

        // Nordic Theme Presets
        item {
            SectionHeader(title = "Nordic Themes", rune = "ᚠ")
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(NordicThemePreset.entries, key = { it.name }) { preset ->
                    val selected = theme.preset == preset
                    Column(
                        modifier = Modifier
                            .width(152.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(preset.cardHex))
                            .border(
                                if (selected) 2.dp else 1.dp,
                                if (selected) palette.accent else Color(preset.borderHex),
                                RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                val matchingAccent = NordicAccent.entries.firstOrNull { it.colorHex == preset.defaultAccentHex }
                                    ?: theme.accent
                                onUpdateTheme(theme.copy(preset = preset, accent = matchingAccent))
                            }
                            .padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(preset.rune, color = Color(preset.defaultAccentHex), fontSize = 18.sp)
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(Color(preset.defaultAccentHex))
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(preset.displayName, style = MaterialTheme.typography.labelLarge, color = Color(preset.textPrimaryHex))
                        Text(preset.subtitle, style = MaterialTheme.typography.labelSmall, color = Color(preset.textMutedHex), maxLines = 2)
                    }
                }
            }
        }

        // Accent Colors
        item {
            SectionHeader(title = "Accent Colour", rune = "ᛏ")
            Spacer(Modifier.height(6.dp))
            NordicCard {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(NordicAccent.entries, key = { it.name }) { accent ->
                        val selected = theme.accent == accent
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable { onUpdateTheme(theme.copy(accent = accent)) }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color(accent.colorHex))
                                    .border(
                                        if (selected) 3.dp else 1.dp,
                                        if (selected) Color.White else palette.border,
                                        CircleShape
                                    )
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(accent.displayName.substringBefore(" "), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        // Background & Wallpaper
        item {
            SectionHeader(title = "Background & Wallpaper", rune = "ᚹ")
            Spacer(Modifier.height(6.dp))
            NordicCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WallpaperStyle.entries.forEach { style ->
                        val selected = theme.wallpaperStyle == style
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) palette.accentDim else Color.Transparent)
                                .border(1.dp, if (selected) palette.accent else palette.border, RoundedCornerShape(10.dp))
                                .clickable {
                                    if (style == WallpaperStyle.CUSTOM_IMAGE) {
                                        wallpaperPicker.launch(arrayOf("image/*"))
                                    } else {
                                        onUpdateTheme(theme.copy(wallpaperStyle = style))
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(style.displayName, style = MaterialTheme.typography.labelLarge)
                                Text(style.subtitle, style = MaterialTheme.typography.labelSmall)
                            }
                            if (selected) {
                                Text("ACTIVE", style = MaterialTheme.typography.labelSmall, color = palette.accent)
                            }
                        }
                    }
                    if (theme.wallpaperStyle == WallpaperStyle.CUSTOM_IMAGE) {
                        Spacer(Modifier.height(4.dp))
                        Text("Wallpaper Dimming: ${(theme.wallpaperDimAlpha * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = theme.wallpaperDimAlpha,
                            onValueChange = { onUpdateTheme(theme.copy(wallpaperDimAlpha = it)) },
                            valueRange = 0.30f..0.95f,
                            colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent)
                        )
                    }
                }
            }
        }

        // Launcher App Icons
        item {
            SectionHeader(title = "Launcher App Icon", rune = "ᛟ")
            Spacer(Modifier.height(6.dp))
            NordicCard {
                Text("Switches FENRIR's home screen icon using Android activity aliases.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    LauncherIconStyle.entries.forEach { iconStyle ->
                        val selected = theme.launcherIcon == iconStyle
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectLauncherIcon(iconStyle) }
                                .padding(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(iconStyle.previewBgHex))
                                    .border(
                                        if (selected) 2.dp else 1.dp,
                                        if (selected) palette.accent else palette.border,
                                        RoundedCornerShape(14.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (iconStyle == LauncherIconStyle.RUNE) "ᚠ" else "ᛟ",
                                    color = Color(iconStyle.previewFgHex),
                                    fontSize = 22.sp
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                iconStyle.displayName.substringAfter(" "),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) palette.accent else palette.textMuted
                            )
                        }
                    }
                }
            }
        }

        // Typography & Layout
        item {
            SectionHeader(title = "Typography & Layout", rune = "ᛉ")
            Spacer(Modifier.height(6.dp))
            NordicCard {
                Text("Font Style", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FontStyle.entries.forEach { font ->
                        OptionChip(
                            label = font.displayName.substringAfter(" "),
                            selected = theme.fontStyle == font,
                            onClick = { onUpdateTheme(theme.copy(fontStyle = font)) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Text Size", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextScaleOption.entries.forEach { scale ->
                        OptionChip(
                            label = scale.displayName,
                            selected = theme.textScale == scale,
                            onClick = { onUpdateTheme(theme.copy(textScale = scale)) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Card Density", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CardDensity.entries.forEach { d ->
                        OptionChip(
                            label = d.displayName,
                            selected = theme.cardDensity == d,
                            onClick = { onUpdateTheme(theme.copy(cardDensity = d)) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                RuneToggleRow(
                    title = "Ancient Rune Decorations",
                    subtitle = "Show subtle Elder Futhark glyphs & dividers",
                    checked = theme.showRuneDecorations,
                    onCheckedChange = { onUpdateTheme(theme.copy(showRuneDecorations = it)) }
                )
            }
        }

        // Save & Restore Theme Preset
        item {
            SectionHeader(title = "Save & Restore Preset", rune = "ᚱ")
            Spacer(Modifier.height(6.dp))
            NordicCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryRunicButton(
                        text = "Copy Preset",
                        onClick = {
                            val json = onExportThemeJson()
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("FENRIR Theme", json))
                            onShowMessage("Theme preset JSON copied.")
                        },
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryRunicButton(
                        text = "Restore",
                        onClick = { showRestoreDialog = true },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                SecondaryRunicButton(
                    text = "Reset to Default Obsidian",
                    onClick = {
                        onUpdateTheme(ThemeSettings())
                        onShowMessage("Default Fenrir Obsidian theme restored.")
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Notification Preferences
        item {
            SectionHeader(title = "Notification Preferences", rune = "ᚦ")
            Spacer(Modifier.height(6.dp))
            NordicCard {
                if (!uiState.hasNotificationPermission) {
                    PrimaryRunicButton(
                        text = "Allow Notification Permission",
                        onClick = onRequestNotificationPermission,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                }
                RuneToggleRow("New Apps", "Alert when new apps enter your vault", notif.newAppAlerts) {
                    onUpdateNotificationSettings(notif.copy(newAppAlerts = it))
                }
                RuneToggleRow("App Updates", "Alert when installed apps have updates", notif.updateAlerts) {
                    onUpdateNotificationSettings(notif.copy(updateAlerts = it))
                }
                RuneToggleRow("Announcements", "Release notes & broadcast notices", notif.releaseAnnouncements) {
                    onUpdateNotificationSettings(notif.copy(releaseAnnouncements = it))
                }
                RuneToggleRow("Download Complete", "Notify after APK verification finishes", notif.downloadAlerts) {
                    onUpdateNotificationSettings(notif.copy(downloadAlerts = it))
                }
                Spacer(Modifier.height(8.dp))
                RuneDivider(runeText = "·")
                Spacer(Modifier.height(8.dp))
                Text("Background Update Check Interval", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Off", 6 to "6h", 12 to "12h", 24 to "24h").forEach { (hours, label) ->
                        OptionChip(
                            label = label,
                            selected = notif.backgroundCheckHours == hours,
                            onClick = { onUpdateNotificationSettings(notif.copy(backgroundCheckHours = hours)) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                SecondaryRunicButton(
                    text = "Send Test Notification",
                    onClick = onTestNotification,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showRestoreDialog) {
        AlertDialog(
            onDismissRequest = { showRestoreDialog = false },
            containerColor = palette.surface,
            title = { Text("Restore Theme JSON", color = palette.textPrimary) },
            text = {
                OutlinedTextField(
                    value = restoreText,
                    onValueChange = { restoreText = it },
                    placeholder = { Text("Paste exported theme JSON...") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (onRestoreThemeJson(restoreText)) {
                        showRestoreDialog = false
                        restoreText = ""
                    }
                }) {
                    Text("Apply", color = palette.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreDialog = false }) {
                    Text("Cancel", color = palette.textMuted)
                }
            }
        )
    }
}

@Composable
private fun OptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = FenrirThemeDefaults.palette
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) palette.accent else palette.surface)
            .border(1.dp, if (selected) palette.accent else palette.border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) palette.background else palette.textPrimary
        )
    }
}

@Composable
private fun RuneToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = FenrirThemeDefaults.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.background,
                checkedTrackColor = palette.accent,
                uncheckedThumbColor = palette.textMuted,
                uncheckedTrackColor = palette.surface
            )
        )
    }
}
