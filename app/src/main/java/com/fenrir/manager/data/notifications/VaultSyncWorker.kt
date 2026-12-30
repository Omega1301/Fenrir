package com.fenrir.manager.data.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fenrir.manager.data.apk.InstalledAppTracker
import com.fenrir.manager.data.model.BackendMode
import com.fenrir.manager.data.model.InstallState
import com.fenrir.manager.data.model.NotificationItem
import com.fenrir.manager.data.model.NotificationType
import com.fenrir.manager.data.remote.FenrirRemoteClient
import com.fenrir.manager.data.remote.RemoteFetchResult
import com.fenrir.manager.data.security.SecureVaultStore
import com.fenrir.manager.data.storage.VaultRepository
import java.util.UUID
import java.util.concurrent.TimeUnit

class VaultSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repo = VaultRepository(applicationContext)
        val config = repo.loadBackendConfig()
        if (config.mode == BackendMode.LOCAL_ONLY) return Result.success()

        val prefs = repo.loadNotificationSettings()
        val secureStore = SecureVaultStore(applicationContext)
        val remoteClient = FenrirRemoteClient(repo.json)
        val installedTracker = InstalledAppTracker(applicationContext)

        return when (val fetched = remoteClient.fetchCatalogue(config, secureStore.getApiToken())) {
            is RemoteFetchResult.Failure -> {
                repo.saveBackendConfig(config.copy(lastSyncError = fetched.message))
                Result.retry()
            }
            is RemoteFetchResult.Success -> {
                val local = repo.loadCatalogue()
                val merged = VaultRepository.mergeRemoteCatalogue(local, fetched.document)
                repo.saveCatalogue(merged.document)
                repo.saveBackendConfig(
                    config.copy(lastSyncEpochMs = System.currentTimeMillis(), lastSyncError = "")
                )

                val notifications = repo.loadNotifications().toMutableList()
                if (prefs.newAppAlerts) {
                    for (app in merged.newApps.take(5)) {
                        val title = "New in Vault: ${app.name}"
                        val body = "Version ${app.latestRelease.versionName} is now available in FENRIR Manager."
                        notifications.add(0, NotificationItem(UUID.randomUUID().toString(), title, body, NotificationType.NEW_APP, app.packageName))
                        NotificationHelper.postNotification(applicationContext, NotificationHelper.CHANNEL_RELEASES, app.packageName.hashCode(), title, body)
                    }
                }
                if (prefs.updateAlerts) {
                    for (app in merged.updatedApps.take(5)) {
                        val installed = installedTracker.getInstalledInfo(app.packageName)
                        val state = InstalledAppTracker.compareState(installed, app.latestRelease.versionCode)
                        if (state == InstallState.UPDATE_AVAILABLE) {
                            val title = "Update Available: ${app.name}"
                            val body = "Upgrade from v${installed?.versionName} to v${app.latestRelease.versionName}."
                            notifications.add(0, NotificationItem(UUID.randomUUID().toString(), title, body, NotificationType.UPDATE_AVAILABLE, app.packageName))
                            NotificationHelper.postNotification(applicationContext, NotificationHelper.CHANNEL_UPDATES, (app.packageName + "_u").hashCode(), title, body)
                        }
                    }
                }
                if (prefs.releaseAnnouncements) {
                    for (a in merged.newAnnouncements.take(3)) {
                        notifications.add(0, NotificationItem(UUID.randomUUID().toString(), a.title, a.message, a.type, a.packageName))
                        NotificationHelper.postNotification(applicationContext, NotificationHelper.CHANNEL_RELEASES, a.id.hashCode(), a.title, a.message)
                    }
                }
                repo.saveNotifications(notifications)
                Result.success()
            }
        }
    }

    companion object {
        private const val WORK_NAME = "fenrir_periodic_vault_sync"

        fun schedule(context: Context, intervalHours: Int) {
            val wm = WorkManager.getInstance(context)
            if (intervalHours <= 0) {
                wm.cancelUniqueWork(WORK_NAME)
                return
            }
            val safeHours = intervalHours.coerceAtLeast(1).toLong()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<VaultSyncWorker>(safeHours, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
