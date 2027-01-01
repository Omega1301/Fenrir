package com.fenrir.manager.data.apk

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.fenrir.manager.data.model.InstallPhase
import com.fenrir.manager.data.model.InstallTaskState
import java.io.File
import java.io.FileInputStream

sealed class InstallLaunchResult {
    data object Launched : InstallLaunchResult()
    data object NeedsUnknownSourcesPermission : InstallLaunchResult()
    data class Error(val message: String) : InstallLaunchResult()
}

/**
 * Installs verified APKs in-place using Android's official [PackageInstaller.Session] API.
 * Never uninstalls the previous version and never clears app data.
 */
class ApkInstaller(private val context: Context) {

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        } else {
            false
        }
    }

    fun installWithSession(
        apkFile: File,
        appId: String,
        packageName: String,
        versionCode: Long,
        verifiedCertSha256: String = ""
    ): InstallLaunchResult {
        if (!apkFile.exists() || apkFile.length() == 0L) {
            return InstallLaunchResult.Error("APK file not found or empty. Please download it again.")
        }
        if (!canRequestPackageInstalls()) {
            return InstallLaunchResult.NeedsUnknownSourcesPermission
        }

        val packageInstaller = context.packageManager.packageInstaller
        var sessionId = -1
        var session: PackageInstaller.Session? = null

        return try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(packageName)
                setSize(apkFile.length())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                }
            }

            sessionId = packageInstaller.createSession(params)
            session = packageInstaller.openSession(sessionId)

            PackageInstallBus.update(
                InstallTaskState(
                    appId = appId,
                    packageName = packageName,
                    versionCode = versionCode,
                    phase = InstallPhase.INSTALLING,
                    statusMessage = "Streaming verified APK into Android PackageInstaller...",
                    apkFilePath = apkFile.absolutePath,
                    verifiedCertSha256 = verifiedCertSha256
                )
            )

            FileInputStream(apkFile).use { input ->
                session.openWrite("base.apk", 0, apkFile.length()).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                    }
                    session.fsync(out)
                }
            }

            val callbackIntent = Intent(context, PackageInstallReceiver::class.java).apply {
                putExtra(PackageInstallReceiver.EXTRA_PACKAGE_NAME, packageName)
                putExtra(PackageInstallReceiver.EXTRA_APP_ID, appId)
                putExtra(PackageInstallReceiver.EXTRA_VERSION_CODE, versionCode)
                putExtra(PackageInstallReceiver.EXTRA_APK_PATH, apkFile.absolutePath)
                putExtra(PackageInstallReceiver.EXTRA_CERT_SHA, verifiedCertSha256)
            }
            val pendingFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val statusReceiver = PendingIntent.getBroadcast(
                context,
                (packageName + versionCode).hashCode(),
                callbackIntent,
                pendingFlags
            )

            session.commit(statusReceiver.intentSender)
            session.close()
            session = null
            InstallLaunchResult.Launched
        } catch (e: SecurityException) {
            session?.abandon()
            session?.close()
            InstallLaunchResult.NeedsUnknownSourcesPermission
        } catch (e: ActivityNotFoundException) {
            session?.abandon()
            session?.close()
            InstallLaunchResult.Error("No system package installer available on this device.")
        } catch (t: Throwable) {
            runCatching {
                session?.abandon()
                session?.close()
                if (sessionId != -1) packageInstaller.abandonSession(sessionId)
            }
            val msg = t.message ?: "Failed to start PackageInstaller session."
            PackageInstallBus.update(
                InstallTaskState(
                    appId = appId,
                    packageName = packageName,
                    versionCode = versionCode,
                    phase = InstallPhase.FAILED,
                    statusMessage = "Failed to launch installer. Existing app and data remain intact.",
                    errorDetail = msg,
                    apkFilePath = apkFile.absolutePath,
                    isRetryable = true
                )
            )
            InstallLaunchResult.Error(msg)
        }
    }

    /** Backwards-compatible helper delegating to [installWithSession]. */
    fun launchInstall(apkFile: File): InstallLaunchResult =
        installWithSession(apkFile, appId = "", packageName = "", versionCode = 0L)

    fun launchUninstall(packageName: String): Boolean {
        return runCatching {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun launchApp(packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
