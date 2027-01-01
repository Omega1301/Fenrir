package com.fenrir.manager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.fenrir.manager.facebook.FacebookScreen
import com.fenrir.manager.facebook.FacebookSettingsStore
import com.fenrir.manager.ui.components.NordicBackgroundLayer
import com.fenrir.manager.ui.screens.AdminScreen
import com.fenrir.manager.ui.screens.AppDetailScreen
import com.fenrir.manager.ui.screens.CustomizeScreen
import com.fenrir.manager.ui.screens.HomeScreen
import com.fenrir.manager.ui.screens.NotificationsScreen
import com.fenrir.manager.ui.screens.StoreScreen
import com.fenrir.manager.ui.screens.UpdatesScreen
import com.fenrir.manager.ui.state.FenrirViewModel
import com.fenrir.manager.ui.theme.FenrirTheme
import com.fenrir.manager.ui.theme.FenrirThemeDefaults

private enum class NavTab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Home", Icons.Default.Home),
    STORE("store", "Store", Icons.Default.Explore),
    UPDATES("updates", "Updates", Icons.Default.SystemUpdate),
    STYLE("style", "Style", Icons.Default.Palette),
    ADMIN("admin", "Admin", Icons.Default.Shield)
}

@Composable
fun FenrirApp(
    viewModel: FenrirViewModel,
    onRequestNotificationPermission: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: NavTab.HOME.route

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val showBottomBar = NavTab.entries.any { it.route == currentRoute }

    FenrirTheme(settings = uiState.themeSettings) {
        val palette = FenrirThemeDefaults.palette
        NordicBackgroundLayer(settings = uiState.themeSettings) {
            Scaffold(
                containerColor = Color.Transparent,
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars),
                snackbarHost = {
                    SnackbarHost(snackbarHostState) { data ->
                        Snackbar(
                            snackbarData = data,
                            containerColor = palette.surface,
                            contentColor = palette.textPrimary,
                            actionColor = palette.accent,
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                },
                bottomBar = {
                    if (showBottomBar) {
                        NordicBottomBar(
                            currentRoute = currentRoute,
                            updatesCount = uiState.availableUpdates.size,
                            onSelect = { tab ->
                                navController.navigate(tab.route) {
                                    popUpTo(NavTab.HOME.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = NavTab.HOME.route
                    ) {
                        composable(NavTab.HOME.route) {
                            val context = LocalContext.current
                            val fbSettings = remember(context) { FacebookSettingsStore(context) }
                            val shieldEnabled = fbSettings.isAdShieldEnabled()
                            HomeScreen(
                                uiState = uiState,
                                onOpenApp = { id -> navController.navigate("detail/$id") },
                                onOpenStoreWithCategory = { cat ->
                                    viewModel.setSelectedCategory(cat)
                                    navController.navigate(NavTab.STORE.route) {
                                        popUpTo(NavTab.HOME.route) { saveState = true }
                                        launchSingleTop = true
                                    }
                                },
                                onOpenSearch = {
                                    navController.navigate(NavTab.STORE.route) {
                                        popUpTo(NavTab.HOME.route) { saveState = true }
                                        launchSingleTop = true
                                    }
                                },
                                onOpenNotifications = { navController.navigate("notifications") },
                                onOpenUpdates = {
                                    navController.navigate(NavTab.UPDATES.route) {
                                        popUpTo(NavTab.HOME.route) { saveState = true }
                                        launchSingleTop = true
                                    }
                                },
                                onOpenAdmin = {
                                    navController.navigate(NavTab.ADMIN.route) {
                                        popUpTo(NavTab.HOME.route) { saveState = true }
                                        launchSingleTop = true
                                    }
                                },
                                onSync = { viewModel.syncWithBackend() },
                                onOpenFacebook = { navController.navigate("facebook") },
                                facebookAdShieldEnabled = shieldEnabled
                            )
                        }

                        composable(NavTab.STORE.route) {
                            StoreScreen(
                                uiState = uiState,
                                filteredApps = viewModel.filteredStoreApps(),
                                onSearchChanged = viewModel::setSearchQuery,
                                onCategorySelected = viewModel::setSelectedCategory,
                                onSortChanged = viewModel::setSortOption,
                                onOpenApp = { id -> navController.navigate("detail/$id") },
                                onOpenAdmin = { navController.navigate(NavTab.ADMIN.route) }
                            )
                        }

                        composable(NavTab.UPDATES.route) {
                            UpdatesScreen(
                                uiState = uiState,
                                onOpenApp = { id -> navController.navigate("detail/$id") },
                                onUpdateApp = { app ->
                                    viewModel.startDownload(app)
                                    navController.navigate("detail/${app.id}")
                                },
                                onSync = { viewModel.syncWithBackend() },
                                onClearCache = { viewModel.clearAllCachedApks() }
                            )
                        }

                        composable(NavTab.STYLE.route) {
                            CustomizeScreen(
                                uiState = uiState,
                                onUpdateTheme = viewModel::updateThemeSettings,
                                onImportWallpaper = viewModel::importCustomWallpaper,
                                onSelectLauncherIcon = viewModel::applyLauncherIcon,
                                onUpdateNotificationSettings = viewModel::updateNotificationSettings,
                                onTestNotification = viewModel::sendTestNotification,
                                onRequestNotificationPermission = onRequestNotificationPermission,
                                onExportThemeJson = viewModel::exportThemePresetJson,
                                onRestoreThemeJson = viewModel::restoreThemeFromJson,
                                onShowMessage = viewModel::emitMessage
                            )
                        }

                        composable(NavTab.ADMIN.route) {
                            AdminScreen(
                                uiState = uiState,
                                onSetupPasscode = viewModel::setupAdminPasscode,
                                onUnlock = viewModel::unlockAdmin,
                                onLock = viewModel::lockAdmin,
                                onChangePasscode = viewModel::changeAdminPasscode,
                                onInspectApk = viewModel::inspectImportedApk,
                                onCopyIcon = viewModel::copyIconImage,
                                onCopyScreenshots = viewModel::copyScreenshotImages,
                                onSaveApp = viewModel::saveVaultApp,
                                onTogglePublished = viewModel::toggleAppPublished,
                                onDeleteApp = viewModel::deleteVaultApp,
                                onAddCategory = viewModel::addCategory,
                                onRemoveCategory = viewModel::removeCategory,
                                onSaveBackend = viewModel::saveBackendConfig,
                                onSyncNow = viewModel::syncWithBackend,
                                onExportCatalogue = viewModel::exportCatalogueToUri,
                                onImportCatalogue = viewModel::importCatalogueFromUri,
                                onPublishAnnouncement = viewModel::publishAnnouncement,
                                onShowMessage = viewModel::emitMessage
                            )
                        }

                        composable("notifications") {
                            NotificationsScreen(
                                uiState = uiState,
                                onBack = { navController.popBackStack() },
                                onMarkAllRead = viewModel::markAllNotificationsRead,
                                onClearAll = viewModel::clearNotifications,
                                onMarkRead = viewModel::markNotificationRead,
                                onRequestPermission = onRequestNotificationPermission
                            )
                        }

                        composable("facebook") {
                            FacebookScreen(
                                onExitModule = { navController.popBackStack() },
                                onShowMessage = viewModel::emitMessage
                            )
                        }

                        composable(
                            route = "detail/{appId}",
                            arguments = listOf(navArgument("appId") { type = NavType.StringType })
                        ) { entry ->
                            val appId = entry.arguments?.getString("appId").orEmpty()
                            val app = uiState.catalogue.apps.firstOrNull { it.id == appId }
                            if (app != null) {
                                val hasApk = viewModel.getAvailableApkPath(app).isNotBlank()
                                AppDetailScreen(
                                    app = app,
                                    uiState = uiState,
                                    hasLocalApk = hasApk,
                                    onBack = { navController.popBackStack() },
                                    onDownloadOrRetry = { viewModel.startDownload(app) },
                                    onCancelDownload = { viewModel.cancelDownload(app.id) },
                                    onInstall = { viewModel.installApp(app) },
                                    onOpenInstalled = { viewModel.openInstalledApp(app.packageName) },
                                    onUninstall = { viewModel.uninstallApp(app.packageName) },
                                    onVerifyChecksum = { viewModel.verifyLocalApkChecksum(app) },
                                    onOpenInstallPermission = { viewModel.openInstallPermissionSettings() },
                                    onCopiedMessage = viewModel::emitMessage
                                )
                            } else {
                                LaunchedEffect(Unit) { navController.popBackStack() }
                            }
                        }
                    }
                }
            }

            if (uiState.pendingPermissionPrompt) {
                AlertDialog(
                    onDismissRequest = { viewModel.dismissPermissionPrompt() },
                    containerColor = palette.surface,
                    title = { Text("Allow App Installs", color = palette.textPrimary) },
                    text = {
                        Text(
                            "Android requires permission for FENRIR Manager to open the official package installer. Tap Settings and enable 'Allow from this source'.",
                            color = palette.textMuted
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { viewModel.openInstallPermissionSettings() }) {
                            Text("Open Settings", color = palette.accent)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { viewModel.dismissPermissionPrompt() }) {
                            Text("Cancel", color = palette.textMuted)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun NordicBottomBar(
    currentRoute: String,
    updatesCount: Int,
    onSelect: (NavTab) -> Unit
) {
    val palette = FenrirThemeDefaults.palette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.surface.copy(alpha = 0.96f))
            .border(width = 1.dp, color = palette.border)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        NavTab.entries.forEach { tab ->
            val selected = currentRoute == tab.route
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) palette.accentDim else Color.Transparent)
                    .clickable { onSelect(tab) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = if (selected) palette.accent else palette.textMuted,
                            modifier = Modifier.size(22.dp)
                        )
                        if (tab == NavTab.UPDATES && updatesCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(palette.warning)
                            )
                        }
                    }
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) palette.accent else palette.textMuted
                    )
                }
            }
        }
    }
}
