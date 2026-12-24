package app.pwhs.core.network

import app.pwhs.core.domain.model.FalsePositiveRequest
import app.pwhs.core.domain.model.FalsePositiveResponse
import app.pwhs.core.domain.model.FalsePositiveSampleUpload
import app.pwhs.core.domain.model.LookupRequest
import app.pwhs.core.domain.model.LookupResponse
import app.pwhs.core.domain.model.ScanReport
import app.pwhs.core.domain.model.ScanStepUpdate
import app.pwhs.core.domain.model.UploadTicketResponse
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import io.ktor.utils.io.readUTF8Line
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale

open class VirusDetecService(
    private val client: HttpClient = defaultClient,
    private val baseUrl: String = PRIMARY_BASE_URL,
    private val apiKey: String = DEFAULT_CLIENT_API_KEY,
    var deviceIdProvider: (suspend () -> String?)? = null,
    var proTokenProvider: (suspend () -> String?)? = null,
    var syncTokenProvider: (suspend () -> String?)? = null,
    var appFlavorProvider: (() -> String?)? = { VirusDetecHttpHelper.defaultAppFlavor },
) {
    companion object {
        const val PRIMARY_BASE_URL = "https://virusdetect.pwhs.app"
        const val FALLBACK_BASE_URL = "https://virusdetec.nguyenquangminh623.workers.dev"
        const val DEFAULT_CLIENT_API_KEY = "vd_client_live_u89b21f00a"
        const val NETWORK_ERROR_TAG = "__NETWORK_ERROR__"

        val defaultClient: HttpClient by lazy {
            HttpClient(OkHttp) {
                install(HttpTimeout) {
                    requestTimeoutMillis = 60_000
                    connectTimeoutMillis = 15_000
                    socketTimeoutMillis = 60_000
                }
            }
        }
    }

    private val httpHelper: VirusDetecHttpHelper = VirusDetecHttpHelper(
        client = client,
        baseUrl = baseUrl,
        fallbackBaseUrl = FALLBACK_BASE_URL,
        apiKey = apiKey,
        deviceIdProvider = { deviceIdProvider?.invoke() },
        proTokenProvider = { proTokenProvider?.invoke() },
        syncTokenProvider = { syncTokenProvider?.invoke() },
        appFlavorProvider = { appFlavorProvider?.invoke() },
    )

    data class ApkHashes(
        val sha256: String,
        val md5: String,
    )

    suspend fun computeHashes(input: InputStream): ApkHashes = withContext(Dispatchers.IO) {
        val shaDigest = MessageDigest.getInstance("SHA-256")
        val md5Digest = MessageDigest.getInstance("MD5")
        val buffer = ByteArray(8192)
        var read: Int
        while (input.read(buffer).also { read = it } != -1) {
            shaDigest.update(buffer, 0, read)
            md5Digest.update(buffer, 0, read)
        }
        ApkHashes(
            sha256 = shaDigest.digest().joinToString("") { "%02x".format(it) },
            md5 = md5Digest.digest().joinToString("") { "%02x".format(it) },
        )
    }

    suspend fun computeSha256(input: InputStream): String = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        var read: Int
        while (input.read(buffer).also { read = it } != -1) {
            digest.update(buffer, 0, read)
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun checkHealth(): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val response: HttpResponse = client.get("$baseUrl/health")
            response.status.isSuccess()
        }
    }

    open suspend fun getServerTime(): Result<ServerTimeResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val response = httpHelper.executeWithFallback { url ->
                client.get("$url/api/v1/time")
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            val json = JSONObject(response.bodyAsText())
            ServerTimeResponse(
                timestamp = json.optLong("timestamp"),
                iso = json.optSafeString("iso"),
                dateUtc = json.optSafeString("date_utc"),
            )
        }
    }

    internal fun buildLookupPayload(request: LookupRequest): JSONObject = JSONObject().apply {
        put("sha256", request.sha256)
        val normalizedMd5 = request.md5.trim().lowercase()
        if (normalizedMd5.length == 32 && normalizedMd5.all { it in '0'..'9' || it in 'a'..'f' }) {
            put("md5", normalizedMd5)
        }
        if (request.packageName.isNotBlank()) put("package_name", request.packageName)
        if (request.appName.isNotBlank()) put("app_name", request.appName)
        if (request.versionName.isNotBlank()) put("version_name", request.versionName)
        if (request.versionCode > 0) put("version_code", request.versionCode)
        if (request.minSdk > 0) put("min_sdk", request.minSdk)
        if (request.targetSdk > 0) put("target_sdk", request.targetSdk)
        if (request.certSha256.isNotBlank()) put("cert_sha256", request.certSha256)
        if (request.permissions.isNotEmpty()) put("permissions", JSONArray(request.permissions))
        if (request.services.isNotEmpty()) put("services", JSONArray(request.services))
        if (request.receivers.isNotEmpty()) put("receivers", JSONArray(request.receivers))
        if (request.installerPackage.isNotBlank()) put("installer_package", request.installerPackage)
    }

    open suspend fun lookup(
        request: LookupRequest,
        language: String = Locale.getDefault().language.ifBlank { "vi" },
    ): Result<LookupResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildLookupPayload(request)

            val response = httpHelper.executeWithFallback { url ->
                client.post("$url/api/v1/scan/lookup") {
                    httpHelper.attachCommonHeaders(this, language)
                    setBody(payload.toString())
                }
            }

            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }

            parseLookupResponse(JSONObject(response.bodyAsText()))
        }
    }

    open suspend fun createUploadTicket(
        sha256: String,
        fileSize: Long,
        language: String = Locale.getDefault().language.ifBlank { "vi" },
    ): Result<UploadTicketResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("sha256", sha256)
                put("file_size", fileSize)
            }

            val response = httpHelper.executeWithFallback { url ->
                client.post("$url/api/v1/scan/upload-ticket") {
                    httpHelper.attachCommonHeaders(this, language)
                    setBody(payload.toString())
                }
            }

            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }

            val json = JSONObject(response.bodyAsText())
            UploadTicketResponse(
                jobId = json.optSafeString("job_id"),
                uploadUrl = json.optSafeString("upload_url"),
                method = json.optSafeString("method", "PUT"),
                contentType = json.optSafeString("content_type", "application/vnd.android.package-archive"),
                expiresInSeconds = json.optInt("expires_in_seconds", 900),
            )
        }
    }

    open suspend fun uploadBinary(
        uploadUrl: String,
        file: File,
        onProgress: (Int) -> Unit = {},
    ): Result<Unit> = BinaryUploadClient.putFile(
        uploadUrl = uploadUrl,
        file = file,
        onProgress = onProgress,
    )

    open suspend fun startScan(
        jobId: String,
        language: String = Locale.getDefault().language.ifBlank { "vi" },
        appName: String = "",
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("job_id", jobId)
                if (appName.isNotBlank()) {
                    put("app_name", appName.trim())
                }
            }
            val response = httpHelper.executeWithFallback { url ->
                client.post("$url/api/v1/scan/start") {
                    httpHelper.attachCommonHeaders(this, language)
                    setBody(payload.toString())
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            JSONObject(response.bodyAsText()).optSafeString("status")
        }
    }

    open fun watchScanStream(
        jobId: String,
        language: String = Locale.getDefault().language.ifBlank { "vi" },
    ): Flow<ScanStepUpdate> = flow {
        val streamUrl = "$baseUrl/api/v1/scan/jobs/$jobId/stream?lang=$language"
        client.prepareGet(streamUrl) {
            httpHelper.attachCommonHeaders(this, language, includeJsonContentType = false)
            header("Accept", "text/event-stream")
            header("Cache-Control", "no-cache")
            timeout {
                requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                socketTimeoutMillis = 120_000L
            }
        }.execute { response ->
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            val channel = response.bodyAsChannel()
            while (!channel.isClosedForRead) {
                val line = channel.readUTF8Line() ?: break
                val update = parseSseLine(line)
                if (update != null) {
                    emit(update)
                    if (update.status == "COMPLETED" || update.status == "FAILED") {
                        break
                    }
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    suspend fun submitFalsePositive(
        request: FalsePositiveRequest,
        language: String = Locale.getDefault().language.ifBlank { "vi" },
    ): Result<FalsePositiveResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildFalsePositivePayload(request)

            val response = httpHelper.executeWithFallback { url ->
                client.post("$url/api/v1/reports/false-positive") {
                    httpHelper.attachCommonHeaders(this, language)
                    setBody(payload.toString())
                }
            }

            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }

            parseFalsePositiveResponse(JSONObject(response.bodyAsText()))
        }
    }

    open suspend fun uploadFalsePositiveSample(
        sampleUpload: FalsePositiveSampleUpload,
        reportId: String,
        file: File,
        language: String = Locale.getDefault().language.ifBlank { "vi" },
        onProgress: (Int) -> Unit = {},
        onConfirming: () -> Unit = {},
    ): Result<Unit> = uploadFalsePositiveSampleWithHelper(
        httpHelper = httpHelper,
        sampleUpload = sampleUpload,
        reportId = reportId,
        file = file,
        language = language,
        onProgress = onProgress,
        onConfirming = onConfirming,
    )

    open suspend fun getTrialStatus(
        language: String = Locale.getDefault().language.ifBlank { "vi" },
    ): Result<TrialStatusResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val response = httpHelper.executeWithFallback { url ->
                client.get("$url/api/v1/trial/status") {
                    httpHelper.attachCommonHeaders(this, language)
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            parseTrialStatusResponse(JSONObject(response.bodyAsText()))
        }
    }

    open suspend fun claimTrial(
        claimType: String,
        durationHours: Int,
        milestoneId: String = "",
        language: String = Locale.getDefault().language.ifBlank { "vi" },
    ): Result<TrialStatusResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("claim_type", claimType)
                put("duration_hours", durationHours)
                if (milestoneId.isNotBlank()) {
                    put("milestone_id", milestoneId)
                }
            }
            val response = httpHelper.executeWithFallback { url ->
                client.post("$url/api/v1/trial/claim") {
                    httpHelper.attachCommonHeaders(this, language)
                    setBody(payload.toString())
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            parseTrialStatusResponse(JSONObject(response.bodyAsText()))
        }
    }

    open suspend fun verifyGooglePlayPurchase(
        purchaseToken: String,
        productId: String,
        productType: String,
        packageName: String,
        language: String = Locale.getDefault().language.ifBlank { "vi" },
    ): Result<ProVerifyResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("purchase_token", purchaseToken)
                put("product_id", productId)
                put("product_type", productType)
                put("package_name", packageName)
            }
            val response = httpHelper.executeWithFallback { url ->
                client.post("$url/api/v1/billing/google/verify") {
                    httpHelper.attachCommonHeaders(this, language)
                    header("X-Client-Capabilities", "email-sync-v1")
                    setBody(payload.toString())
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            val json = JSONObject(response.bodyAsText())
            ProVerifyResponse(
                proToken = json.optSafeString("pro_token"),
                expiresAt = json.optLong("expires_at", 0L),
                orderId = json.optSafeString("order_id"),
                productId = json.optSafeString("product_id"),
                status = json.optSafeString("status"),
                maskedEmail = json.optSafeString("masked_email"),
                restoreTicket = json.optSafeString("restore_ticket"),
                type = json.optSafeString("type"),
                slotsAdded = json.optInt("slots_added", 0),
                extraDeviceSlots = json.optInt("extra_device_slots", 0),
                maxProDevices = json.optInt("max_pro_devices", 0),
                shouldConsume = json.optBoolean("should_consume", false),
            )
        }
    }

    open suspend fun getProStatus(
        language: String = Locale.getDefault().language.ifBlank { "vi" },
    ): Result<app.pwhs.core.domain.model.ProStatusResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val response = httpHelper.executeWithFallback { url ->
                client.get("$url/api/v1/billing/pro/status") {
                    httpHelper.attachCommonHeaders(this, language)
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            val json = JSONObject(response.bodyAsText())
            app.pwhs.core.domain.model.ProStatusResponse(
                isPro = json.optBoolean("is_pro", false),
                proType = json.optSafeString("pro_type").ifBlank { "free" },
                proSlotRequired = json.optBoolean("pro_slot_required", false),
                boundEmail = json.optSafeString("bound_email"),
            )
        }
    }

    internal fun parseSseLine(line: String): ScanStepUpdate? =
        VirusDetecJsonParser.parseSseLine(line)

    internal fun parseTrialStatusResponse(json: JSONObject): TrialStatusResponse =
        VirusDetecJsonParser.parseTrialStatusResponse(json)

    internal fun parseLookupResponse(json: JSONObject): LookupResponse =
        VirusDetecJsonParser.parseLookupResponse(json)

    internal fun parseScanStepUpdate(json: JSONObject): ScanStepUpdate =
        VirusDetecJsonParser.parseScanStepUpdate(json)

    internal fun parseScanReport(json: JSONObject): ScanReport =
        VirusDetecJsonParser.parseScanReport(json)
}
