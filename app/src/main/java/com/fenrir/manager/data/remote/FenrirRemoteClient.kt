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
    data class Failure(val message: String) : RemoteFetchResult()
}

class FenrirRemoteClient(
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true },
    private val client: OkHttpClient = defaultClient()
) {

    suspend fun fetchCatalogue(config: BackendConfig, authToken: String): RemoteFetchResult =
        withContext(Dispatchers.IO) {
            when (config.mode) {
                BackendMode.LOCAL_ONLY -> RemoteFetchResult.Failure("Remote backend is not configured. Using Local Vault.")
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
        if (cleanUrl.isBlank()) return RemoteFetchResult.Failure("Catalogue JSON URL is empty.")
        val uri = runCatching { URI(cleanUrl) }.getOrNull()
            ?: return RemoteFetchResult.Failure("Invalid catalogue URL format.")
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()
        val isLocal = host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2"
        if (requireHttps && scheme != "https" && !isLocal) {
            return RemoteFetchResult.Failure("HTTPS is required for remote catalogue connections.")
        }

        val req = Request.Builder()
            .url(cleanUrl)
            .header("Accept", "application/json")
            .header("User-Agent", "FENRIR-Manager/1.0")
            .apply {
                if (authToken.isNotBlank() && scheme == "https") {
                    header("Authorization", "Bearer $authToken")
                }
            }
            .build()

        return runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    val msg = when (res.code) {
                        401, 403 -> "Authentication failed (HTTP ${res.code}). Check your token."
                        404 -> "Catalogue file not found (HTTP 404)."
                        else -> "Remote server returned HTTP ${res.code}."
                    }
                    return@use RemoteFetchResult.Failure(msg)
                }
                val body = res.body?.string().orEmpty()
                if (body.isBlank()) return@use RemoteFetchResult.Failure("Remote catalogue response was empty.")
                val doc = json.decodeFromString<CatalogueDocument>(body)
                RemoteFetchResult.Success(
                    document = doc.copy(
                        apps = doc.apps.map { it.copy(sourceType = AppSource.REMOTE) }
                    ),
                    summary = "Synced ${doc.apps.size} app(s) from remote catalogue."
                )
            }
        }.getOrElse { t ->
            RemoteFetchResult.Failure("Sync failed: ${t.message ?: "Network error"}")
        }
    }

    private fun fetchGitHubReleases(repoSlug: String, authToken: String): RemoteFetchResult {
        val clean = repoSlug.trim().removePrefix("https://github.com/").trimEnd('/')
        if (!clean.matches(Regex("^[a-zA-Z0-9._-]+/[a-zA-Z0-9._-]+$"))) {
            return RemoteFetchResult.Failure("Enter repository as owner/repo (e.g. Omega1301/my-apps).")
        }
        val url = "https://api.github.com/repos/$clean/releases?per_page=30"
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
                    val msg = when (res.code) {
                        401, 403 -> "GitHub API access denied (${res.code}). Add a read token if private or rate-limited."
                        404 -> "GitHub repository '$clean' not found (404)."
                        else -> "GitHub API returned HTTP ${res.code}."
                    }
                    return@use RemoteFetchResult.Failure(msg)
                }
                val raw = res.body?.string().orEmpty()
                val releases = json.parseToJsonElement(raw) as? JsonArray
                    ?: return@use RemoteFetchResult.Failure("Unexpected GitHub releases response.")

                val apps = mutableListOf<VaultApp>()
                for ((index, el) in releases.withIndex()) {
                    val obj = el as? JsonObject ?: continue
                    val draft = obj["draft"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false
                    if (draft) continue
                    val tagName = obj["tag_name"]?.jsonPrimitive?.contentOrNull ?: continue
                    val releaseTitle = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: tagName
                    val bodyText = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val assets = obj["assets"]?.jsonArray ?: continue

                    for (assetEl in assets) {
                        val asset = assetEl.jsonObject
                        val assetName = asset["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        if (!assetName.endsWith(".apk", ignoreCase = true)) continue
                        val dlUrl = asset["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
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
                                category = "Tools",
                                shortDescription = "GitHub Release $tagName ($assetName)",
                                description = bodyText.ifBlank { "APK asset published in GitHub repository $clean." },
                                latestRelease = AppRelease(
                                    versionName = tagName.removePrefix("v"),
                                    versionCode = vCode,
                                    apkUrl = dlUrl,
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

                RemoteFetchResult.Success(
                    document = CatalogueDocument(
                        vaultName = clean,
                        categories = defaultCategories(),
                        apps = apps.distinctBy { it.packageName }
                    ),
                    summary = "Found ${apps.size} APK release asset(s) in $clean."
                )
            }
        }.getOrElse { t ->
            RemoteFetchResult.Failure("GitHub sync failed: ${t.message ?: "Network error"}")
        }
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }
}
