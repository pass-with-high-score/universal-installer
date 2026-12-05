package app.pwhs.core.network

import android.content.Context
import android.os.Build
import app.pwhs.core.domain.model.CertContributionItem
import app.pwhs.core.domain.model.ScanHistoryItem
import app.pwhs.core.domain.model.ScanHistoryPage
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
import java.net.URLEncoder

typealias CertContributionItem = app.pwhs.core.domain.model.CertContributionItem
typealias ScanHistoryItem = app.pwhs.core.domain.model.ScanHistoryItem
typealias ScanHistoryPage = app.pwhs.core.domain.model.ScanHistoryPage

/**
 * Client for Phase 1 Community Trust, Official Certificate Contribution, and Pro Cloud Scan History.
 */
open class CommunityTrustService(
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

    companion object {
        const val MAX_CERT_BATCH_SIZE = 100

        const val OUTCOME_NONE = "NONE"
        const val OUTCOME_SUCCESS = "SUCCESS"
        const val OUTCOME_FAILED = "FAILED"

        const val VOTE_NONE = "NONE"
        const val VOTE_SAFE = "SAFE"
        const val VOTE_HIDDEN_ADS = "HIDDEN_ADS"
        const val VOTE_FAKE_MOD = "FAKE_MOD"
        const val VOTE_CRASH = "CRASH"
        const val VOTE_MALWARE = "MALWARE"
    }

    open suspend fun submitSignal(
        sha256: String,
        packageName: String,
        installOutcome: String = OUTCOME_NONE,
        voteType: String = VOTE_NONE,
        manufacturer: String = Build.MANUFACTURER ?: "",
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("sha256", sha256.trim())
                if (packageName.isNotBlank()) put("package_name", packageName.trim())
                put("install_outcome", installOutcome.ifBlank { OUTCOME_NONE })
                put("vote_type", voteType.ifBlank { VOTE_NONE })
                if (manufacturer.isNotBlank()) put("manufacturer", manufacturer.trim())
                if (sdkInt > 0) put("sdk_int", sdkInt)
            }
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.post("$url/api/v1/community/signal") {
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

    open suspend fun contributeCerts(
        items: List<CertContributionItem>,
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val validItems = items.filter { it.packageName.isNotBlank() && it.certSha256.isNotBlank() }
            if (validItems.isEmpty()) return@runCatching 0

            var totalAccepted = 0
            for (batch in validItems.chunked(MAX_CERT_BATCH_SIZE)) {
                val itemsArray = JSONArray().apply {
                    batch.forEach { item ->
                        put(
                            JSONObject().apply {
                                put("package_name", item.packageName.trim())
                                put("cert_sha256", item.certSha256.trim())
                                put("version_code", item.versionCode)
                                if (item.installerPackage.isNotBlank()) {
                                    put("installer_package", item.installerPackage.trim())
                                }
                            }
                        )
                    }
                }
                val payload = JSONObject().put("items", itemsArray)
                val response = httpHelper.executeWithFallback { url ->
                    httpHelper.client.post("$url/api/v1/certs/contribute") {
                        httpHelper.attachCommonHeaders(this)
                        setBody(payload.toString())
                    }
                }
                if (!response.status.isSuccess()) {
                    httpHelper.handleApiError(response)
                }
                val body = runCatching { response.bodyAsText() }.getOrDefault("")
                val json = runCatching { JSONObject(body) }.getOrNull()
                val accepted = when {
                    json == null -> batch.size
                    json.has("accepted") -> json.optInt("accepted", batch.size)
                    json.has("count") -> json.optInt("count", batch.size)
                    else -> batch.size
                }
                totalAccepted += accepted
            }
            totalAccepted
        }
    }

    open suspend fun getScanHistory(
        limit: Int = 30,
        cursor: String? = null,
    ): Result<ScanHistoryPage> = withContext(Dispatchers.IO) {
        runCatching {
            val safeLimit = limit.coerceIn(1, 100)
            val query = buildString {
                append("?limit=").append(safeLimit)
                if (!cursor.isNullOrBlank()) {
                    append("&cursor=").append(URLEncoder.encode(cursor.trim(), "UTF-8"))
                }
            }
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.get("$url/api/v1/pro/scan-history$query") {
                    httpHelper.attachCommonHeaders(this, includeJsonContentType = false)
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            VirusDetecJsonParser.parseScanHistoryPage(JSONObject(response.bodyAsText()))
        }
    }

    open suspend fun deleteScanHistory(sha256: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedSha = URLEncoder.encode(sha256.trim(), "UTF-8")
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.delete("$url/api/v1/pro/scan-history/$encodedSha") {
                    httpHelper.attachCommonHeaders(this, includeJsonContentType = false)
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            Unit
        }
    }
}
