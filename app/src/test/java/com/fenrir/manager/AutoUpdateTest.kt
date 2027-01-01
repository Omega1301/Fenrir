package com.fenrir.manager

import com.fenrir.manager.data.apk.ApkDownloader
import com.fenrir.manager.data.apk.ApkVerificationInput
import com.fenrir.manager.data.apk.ApkVerifier
import com.fenrir.manager.data.apk.ChecksumUtils
import com.fenrir.manager.data.apk.VerificationResult
import com.fenrir.manager.data.model.AppRelease
import com.fenrir.manager.data.model.DownloadPhase
import com.fenrir.manager.data.model.VaultApp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class AutoUpdateTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val certA = "aa".repeat(32)
    private val certB = "bb".repeat(32)
    private val shaGood = "11".repeat(32)
    private val shaBad = "99".repeat(32)

    private fun baseInput() = ApkVerificationInput(
        expectedPackageName = "com.fenriralgiz.app",
        apkPackageName = "com.fenriralgiz.app",
        apkVersionCode = 11L,
        apkMinSdk = 24,
        deviceSdk = 34,
        apkSha256 = shaGood,
        expectedSha256 = shaGood,
        apkCertSha256 = certA,
        expectedCertSha256 = certA,
        installedVersionCode = 10L,
        installedCertSha256 = certA
    )

    @Test
    fun verifyMetadata_allowsValidInPlaceUpgrade() {
        val result = ApkVerifier.verifyMetadata(baseInput())
        assertTrue(result is VerificationResult.Valid)
        val valid = result as VerificationResult.Valid
        assertTrue(valid.isUpgrade)
        assertEquals(11L, valid.versionCode)
        assertEquals(certA, valid.signingCertSha256)
    }

    @Test
    fun verifyMetadata_allowsFreshInstallWhenNotInstalled() {
        val result = ApkVerifier.verifyMetadata(
            baseInput().copy(installedVersionCode = null, installedCertSha256 = "")
        )
        assertTrue(result is VerificationResult.Valid)
        assertFalse((result as VerificationResult.Valid).isUpgrade)
    }

    @Test
    fun verifyMetadata_blocksPackageMismatch() {
        val result = ApkVerifier.verifyMetadata(baseInput().copy(apkPackageName = "com.evil.clone"))
        assertTrue(result is VerificationResult.Rejected)
        assertEquals("PACKAGE_MISMATCH", (result as VerificationResult.Rejected).code)
    }

    @Test
    fun verifyMetadata_blocksDowngrade() {
        val result = ApkVerifier.verifyMetadata(baseInput().copy(apkVersionCode = 9L, installedVersionCode = 10L))
        assertTrue(result is VerificationResult.Rejected)
        assertEquals("DOWNGRADE_BLOCKED", (result as VerificationResult.Rejected).code)
    }

    @Test
    fun verifyMetadata_blocksSameVersionUnlessReinstallAllowed() {
        val blocked = ApkVerifier.verifyMetadata(baseInput().copy(apkVersionCode = 10L, installedVersionCode = 10L))
        assertTrue(blocked is VerificationResult.Rejected)
        assertEquals("ALREADY_CURRENT", (blocked as VerificationResult.Rejected).code)

        val allowed = ApkVerifier.verifyMetadata(
            baseInput().copy(apkVersionCode = 10L, installedVersionCode = 10L, allowSameVersionReinstall = true)
        )
        assertTrue(allowed is VerificationResult.Valid)
    }

    @Test
    fun verifyMetadata_blocksIncompatibleAndroidSdk() {
        val result = ApkVerifier.verifyMetadata(baseInput().copy(apkMinSdk = 35, deviceSdk = 33))
        assertTrue(result is VerificationResult.Rejected)
        assertEquals("SDK_INCOMPATIBLE", (result as VerificationResult.Rejected).code)
    }

    @Test
    fun verifyMetadata_blocksSha256Mismatch() {
        val result = ApkVerifier.verifyMetadata(baseInput().copy(apkSha256 = shaBad, expectedSha256 = shaGood))
        assertTrue(result is VerificationResult.Rejected)
        assertEquals("SHA256_MISMATCH", (result as VerificationResult.Rejected).code)
    }

    @Test
    fun verifyMetadata_blocksCatalogueCertMismatch() {
        val result = ApkVerifier.verifyMetadata(baseInput().copy(apkCertSha256 = certB, expectedCertSha256 = certA))
        assertTrue(result is VerificationResult.Rejected)
        assertEquals("CATALOGUE_CERT_MISMATCH", (result as VerificationResult.Rejected).code)
    }

    @Test
    fun verifyMetadata_blocksInstalledSigningKeyMismatch() {
        val result = ApkVerifier.verifyMetadata(
            baseInput().copy(apkCertSha256 = certB, expectedCertSha256 = "", installedCertSha256 = certA)
        )
        assertTrue(result is VerificationResult.Rejected)
        assertEquals("SIGNING_KEY_MISMATCH", (result as VerificationResult.Rejected).code)
    }

    @Test
    fun verifyMetadata_blocksMissingSignatureOnUpgrade() {
        val result = ApkVerifier.verifyMetadata(
            baseInput().copy(apkCertSha256 = "", expectedCertSha256 = "", installedCertSha256 = certA)
        )
        assertTrue(result is VerificationResult.Rejected)
        assertEquals("MISSING_APK_SIGNATURE", (result as VerificationResult.Rejected).code)
    }

    @Test
    fun verifyMetadata_blocksMissingSha256WhenRequired() {
        val result = ApkVerifier.verifyMetadata(
            baseInput().copy(expectedSha256 = "", requireSha256 = true)
        )
        assertTrue(result is VerificationResult.Rejected)
        assertEquals("MISSING_SHA256", (result as VerificationResult.Rejected).code)
    }

    @Test
    fun verifyMetadata_blocksPinnedCertMismatch() {
        val result = ApkVerifier.verifyMetadata(
            baseInput().copy(
                apkCertSha256 = certB,
                expectedCertSha256 = "",
                installedVersionCode = null,
                installedCertSha256 = "",
                pinnedCertSha256 = ApkVerifier.PINNED_FENRIR_ALGIZ_CERT_SHA256
            )
        )
        assertTrue(result is VerificationResult.Rejected)
        assertEquals("PINNED_CERT_MISMATCH", (result as VerificationResult.Rejected).code)
    }

    @Test
    fun verifyMetadata_blocksUntrustedCatalogueCertWhenPinned() {
        val result = ApkVerifier.verifyMetadata(
            baseInput().copy(
                apkCertSha256 = ApkVerifier.PINNED_FENRIR_ALGIZ_CERT_SHA256,
                expectedCertSha256 = certB,
                pinnedCertSha256 = ApkVerifier.PINNED_FENRIR_ALGIZ_CERT_SHA256
            )
        )
        assertTrue(result is VerificationResult.Rejected)
        assertEquals("UNTRUSTED_METADATA_CERT", (result as VerificationResult.Rejected).code)
    }

    @Test
    fun verifyMetadata_allowsReleaseMatchingPinnedProductionCert() {
        val pinned = ApkVerifier.PINNED_FENRIR_ALGIZ_CERT_SHA256
        val result = ApkVerifier.verifyMetadata(
            baseInput().copy(
                apkCertSha256 = pinned,
                expectedCertSha256 = pinned,
                installedCertSha256 = pinned,
                requireSha256 = true,
                pinnedCertSha256 = pinned
            )
        )
        assertTrue(result is VerificationResult.Valid)
        assertEquals(pinned, (result as VerificationResult.Valid).signingCertSha256)
    }

    @Test
    fun parseContentRangeTotal_handlesValidAndInvalidHeaders() {
        assertEquals(2048L, ApkDownloader.parseContentRangeTotal("bytes 512-2047/2048"))
        assertEquals(-1L, ApkDownloader.parseContentRangeTotal("bytes 0-10/*"))
        assertEquals(-1L, ApkDownloader.parseContentRangeTotal(""))
        assertEquals(-1L, ApkDownloader.parseContentRangeTotal(null))
        assertEquals(-1L, ApkDownloader.parseContentRangeTotal("invalid"))
    }

    private class LoopbackHttpServer(
        private val handler: (headers: Map<String, String>, out: OutputStream, socket: Socket) -> Unit
    ) : AutoCloseable {
        private val serverSocket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        private val running = AtomicBoolean(true)
        val port: Int get() = serverSocket.localPort

        private val acceptThread = thread(isDaemon = true) {
            while (running.get()) {
                val client = runCatching { serverSocket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    runCatching {
                        client.use { s ->
                            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.ISO_8859_1))
                            val requestLine = reader.readLine() ?: return@use
                            if (requestLine.isBlank()) return@use
                            val headers = mutableMapOf<String, String>()
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                                val colon = line.indexOf(':')
                                if (colon > 0) {
                                    headers[line.substring(0, colon).trim().lowercase()] =
                                        line.substring(colon + 1).trim()
                                }
                            }
                            handler(headers, s.getOutputStream(), s)
                        }
                    }
                }
            }
        }

        override fun close() {
            running.set(false)
            runCatching { serverSocket.close() }
            runCatching { acceptThread.join(500) }
        }
    }

    @Test
    fun downloader_resumesPartialDownloadAndVerifiesSha256() = runBlocking {
        val payload = ByteArray(128 * 1024) { i -> ((i * 31) % 251).toByte() }
        val expectedSha = ApkVerifier.sha256Hex(payload)
        val splitPoint = 48 * 1024
        val seenRange = AtomicReference("")
        val requestCount = AtomicInteger(0)

        LoopbackHttpServer { headers, out, _ ->
            val attempt = requestCount.incrementAndGet()
            val rangeHeader = headers["range"].orEmpty()
            seenRange.set(rangeHeader)
            if (attempt == 1) {
                // Simulate mid-transfer TCP drop after splitPoint bytes.
                val head = "HTTP/1.1 200 OK\r\nContent-Length: ${payload.size}\r\nConnection: close\r\n\r\n"
                out.write(head.toByteArray(Charsets.ISO_8859_1))
                out.write(payload, 0, splitPoint)
                out.flush()
            } else {
                val start = rangeHeader.removePrefix("bytes=").removeSuffix("-").toIntOrNull() ?: 0
                val remaining = payload.copyOfRange(start, payload.size)
                val head = "HTTP/1.1 206 Partial Content\r\n" +
                    "Content-Range: bytes $start-${payload.size - 1}/${payload.size}\r\n" +
                    "Content-Length: ${remaining.size}\r\nConnection: close\r\n\r\n"
                out.write(head.toByteArray(Charsets.ISO_8859_1))
                out.write(remaining)
                out.flush()
            }
        }.use { server ->
            val apksDir = tempFolder.newFolder("apks")
            val downloader = ApkDownloader(apksDir)
            val app = VaultApp(
                id = "fenrir-algiz",
                packageName = "com.fenriralgiz.app",
                name = "FENRIR ᛉ",
                latestRelease = AppRelease(
                    versionName = "1.0.11",
                    versionCode = 11L,
                    apkUrl = "http://127.0.0.1:${server.port}/fenrir-update.apk",
                    sha256 = expectedSha,
                    sizeBytes = payload.size.toLong()
                )
            )

            // First attempt must fail cleanly while keeping the partial .part file.
            val first = downloader.downloadAndVerify(app, requireHttps = true) {}
            assertEquals(DownloadPhase.FAILED, first.phase)
            val partFile = File(apksDir, "com.fenriralgiz.app-11.apk.part")
            assertTrue("Partial file must be preserved for resume", partFile.exists())
            assertEquals(splitPoint.toLong(), partFile.length())

            // Second attempt must send Range header and complete with exact SHA-256 match.
            val second = downloader.downloadAndVerify(app, requireHttps = true) {}
            assertEquals("bytes=$splitPoint-", seenRange.get())
            assertEquals(DownloadPhase.READY_TO_INSTALL, second.phase)
            assertEquals(true, second.checksumMatched)
            assertEquals(expectedSha, second.verifiedSha256)
            assertEquals(splitPoint.toLong(), second.resumedFromBytes)
            assertTrue(File(second.localFilePath).readBytes().contentEquals(payload))
        }
    }

    @Test
    fun downloader_discardsCorruptFileOnSha256Mismatch() = runBlocking {
        val payload = "tampered-apk-bytes".toByteArray()
        LoopbackHttpServer { _, out, _ ->
            val head = "HTTP/1.1 200 OK\r\nContent-Length: ${payload.size}\r\nConnection: close\r\n\r\n"
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            out.write(payload)
            out.flush()
        }.use { server ->
            val apksDir = tempFolder.newFolder("apks_bad")
            val downloader = ApkDownloader(apksDir)
            val app = VaultApp(
                id = "bad-app",
                packageName = "com.fenriralgiz.app",
                name = "FENRIR ᛉ",
                latestRelease = AppRelease(
                    versionName = "1.0.12",
                    versionCode = 12L,
                    apkUrl = "http://127.0.0.1:${server.port}/bad.apk",
                    sha256 = shaGood,
                    sizeBytes = payload.size.toLong()
                )
            )
            val res = downloader.downloadAndVerify(app, requireHttps = true) {}
            assertEquals(DownloadPhase.FAILED, res.phase)
            assertEquals(false, res.checksumMatched)
            assertFalse("Corrupted .part must be deleted", File(apksDir, "com.fenriralgiz.app-12.apk.part").exists())
            assertFalse("Corrupted .apk must never be promoted", File(apksDir, "com.fenriralgiz.app-12.apk").exists())
        }
    }

    @Test
    fun downloader_usesGitHubApiAssetHeadersWhenTokenConfigured() = runBlocking {
        val payload = "private-release-apk-content".toByteArray()
        val expectedSha = ApkVerifier.sha256Hex(payload)
        val seenAccept = AtomicReference("")
        val seenAuth = AtomicReference("")
        LoopbackHttpServer { headers, out, _ ->
            seenAccept.set(headers["accept"].orEmpty())
            seenAuth.set(headers["authorization"].orEmpty())
            val head = "HTTP/1.1 200 OK\r\nContent-Length: ${payload.size}\r\nConnection: close\r\n\r\n"
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            out.write(payload)
            out.flush()
        }.use { server ->
            val apksDir = tempFolder.newFolder("apks_priv")
            val downloader = ApkDownloader(apksDir)
            val app = VaultApp(
                id = "priv-app",
                packageName = "com.fenriralgiz.app",
                name = "FENRIR ᛉ",
                latestRelease = AppRelease(
                    versionName = "1.0.13",
                    versionCode = 13L,
                    apkUrl = "http://127.0.0.1:${server.port}/wrong-public-url",
                    apiAssetUrl = "http://127.0.0.1:${server.port}/api-asset",
                    sha256 = expectedSha,
                    sizeBytes = payload.size.toLong()
                )
            )
            val res = downloader.downloadAndVerify(app, requireHttps = true, authToken = "ghp_test_token") {}
            assertEquals(DownloadPhase.READY_TO_INSTALL, res.phase)
            assertEquals("application/octet-stream", seenAccept.get())
            assertEquals("Bearer ghp_test_token", seenAuth.get())
            assertTrue(ChecksumUtils.matches(res.verifiedSha256, expectedSha))
        }
    }

    @Test
    fun downloader_handlesHttp416WhenPartAlreadyComplete() = runBlocking {
        val payload = "complete-partial-file-content".toByteArray()
        val expectedSha = ApkVerifier.sha256Hex(payload)
        LoopbackHttpServer { _, out, _ ->
            val head = "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            out.flush()
        }.use { server ->
            val apksDir = tempFolder.newFolder("apks_416")
            File(apksDir, "com.fenriralgiz.app-14.apk.part").writeBytes(payload)
            val downloader = ApkDownloader(apksDir)
            val app = VaultApp(
                id = "app-416",
                packageName = "com.fenriralgiz.app",
                name = "FENRIR ᛉ",
                latestRelease = AppRelease(
                    versionName = "1.0.14",
                    versionCode = 14L,
                    apkUrl = "http://127.0.0.1:${server.port}/already.apk",
                    sha256 = expectedSha,
                    sizeBytes = payload.size.toLong()
                )
            )
            val res = downloader.downloadAndVerify(app, requireHttps = true) {}
            assertEquals(DownloadPhase.READY_TO_INSTALL, res.phase)
            assertEquals(true, res.checksumMatched)
            assertTrue(File(res.localFilePath).readBytes().contentEquals(payload))
        }
    }

    @Test
    fun remoteClient_distinguishesPrivateRepo404WithoutToken() = runBlocking {
        LoopbackHttpServer { _, out, _ ->
            val head = "HTTP/1.1 404 Not Found\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}"
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            out.flush()
        }.use { server ->
            val client = com.fenrir.manager.data.remote.FenrirRemoteClient(
                githubApiBase = "http://127.0.0.1:${server.port}"
            )
            val cfg = com.fenrir.manager.data.model.BackendConfig(
                mode = com.fenrir.manager.data.model.BackendMode.GITHUB_RELEASES,
                githubRepo = "Omega1301/Fenrir-Algiz"
            )
            val res = client.fetchCatalogue(cfg, authToken = "")
            assertTrue(res is com.fenrir.manager.data.remote.RemoteFetchResult.Failure)
            val fail = res as com.fenrir.manager.data.remote.RemoteFetchResult.Failure
            assertEquals(com.fenrir.manager.data.remote.RemoteErrorKind.AUTH_REQUIRED, fail.errorKind)
            assertTrue(fail.message.contains("private repository"))
        }
    }

    @Test
    fun remoteClient_distinguishesInvalidTokenOn404Probe() = runBlocking {
        val reqCount = AtomicInteger(0)
        LoopbackHttpServer { _, out, _ ->
            val n = reqCount.incrementAndGet()
            val status = if (n == 1) "404 Not Found" else "401 Unauthorized"
            val head = "HTTP/1.1 $status\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}"
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            out.flush()
        }.use { server ->
            val client = com.fenrir.manager.data.remote.FenrirRemoteClient(
                githubApiBase = "http://127.0.0.1:${server.port}"
            )
            val cfg = com.fenrir.manager.data.model.BackendConfig(
                mode = com.fenrir.manager.data.model.BackendMode.GITHUB_RELEASES,
                githubRepo = "Omega1301/Fenrir-Algiz"
            )
            val res = client.fetchCatalogue(cfg, authToken = "expired_token")
            val fail = res as com.fenrir.manager.data.remote.RemoteFetchResult.Failure
            assertEquals(com.fenrir.manager.data.remote.RemoteErrorKind.AUTH_INVALID, fail.errorKind)
            assertTrue(fail.message.contains("invalid or expired"))
        }
    }

    @Test
    fun remoteClient_distinguishesMissingPermissionOn404WithValidToken() = runBlocking {
        val reqCount = AtomicInteger(0)
        LoopbackHttpServer { _, out, _ ->
            val n = reqCount.incrementAndGet()
            val status = if (n == 1) "404 Not Found" else "200 OK"
            val head = "HTTP/1.1 $status\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}"
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            out.flush()
        }.use { server ->
            val client = com.fenrir.manager.data.remote.FenrirRemoteClient(
                githubApiBase = "http://127.0.0.1:${server.port}"
            )
            val cfg = com.fenrir.manager.data.model.BackendConfig(
                mode = com.fenrir.manager.data.model.BackendMode.GITHUB_RELEASES,
                githubRepo = "Omega1301/Fenrir-Algiz"
            )
            val res = client.fetchCatalogue(cfg, authToken = "valid_but_unscoped")
            val fail = res as com.fenrir.manager.data.remote.RemoteFetchResult.Failure
            assertEquals(com.fenrir.manager.data.remote.RemoteErrorKind.PERMISSION_DENIED, fail.errorKind)
            assertTrue(fail.message.contains("Contents: Read"))
        }
    }

    @Test
    fun remoteClient_distinguishesRateLimitAndEmptyReleases() = runBlocking {
        LoopbackHttpServer { _, out, _ ->
            val head = "HTTP/1.1 403 Forbidden\r\nX-RateLimit-Remaining: 0\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}"
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            out.flush()
        }.use { server ->
            val client = com.fenrir.manager.data.remote.FenrirRemoteClient(
                githubApiBase = "http://127.0.0.1:${server.port}"
            )
            val cfg = com.fenrir.manager.data.model.BackendConfig(
                mode = com.fenrir.manager.data.model.BackendMode.GITHUB_RELEASES,
                githubRepo = "Omega1301/Fenrir-Algiz"
            )
            val res = client.fetchCatalogue(cfg, authToken = "")
            val fail = res as com.fenrir.manager.data.remote.RemoteFetchResult.Failure
            assertEquals(com.fenrir.manager.data.remote.RemoteErrorKind.RATE_LIMITED, fail.errorKind)
        }

        LoopbackHttpServer { _, out, _ ->
            val head = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 2\r\nConnection: close\r\n\r\n[]"
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            out.flush()
        }.use { server ->
            val client = com.fenrir.manager.data.remote.FenrirRemoteClient(
                githubApiBase = "http://127.0.0.1:${server.port}"
            )
            val cfg = com.fenrir.manager.data.model.BackendConfig(
                mode = com.fenrir.manager.data.model.BackendMode.GITHUB_RELEASES,
                githubRepo = "Omega1301/Fenrir-Algiz"
            )
            val res = client.fetchCatalogue(cfg, authToken = "")
            val fail = res as com.fenrir.manager.data.remote.RemoteFetchResult.Failure
            assertEquals(com.fenrir.manager.data.remote.RemoteErrorKind.NO_RELEASES, fail.errorKind)
        }
    }

    @Test
    fun remoteClient_classifiesProxyUnavailableAuthFailureAndEmptyCatalogue() = runBlocking {
        // 503 Service Unavailable -> PROXY_UNAVAILABLE
        LoopbackHttpServer { _, out, _ ->
            val head = "HTTP/1.1 503 Service Unavailable\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}"
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            out.flush()
        }.use { server ->
            val client = com.fenrir.manager.data.remote.FenrirRemoteClient()
            val cfg = com.fenrir.manager.data.model.BackendConfig(
                mode = com.fenrir.manager.data.model.BackendMode.CATALOGUE_JSON,
                catalogueUrl = "http://127.0.0.1:${server.port}/catalogue.json"
            )
            val fail = client.fetchCatalogue(cfg, "") as com.fenrir.manager.data.remote.RemoteFetchResult.Failure
            assertEquals(com.fenrir.manager.data.remote.RemoteErrorKind.PROXY_UNAVAILABLE, fail.errorKind)
            assertTrue(fail.message.contains("temporarily unavailable"))
        }

        // 502 upstream_auth_invalid -> AUTH_INVALID
        LoopbackHttpServer { _, out, _ ->
            val body = """{"error":"upstream_auth_invalid","message":"bad"}"""
            val head = "HTTP/1.1 502 Bad Gateway\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body"
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            out.flush()
        }.use { server ->
            val client = com.fenrir.manager.data.remote.FenrirRemoteClient()
            val cfg = com.fenrir.manager.data.model.BackendConfig(
                mode = com.fenrir.manager.data.model.BackendMode.CATALOGUE_JSON,
                catalogueUrl = "http://127.0.0.1:${server.port}/catalogue.json"
            )
            val fail = client.fetchCatalogue(cfg, "") as com.fenrir.manager.data.remote.RemoteFetchResult.Failure
            assertEquals(com.fenrir.manager.data.remote.RemoteErrorKind.AUTH_INVALID, fail.errorKind)
            assertTrue(fail.message.contains("GITHUB_READ_TOKEN"))
        }

        // 200 empty apps list -> EMPTY_CATALOGUE
        LoopbackHttpServer { _, out, _ ->
            val body = """{"schemaVersion":1,"vaultName":"Empty","apps":[]}"""
            val head = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body"
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            out.flush()
        }.use { server ->
            val client = com.fenrir.manager.data.remote.FenrirRemoteClient()
            val cfg = com.fenrir.manager.data.model.BackendConfig(
                mode = com.fenrir.manager.data.model.BackendMode.CATALOGUE_JSON,
                catalogueUrl = "http://127.0.0.1:${server.port}/catalogue.json"
            )
            val fail = client.fetchCatalogue(cfg, "") as com.fenrir.manager.data.remote.RemoteFetchResult.Failure
            assertEquals(com.fenrir.manager.data.remote.RemoteErrorKind.EMPTY_CATALOGUE, fail.errorKind)
        }
    }
}
