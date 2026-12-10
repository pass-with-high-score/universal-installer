package app.pwhs.core.network.drop

import android.content.Context
import app.pwhs.core.network.BinaryUploadClient
import app.pwhs.core.network.VirusDetecHttpHelper
import app.pwhs.core.network.VirusDetecService
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder

/**
 * Client for Phase 2 Quick Drop (6-digit cloud relay across Phone, Android TV, and Wear OS).
 */
open class QuickDropService(
    private val httpHelper: VirusDetecHttpHelper = VirusDetecHttpHelper(),
) {
    constructor(
        context: Context,
        client: HttpClient = VirusDetecService.defaultClient,
        baseUrl: String = VirusDetecService.PRIMARY_BASE_URL,
    ) : this(VirusDetecHttpHelper.fromContext(context, client, baseUrl))

    constructor(
        client: HttpClient = VirusDetecService.defaultClient,
        baseUrl: String = VirusDetecService.PRIMARY_BASE_URL,
        apiKey: String = VirusDetecService.DEFAULT_CLIENT_API_KEY,
        deviceIdProvider: (suspend () -> String?)? = null,
        proTokenProvider: (suspend () -> String?)? = null,
        syncTokenProvider: (suspend () -> String?)? = null,
    ) : this(
        VirusDetecHttpHelper(
            client = client,
            baseUrl = baseUrl,
            apiKey = apiKey,
            deviceIdProvider = deviceIdProvider,
            proTokenProvider = proTokenProvider,
            syncTokenProvider = syncTokenProvider,
        )
    )

    open suspend fun getQuota(): Result<DropQuota> = withContext(Dispatchers.IO) {
        runCatching {
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.get("$url/api/v1/drop/quota") {
                    httpHelper.attachCommonHeaders(this, includeJsonContentType = false)
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            QuickDropJsonParser.parseQuota(JSONObject(response.bodyAsText()))
        }
    }

    open suspend fun initDrop(request: DropInitRequest): Result<DropInitResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("file_name", request.fileName)
                put("file_size", request.fileSize)
                put("sha256", request.sha256)
                if (request.packageName.isNotBlank()) put("package_name", request.packageName)
                if (request.appName.isNotBlank()) put("app_name", request.appName)
                if (request.versionName.isNotBlank()) put("version_name", request.versionName)
                if (request.senderLabel.isNotBlank()) put("sender_label", request.senderLabel)
            }
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.post("$url/api/v1/drop/init") {
                    httpHelper.attachCommonHeaders(this)
                    setBody(payload.toString())
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            QuickDropJsonParser.parseInitResponse(JSONObject(response.bodyAsText()))
        }
    }

    open suspend fun initDrop(
        fileName: String,
        fileSize: Long,
        sha256: String,
        packageName: String = "",
        appName: String = "",
        versionName: String = "",
        senderLabel: String = "",
    ): Result<DropInitResponse> = initDrop(
        DropInitRequest(
            fileName = fileName,
            fileSize = fileSize,
            sha256 = sha256,
            packageName = packageName,
            appName = appName,
            versionName = versionName,
            senderLabel = senderLabel,
        )
    )

    /**
     * Streams [file] to R2 using either Single PUT or bounded RandomAccessFile multipart slices (0 OOM),
     * capturing each part's `ETag` response header and emitting aggregate 0..100% progress.
     */
    open suspend fun uploadDropFile(
        init: DropInitResponse,
        file: File,
        onProgress: (Int) -> Unit = {},
    ): Result<List<CompletedPart>> = withContext(Dispatchers.IO) {
        runCatching {
            require(file.exists() && file.isFile) { "Drop source file does not exist: ${file.path}" }
            val totalLength = file.length()
            var lastReportedPct = -1
            fun reportProgress(uploadedTotal: Long) {
                if (totalLength <= 0L) return
                val pct = ((uploadedTotal * 100L) / totalLength).toInt().coerceIn(0, 100)
                if (pct != lastReportedPct) {
                    lastReportedPct = pct
                    onProgress(pct)
                }
            }

            if (!init.isMultipart) {
                require(init.uploadUrl.isNotBlank()) { "Missing presigned upload URL for SINGLE_PUT drop" }
                val etag = BinaryUploadClient.putFileSlice(
                    uploadUrl = init.uploadUrl,
                    file = file,
                    offset = 0L,
                    length = totalLength,
                    onBytesTransferred = ::reportProgress,
                ).getOrThrow()
                if (lastReportedPct < 100) onProgress(100)
                return@runCatching if (etag.isNotBlank()) {
                    listOf(CompletedPart(partNumber = 1, etag = etag))
                } else {
                    emptyList()
                }
            }

            val multipart = requireNotNull(init.multipart) { "Missing multipart info for MULTIPART drop" }
            val sortedParts = multipart.partUrls.sortedBy { it.partNumber }
            require(sortedParts.isNotEmpty()) { "Empty part_urls for MULTIPART drop" }
            val effectivePartSize = if (init.partSizeBytes > 0L) {
                init.partSizeBytes
            } else {
                ((totalLength + sortedParts.size - 1) / sortedParts.size).coerceAtLeast(1L)
            }

            val completedParts = mutableListOf<CompletedPart>()
            var completedBytes = 0L
            for (part in sortedParts) {
                val slice = QuickDropJsonParser.computePartSlice(
                    totalBytes = totalLength,
                    partSizeBytes = effectivePartSize,
                    partNumber = part.partNumber,
                )
                if (slice.length <= 0L) continue
                val baseBytes = completedBytes
                val etag = BinaryUploadClient.putFileSlice(
                    uploadUrl = part.url,
                    file = file,
                    offset = slice.offset,
                    length = slice.length,
                    onBytesTransferred = { sliceUploaded ->
                        reportProgress(baseBytes + sliceUploaded)
                    },
                ).getOrThrow()
                completedBytes += slice.length
                completedParts.add(CompletedPart(partNumber = part.partNumber, etag = etag))
            }
            if (lastReportedPct < 100) onProgress(100)
            completedParts
        }
    }

    open suspend fun completeDrop(
        dropId: String,
        parts: List<CompletedPart> = emptyList(),
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedId = URLEncoder.encode(dropId.trim(), "UTF-8")
            val partsArray = JSONArray().apply {
                parts.forEach { part ->
                    put(
                        JSONObject().apply {
                            put("part_number", part.partNumber)
                            put("etag", part.etag)
                        }
                    )
                }
            }
            val payload = JSONObject().put("parts", partsArray)
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.post("$url/api/v1/drop/$encodedId/complete") {
                    httpHelper.attachCommonHeaders(this)
                    setBody(payload.toString())
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            Unit
        }
    }

    open suspend fun resolveDrop(pinCode: String): Result<DropResolveResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedPin = pinCode.trim().replace(" ", "")
            val payload = JSONObject().put("pin_code", normalizedPin)
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.post("$url/api/v1/drop/resolve") {
                    httpHelper.attachCommonHeaders(this)
                    setBody(payload.toString())
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            QuickDropJsonParser.parseResolveResponse(JSONObject(response.bodyAsText()))
        }
    }

    open suspend fun ackDrop(dropId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedId = URLEncoder.encode(dropId.trim(), "UTF-8")
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.post("$url/api/v1/drop/$encodedId/ack") {
                    httpHelper.attachCommonHeaders(this)
                    setBody("{}")
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            Unit
        }
    }

    open suspend fun deleteDrop(dropId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedId = URLEncoder.encode(dropId.trim(), "UTF-8")
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.delete("$url/api/v1/drop/$encodedId") {
                    httpHelper.attachCommonHeaders(this, includeJsonContentType = false)
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            Unit
        }
    }

    open suspend fun cancelDrop(dropId: String): Result<Unit> = deleteDrop(dropId)
}
