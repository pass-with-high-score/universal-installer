package app.pwhs.core.network

import android.content.Context
import android.net.Uri
import app.pwhs.core.util.TransferEstimator
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.DefaultRequest
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class DownloadProgress(
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val progress: Float?, // 0.0 .. 1.0, null if indeterminate (unknown total)
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long? = null,
    val activeThreads: Int = 1,
)

sealed interface DownloadResult {
    data class Success(val file: File, val fileName: String, val totalBytes: Long) : DownloadResult
    data class Error(val message: String, val throwable: Throwable? = null) : DownloadResult
    data object Cancelled : DownloadResult
}

/**
 * Downloads APKs/packages from HTTP/HTTPS URLs into a temporary cache directory using
 * [SegmentedDownloadEngine] (multi-threaded HTTP Range download with dynamic part splitting
 * and automatic single-stream fallback).
 */
class NetworkApkDownloader(private val context: Context) {

    private val httpClient: HttpClient by lazy {
        HttpClient(OkHttp) {
            followRedirects = true
            install(HttpTimeout) {
                connectTimeoutMillis = 15_000L
                socketTimeoutMillis = 60_000L
            }
            install(DefaultRequest) {
                header(HttpHeaders.UserAgent, "UniversalInstaller/${getAppVersionName()}")
                header(HttpHeaders.Accept, "*/*")
            }
        }
    }

    private val segmentedEngine: SegmentedDownloadEngine by lazy {
        SegmentedDownloadEngine(httpClient)
    }

    suspend fun download(
        url: String,
        onProgress: (DownloadProgress) -> Unit = {},
    ): DownloadResult = download(
        url = url,
        maxConnections = SegmentedDownloadEngine.DEFAULT_MAX_CONNECTIONS,
        onProgress = onProgress,
    )

    suspend fun download(
        url: String,
        maxConnections: Int,
        onProgress: (DownloadProgress) -> Unit = {},
    ): DownloadResult = withContext(Dispatchers.IO) {
        var targetFile: File? = null
        try {
            val normalizedUrl = normalizeUrlOrShortcode(url.trim())
            val downloadDir = File(context.cacheDir, "network_downloads").apply { mkdirs() }
            val fallbackName = extractFileNameFromUrl(normalizedUrl)
            val ext = fallbackName.substringAfterLast('.', "apk").lowercase()
            val safeExtension = if (ext in SUPPORTED_EXTENSIONS) ext else "apk"
            val baseName = fallbackName.substringBeforeLast('.').ifBlank { "download" }
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .take(48)

            targetFile = File(downloadDir, "${baseName}_${System.currentTimeMillis()}.$safeExtension")

            val estimator = TransferEstimator()
            val downloaded = segmentedEngine.download(
                url = normalizedUrl,
                destination = targetFile,
                maxConnections = maxConnections,
                knownFileName = fallbackName,
                onProgress = { bytesRead, totalBytes, _, activeThreads ->
                    val estimate = estimator.update(bytesRead, totalBytes)
                    val progressRatio = if (totalBytes > 0L) {
                        (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else {
                        null
                    }
                    onProgress(
                        DownloadProgress(
                            bytesDownloaded = bytesRead,
                            totalBytes = totalBytes,
                            progress = progressRatio,
                            speedBytesPerSec = estimate.speedBytesPerSec,
                            etaSeconds = estimate.etaSeconds,
                            activeThreads = activeThreads,
                        )
                    )
                },
            )

            // If server returned a Content-Disposition filename with a different supported extension, rename file.
            val finalFile = alignExtensionIfNeeded(downloaded.file, downloaded.fileName)
            onProgress(
                DownloadProgress(
                    bytesDownloaded = downloaded.totalBytes,
                    totalBytes = downloaded.totalBytes,
                    progress = 1f,
                    speedBytesPerSec = 0L,
                    etaSeconds = 0L,
                    activeThreads = 1,
                )
            )

            DownloadResult.Success(
                file = finalFile,
                fileName = downloaded.fileName.ifBlank { finalFile.name },
                totalBytes = downloaded.totalBytes,
            )
        } catch (_: CancellationException) {
            runCatching { targetFile?.delete() }
            DownloadResult.Cancelled
        } catch (e: Throwable) {
            runCatching { targetFile?.delete() }
            DownloadResult.Error(toFriendlyErrorMessage(e), e)
        }
    }

    private fun alignExtensionIfNeeded(file: File, resolvedName: String): File {
        val resolvedExt = resolvedName.substringAfterLast('.', "").lowercase()
        if (resolvedExt !in SUPPORTED_EXTENSIONS) return file
        if (file.extension.equals(resolvedExt, ignoreCase = true)) return file
        val renamed = File(file.parentFile, "${file.nameWithoutExtension}.$resolvedExt")
        return if (file.renameTo(renamed)) renamed else file
    }

    private fun extractFileNameFromUrl(url: String): String {
        val parsed = runCatching { Uri.parse(url) }.getOrNull()
        val segment = parsed?.lastPathSegment?.takeIf { it.isNotBlank() }
        return segment ?: "download.apk"
    }

    private fun getAppVersionName(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
    }.getOrDefault("1.0")

    private fun toFriendlyErrorMessage(e: Throwable): String {
        val msg = e.message.orEmpty()
        return when {
            msg.contains("Web page detected", ignoreCase = true) -> msg
            e is java.net.UnknownHostException -> "Unable to resolve host. Check your internet connection or URL."
            e is java.net.SocketTimeoutException -> "Connection timed out. The server took too long to respond."
            e is javax.net.ssl.SSLException -> "SSL/TLS connection failed. The server certificate may be invalid."
            msg.isNotBlank() -> msg
            else -> "Download failed"
        }
    }

    companion object {
        private val SUPPORTED_EXTENSIONS = setOf("apk", "xapk", "apks", "apkm", "zip")

        /**
         * Normalizes a user-supplied URL or Aftvnews Downloader shortcode (e.g. `123456`).
         */
        fun normalizeUrlOrShortcode(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return trimmed
            if (trimmed.all { it.isDigit() } && trimmed.length in 3..10) {
                return "https://aftv.news/$trimmed"
            }
            if (!trimmed.startsWith("http://", ignoreCase = true) &&
                !trimmed.startsWith("https://", ignoreCase = true)
            ) {
                return "https://$trimmed"
            }
            return trimmed
        }
    }
}
