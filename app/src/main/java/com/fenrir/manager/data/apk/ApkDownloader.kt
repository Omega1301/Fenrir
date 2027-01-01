package com.fenrir.manager.data.apk

import com.fenrir.manager.data.model.DownloadPhase
import com.fenrir.manager.data.model.DownloadTaskState
import com.fenrir.manager.data.model.VaultApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Resumable, integrity-verified APK downloader supporting:
 * - HTTP Range resume (`Range: bytes=<offset>-`) across network interruptions / retries
 * - Private GitHub Release asset downloads via `apiAssetUrl` + `Accept: application/octet-stream`
 * - Strict SHA-256 verification before promoting `.part` to the final `.apk`
 * - Safe cleanup: `.part` is kept on transient network failures for resume, and deleted only on
 *   explicit cancel, corruption, or SHA-256 mismatch.
 */
class ApkDownloader(
    private val apksDir: File,
    private val client: OkHttpClient = defaultClient()
) {
    private val activeCalls = ConcurrentHashMap<String, Call>()

    fun cancel(appId: String) {
        activeCalls.remove(appId)?.cancel()
    }

    suspend fun downloadAndVerify(
        app: VaultApp,
        requireHttps: Boolean,
        authToken: String = "",
        onProgress: (DownloadTaskState) -> Unit
    ): DownloadTaskState = withContext(Dispatchers.IO) {
        val release = app.latestRelease
        val useGitHubApiAsset = authToken.isNotBlank() && release.apiAssetUrl.isNotBlank()
        val url = (if (useGitHubApiAsset) release.apiAssetUrl else release.apkUrl).trim()

        if (url.isBlank()) {
            return@withContext DownloadTaskState(
                appId = app.id,
                packageName = app.packageName,
                versionCode = release.versionCode,
                phase = DownloadPhase.FAILED,
                errorMessage = "No APK download URL configured for this release."
            ).also(onProgress)
        }

        val scheme = runCatching { URI(url).scheme?.lowercase() }.getOrNull()
        val host = runCatching { URI(url).host?.lowercase() }.getOrNull()
        val isLocalHost = host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2"
        if (requireHttps && scheme != "https" && !isLocalHost) {
            return@withContext DownloadTaskState(
                appId = app.id,
                packageName = app.packageName,
                versionCode = release.versionCode,
                phase = DownloadPhase.FAILED,
                errorMessage = "Blocked insecure HTTP URL. Only HTTPS APK downloads are allowed."
            ).also(onProgress)
        }

        apksDir.mkdirs()
        val safePkg = app.packageName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val targetFile = File(apksDir, "${safePkg}-${release.versionCode}.apk")
        val tempFile = File(apksDir, "${safePkg}-${release.versionCode}.apk.part")

        val existingBytes = if (tempFile.exists() && tempFile.length() > 0L) tempFile.length() else 0L
        var state = DownloadTaskState(
            appId = app.id,
            packageName = app.packageName,
            versionCode = release.versionCode,
            phase = DownloadPhase.DOWNLOADING,
            bytesDownloaded = existingBytes,
            totalBytes = release.sizeBytes,
            resumedFromBytes = existingBytes
        )
        onProgress(state)

        val requestBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", "FENRIR-Manager/1.0")
        if (useGitHubApiAsset) {
            requestBuilder.header("Accept", "application/octet-stream")
        }
        if (authToken.isNotBlank() && (scheme == "https" || isLocalHost)) {
            requestBuilder.header("Authorization", "Bearer $authToken")
        }
        if (existingBytes > 0L) {
            requestBuilder.header("Range", "bytes=$existingBytes-")
        }

        val call = client.newCall(requestBuilder.build())
        activeCalls[app.id] = call

        try {
            call.execute().use { response ->
                val code = response.code
                // If server says 416, the existing .part may already be complete — proceed to verify!
                val alreadyComplete = code == 416 && existingBytes > 0L
                if (!response.isSuccessful && !alreadyComplete) {
                    val friendly = when (code) {
                        401 -> "Unauthorized (401). Check your GitHub/API token in Admin settings."
                        403 -> "Access denied (403). Verify repository permissions or token scope."
                        404 -> "APK asset not found (404). If the repo is private, add a GitHub read token in Admin settings."
                        in 500..599 -> "Server error ($code). Tap Retry to resume."
                        else -> "Download failed with HTTP $code. Tap Retry to resume."
                    }
                    return@withContext state.copy(
                        phase = DownloadPhase.FAILED,
                        errorMessage = friendly
                    ).also(onProgress)
                }

                var downloaded = 0L
                var total = release.sizeBytes

                if (alreadyComplete) {
                    downloaded = existingBytes
                    total = existingBytes
                } else {
                    val isPartial = code == 206 && existingBytes > 0L
                    val body = response.body ?: return@withContext state.copy(
                        phase = DownloadPhase.FAILED,
                        errorMessage = "Empty response from download server."
                    ).also(onProgress)

                    val startOffset = if (isPartial) existingBytes else 0L
                    val contentRangeTotal = parseContentRangeTotal(response.header("Content-Range"))
                    total = when {
                        contentRangeTotal > 0L -> contentRangeTotal
                        body.contentLength() > 0L -> startOffset + body.contentLength()
                        else -> release.sizeBytes
                    }
                    downloaded = startOffset

                    state = state.copy(
                        phase = DownloadPhase.DOWNLOADING,
                        bytesDownloaded = downloaded,
                        totalBytes = total,
                        resumedFromBytes = startOffset
                    )
                    onProgress(state)

                    var lastEmitTime = 0L
                    var windowBytes = 0L
                    var windowStart = System.currentTimeMillis()
                    var currentSpeed = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(tempFile, isPartial).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                windowBytes += read

                                val now = System.currentTimeMillis()
                                val elapsed = now - windowStart
                                if (elapsed >= 500L) {
                                    currentSpeed = (windowBytes * 1000L) / elapsed
                                    windowBytes = 0L
                                    windowStart = now
                                }
                                if (now - lastEmitTime >= 150L || (total > 0L && downloaded >= total)) {
                                    lastEmitTime = now
                                    state = state.copy(
                                        phase = DownloadPhase.DOWNLOADING,
                                        bytesDownloaded = downloaded,
                                        totalBytes = total,
                                        speedBytesPerSec = currentSpeed
                                    )
                                    onProgress(state)
                                }
                            }
                        }
                    }
                }

                if (downloaded <= 0L) {
                    tempFile.delete()
                    return@withContext state.copy(
                        phase = DownloadPhase.FAILED,
                        errorMessage = "Downloaded file was empty."
                    ).also(onProgress)
                }

                state = state.copy(
                    phase = DownloadPhase.VERIFYING,
                    bytesDownloaded = downloaded,
                    totalBytes = if (total > 0L) total else downloaded,
                    speedBytesPerSec = 0L
                )
                onProgress(state)

                val actualSha = ChecksumUtils.sha256Hex(tempFile)
                val expectedSha = ChecksumUtils.normalizeSha256(release.sha256)
                val checksumOk: Boolean? = if (expectedSha.isNotBlank()) {
                    ChecksumUtils.matches(actualSha, expectedSha)
                } else {
                    null
                }

                if (checksumOk == false) {
                    tempFile.delete()
                    return@withContext state.copy(
                        phase = DownloadPhase.FAILED,
                        verifiedSha256 = actualSha,
                        checksumMatched = false,
                        errorMessage = "SHA-256 integrity check failed! Partial file discarded — tap Retry for a clean download."
                    ).also(onProgress)
                }

                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }

                return@withContext state.copy(
                    phase = DownloadPhase.READY_TO_INSTALL,
                    localFilePath = targetFile.absolutePath,
                    verifiedSha256 = actualSha,
                    checksumMatched = checksumOk,
                    errorMessage = ""
                ).also(onProgress)
            }
        } catch (e: CancellationException) {
            tempFile.delete()
            return@withContext state.copy(
                phase = DownloadPhase.CANCELLED,
                speedBytesPerSec = 0L,
                errorMessage = "Download cancelled."
            ).also(onProgress)
        } catch (e: IOException) {
            // Keep .part file so Retry resumes from where it stopped!
            val canceled = call.isCanceled()
            if (canceled) tempFile.delete()
            val message = if (canceled) {
                "Download cancelled."
            } else {
                val savedBytes = if (tempFile.exists()) tempFile.length() else 0L
                "Connection interrupted at ${ChecksumUtils.formatFileSize(savedBytes)}. Tap Retry to resume."
            }
            return@withContext state.copy(
                phase = if (canceled) DownloadPhase.CANCELLED else DownloadPhase.FAILED,
                bytesDownloaded = if (tempFile.exists()) tempFile.length() else state.bytesDownloaded,
                speedBytesPerSec = 0L,
                errorMessage = message
            ).also(onProgress)
        } catch (t: Throwable) {
            return@withContext state.copy(
                phase = DownloadPhase.FAILED,
                speedBytesPerSec = 0L,
                errorMessage = t.message ?: "Unexpected download error."
            ).also(onProgress)
        } finally {
            activeCalls.remove(app.id)
        }
    }

    companion object {
        internal fun parseContentRangeTotal(header: String?): Long {
            if (header.isNullOrBlank()) return -1L
            val slashIdx = header.lastIndexOf('/')
            if (slashIdx < 0 || slashIdx + 1 >= header.length) return -1L
            return header.substring(slashIdx + 1).trim().toLongOrNull() ?: -1L
        }

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
