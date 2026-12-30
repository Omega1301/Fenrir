package com.fenrir.manager

import android.app.Application
import com.fenrir.manager.data.apk.ApkDownloader
import com.fenrir.manager.data.apk.ApkInspector
import com.fenrir.manager.data.apk.ApkInstaller
import com.fenrir.manager.data.apk.InstalledAppTracker
import com.fenrir.manager.data.notifications.NotificationHelper
import com.fenrir.manager.data.notifications.VaultSyncWorker
import com.fenrir.manager.data.remote.FenrirRemoteClient
import com.fenrir.manager.data.security.SecureVaultStore
import com.fenrir.manager.data.storage.VaultRepository

class FenrirApplication : Application() {
    lateinit var repository: VaultRepository
        private set
    lateinit var secureStore: SecureVaultStore
        private set
    lateinit var apkInspector: ApkInspector
        private set
    lateinit var apkDownloader: ApkDownloader
        private set
    lateinit var apkInstaller: ApkInstaller
        private set
    lateinit var installedTracker: InstalledAppTracker
        private set
    lateinit var remoteClient: FenrirRemoteClient
        private set

    override fun onCreate() {
        super.onCreate()
        repository = VaultRepository(this)
        secureStore = SecureVaultStore(this)
        apkInspector = ApkInspector(this)
        apkDownloader = ApkDownloader(repository.apksDir)
        apkInstaller = ApkInstaller(this)
        installedTracker = InstalledAppTracker(this)
        remoteClient = FenrirRemoteClient(repository.json)

        NotificationHelper.ensureChannels(this)
        val notifSettings = repository.loadNotificationSettings()
        val backend = repository.loadBackendConfig()
        if (backend.mode != com.fenrir.manager.data.model.BackendMode.LOCAL_ONLY) {
            VaultSyncWorker.schedule(this, notifSettings.backgroundCheckHours)
        }
    }
}
