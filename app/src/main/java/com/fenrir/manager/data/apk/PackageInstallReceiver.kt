package com.fenrir.manager.data.apk

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.fenrir.manager.data.model.InstallPhase
import com.fenrir.manager.data.model.InstallTaskState
import com.fenrir.manager.data.notifications.NotificationHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * In-process event bus reporting official PackageInstaller session states back to FENRIR Manager UI.
 */
object PackageInstallBus {
    private val _installStates = MutableStateFlow<Map<String, InstallTaskState>>(emptyMap())
    val installStates: StateFlow<Map<String, InstallTaskState>> = _installStates.asStateFlow()

    fun update(state: InstallTaskState) {
        _installStates.update { current ->
            current + (state.packageName to state.copy(updatedAtEpochMs = System.currentTimeMillis()))
        }
    }

    fun clear(packageName: String) {
        _installStates.update { it - packageName }
    }
}

/**
 * Receives real status callbacks from Android's official [PackageInstaller.Session].
 * Never claims silent install; cleanly launches the Android confirmation dialog on
 * [PackageInstaller.STATUS_PENDING_USER_ACTION] and reports actionable failure details
 * without ever uninstalling the user's existing app or clearing its data.
 */
class PackageInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val statusMsg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        val pkgName = intent.getStringExtra(EXTRA_PACKAGE_NAME).orEmpty()
        val appId = intent.getStringExtra(EXTRA_APP_ID).orEmpty()
        val versionCode = intent.getLongExtra(EXTRA_VERSION_CODE, 0L)
        val apkPath = intent.getStringExtra(EXTRA_APK_PATH).orEmpty()
        val certSha = intent.getStringExtra(EXTRA_CERT_SHA).orEmpty()

        val confirmNotifId = (pkgName + "_confirm").hashCode()
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                PackageInstallBus.update(
                    InstallTaskState(
                        appId = appId,
                        packageName = pkgName,
                        versionCode = versionCode,
                        phase = InstallPhase.WAITING_USER_CONFIRMATION,
                        statusMessage = "Waiting for your confirmation in Android's installer dialog (existing data will be preserved).",
                        apkFilePath = apkPath,
                        verifiedCertSha256 = certSha
                    )
                )
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    // Post tappable notification fallback in case Android 14/15 blocks background activity start.
                    NotificationHelper.postNotification(
                        context = context,
                        channelId = NotificationHelper.CHANNEL_UPDATES,
                        notificationId = confirmNotifId,
                        title = "Update Verified — Tap to Confirm",
                        body = "Confirm in Android's installer to update $pkgName in-place (data preserved).",
                        targetIntent = confirmIntent
                    )
                    runCatching { context.startActivity(confirmIntent) }
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                NotificationHelper.cancelNotification(context, confirmNotifId)
                PackageInstallBus.update(
                    InstallTaskState(
                        appId = appId,
                        packageName = pkgName,
                        versionCode = versionCode,
                        phase = InstallPhase.SUCCEEDED,
                        statusMessage = "Update installed in-place. All login sessions and app data were preserved.",
                        verifiedCertSha256 = certSha
                    )
                )
                NotificationHelper.postNotification(
                    context,
                    NotificationHelper.CHANNEL_UPDATES,
                    (pkgName + "_installed").hashCode(),
                    "Updated Successfully",
                    "$pkgName was updated in-place with all user data preserved."
                )
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                NotificationHelper.cancelNotification(context, confirmNotifId)
                PackageInstallBus.update(
                    InstallTaskState(
                        appId = appId,
                        packageName = pkgName,
                        versionCode = versionCode,
                        phase = InstallPhase.CANCELLED,
                        statusMessage = "Installation cancelled. Your existing app and data were not touched.",
                        apkFilePath = apkPath,
                        verifiedCertSha256 = certSha,
                        isRetryable = true
                    )
                )
            }

            PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                NotificationHelper.cancelNotification(context, confirmNotifId)
                PackageInstallBus.update(
                    InstallTaskState(
                        appId = appId,
                        packageName = pkgName,
                        versionCode = versionCode,
                        phase = InstallPhase.FAILED,
                        statusMessage = "Update blocked: signing certificate conflicts with installed app. Old app was NOT uninstalled to protect your data.",
                        errorDetail = statusMsg.ifBlank { "INSTALL_FAILED_UPDATE_INCOMPATIBLE" },
                        apkFilePath = apkPath,
                        isRetryable = false
                    )
                )
            }

            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                NotificationHelper.cancelNotification(context, confirmNotifId)
                PackageInstallBus.update(
                    InstallTaskState(
                        appId = appId,
                        packageName = pkgName,
                        versionCode = versionCode,
                        phase = InstallPhase.FAILED,
                        statusMessage = "APK is incompatible with this Android version or device ABI.",
                        errorDetail = statusMsg,
                        apkFilePath = apkPath,
                        isRetryable = false
                    )
                )
            }

            PackageInstaller.STATUS_FAILURE_STORAGE -> {
                NotificationHelper.cancelNotification(context, confirmNotifId)
                PackageInstallBus.update(
                    InstallTaskState(
                        appId = appId,
                        packageName = pkgName,
                        versionCode = versionCode,
                        phase = InstallPhase.FAILED,
                        statusMessage = "Not enough free storage to install this update.",
                        errorDetail = statusMsg,
                        apkFilePath = apkPath,
                        isRetryable = true
                    )
                )
            }

            else -> {
                NotificationHelper.cancelNotification(context, confirmNotifId)
                PackageInstallBus.update(
                    InstallTaskState(
                        appId = appId,
                        packageName = pkgName,
                        versionCode = versionCode,
                        phase = InstallPhase.FAILED,
                        statusMessage = "Installation failed. Your existing app and data remain intact.",
                        errorDetail = statusMsg.ifBlank { "PackageInstaller status $status" },
                        apkFilePath = apkPath,
                        isRetryable = true
                    )
                )
            }
        }
    }

    companion object {
        const val EXTRA_PACKAGE_NAME = "extra_pkg_name"
        const val EXTRA_APP_ID = "extra_app_id"
        const val EXTRA_VERSION_CODE = "extra_version_code"
        const val EXTRA_APK_PATH = "extra_apk_path"
        const val EXTRA_CERT_SHA = "extra_cert_sha"
    }
}
