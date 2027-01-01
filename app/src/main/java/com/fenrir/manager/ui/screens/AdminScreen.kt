package com.fenrir.manager.ui.screens

import android.net.Uri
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fenrir.manager.data.apk.ChecksumUtils
import com.fenrir.manager.data.apk.InspectedApk
import com.fenrir.manager.data.model.AppRelease
import com.fenrir.manager.data.model.AppSource
import com.fenrir.manager.data.model.BackendConfig
import com.fenrir.manager.data.model.BackendMode
import com.fenrir.manager.data.model.VaultApp
import com.fenrir.manager.ui.components.AppIconView
import com.fenrir.manager.ui.components.FenrirWolfLogo
import com.fenrir.manager.ui.components.NordicCard
import com.fenrir.manager.ui.components.PrimaryRunicButton
import com.fenrir.manager.ui.components.RuneDivider
import com.fenrir.manager.ui.components.SecondaryRunicButton
import com.fenrir.manager.ui.components.SectionHeader
import com.fenrir.manager.ui.components.StatusPill
import com.fenrir.manager.ui.state.FenrirUiState
import com.fenrir.manager.ui.theme.FenrirThemeDefaults
import kotlinx.coroutines.launch
import java.util.UUID

private enum class AdminSection(val label: String) {
    APPS("Apps"),
    CATEGORIES("Categories"),
    BACKEND("Backend"),
    ANNOUNCE("Notify")
}

@Composable
fun AdminScreen(
    uiState: FenrirUiState,
    onSetupPasscode: (String, String) -> Unit,
    onUnlock: (String) -> Unit,
    onLock: () -> Unit,
    onChangePasscode: (String, String) -> Unit,
    onInspectApk: suspend (Uri) -> Result<InspectedApk>,
    onCopyIcon: suspend (Uri) -> Result<String>,
    onCopyScreenshots: suspend (List<Uri>) -> Result<List<String>>,
    onSaveApp: (VaultApp, Boolean) -> Unit,
    onTogglePublished: (String) -> Unit,
    onDeleteApp: (String, Boolean) -> Unit,
    onAddCategory: (String, String) -> Unit,
    onRemoveCategory: (String) -> Unit,
    onSaveBackend: (BackendConfig, String?) -> Unit,
    onSyncNow: () -> Unit,
    onExportCatalogue: (Uri) -> Unit,
    onImportCatalogue: (Uri) -> Unit,
    onPublishAnnouncement: (String, String, String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    if (!uiState.isAdminUnlocked) {
        AdminAuthGate(
            isPasscodeSet = uiState.isAdminPasscodeSet,
            error = uiState.adminAuthError,
            onSetup = onSetupPasscode,
            onUnlock = onUnlock
        )
        return
    }

    val palette = FenrirThemeDefaults.palette
    val scope = rememberCoroutineScope()
    var activeSection by remember { mutableStateOf(AdminSection.APPS) }
    var editingApp by remember { mutableStateOf<VaultApp?>(null) }
    var showAppEditor by remember { mutableStateOf(false) }
    var isNewReleaseMode by remember { mutableStateOf(false) }
    var deleteCandidate by remember { mutableStateOf<VaultApp?>(null) }
    var showChangePassDialog by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) onExportCatalogue(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportCatalogue(uri)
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = palette.accent, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("ADMIN VAULT", style = MaterialTheme.typography.headlineMedium)
                        Text("${uiState.catalogue.apps.size} total app(s)", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Row {
                    IconButton(onClick = { showChangePassDialog = true }) {
                        Icon(Icons.Default.LockOpen, contentDescription = "Change Passcode", tint = palette.textMuted)
                    }
                    IconButton(onClick = onLock) {
                        Icon(Icons.Default.Lock, contentDescription = "Lock Admin", tint = palette.accent)
                    }
                }
            }
        }

        // Section Switcher
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AdminSection.entries, key = { it.name }) { section ->
                    val selected = activeSection == section
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) palette.accent else palette.card)
                            .border(1.dp, if (selected) palette.accent else palette.border, RoundedCornerShape(10.dp))
                            .clickable { activeSection = section }
                            .padding(horizontal = 16.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = section.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) palette.background else palette.textPrimary
                        )
                    }
                }
            }
        }

        when (activeSection) {
            AdminSection.APPS -> {
                item {
                    PrimaryRunicButton(
                        text = "+ Add App / Import APK",
                        onClick = {
                            editingApp = null
                            isNewReleaseMode = false
                            showAppEditor = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryRunicButton(
                            text = "Export JSON",
                            onClick = { exportLauncher.launch("catalogue.json") },
                            modifier = Modifier.weight(1f)
                        )
                        SecondaryRunicButton(
                            text = "Import JSON",
                            onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                item { SectionHeader(title = "Manage Applications", rune = "ᚠ") }
                if (uiState.catalogue.apps.isEmpty()) {
                    item {
                        NordicCard {
                            Text(
                                "No apps added yet. Tap '+ Add App / Import APK' to import a real .apk file from your phone or register a remote HTTPS release.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                } else {
                    items(uiState.catalogue.apps, key = { "adm_${it.id}" }) { app ->
                        NordicCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AppIconView(app = app, size = 46.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(app.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("v${app.latestRelease.versionName} • ${app.packageName}", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Spacer(Modifier.height(4.dp))
                                    StatusPill(
                                        text = if (app.published) "PUBLISHED" else "HIDDEN",
                                        color = if (app.published) palette.success else palette.warning
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                IconButton(onClick = {
                                    editingApp = app
                                    isNewReleaseMode = false
                                    showAppEditor = true
                                }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit", tint = palette.accent)
                                }
                                IconButton(onClick = {
                                    editingApp = app
                                    isNewReleaseMode = true
                                    showAppEditor = true
                                }) {
                                    Icon(Icons.Default.NewReleases, contentDescription = "New Release", tint = palette.warning)
                                }
                                IconButton(onClick = { onTogglePublished(app.id) }) {
                                    Icon(
                                        if (app.published) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                        contentDescription = "Toggle Publish",
                                        tint = palette.textPrimary
                                    )
                                }
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = { deleteCandidate = app }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = palette.danger)
                                }
                            }
                        }
                    }
                }
            }

            AdminSection.CATEGORIES -> {
                item {
                    CategoryManagerCard(
                        categories = uiState.catalogue.categories,
                        onAdd = onAddCategory,
                        onRemove = onRemoveCategory
                    )
                }
            }

            AdminSection.BACKEND -> {
                item {
                    BackendConfigCard(
                        config = uiState.backendConfig,
                        onSave = onSaveBackend,
                        onSyncNow = onSyncNow
                    )
                }
            }

            AdminSection.ANNOUNCE -> {
                item {
                    AnnouncementCard(onPublish = onPublishAnnouncement)
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showAppEditor) {
        AppEditorDialog(
            initial = editingApp,
            isNewReleaseMode = isNewReleaseMode,
            categories = uiState.catalogue.categories.map { it.name },
            onDismiss = { showAppEditor = false },
            onInspectApk = { uri ->
                val res = onInspectApk(uri)
                res.onFailure { onShowMessage(it.message ?: "APK import failed.") }
                res
            },
            onCopyIcon = { uri ->
                val res = onCopyIcon(uri)
                res.onFailure { onShowMessage(it.message ?: "Icon import failed.") }
                res
            },
            onCopyScreenshots = { uris ->
                val res = onCopyScreenshots(uris)
                res.onFailure { onShowMessage(it.message ?: "Screenshot import failed.") }
                res
            },
            onSave = { saved, isNewRel ->
                onSaveApp(saved, isNewRel)
                showAppEditor = false
            }
        )
    }

    deleteCandidate?.let { target ->
        var deleteFile by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            containerColor = palette.surface,
            title = { Text("Remove ${target.name}?", color = palette.textPrimary) },
            text = {
                Column {
                    Text("This removes the app from your local vault catalogue.", color = palette.textMuted)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = deleteFile,
                            onCheckedChange = { deleteFile = it },
                            colors = CheckboxDefaults.colors(checkedColor = palette.accent)
                        )
                        Text("Also delete cached APK file", color = palette.textPrimary)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteApp(target.id, deleteFile)
                    deleteCandidate = null
                }) { Text("Delete", color = palette.danger) }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text("Cancel", color = palette.textMuted)
                }
            }
        )
    }

    if (showChangePassDialog) {
        var current by remember { mutableStateOf("") }
        var next by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showChangePassDialog = false },
            containerColor = palette.surface,
            title = { Text("Change Admin Passcode", color = palette.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = current,
                        onValueChange = { current = it },
                        label = { Text("Current passcode") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = next,
                        onValueChange = { next = it },
                        label = { Text("New passcode (min 4 chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onChangePasscode(current, next)
                    showChangePassDialog = false
                }) { Text("Update", color = palette.accent) }
            },
            dismissButton = {
                TextButton(onClick = { showChangePassDialog = false }) {
                    Text("Cancel", color = palette.textMuted)
                }
            }
        )
    }
}

@Composable
private fun AdminAuthGate(
    isPasscodeSet: Boolean,
    error: String,
    onSetup: (String, String) -> Unit,
    onUnlock: (String) -> Unit
) {
    val palette = FenrirThemeDefaults.palette
    var pass by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        FenrirWolfLogo(size = 64.dp)
        Spacer(Modifier.height(14.dp))
        Text(
            text = if (isPasscodeSet) "ADMIN VAULT LOCKED" else "CREATE ADMIN KEY",
            style = MaterialTheme.typography.headlineMedium
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (isPasscodeSet) {
                "Enter your owner passcode to manage apps, releases, and backend settings."
            } else {
                "Set a local owner passcode to protect your Admin Panel. It is stored hashed using PBKDF2."
            },
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(20.dp))
        NordicCard(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = pass,
                onValueChange = { pass = it },
                label = { Text(if (isPasscodeSet) "Passcode" else "New Passcode") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.border,
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary
                )
            )
            if (!isPasscodeSet) {
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text("Confirm Passcode") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.border,
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary
                    )
                )
            }
            if (error.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(error, style = MaterialTheme.typography.bodyMedium, color = palette.danger)
            }
            Spacer(Modifier.height(16.dp))
            PrimaryRunicButton(
                text = if (isPasscodeSet) "Unlock Admin" else "Create & Enter",
                onClick = {
                    if (isPasscodeSet) onUnlock(pass) else onSetup(pass, confirm)
                    pass = ""
                    confirm = ""
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun AppEditorDialog(
    initial: VaultApp?,
    isNewReleaseMode: Boolean,
    categories: List<String>,
    onDismiss: () -> Unit,
    onInspectApk: suspend (Uri) -> Result<InspectedApk>,
    onCopyIcon: suspend (Uri) -> Result<String>,
    onCopyScreenshots: suspend (List<Uri>) -> Result<List<String>>,
    onSave: (VaultApp, Boolean) -> Unit
) {
    val palette = FenrirThemeDefaults.palette
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var pkg by remember { mutableStateOf(initial?.packageName.orEmpty()) }
    var developer by remember { mutableStateOf(initial?.developer ?: "Omega1301") }
    var category by remember { mutableStateOf(initial?.category ?: categories.firstOrNull() ?: "Utilities") }
    var shortDesc by remember { mutableStateOf(initial?.shortDescription.orEmpty()) }
    var description by remember { mutableStateOf(initial?.description.orEmpty()) }
    var versionName by remember { mutableStateOf(if (isNewReleaseMode) "" else initial?.latestRelease?.versionName ?: "1.0.0") }
    var versionCode by remember { mutableStateOf(if (isNewReleaseMode) "" else initial?.latestRelease?.versionCode?.toString() ?: "1") }
    var apkUrl by remember { mutableStateOf(if (isNewReleaseMode) "" else initial?.latestRelease?.apkUrl.orEmpty()) }
    var localApkPath by remember { mutableStateOf(if (isNewReleaseMode) "" else initial?.latestRelease?.localApkPath.orEmpty()) }
    var sha256 by remember { mutableStateOf(if (isNewReleaseMode) "" else initial?.latestRelease?.sha256.orEmpty()) }
    var sizeBytes by remember { mutableStateOf(if (isNewReleaseMode) 0L else initial?.latestRelease?.sizeBytes ?: 0L) }
    var minSdk by remember { mutableStateOf(initial?.latestRelease?.minAndroidSdk ?: 23) }
    var changelog by remember { mutableStateOf(if (isNewReleaseMode) "" else initial?.latestRelease?.changelog.orEmpty()) }
    var iconUrl by remember { mutableStateOf(initial?.iconUrl.orEmpty()) }
    var localIconPath by remember { mutableStateOf(initial?.localIconPath.orEmpty()) }
    var localScreenshots by remember { mutableStateOf(initial?.localScreenshotPaths.orEmpty()) }
    var featured by remember { mutableStateOf(initial?.featured ?: false) }
    var published by remember { mutableStateOf(initial?.published ?: true) }
    var busyStatus by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf("") }

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                busyStatus = "Inspecting APK & computing SHA-256..."
                val res = onInspectApk(uri)
                res.onSuccess { info ->
                    if (name.isBlank()) name = info.appName
                    if (pkg.isBlank() || !isNewReleaseMode) pkg = info.packageName
                    versionName = info.versionName
                    versionCode = info.versionCode.toString()
                    sha256 = info.sha256
                    sizeBytes = info.sizeBytes
                    minSdk = info.minSdk
                    localApkPath = info.apkPath
                    if (localIconPath.isBlank() && info.iconPath.isNotBlank()) localIconPath = info.iconPath
                    busyStatus = "Imported ${info.appName} v${info.versionName} (${ChecksumUtils.formatFileSize(info.sizeBytes)})"
                }.onFailure {
                    busyStatus = ""
                    formError = it.message ?: "Failed to inspect APK."
                }
            }
        }
    }

    val iconPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                onCopyIcon(uri).onSuccess {
                    localIconPath = it
                    busyStatus = "Custom icon attached."
                }
            }
        }
    }

    val screenshotPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                onCopyScreenshots(uris).onSuccess { paths ->
                    localScreenshots = localScreenshots + paths
                    busyStatus = "Added ${paths.size} screenshot(s)."
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Text(
                when {
                    isNewReleaseMode -> "Publish New Release"
                    initial != null -> "Edit Application"
                    else -> "Add Application"
                },
                color = palette.textPrimary
            )
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    SecondaryRunicButton(
                        text = "Pick Local .APK File (Auto-fill)",
                        onClick = { apkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (busyStatus.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(busyStatus, style = MaterialTheme.typography.labelSmall, color = palette.success)
                    }
                    if (formError.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(formError, style = MaterialTheme.typography.labelSmall, color = palette.danger)
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryRunicButton(
                            text = "Pick Icon",
                            onClick = { iconPicker.launch(arrayOf("image/*")) },
                            modifier = Modifier.weight(1f)
                        )
                        SecondaryRunicButton(
                            text = "Screenshots (${localScreenshots.size})",
                            onClick = { screenshotPicker.launch(arrayOf("image/*")) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item { AdminField(name, { name = it }, "App Name *") }
                item { AdminField(pkg, { pkg = it }, "Package Name (com.example.app) *") }
                item { AdminField(developer, { developer = it }, "Developer / Publisher") }
                item {
                    Text("Category", style = MaterialTheme.typography.labelSmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(categories) { c ->
                            val sel = c.equals(category, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (sel) palette.accent else palette.card)
                                    .clickable { category = c }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(c, style = MaterialTheme.typography.labelSmall, color = if (sel) palette.background else palette.textPrimary)
                            }
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AdminField(versionName, { versionName = it }, "Version Name *", Modifier.weight(1f))
                        AdminField(versionCode, { versionCode = it.filter(Char::isDigit) }, "Code *", Modifier.weight(1f))
                    }
                }
                item { AdminField(apkUrl, { apkUrl = it }, "Remote APK HTTPS URL (optional if local)") }
                item { AdminField(sha256, { sha256 = it }, "SHA-256 Checksum (auto on APK import)") }
                item { AdminField(iconUrl, { iconUrl = it }, "Remote Icon URL (optional)") }
                item { AdminField(shortDesc, { shortDesc = it }, "Short Summary") }
                item { AdminField(description, { description = it }, "Full Description", maxLines = 4) }
                item { AdminField(changelog, { changelog = it }, "Changelog / What's New", maxLines = 4) }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Featured on Home", color = palette.textPrimary)
                        Switch(checked = featured, onCheckedChange = { featured = it }, colors = SwitchDefaults.colors(checkedTrackColor = palette.accent))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Published in Store", color = palette.textPrimary)
                        Switch(checked = published, onCheckedChange = { published = it }, colors = SwitchDefaults.colors(checkedTrackColor = palette.accent))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val vCode = versionCode.toLongOrNull() ?: 0L
                when {
                    name.isBlank() || pkg.isBlank() -> formError = "App Name and Package Name are required."
                    versionName.isBlank() || vCode <= 0L -> formError = "Valid Version Name and positive Version Code are required."
                    apkUrl.isBlank() && localApkPath.isBlank() -> formError = "Import an APK file or provide an HTTPS APK URL."
                    else -> {
                        val release = AppRelease(
                            versionName = versionName.trim(),
                            versionCode = vCode,
                            apkUrl = apkUrl.trim(),
                            localApkPath = localApkPath,
                            sha256 = ChecksumUtils.normalizeSha256(sha256),
                            sizeBytes = sizeBytes,
                            minAndroidSdk = minSdk,
                            changelog = changelog.trim(),
                            releasedAtEpochMs = System.currentTimeMillis()
                        )
                        val appObj = VaultApp(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            packageName = pkg.trim(),
                            name = name.trim(),
                            developer = developer.trim().ifBlank { "Omega1301" },
                            category = category,
                            shortDescription = shortDesc.trim(),
                            description = description.trim(),
                            iconUrl = iconUrl.trim(),
                            localIconPath = localIconPath,
                            screenshotUrls = initial?.screenshotUrls.orEmpty(),
                            localScreenshotPaths = localScreenshots,
                            latestRelease = release,
                            releaseHistory = initial?.releaseHistory.orEmpty(),
                            featured = featured,
                            published = published,
                            sourceType = if (apkUrl.isNotBlank()) AppSource.REMOTE else AppSource.LOCAL
                        )
                        onSave(appObj, isNewReleaseMode)
                    }
                }
            }) { Text("Save", color = palette.accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = palette.textMuted) }
        }
    )
}

@Composable
private fun CategoryManagerCard(
    categories: List<com.fenrir.manager.data.model.AppCategory>,
    onAdd: (String, String) -> Unit,
    onRemove: (String) -> Unit
) {
    val palette = FenrirThemeDefaults.palette
    var newName by remember { mutableStateOf("") }
    var newRune by remember { mutableStateOf("ᚲ") }

    NordicCard {
        Text("Manage Categories", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AdminField(newName, { newName = it }, "Category Name", Modifier.weight(1f))
            AdminField(newRune, { newRune = it.take(2) }, "Rune", Modifier.width(72.dp))
        }
        Spacer(Modifier.height(8.dp))
        PrimaryRunicButton(
            text = "Add Category",
            onClick = {
                if (newName.isNotBlank()) {
                    onAdd(newName, newRune)
                    newName = ""
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(14.dp))
        RuneDivider(runeText = "ᚲ")
        Spacer(Modifier.height(10.dp))
        categories.forEach { cat ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("${cat.rune}  ${cat.name}", style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = { onRemove(cat.id) }) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove", tint = palette.danger)
                }
            }
        }
    }
}

@Composable
private fun BackendConfigCard(
    config: BackendConfig,
    onSave: (BackendConfig, String?) -> Unit,
    onSyncNow: () -> Unit
) {
    val palette = FenrirThemeDefaults.palette
    var mode by remember(config) { mutableStateOf(config.mode) }
    var catalogueUrl by remember(config) { mutableStateOf(config.catalogueUrl) }
    var githubRepo by remember(config) { mutableStateOf(config.githubRepo) }
    var apiBaseUrl by remember(config) { mutableStateOf(config.apiBaseUrl) }
    var requireHttps by remember(config) { mutableStateOf(config.requireHttps) }
    var tokenInput by remember { mutableStateOf("") }

    NordicCard {
        Text("Backend & Storage", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        Text(
            "Connect a real zero-cost backend (GitHub Releases, raw catalogue.json, or Supabase/custom HTTPS API). API tokens are encrypted via Android Keystore.",
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(12.dp))
        BackendMode.entries.forEach { m ->
            val selected = mode == m
            val title = when (m) {
                BackendMode.LOCAL_ONLY -> "Local Vault Only"
                BackendMode.CATALOGUE_JSON -> "Remote Catalogue JSON (HTTPS)"
                BackendMode.GITHUB_RELEASES -> "GitHub Releases Feed"
                BackendMode.CUSTOM_API -> "Custom / Supabase HTTPS API"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) palette.accentDim else Color.Transparent)
                    .border(1.dp, if (selected) palette.accent else palette.border, RoundedCornerShape(10.dp))
                    .clickable { mode = m }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(title, style = MaterialTheme.typography.labelLarge)
                if (selected) Text("ON", style = MaterialTheme.typography.labelSmall, color = palette.accent)
            }
        }
        Spacer(Modifier.height(10.dp))
        when (mode) {
            BackendMode.LOCAL_ONLY -> Unit
            BackendMode.CATALOGUE_JSON -> {
                AdminField(catalogueUrl, { catalogueUrl = it }, "https://.../catalogue.json URL")
                Spacer(Modifier.height(4.dp))
                Text(
                    "Recommended for private repos: point to backend/release-proxy/catalogue.json so no GitHub token ever lives in the APK.",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.accent
                )
            }
            BackendMode.GITHUB_RELEASES -> {
                AdminField(githubRepo, { githubRepo = it }, "owner/repo (e.g. Omega1301/Fenrir-Algiz)")
                Spacer(Modifier.height(4.dp))
                Text(
                    "Note: Private GitHub repos return HTTP 404 without authentication. Use the release proxy backend (recommended) or enter a read-only Contents: Read token below (stored encrypted in Android Keystore).",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textMuted
                )
            }
            BackendMode.CUSTOM_API -> {
                AdminField(apiBaseUrl, { apiBaseUrl = it }, "API Base URL (HTTPS)")
                Spacer(Modifier.height(6.dp))
                AdminField(catalogueUrl, { catalogueUrl = it }, "Optional Catalogue JSON Endpoint")
            }
        }
        if (mode != BackendMode.LOCAL_ONLY) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = tokenInput,
                onValueChange = { tokenInput = it },
                label = { Text(if (config.hasAuthToken) "Bearer Token (saved — leave blank to keep)" else "Optional Bearer / API Token") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.border,
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary
                )
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Require HTTPS only", color = palette.textPrimary)
                Switch(checked = requireHttps, onCheckedChange = { requireHttps = it }, colors = SwitchDefaults.colors(checkedTrackColor = palette.accent))
            }
        }
        Spacer(Modifier.height(12.dp))
        PrimaryRunicButton(
            text = "Save Backend Settings",
            onClick = {
                onSave(
                    config.copy(
                        mode = mode,
                        catalogueUrl = catalogueUrl.trim(),
                        githubRepo = githubRepo.trim(),
                        apiBaseUrl = apiBaseUrl.trim(),
                        requireHttps = requireHttps
                    ),
                    tokenInput.takeIf { it.isNotBlank() }
                )
                tokenInput = ""
            },
            modifier = Modifier.fillMaxWidth()
        )
        if (mode != BackendMode.LOCAL_ONLY) {
            Spacer(Modifier.height(8.dp))
            SecondaryRunicButton(
                text = "Test & Sync Now",
                onClick = onSyncNow,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun AnnouncementCard(onPublish: (String, String, String) -> Unit) {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var pkg by remember { mutableStateOf("") }

    NordicCard {
        Text("Broadcast Announcement", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        Text("Posts to the in-app Notification Center and sends a system alert if permitted.", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
        AdminField(title, { title = it }, "Title *")
        Spacer(Modifier.height(8.dp))
        AdminField(body, { body = it }, "Message *", maxLines = 4)
        Spacer(Modifier.height(8.dp))
        AdminField(pkg, { pkg = it }, "Related Package ID (optional)")
        Spacer(Modifier.height(12.dp))
        PrimaryRunicButton(
            text = "Publish Announcement",
            onClick = {
                onPublish(title, body, pkg)
                title = ""
                body = ""
                pkg = ""
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun AdminField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    maxLines: Int = 1
) {
    val palette = FenrirThemeDefaults.palette
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = maxLines == 1,
        maxLines = maxLines,
        modifier = modifier,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.accent,
            unfocusedBorderColor = palette.border,
            focusedTextColor = palette.textPrimary,
            unfocusedTextColor = palette.textPrimary
        )
    )
}
