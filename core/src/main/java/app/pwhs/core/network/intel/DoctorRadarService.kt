package app.pwhs.core.network.intel

import android.content.Context
import app.pwhs.core.network.VirusDetecHttpHelper
import app.pwhs.core.network.VirusDetecService
import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Client for Phase 3 Smart Install Error Doctor and APK Version / Community Update Radar.
 */
open class DoctorRadarService(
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

    open suspend fun diagnose(
        request: DiagnoseRequest,
        language: String = VirusDetecHttpHelper.defaultLanguage(),
    ): Result<DiagnoseResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("error_code", request.errorCode.trim())
                if (request.rawMessage.isNotBlank()) put("raw_message", request.rawMessage)
                if (request.manufacturer.isNotBlank()) put("manufacturer", request.manufacturer.trim())
                if (request.brand.isNotBlank()) put("brand", request.brand.trim())
                if (request.romFamily.isNotBlank()) put("rom_family", request.romFamily.trim())
                if (request.sdkInt > 0) put("sdk_int", request.sdkInt)
                if (request.installerMode.isNotBlank()) put("installer_mode", request.installerMode.trim())
                put("is_update", request.isUpdate)
                put("cert_mismatch", request.certMismatch)
            }
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.post("$url/api/v1/doctor/diagnose") {
                    httpHelper.attachCommonHeaders(this, language)
                    setBody(payload.toString())
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            DoctorRadarJsonParser.parseDiagnoseResponse(JSONObject(response.bodyAsText()))
        }
    }

    open suspend fun checkRadar(
        items: List<RadarCheckItem>,
        language: String = VirusDetecHttpHelper.defaultLanguage(),
    ): Result<List<RadarUpdateItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val validItems = items.filter { it.packageName.isNotBlank() }
            if (validItems.isEmpty()) return@runCatching emptyList()

            val itemsArray = JSONArray().apply {
                validItems.forEach { item ->
                    put(
                        JSONObject().apply {
                            put("package_name", item.packageName.trim())
                            put("version_code", item.versionCode)
                            if (item.certSha256.isNotBlank()) {
                                put("cert_sha256", item.certSha256.trim())
                            }
                        }
                    )
                }
            }
            val payload = JSONObject().put("items", itemsArray)
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.post("$url/api/v1/radar/check") {
                    httpHelper.attachCommonHeaders(this, language)
                    setBody(payload.toString())
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            DoctorRadarJsonParser.parseRadarCheckBody(response.bodyAsText())
        }
    }

    open suspend fun checkUpdates(
        items: List<RadarCheckItem>,
        language: String = VirusDetecHttpHelper.defaultLanguage(),
    ): Result<List<RadarUpdateItem>> = checkRadar(items, language)
}
