package com.fenrir.manager.data.remote

import com.fenrir.manager.data.model.AppRelease
import com.fenrir.manager.data.model.AppSource
import com.fenrir.manager.data.model.BackendConfig
import com.fenrir.manager.data.model.BackendMode
import com.fenrir.manager.data.model.CatalogueDocument
import com.fenrir.manager.data.model.VaultApp
import com.fenrir.manager.data.model.defaultCategories
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.concurrent.TimeUnit

sealed class RemoteFetchResult {
    data class Success(val document: CatalogueDocument, val summary: String) : RemoteFetchResult()
    data class Failure(
        val message: String,
        val errorKind: RemoteErrorKind = RemoteErrorKind.UNKNOWN,
        val httpCode: Int = 0
    ) : RemoteFetchResult()
}

enum class RemoteErrorKind {
    AUTH_REQUIRED,
    AUTH_INVALID,
    PERMISSION_DENIED,
    RATE_LIMITED,
    NOT_FOUND,
    NO_RELEASES,
    EMPTY_CATALOGUE,
    PROXY_UNAVAILABLE,
    NETWORK_ERROR,
    SERVER_ERROR,
    INVALID_CONFIG,
    UNKNOWN
}

class FenrirRemoteClient(
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
    private val client: OkHttpClient = defaultClient(),
    private val githubApiBase: String = "https://api.github.com"
) {

    suspend fun fetchCatalogue(config: BackendConfig, authToken: String): RemoteFetchResult =
        withContext(Dispatchers.IO) {
            when (config.mode) {
                BackendMode.LOCAL_ONLY -> RemoteFetchResult.Failure(
                    message = "Remote backend is not configured. Using Local Vault.",
                    errorKind = RemoteErrorKind.INVALID_CONFIG
                )
                BackendMode.CATALOGUE_JSON -> fetchJsonFeed(config.catalogueUrl, config.requireHttps, authToken)
                BackendMode.CUSTOM_API -> {
                    val endpoint = config.apiBaseUrl.trimEnd('/') + "/catalogue.json"
                    val target = if (config.catalogueUrl.isNotBlank()) config.catalogueUrl else endpoint
                    fetchJsonFeed(target, config.requireHttps, authToken)
                }
                BackendMode.GITHUB_RELEASES -> fetchGitHubReleases(config.githubRepo, authToken)
            }
        }

    private fun fetchJsonFeed(url: String, requireHttps: Boolean, authToken: String): RemoteFetchResult {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) {
            return RemoteFetchResult.Failure("Catalogue JSON URL is empty.", RemoteErrorKind.INVALID_CONFIG)
        }
        val uri = runCatching { URI(cleanUrl) }.getOrNull()
            ?: return RemoteFetchResult.Failure("Invalid catalogue URL format.", RemoteErrorKind.INVALID_CONFIG)
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()
        val isLocal = host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2"
        if (requireHttps && scheme != "https" && !isLocal) {
            return RemoteFetchResult.Failure(
                "HTTPS is required for remote catalogue connections.",
                RemoteErrorKind.INVALID_CONFIG
            )
        }

        val req = Request.Builder()
            .url(cleanUrl)
            .header("Accept", "application/json")
            .header("User-Agent", "FENRIR-Manager/1.0")
            .apply {
                if (authToken.isNotBlank() && (scheme == "https" || isLocal)) {
                    header("Authorization", "Bearer $authToken")
                }
            }
            .build()

        return runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    val errBody = runCatching { res.body?.string().orEmpty() }.getOrDefault("")
                    val errCode = runCatching {
                        if (errBody.isNotBlank()) {
                            (json.parseToJsonElement(errBody) as? JsonObject)?.get("error")?.jsonPrimitive?.contentOrNull.orEmpty()
                        } else ""
                    }.getOrDefault("")
                    val (kind, msg) = when {
                        errCode == "upstream_auth_invalid" -> RemoteErrorKind.AUTH_INVALID to
                            "Release proxy authentication failed: server-side GITHUB_READ_TOKEN is invalid or expired."
                        errCode == "upstream_permission_denied" -> RemoteErrorKind.PERMISSION_DENIED to
                            "Release proxy permission denied: server-side GITHUB_READ_TOKEN lacks Contents: Read access."
                        errCode == "no_releases" || errCode == "no_catalogue_assets" -> RemoteErrorKind.EMPTY_CATALOGUE to
                            "Release proxy is online, but no published releases were found in the catalogue yet."
                        res.code == 401 -> RemoteErrorKind.AUTH_INVALID to
                            "Authentication failed (HTTP 401). Check your API token or server-side GitHub credential."
                        res.code == 403 -> RemoteErrorKind.PERMISSION_DENIED to
                            "Permission denied (HTTP 403). Check proxy access permissions or token scope."
                        res.code == 404 -> RemoteErrorKind.NOT_FOUND to
                            "Release proxy endpoint not found (HTTP 404). Verify the catalogue URL points to /catalogue.json."
                        res.code == 429 -> RemoteErrorKind.RATE_LIMITED to
                            "Rate limit reached (HTTP 429). Please retry in a moment."
                        res.code in setOf(502, 503, 504) -> RemoteErrorKind.PROXY_UNAVAILABLE to
                            "Release proxy is temporarily unavailable (HTTP ${res.code}). Render free tier may be waking up — wait ~30s and tap Retry Check."
                        res.code in 500..599 -> RemoteErrorKind.SERVER_ERROR to
                            "Update backend server error (HTTP ${res.code}). Check backend logs and tap Retry Check."
                        else -> RemoteErrorKind.UNKNOWN to
                            "Remote server returned HTTP ${res.code}."
                    }
                    return@use RemoteFetchResult.Failure(msg, kind, res.code)
                }
                val body = res.body?.string().orEmpty()
                if (body.isBlank()) {
                    return@use RemoteFetchResult.Failure(
                        "Release proxy returned an empty response.",
                        RemoteErrorKind.EMPTY_CATALOGUE,
                        res.code
                    )
                }
                val doc = json.decodeFromString<CatalogueDocument>(body)
                if (doc.apps.isEmpty()) {
                    return@use RemoteFetchResult.Failure(
                        "Connected to update server, but the catalogue has no published apps yet.",
                        RemoteErrorKind.EMPTY_CATALOGUE,
                        res.code
                    )
                }
                RemoteFetchResult.Success(
                    document = doc.copy(
                        apps = doc.apps.map { it.copy(sourceType = AppSource.REMOTE) }
                    ),
                    summary = "Synced ${doc.apps.size} app(s) from remote catalogue."
                )
            }
        }.getOrElse { t ->
            val msg = t.message ?: "Unable to connect"
            val isTimeoutOrRefused = msg.contains("timeout", ignoreCase = true) ||
                msg.contains("refused", ignoreCase = true) ||
                msg.contains("reset", ignoreCase = true)
            RemoteFetchResult.Failure(
                if (isTimeoutOrRefused) {
                    "Release proxy unavailable ($msg). Free-tier servers can take ~30s to wake up — tap Retry Check."
                } else {
                    "Network error contacting update backend: $msg"
                },
                if (isTimeoutOrRefused) RemoteErrorKind.PROXY_UNAVAILABLE else RemoteErrorKind.NETWORK_ERROR
            )
        }
    }

    private fun fetchGitHubAssetText(apiAssetUrl: String, authToken: String): String? {
        val req = Request.Builder()
            .url(apiAssetUrl)
            .header("Accept", "application/octet-stream")
            .header("User-Agent", "FENRIR-Manager/1.0")
            .apply {
                if (authToken.isNotBlank()) {
                    header("Authorization", "Bearer $authToken")
                }
            }
            .build()
        return runCatching {
            client.newCall(req).execute().use { res ->
                if (res.isSuccessful) res.body?.string() else null
            }
        }.getOrNull()
    }

    private fun probeGitHubTokenStatus(authToken: String): TokenProbeResult {
        if (authToken.isBlank()) return TokenProbeResult.MISSING
        val req = Request.Builder()
            .url("${githubApiBase.trimEnd('/')}/user")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "FENRIR-Manager/1.0")
            .header("Authorization", "Bearer $authToken")
            .build()
        return runCatching {
            client.newCall(req).execute().use { res ->
                when {
                    res.isSuccessful -> TokenProbeResult.VALID
                    res.code == 401 -> TokenProbeResult.INVALID
                    res.code == 403 -> TokenProbeResult.FORBIDDEN
                    else -> TokenProbeResult.UNKNOWN
                }
            }
        }.getOrDefault(TokenProbeResult.UNKNOWN)
    }

    private enum class TokenProbeResult { MISSING, VALID, INVALID, FORBIDDEN, UNKNOWN }

    private fun fetchGitHubReleases(repoSlug: String, authToken: String): RemoteFetchResult {
        val clean = repoSlug.trim().removePrefix("https://github.com/").trimEnd('/')
        if (!clean.matches(Regex("^[a-zA-Z0-9._-]+/[a-zA-Z0-9._-]+$"))) {
            return RemoteFetchResult.Failure(
                "Enter repository as owner/repo (e.g. Omega1301/Fenrir-Algiz).",
                RemoteErrorKind.INVALID_CONFIG
            )
        }
        val base = githubApiBase.trimEnd('/')
        val url = "$base/repos/$clean/releases?per_page=30"
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "FENRIR-Manager/1.0")
            .apply {
                if (authToken.isNotBlank()) {
                    header("Authorization", "Bearer $authToken")
                }
            }
            .build()

        return runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    val remaining = res.header("X-RateLimit-Remaining")?.toIntOrNull()
                    if (res.code == 429 || (res.code == 403 && remaining == 0)) {
                        return@use RemoteFetchResult.Failure(
                            "GitHub API rate limit reached (HTTP ${res.code}). Retry later or switch to the release proxy backend.",
                            RemoteErrorKind.RATE_LIMITED,
                            res.code
                        )
                    }
                    val (kind, msg) = when (res.code) {
                        401 -> RemoteErrorKind.AUTH_INVALID to
                            "GitHub authentication failed (401): token is invalid or expired. Update it in Admin → Backend or use the release proxy backend."
                        403 -> RemoteErrorKind.PERMISSION_DENIED to
                            "GitHub permission denied (403) for '$clean'. Ensure your credential has Contents: Read access."
                        404 -> {
                            when (probeGitHubTokenStatus(authToken)) {
                                TokenProbeResult.MISSING -> RemoteErrorKind.AUTH_REQUIRED to
                                    "Cannot access private repository '$clean' (GitHub hides private repos behind HTTP 404 when unauthenticated). Connect your secure release proxy URL (recommended — no PAT in app) or add a read-only GitHub token in Admin → Backend."
                                TokenProbeResult.INVALID -> RemoteErrorKind.AUTH_INVALID to
                                    "GitHub token is invalid or expired (probe returned 401), so private repo '$clean' appeared as 404. Update the token or switch to the release proxy backend."
                                TokenProbeResult.VALID -> RemoteErrorKind.PERMISSION_DENIED to
                                    "Authenticated, but '$clean' was not accessible (HTTP 404). Either the repo does not exist or the token lacks Contents: Read permission on this repository."
                                TokenProbeResult.FORBIDDEN -> RemoteErrorKind.PERMISSION_DENIED to
                                    "GitHub token was forbidden from verifying access to '$clean' (HTTP 403/404). Check token scope."
                                TokenProbeResult.UNKNOWN -> RemoteErrorKind.NOT_FOUND to
                                    "Repository '$clean' returned HTTP 404. Verify the repo name and access permissions."
                            }
                        }
                        in 500..599 -> RemoteErrorKind.SERVER_ERROR to
                            "GitHub server error (HTTP ${res.code}). Please retry shortly."
                        else -> RemoteErrorKind.UNKNOWN to
                            "GitHub API returned HTTP ${res.code}."
                    }
                    return@use RemoteFetchResult.Failure(msg, kind, res.code)
                }
                val raw = res.body?.string().orEmpty()
                val releases = json.parseToJsonElement(raw) as? JsonArray
                    ?: return@use RemoteFetchResult.Failure(
                        "Unexpected GitHub releases response format.",
                        RemoteErrorKind.SERVER_ERROR,
                        res.code
                    )

                if (releases.isEmpty()) {
                    return@use RemoteFetchResult.Failure(
                        "Repository '$clean' is accessible, but no published releases were found yet.",
                        RemoteErrorKind.NO_RELEASES,
                        res.code
                    )
                }

                val apps = mutableListOf<VaultApp>()
                for ((index, el) in releases.withIndex()) {
                    val obj = el as? JsonObject ?: continue
                    val draft = obj["draft"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false
                    if (draft) continue
                    val tagName = obj["tag_name"]?.jsonPrimitive?.contentOrNull ?: continue
                    val releaseTitle = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: tagName
                    val bodyText = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val assets = obj["assets"]?.jsonArray ?: continue

                    val apkApiUrlByName = mutableMapOf<String, String>()
                    val apkApiUrlByBrowserUrl = mutableMapOf<String, String>()
                    var catalogueAssetApiUrl = ""

                    for (assetEl in assets) {
                        val asset = assetEl.jsonObject
                        val name = asset["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val apiUrl = asset["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val dlUrl = asset["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        if (name.equals("catalogue.json", ignoreCase = true) && apiUrl.isNotBlank()) {
                            catalogueAssetApiUrl = apiUrl
                        } else if (name.endsWith(".apk", ignoreCase = true)) {
                            if (apiUrl.isNotBlank()) {
                                apkApiUrlByName[name] = apiUrl
                                if (dlUrl.isNotBlank()) apkApiUrlByBrowserUrl[dlUrl] = apiUrl
                            }
                        }
                    }

                    // Prefer release's embedded catalogue.json when present (real packageName + cert SHA-256!).
                    if (catalogueAssetApiUrl.isNotBlank()) {
                        val catText = fetchGitHubAssetText(catalogueAssetApiUrl, authToken)
                        if (!catText.isNullOrBlank()) {
                            val parsed = runCatching { json.decodeFromString<CatalogueDocument>(catText) }.getOrNull()
                            if (parsed != null && parsed.apps.isNotEmpty()) {
                                for (catApp in parsed.apps) {
                                    val rel = catApp.latestRelease
                                    val fileName = rel.apkUrl.substringAfterLast('/')
                                    val matchedApiUrl = apkApiUrlByBrowserUrl[rel.apkUrl]
                                        ?: apkApiUrlByName[fileName]
                                        ?: apkApiUrlByName.values.firstOrNull().orEmpty()
                                    apps.add(
                                        catApp.copy(
                                            latestRelease = rel.copy(
                                                apiAssetUrl = matchedApiUrl.ifBlank { rel.apiAssetUrl },
                                                changelog = rel.changelog.ifBlank { bodyText }
                                            ),
                                            featured = index == 0 || catApp.featured,
                                            published = true,
                                            sourceType = AppSource.REMOTE
                                        )
                                    )
                                }
                                continue
                            }
                        }
                    }

                    // Fallback: infer metadata from APK release asset directly.
                    for (assetEl in assets) {
                        val asset = assetEl.jsonObject
                        val assetName = asset["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        if (!assetName.endsWith(".apk", ignoreCase = true)) continue
                        val dlUrl = asset["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val apiUrl = asset["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val size = asset["size"]?.jsonPrimitive?.longOrNull ?: 0L
                        val digest = asset["digest"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            .removePrefix("sha256:")
                        val baseName = assetName.removeSuffix(".apk").removeSuffix(".APK")
                        val inferredPkg = "gh.${clean.replace('/', '.').lowercase()}.${baseName.lowercase().replace(Regex("[^a-z0-9]+"), ".")}"
                        val versionDigits = tagName.replace(Regex("[^0-9.]"), "").split(".").filter { it.isNotBlank() }
                        val vCode = when (versionDigits.size) {
                            3 -> versionDigits[0].toLong() * 10000 + versionDigits[1].toLong() * 100 + versionDigits[2].toLong()
                            2 -> versionDigits[0].toLong() * 100 + versionDigits[1].toLong()
                            1 -> versionDigits[0].toLong()
                            else -> (releases.size - index).toLong()
                        }.coerceAtLeast(1L)

                        apps.add(
                            VaultApp(
                                id = "${inferredPkg}_$vCode",
                                packageName = inferredPkg,
                                name = releaseTitle,
                                developer = clean.substringBefore('/'),
                                category = "Media",
                                shortDescription = "GitHub Release $tagName ($assetName)",
                                description = bodyText.ifBlank { "APK asset published in GitHub repository $clean." },
                                latestRelease = AppRelease(
                                    versionName = tagName.removePrefix("v"),
                                    versionCode = vCode,
                                    apkUrl = dlUrl,
                                    apiAssetUrl = apiUrl,
                                    sha256 = digest,
                                    sizeBytes = size,
                                    changelog = bodyText,
                                    releasedAtEpochMs = System.currentTimeMillis()
                                ),
                                featured = index == 0,
                                published = true,
                                sourceType = AppSource.REMOTE
                            )
                        )
                    }
                }

                if (apps.isEmpty()) {
                    return@use RemoteFetchResult.Failure(
                        "Repository '$clean' has releases, but none contain a downloadable APK asset.",
                        RemoteErrorKind.NO_RELEASES,
                        res.code
                    )
                }

                val latestByPackage = apps
                    .groupBy { it.packageName }
                    .mapNotNull { (_, group) -> group.maxByOrNull { it.latestRelease.versionCode } }

                RemoteFetchResult.Success(
                    document = CatalogueDocument(
                        vaultName = clean,
                        categories = defaultCategories(),
                        apps = latestByPackage
                    ),
                    summary = "Synced ${latestByPackage.size} app(s) from $clean."
                )
            }
        }.getOrElse { t ->
            RemoteFetchResult.Failure(
                "Network error contacting GitHub API: ${t.message ?: "Unable to connect"}. Check your internet and retry.",
                RemoteErrorKind.NETWORK_ERROR
            )
        }
    }

    companion object {
        const val DEFAULT_FENRIR_REPO = "Omega1301/Fenrir-Algiz"
        const val DEFAULT_FENRIR_PACKAGE = "com.fenriralgiz.app"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }
}
