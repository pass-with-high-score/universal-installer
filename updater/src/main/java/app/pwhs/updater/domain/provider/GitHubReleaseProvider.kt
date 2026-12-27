package app.pwhs.updater.domain.provider

import app.pwhs.updater.data.remote.createUpdaterHttpClient
import app.pwhs.updater.domain.model.AssetArtifact
import app.pwhs.updater.domain.model.ReleaseDetails
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import timber.log.Timber
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Update source provider for GitHub Releases using GitHub REST API v3,
 * with a lightweight HTML fallback when the unauthenticated API rate limit is hit.
 */
class GitHubReleaseProvider(
    private val client: HttpClient = createUpdaterHttpClient(),
) : UpdateSourceProvider {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val packageExtensions = setOf(".apk", ".apks", ".xapk", ".apkm")

    override fun canHandle(url: String): Boolean {
        val lower = url.lowercase().trim()
        return lower.contains("github.com") && extractRepoPath(url) != null
    }

    override suspend fun fetchLatestRelease(
        url: String,
        includePrereleases: Boolean,
        eTag: String?,
        apiToken: String?,
        assetFilterRegex: String?,
    ): Result<ReleaseDetails?> = withContext(Dispatchers.IO) {
        val repoPath = extractRepoPath(url)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid GitHub repository URL: $url"))

        try {
            val apiUrl = "https://api.github.com/repos/$repoPath/releases?per_page=20"
            val assetRegex = assetRegexOrNull(assetFilterRegex)

            val response = client.get(apiUrl) {
                header("Accept", "application/vnd.github.v3+json")
                header("User-Agent", "UniversalInstaller-AppUpdater")
                if (!eTag.isNullOrBlank()) {
                    header("If-None-Match", eTag)
                }
                if (!apiToken.isNullOrBlank()) {
                    header("Authorization", "Bearer $apiToken")
                }
            }

            if (response.status == HttpStatusCode.NotModified) {
                return@withContext Result.success(null)
            }

            if (response.status != HttpStatusCode.OK) {
                val isRateLimited = response.status == HttpStatusCode.Forbidden ||
                    response.status == HttpStatusCode.TooManyRequests
                if (isRateLimited) {
                    val webFallback = fetchLatestReleaseWebFallback(repoPath, assetRegex)
                    if (webFallback.isSuccess) {
                        return@withContext webFallback
                    }
                    return@withContext Result.failure(
                        RuntimeException(
                            "GitHub API rate limit exceeded (${response.status.value}). Add a GitHub token in Updater Settings or try again later."
                        )
                    )
                }
                return@withContext Result.failure(
                    RuntimeException("GitHub API returned error: ${response.status.value} ${response.status.description}")
                )
            }

            val responseBody = response.bodyAsText()
            val newETag = response.headers["ETag"]

            val array = json.parseToJsonElement(responseBody).jsonArray
            if (array.isEmpty()) return@withContext Result.failure(NoSuchElementException("No releases found"))

            val candidates = array.mapNotNull { it as? JsonObject }.filter { obj ->
                val isDraft = obj["draft"]?.jsonPrimitive?.booleanOrNull ?: false
                !isDraft
            }

            val targetRelease = if (assetRegex != null) {
                val matched = if (includePrereleases) {
                    candidates.firstOrNull { hasPackageAsset(it, assetRegex) }
                } else {
                    candidates.firstOrNull { obj ->
                        val isPrerelease = obj["prerelease"]?.jsonPrimitive?.booleanOrNull ?: false
                        !isPrerelease && hasPackageAsset(obj, assetRegex)
                    }
                }
                if (matched == null) {
                    return@withContext Result.success(null)
                }
                matched
            } else if (includePrereleases) {
                candidates.firstOrNull { hasPackageAsset(it) }
                    ?: candidates.firstOrNull()
                    ?: array.first().jsonObject
            } else {
                candidates.firstOrNull { obj ->
                    val isPrerelease = obj["prerelease"]?.jsonPrimitive?.booleanOrNull ?: false
                    !isPrerelease && hasPackageAsset(obj)
                } ?: candidates.firstOrNull { obj ->
                    val isPrerelease = obj["prerelease"]?.jsonPrimitive?.booleanOrNull ?: false
                    !isPrerelease
                } ?: array.first().jsonObject
            }

            val details = parseReleaseObject(targetRelease, newETag)
            Result.success(details)
        } catch (e: Exception) {
            Timber.e(e, "Failed to fetch release from GitHub API for $url — trying web fallback")
            val webFallback = fetchLatestReleaseWebFallback(repoPath, assetRegexOrNull(assetFilterRegex))
            if (webFallback.isSuccess) {
                return@withContext webFallback
            }
            Result.failure(e)
        }
    }

    private fun assetRegexOrNull(raw: String?): Regex? = raw
        ?.takeIf { it.isNotBlank() }
        ?.let { runCatching { Regex(it, RegexOption.IGNORE_CASE) }.getOrNull() }

    private suspend fun fetchLatestReleaseWebFallback(
        repoPath: String,
        assetRegex: Regex?,
    ): Result<ReleaseDetails?> = runCatching {
        val latestResp = client.get("https://github.com/$repoPath/releases/latest") {
            header("Accept", "text/html")
            header("User-Agent", "UniversalInstaller-AppUpdater")
        }
        val finalPath = latestResp.call.request.url.encodedPath
        val rawTag = finalPath.substringAfter("/releases/tag/", "").substringBefore('/').substringBefore('?')
        if (rawTag.isBlank()) {
            throw NoSuchElementException("No latest release tag found for $repoPath")
        }
        val tag = URLDecoder.decode(rawTag, "UTF-8")
        val encodedTag = URLEncoder.encode(tag, "UTF-8").replace("+", "%20")
        val assetsResp = client.get("https://github.com/$repoPath/releases/expanded_assets/$encodedTag") {
            header("Accept", "text/html")
            header("User-Agent", "UniversalInstaller-AppUpdater")
        }
        if (assetsResp.status != HttpStatusCode.OK) {
            throw RuntimeException("GitHub web fallback returned ${assetsResp.status.value}")
        }
        val html = assetsResp.bodyAsText()
        val assets = parseExpandedAssetsHtml(html, repoPath)
        if (assetRegex != null && assets.none {
                packageExtensions.any { ext -> it.name.endsWith(ext, ignoreCase = true) } &&
                    assetRegex.containsMatchIn(it.name)
            }
        ) {
            return@runCatching null
        }
        ReleaseDetails(
            tagName = tag,
            versionName = extractCleanVersion(tag),
            title = tag,
            releaseNotes = null,
            publishedAt = null,
            isPrerelease = false,
            assets = assets,
            iconUrl = null,
            eTag = null,
        )
    }

    private fun hasPackageAsset(obj: JsonObject, assetRegex: Regex? = null): Boolean {
        val assets = obj["assets"]?.jsonArray ?: return false
        return assets.any { item ->
            val name = (item as? JsonObject)?.get("name")?.jsonPrimitive?.content ?: ""
            packageExtensions.any { ext -> name.endsWith(ext, ignoreCase = true) } &&
                (assetRegex == null || assetRegex.containsMatchIn(name))
        }
    }

    private fun parseReleaseObject(obj: JsonObject, eTag: String?): ReleaseDetails {
        val tagName = obj["tag_name"]?.jsonPrimitive?.content ?: ""
        val title = obj["name"]?.jsonPrimitive?.content
        val body = obj["body"]?.jsonPrimitive?.content
        val isPrerelease = obj["prerelease"]?.jsonPrimitive?.booleanOrNull ?: false
        val publishedAtStr = obj["published_at"]?.jsonPrimitive?.content

        val assets = obj["assets"]?.jsonArray?.mapNotNull { item ->
            val assetObj = item.jsonObject
            val name = assetObj["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val downloadUrl = assetObj["browser_download_url"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val size = assetObj["size"]?.jsonPrimitive?.longOrNull ?: 0L
            val contentType = assetObj["content_type"]?.jsonPrimitive?.content
            AssetArtifact(
                name = name,
                downloadUrl = downloadUrl,
                sizeBytes = size,
                contentType = contentType,
            )
        } ?: emptyList()

        val avatarUrl = obj["author"]?.jsonObject?.get("avatar_url")?.jsonPrimitive?.content
        val cleanVersion = extractCleanVersion(tagName)

        return ReleaseDetails(
            tagName = tagName,
            versionName = cleanVersion,
            title = title,
            releaseNotes = body,
            publishedAt = parseIsoDate(publishedAtStr),
            isPrerelease = isPrerelease,
            assets = assets,
            iconUrl = avatarUrl,
            eTag = eTag,
        )
    }

    companion object {
        fun extractRepoPath(url: String): String? {
            var clean = url.trim().substringBefore('?').substringBefore('#')
            clean = clean.replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
            clean = clean.replace(Regex("^www\\.", RegexOption.IGNORE_CASE), "")
            clean = when {
                clean.startsWith("api.github.com/repos/", ignoreCase = true) ->
                    clean.substring("api.github.com/repos/".length)
                clean.startsWith("github.com/", ignoreCase = true) ->
                    clean.substring("github.com/".length)
                else -> return null
            }

            val parts = clean.split("/").filter { it.isNotBlank() }
            if (parts.size >= 2) {
                val owner = parts[0]
                val repo = parts[1].removeSuffix(".git")
                if (owner.isNotBlank() && repo.isNotBlank()) {
                    return "$owner/$repo"
                }
            }
            return null
        }

        fun parseExpandedAssetsHtml(html: String, repoPath: String): List<AssetArtifact> {
            val escapedRepo = Regex.escape(repoPath.trim('/'))
            val hrefRegex = Regex(
                """href="(/$escapedRepo/releases/download/[^"/]+/([^"?#]+))"""",
                RegexOption.IGNORE_CASE,
            )
            return hrefRegex.findAll(html)
                .map { match ->
                    val path = match.groupValues[1]
                    val rawName = match.groupValues[2]
                    val decodedName = runCatching { URLDecoder.decode(rawName, "UTF-8") }.getOrDefault(rawName)
                    AssetArtifact(
                        name = decodedName,
                        downloadUrl = "https://github.com$path",
                        sizeBytes = 0L,
                    )
                }
                .distinctBy { it.downloadUrl }
                .toList()
        }

        fun extractCleanVersion(tag: String): String {
            return tag.trim()
                .removePrefix("v")
                .removePrefix("V")
                .removePrefix("release-")
                .removePrefix("release_")
                .removePrefix("app-")
                .removePrefix("v.")
        }

        private fun parseIsoDate(iso: String?): Long? {
            if (iso.isNullOrBlank()) return null
            return runCatching {
                java.time.Instant.parse(iso).toEpochMilli()
            }.getOrNull()
        }
    }
}
