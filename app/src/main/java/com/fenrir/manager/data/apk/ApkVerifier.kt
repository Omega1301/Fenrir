package com.fenrir.manager.data.apk

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import com.fenrir.manager.data.model.AppRelease
import java.io.File
import java.security.MessageDigest

/**
 * Pure metadata bundle extracted from a candidate APK (and optional installed app)
 * so verification logic is 100% deterministic and unit-testable on the JVM.
 */
data class ApkVerificationInput(
    val expectedPackageName: String,
    val apkPackageName: String,
    val apkVersionCode: Long,
    val apkMinSdk: Int,
    val deviceSdk: Int,
    val apkSha256: String,
    val expectedSha256: String = "",
    val apkCertSha256: String = "",
    val expectedCertSha256: String = "",
    val installedVersionCode: Long? = null,
    val installedCertSha256: String = "",
    val allowSameVersionReinstall: Boolean = false
)

sealed class VerificationResult {
    data class Valid(
        val packageName: String,
        val versionCode: Long,
        val apkSha256: String,
        val signingCertSha256: String,
        val isUpgrade: Boolean
    ) : VerificationResult()

    data class Rejected(
        val code: String,
        val userMessage: String,
        val detail: String = ""
    ) : VerificationResult()
}

/**
 * Strict pre-install safety gate protecting users from:
 * - Corrupted / tampered APKs (SHA-256 mismatch)
 * - Wrong / spoofed package IDs
 * - Accidental downgrades (versionCode regression)
 * - Incompatible Android SDK versions
 * - Signing certificate mismatches (which would fail in-place update or risk data loss)
 */
object ApkVerifier {

    fun verifyMetadata(input: ApkVerificationInput): VerificationResult {
        if (input.apkPackageName.isBlank()) {
            return VerificationResult.Rejected(
                code = "INVALID_PACKAGE",
                userMessage = "APK metadata is invalid or corrupted."
            )
        }
        if (input.expectedPackageName.isNotBlank() && input.apkPackageName != input.expectedPackageName) {
            return VerificationResult.Rejected(
                code = "PACKAGE_MISMATCH",
                userMessage = "APK package ID does not match ${input.expectedPackageName}.",
                detail = "Found: ${input.apkPackageName}"
            )
        }

        if (input.deviceSdk < input.apkMinSdk) {
            return VerificationResult.Rejected(
                code = "SDK_INCOMPATIBLE",
                userMessage = "This update requires Android API ${input.apkMinSdk} or newer.",
                detail = "Device API: ${input.deviceSdk}"
            )
        }

        val expectedSha = ChecksumUtils.normalizeSha256(input.expectedSha256)
        if (expectedSha.isNotBlank() && !ChecksumUtils.matches(input.apkSha256, expectedSha)) {
            return VerificationResult.Rejected(
                code = "SHA256_MISMATCH",
                userMessage = "APK integrity check failed (SHA-256 mismatch). Please retry the download.",
                detail = "Expected ${expectedSha.take(12)}…, got ${input.apkSha256.take(12)}…"
            )
        }

        val expectedCert = ChecksumUtils.normalizeSha256(input.expectedCertSha256)
        val apkCert = ChecksumUtils.normalizeSha256(input.apkCertSha256)
        if (expectedCert.isNotBlank()) {
            if (apkCert.isBlank() || apkCert != expectedCert) {
                return VerificationResult.Rejected(
                    code = "CATALOGUE_CERT_MISMATCH",
                    userMessage = "APK signing certificate does not match the trusted release metadata.",
                    detail = "Expected ${expectedCert.take(12)}…, got ${apkCert.ifBlank { "none" }.take(12)}…"
                )
            }
        }

        val installedCode = input.installedVersionCode
        val installedCert = ChecksumUtils.normalizeSha256(input.installedCertSha256)
        val isUpgrade = installedCode != null

        if (installedCode != null) {
            if (input.apkVersionCode < installedCode) {
                return VerificationResult.Rejected(
                    code = "DOWNGRADE_BLOCKED",
                    userMessage = "Downgrade blocked to protect your app data (installed code $installedCode > APK code ${input.apkVersionCode})."
                )
            }
            if (input.apkVersionCode == installedCode && !input.allowSameVersionReinstall) {
                return VerificationResult.Rejected(
                    code = "ALREADY_CURRENT",
                    userMessage = "This version (code ${input.apkVersionCode}) is already installed."
                )
            }
            if (installedCert.isNotBlank() && apkCert.isNotBlank() && installedCert != apkCert) {
                return VerificationResult.Rejected(
                    code = "SIGNING_KEY_MISMATCH",
                    userMessage = "Signing key changed — update blocked to prevent data loss. Your installed app and data were NOT touched.",
                    detail = "Installed cert ${installedCert.take(12)}… vs APK cert ${apkCert.take(12)}…"
                )
            }
            if (installedCert.isNotBlank() && apkCert.isBlank()) {
                return VerificationResult.Rejected(
                    code = "MISSING_APK_SIGNATURE",
                    userMessage = "Could not verify the update's signing certificate. Existing app data was kept safe."
                )
            }
        }

        return VerificationResult.Valid(
            packageName = input.apkPackageName,
            versionCode = input.apkVersionCode,
            apkSha256 = input.apkSha256,
            signingCertSha256 = apkCert,
            isUpgrade = isUpgrade
        )
    }

    fun verifyApkFile(
        context: Context,
        apkFile: File,
        expectedPackageName: String,
        expectedRelease: AppRelease,
        allowSameVersionReinstall: Boolean = false
    ): VerificationResult {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return VerificationResult.Rejected(
                code = "FILE_MISSING",
                userMessage = "APK file is missing or empty. Please download it again."
            )
        }

        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_META_DATA
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES or PackageManager.GET_META_DATA
        }

        val archiveInfo: PackageInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
            }
        }.getOrNull() ?: return VerificationResult.Rejected(
            code = "CORRUPT_ARCHIVE",
            userMessage = "Downloaded APK is invalid or corrupted. Please retry."
        )

        val appInfo = archiveInfo.applicationInfo?.apply {
            sourceDir = apkFile.absolutePath
            publicSourceDir = apkFile.absolutePath
        }
        val apkVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archiveInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            archiveInfo.versionCode.toLong()
        }
        val apkMinSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && appInfo != null) {
            appInfo.minSdkVersion
        } else {
            expectedRelease.minAndroidSdk
        }
        val apkSha256 = ChecksumUtils.sha256Hex(apkFile)
        val apkCertSha256 = extractFirstCertSha256(archiveInfo)

        val installedInfo: PackageInfo? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(expectedPackageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(expectedPackageName, flags)
            }
        }.getOrNull()

        val installedVersionCode = installedInfo?.let {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode
            else {
                @Suppress("DEPRECATION")
                it.versionCode.toLong()
            }
        }
        val installedCertSha256 = installedInfo?.let { extractFirstCertSha256(it) }.orEmpty()

        return verifyMetadata(
            ApkVerificationInput(
                expectedPackageName = expectedPackageName,
                apkPackageName = archiveInfo.packageName.orEmpty(),
                apkVersionCode = apkVersionCode,
                apkMinSdk = apkMinSdk,
                deviceSdk = Build.VERSION.SDK_INT,
                apkSha256 = apkSha256,
                expectedSha256 = expectedRelease.sha256,
                apkCertSha256 = apkCertSha256,
                expectedCertSha256 = expectedRelease.signingCertSha256,
                installedVersionCode = installedVersionCode,
                installedCertSha256 = installedCertSha256,
                allowSameVersionReinstall = allowSameVersionReinstall
            )
        )
    }

    fun extractInstalledCertSha256(context: Context, packageName: String): String {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, flags)
            }
        }.getOrNull() ?: return ""
        return extractFirstCertSha256(info)
    }

    private fun extractFirstCertSha256(info: PackageInfo): String {
        val sig: Signature? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            when {
                signingInfo == null -> null
                signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners?.firstOrNull()
                else -> signingInfo.signingCertificateHistory?.firstOrNull()
            }
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.firstOrNull()
        }
        return sig?.let { sha256Hex(it.toByteArray()) }.orEmpty()
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return buildString(digest.size * 2) {
            for (b in digest) append("%02x".format(b))
        }
    }
}
