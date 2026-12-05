package app.pwhs.core.network

import app.pwhs.core.domain.model.Finding
import app.pwhs.core.domain.model.FalsePositiveRequest
import app.pwhs.core.domain.model.FalsePositiveResponse
import app.pwhs.core.domain.model.LookupRequest
import app.pwhs.core.domain.model.LookupResponse
import app.pwhs.core.domain.model.ScanReport
import app.pwhs.core.domain.model.ScanStepUpdate
import app.pwhs.core.domain.model.SeverityLevel
import app.pwhs.core.domain.model.UploadTicketResponse
import app.pwhs.core.domain.model.Verdict
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.readUTF8Line
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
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

    private suspend fun HttpRequestBuilder.attachCommonHeaders(language: String) {
        contentType(ContentType.Application.Json)
        header("X-API-Key", apiKey)
        header("Accept-Language", language)
        val devId = runCatching { deviceIdProvider?.invoke() }.getOrNull()
        if (!devId.isNullOrBlank()) {
            header("X-Device-ID", devId)
        }
        val proToken = runCatching { proTokenProvider?.invoke() }.getOrNull()
        if (!proToken.isNullOrBlank()) {
            header("X-Pro-Token", proToken)
        }
    }

    private suspend fun handleApiError(response: HttpResponse): Nothing {
        val rateLimit = parseRateLimitHeaders(response.headers)
        val body = runCatching { response.bodyAsText() }.getOrDefault("")
        val json = runCatching { JSONObject(body) }.getOrNull()
        val errorCode = json?.optString("error_code")?.takeIf { it.isNotBlank() }
        val message = json?.optString("message")?.takeIf { it.isNotBlank() }
            ?: json?.optString("error")?.takeIf { it.isNotBlank() }
            ?: "Request failed with HTTP ${response.status.value}"
        throw VirusDetecApiException(
            httpCode = response.status.value,
            errorCode = errorCode,
            message = message,
            rateLimit = rateLimit,
        )
    }

    private fun parseRateLimitHeaders(headers: io.ktor.http.Headers): RateLimitInfo {
        return RateLimitInfo(
            limit = headers["X-RateLimit-Limit"]?.toIntOrNull(),
            remaining = headers["X-RateLimit-Remaining"]?.toIntOrNull(),
            reset = headers["X-RateLimit-Reset"]?.toLongOrNull(),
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
            val response = executeWithFallback { url ->
                client.get("$url/api/v1/time")
            }
            if (!response.status.isSuccess()) {
                handleApiError(response)
            }
            val json = JSONObject(response.bodyAsText())
            ServerTimeResponse(
                timestamp = json.optLong("timestamp"),
                iso = json.optString("iso"),
                dateUtc = json.optString("date_utc"),
            )
        }
    }

    open suspend fun lookup(
        request: LookupRequest,
        language: String = Locale.getDefault().language.ifBlank { "vi" },
    ): Result<LookupResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("sha256", request.sha256)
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
            }

            val response = executeWithFallback { url ->
                client.post("$url/api/v1/scan/lookup") {
                    attachCommonHeaders(language)
                    setBody(payload.toString())
                }
            }

            if (!response.status.isSuccess()) {
                handleApiError(response)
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

            val response = executeWithFallback { url ->
                client.post("$url/api/v1/scan/upload-ticket") {
                    attachCommonHeaders(language)
                    setBody(payload.toString())
                }
            }

            if (!response.status.isSuccess()) {
                handleApiError(response)
            }

            val json = JSONObject(response.bodyAsText())
            UploadTicketResponse(
                jobId = json.optString("job_id"),
                uploadUrl = json.optString("upload_url"),
                method = json.optString("method", "PUT"),
                contentType = json.optString("content_type", "application/vnd.android.package-archive"),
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
            val response = executeWithFallback { url ->
                client.post("$url/api/v1/scan/start") {
                    attachCommonHeaders(language)
                    setBody(payload.toString())
                }
            }
            if (!response.status.isSuccess()) {
                handleApiError(response)
            }
            JSONObject(response.bodyAsText()).optString("status")
        }
    }

    open fun watchScanStream(
        jobId: String,
        language: String = Locale.getDefault().language.ifBlank { "vi" },
    ): Flow<ScanStepUpdate> = flow {
        val streamUrl = "$baseUrl/api/v1/scan/jobs/$jobId/stream?lang=$language"
        val devId = runCatching { deviceIdProvider?.invoke() }.getOrNull()
        val proToken = runCatching { proTokenProvider?.invoke() }.getOrNull()
        val response: HttpResponse = client.get(streamUrl) {
            header("X-API-Key", apiKey)
            header("Accept-Language", language)
            if (!devId.isNullOrBlank()) {
                header("X-Device-ID", devId)
            }
            if (!proToken.isNullOrBlank()) {
                header("X-Pro-Token", proToken)
            }
        }

        val channel = response.bodyAsChannel()
        while (!channel.isClosedForRead) {
            val line = channel.readUTF8Line() ?: break
            val update = parseSseLine(line)
            if (update != null) {
                emit(update)
                if (update.status == "COMPLETED" || update.status == "FAILED") {
                    return@flow
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    internal fun parseSseLine(line: String): ScanStepUpdate? {
        if (!line.startsWith("data:")) return null
        val dataContent = line.removePrefix("data:").trim()
        if (dataContent.isEmpty() || dataContent == "{}") return null
        return runCatching {
            val json = JSONObject(dataContent)
            parseScanStepUpdate(json)
        }.onFailure {
            Timber.w(it, "Failed to parse SSE line: $dataContent")
        }.getOrNull()
    }

    suspend fun submitFalsePositive(
        request: FalsePositiveRequest,
        language: String = Locale.getDefault().language.ifBlank { "vi" },
    ): Result<FalsePositiveResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("sha256", request.sha256)
                if (request.packageName.isNotBlank()) put("package_name", request.packageName)
                if (request.appName.isNotBlank()) put("app_name", request.appName)
                put("reason", request.reason)
                if (request.contactEmail.isNotBlank()) put("contact_email", request.contactEmail)
                if (request.category.isNotBlank()) put("category", request.category)
                if (request.sourceUrl.isNotBlank()) put("source_url", request.sourceUrl)
                if (request.installSource.isNotBlank()) put("install_source", request.installSource)
            }

            val response = executeWithFallback { url ->
                client.post("$url/api/v1/reports/false-positive") {
                    attachCommonHeaders(language)
                    setBody(payload.toString())
                }
            }

            if (!response.status.isSuccess()) {
                handleApiError(response)
            }

            val json = JSONObject(response.bodyAsText())
            FalsePositiveResponse(
                status = json.optString("status"),
                message = json.optString("message"),
                reportId = json.optString("report_id"),
                sha256 = json.optString("sha256"),
            )
        }
    }

    open suspend fun getTrialStatus(
        language: String = Locale.getDefault().language.ifBlank { "vi" },
    ): Result<TrialStatusResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val response = executeWithFallback { url ->
                client.get("$url/api/v1/trial/status") {
                    attachCommonHeaders(language)
                }
            }
            if (!response.status.isSuccess()) {
                handleApiError(response)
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
            val response = executeWithFallback { url ->
                client.post("$url/api/v1/trial/claim") {
                    attachCommonHeaders(language)
                    setBody(payload.toString())
                }
            }
            if (!response.status.isSuccess()) {
                handleApiError(response)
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
            val response = executeWithFallback { url ->
                client.post("$url/api/v1/billing/google/verify") {
                    attachCommonHeaders(language)
                    setBody(payload.toString())
                }
            }
            if (!response.status.isSuccess()) {
                handleApiError(response)
            }
            val json = JSONObject(response.bodyAsText())
            ProVerifyResponse(
                proToken = json.optString("pro_token"),
                expiresAt = json.optLong("expires_at", 0L),
                orderId = json.optString("order_id"),
                productId = json.optString("product_id"),
            )
        }
    }

    internal fun parseTrialStatusResponse(json: JSONObject): TrialStatusResponse {
        val milestonesArr = json.optJSONArray("claimed_milestones") ?: JSONArray()
        val milestones = buildSet {
            for (i in 0 until milestonesArr.length()) {
                val item = milestonesArr.optString(i).trim()
                if (item.isNotBlank()) add(item)
            }
        }
        return TrialStatusResponse(
            granted = json.optBoolean("granted", false),
            newUserTrialClaimed = json.optBoolean("new_user_trial_claimed", false),
            claimedMilestones = milestones,
            trialExpiresAt = json.optLong("trial_expires_at", 0L),
            serverTime = json.optLong("server_time", 0L),
            isTrialActive = json.optBoolean("is_trial_active", false),
        )
    }

    private suspend fun executeWithFallback(block: suspend (String) -> HttpResponse): HttpResponse {
        return try {
            block(baseUrl)
        } catch (e: Exception) {
            Timber.w(e, "Request to primary base URL ($baseUrl) failed, attempting fallback ($FALLBACK_BASE_URL)")
            block(FALLBACK_BASE_URL)
        }
    }

    internal fun parseLookupResponse(json: JSONObject): LookupResponse {
        val cached = json.optBoolean("cached", false)
        val needUpload = json.optBoolean("need_upload", false)
        val reportObj = json.optJSONObject("report")
        val precheckObj = json.optJSONObject("precheck_report")

        return LookupResponse(
            cached = cached,
            needUpload = needUpload,
            report = reportObj?.let { parseScanReport(it) },
            precheckReport = precheckObj?.let { parseScanReport(it) },
        )
    }

    internal fun parseScanStepUpdate(json: JSONObject): ScanStepUpdate {
        return ScanStepUpdate(
            jobId = json.optString("job_id"),
            status = json.optString("status"),
            stepCode = json.optString("step_code"),
            progressPercent = json.optInt("progress_percent", 0),
            message = json.optString("message"),
            errorCode = json.optString("error_code").takeIf { it.isNotBlank() },
            report = json.optJSONObject("report")?.let { parseScanReport(it) },
        )
    }

    internal fun parseScanReport(json: JSONObject): ScanReport {
        val findingsArray = json.optJSONArray("findings") ?: JSONArray()
        val findings = mutableListOf<Finding>()
        for (i in 0 until findingsArray.length()) {
            val f = findingsArray.optJSONObject(i) ?: continue
            findings.add(
                Finding(
                    scanner = f.optString("scanner"),
                    ruleId = f.optString("rule_id"),
                    severity = SeverityLevel.fromString(f.optString("severity")),
                    scoreImpact = f.optInt("score_impact", 0),
                    title = f.optString("title"),
                    description = f.optString("description"),
                    evidence = f.optString("evidence").takeIf { it.isNotBlank() },
                )
            )
        }

        val dexHashesArray = json.optJSONArray("dex_hashes") ?: JSONArray()
        val dexHashes = (0 until dexHashesArray.length()).mapNotNull { dexHashesArray.optString(it) }

        return ScanReport(
            sha256 = json.optString("sha256"),
            dexHashes = dexHashes,
            packageName = json.optString("package_name"),
            appName = json.optString("app_name"),
            versionName = json.optString("version_name"),
            versionCode = json.optLong("version_code", 0),
            certSha256 = json.optString("cert_sha256"),
            verdict = Verdict.fromString(json.optString("verdict")),
            riskScore = json.optInt("risk_score", 0),
            findings = findings,
            scannerVersion = json.optString("scanner_version", "1.2.1"),
            createdAt = json.optString("created_at"),
            updatedAt = json.optString("updated_at"),
        )
    }
}
