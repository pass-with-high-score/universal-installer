package app.pwhs.core.network

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import timber.log.Timber
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Shared HTTP helper for all VirusDetec / AppShield backend services.
 * Attaches common headers (`X-API-Key`, `Accept-Language`, `X-Device-ID`, `X-App-Flavor`,
 * `X-Pro-Token`, and `X-Sync-Token`), handles primary -> fallback failover,
 * and normalizes error responses into [VirusDetecApiException].
 */
class VirusDetecHttpHelper(
    val client: HttpClient = VirusDetecService.defaultClient,
    val baseUrl: String = VirusDetecService.PRIMARY_BASE_URL,
    val fallbackBaseUrl: String = VirusDetecService.FALLBACK_BASE_URL,
    val apiKey: String = VirusDetecService.DEFAULT_CLIENT_API_KEY,
    var deviceIdProvider: (suspend () -> String?)? = null,
    var proTokenProvider: (suspend () -> String?)? = null,
    var syncTokenProvider: (suspend () -> String?)? = null,
    var appFlavorProvider: (() -> String?)? = { defaultAppFlavor },
) {
    companion object {
        const val HEADER_APP_FLAVOR = "X-App-Flavor"

        /**
         * Process-wide app flavor identifier (e.g. `"play"`, `"opensource"`, `"tv_play"`, `"tv_opensource"`, `"wearos"`),
         * set once at startup by each application module (`:app`, `:tv`, `:wearos`).
         */
        @Volatile
        var defaultAppFlavor: String? = null

        fun defaultLanguage(): String = Locale.getDefault().language.ifBlank { "vi" }

        fun fromContext(
            context: Context,
            client: HttpClient = VirusDetecService.defaultClient,
            baseUrl: String = VirusDetecService.PRIMARY_BASE_URL,
            apiKey: String = VirusDetecService.DEFAULT_CLIENT_API_KEY,
        ): VirusDetecHttpHelper {
            val appContext = context.applicationContext ?: context
            return VirusDetecHttpHelper(
                client = client,
                baseUrl = baseUrl,
                apiKey = apiKey,
                deviceIdProvider = { DeviceIdProvider.getDeviceId(appContext) },
                proTokenProvider = { ProTokenStore.getValidToken(appContext) },
                syncTokenProvider = { SyncTokenStore.getValidToken(appContext) },
            )
        }
    }

    suspend fun buildCommonHeadersMap(
        language: String = defaultLanguage(),
    ): Map<String, String> {
        val headers = LinkedHashMap<String, String>()
        headers["X-API-Key"] = apiKey
        headers["Accept-Language"] = language.ifBlank { "vi" }
        val devId = runCatching { deviceIdProvider?.invoke() }.getOrNull()
        if (!devId.isNullOrBlank()) {
            headers["X-Device-ID"] = devId
        }
        val appFlavor = runCatching { appFlavorProvider?.invoke() }.getOrNull()?.trim()
        if (!appFlavor.isNullOrBlank()) {
            headers[HEADER_APP_FLAVOR] = appFlavor
        }
        val proToken = runCatching { proTokenProvider?.invoke() }.getOrNull()
        if (!proToken.isNullOrBlank()) {
            headers["X-Pro-Token"] = proToken
        }
        val syncToken = runCatching { syncTokenProvider?.invoke() }.getOrNull()
        if (!syncToken.isNullOrBlank()) {
            headers["X-Sync-Token"] = syncToken
        }
        return headers
    }

    suspend fun attachCommonHeaders(
        builder: HttpRequestBuilder,
        language: String = defaultLanguage(),
        includeJsonContentType: Boolean = true,
    ) {
        if (includeJsonContentType) {
            builder.contentType(ContentType.Application.Json)
        }
        buildCommonHeadersMap(language).forEach { (key, value) ->
            builder.header(key, value)
        }
    }

    suspend fun executeWithFallback(block: suspend (String) -> HttpResponse): HttpResponse {
        val response = try {
            block(baseUrl)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (baseUrl == fallbackBaseUrl) throw e
            Timber.w(e, "Request to primary base URL ($baseUrl) failed, attempting fallback ($fallbackBaseUrl)")
            block(fallbackBaseUrl)
        }
        calibrateServerTimeFromHeader(response)
        return response
    }

    private fun calibrateServerTimeFromHeader(response: HttpResponse) {
        if (VirusTotalQuotaStore.hasSyncedServerTime()) return
        val dateHeader = response.headers["Date"] ?: return
        runCatching {
            val parser = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("GMT")
            }
            parser.parse(dateHeader)?.time?.takeIf { it > 0L }?.let { millis ->
                VirusTotalQuotaStore.syncServerTime(millis)
            }
        }
    }

    suspend fun handleApiError(response: HttpResponse): Nothing {
        val rateLimit = parseRateLimitHeaders(response.headers)
        val body = runCatching { response.bodyAsText() }.getOrDefault("")
        val json = runCatching { JSONObject(body) }.getOrNull()
        val errorCode = json?.optNullableString("error_code")
        val detailsJson = json?.optJSONObject("details")?.toString()
        val message = json?.optNullableString("message")
            ?: json?.optNullableString("error")
            ?: "Request failed with HTTP ${response.status.value}"
        throw VirusDetecApiException(
            httpCode = response.status.value,
            errorCode = errorCode,
            message = message,
            rateLimit = rateLimit,
            detailsJson = detailsJson,
        )
    }

    fun parseRateLimitHeaders(headers: Headers): RateLimitInfo {
        return RateLimitInfo(
            limit = headers["X-RateLimit-Limit"]?.toIntOrNull(),
            remaining = headers["X-RateLimit-Remaining"]?.toIntOrNull(),
            reset = headers["X-RateLimit-Reset"]?.toLongOrNull(),
        )
    }
}
