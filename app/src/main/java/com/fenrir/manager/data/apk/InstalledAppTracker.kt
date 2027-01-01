package com.fenrir.manager.data.apk

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.fenrir.manager.data.model.InstallState
import com.fenrir.manager.data.model.InstalledAppInfo

class InstalledAppTracker(private val context: Context) {

    fun getInstalledInfo(packageName: String): InstalledAppInfo? {
        if (packageName.isBlank()) return null
        val pm = context.packageManager
        return try {
            val info: PackageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            val certSha = ApkVerifier.extractInstalledCertSha256(context, packageName)
            InstalledAppInfo(
                packageName = packageName,
                versionName = info.versionName ?: code.toString(),
                versionCode = code,
                lastUpdateTimeMs = info.lastUpdateTime,
                signingCertSha256 = certSha
            )
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: Throwable) {
            null
        }
    }

    fun getInstalledMap(packageNames: Collection<String>): Map<String, InstalledAppInfo> {
        val result = mutableMapOf<String, InstalledAppInfo>()
        for (pkg in packageNames) {
            getInstalledInfo(pkg)?.let { result[pkg] = it }
        }
        return result
    }

    companion object {
        fun compareState(
            installed: InstalledAppInfo?,
            latestVersionCode: Long
        ): InstallState {
            if (installed == null) return InstallState.NOT_INSTALLED
            return when {
                latestVersionCode > installed.versionCode -> InstallState.UPDATE_AVAILABLE
                latestVersionCode == installed.versionCode -> InstallState.INSTALLED_UP_TO_DATE
                else -> InstallState.INSTALLED_NEWER
            }
        }
    }
}
