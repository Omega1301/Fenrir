package com.fenrir.manager.data.apk

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import java.io.File
import java.io.FileOutputStream

data class InspectedApk(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val sizeBytes: Long,
    val sha256: String,
    val iconPath: String,
    val apkPath: String
)

class ApkInspector(private val context: Context) {
    fun inspect(apkFile: File, iconsDir: File): InspectedApk {
        require(apkFile.exists() && apkFile.length() > 0L) { "APK file is missing or empty." }
        val pm = context.packageManager
        val info: PackageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_META_DATA.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_META_DATA)
        } ?: error("Invalid or corrupted APK file.")

        val appInfo = info.applicationInfo?.apply {
            sourceDir = apkFile.absolutePath
            publicSourceDir = apkFile.absolutePath
        } ?: error("APK metadata could not be read.")

        val label = runCatching { pm.getApplicationLabel(appInfo).toString() }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: info.packageName

        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }

        val versionName = info.versionName?.takeIf { it.isNotBlank() } ?: versionCode.toString()
        val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo.minSdkVersion else 23
        val sha256 = ChecksumUtils.sha256Hex(apkFile)

        var iconPath = ""
        runCatching {
            val drawable = pm.getApplicationIcon(appInfo)
            val bitmap = drawableToBitmap(drawable, 192)
            iconsDir.mkdirs()
            val out = File(iconsDir, "${info.packageName.replace('.', '_')}_$versionCode.png")
            FileOutputStream(out).use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 95, stream)
            }
            iconPath = out.absolutePath
        }

        return InspectedApk(
            packageName = info.packageName,
            appName = label,
            versionName = versionName,
            versionCode = versionCode,
            minSdk = minSdk,
            sizeBytes = apkFile.length(),
            sha256 = sha256,
            iconPath = iconPath,
            apkPath = apkFile.absolutePath
        )
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return Bitmap.createScaledBitmap(drawable.bitmap, sizePx, sizePx, true)
        }
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }
}
