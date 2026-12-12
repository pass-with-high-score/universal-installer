package app.pwhs.core.network.sync

import android.content.Context
import app.pwhs.core.network.VirusDetecHttpHelper
import app.pwhs.core.network.VirusDetecService
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Client for Account-First Email Cloud Sync (OTP auth, 1-tap encrypted vault, Pro device slots,
 * and secondary device pairing).
 */
open class CloudSyncService(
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

    open suspend fun requestEmailOtp(
        email: String? = null,
        restoreTicket: String? = null,
    ): Result<EmailOtpRequestResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                if (!restoreTicket.isNullOrBlank()) {
                    put("restore_ticket", restoreTicket.trim())
                } else if (!email.isNullOrBlank()) {
                    put("email", email.trim())
                }
            }
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.post("$url/api/v1/sync/email/request-otp") {
                    httpHelper.attachCommonHeaders(this)
                    setBody(payload.toString())
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            CloudSyncJsonParser.parseEmailOtpRequest(JSONObject(response.bodyAsText()))
        }
    }

    open suspend fun verifyEmailOtp(
        email: String? = null,
        restoreTicket: String? = null,
        otp: String,
        challengeId: String,
        deviceName: String,
        formFactor: String,
    ): Result<EmailOtpVerifyResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                if (!restoreTicket.isNullOrBlank()) {
                    put("restore_ticket", restoreTicket.trim())
                } else if (!email.isNullOrBlank()) {
                    put("email", email.trim())
                }
                put("otp", otp.trim())
                put("challenge_id", challengeId.trim())
                put("device_name", deviceName.trim())
                put("form_factor", formFactor.trim().uppercase())
            }
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.post("$url/api/v1/sync/email/verify-otp") {
                    httpHelper.attachCommonHeaders(this)
                    setBody(payload.toString())
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            CloudSyncJsonParser.parseEmailOtpVerify(JSONObject(response.bodyAsText()))
        }
    }

    open suspend fun transferPro(): Result<TransferProResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.post("$url/api/v1/sync/email/transfer-pro") {
                    httpHelper.attachCommonHeaders(this)
                    setBody("{}")
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            CloudSyncJsonParser.parseTransferPro(JSONObject(response.bodyAsText()))
        }
    }

    open suspend fun getVaultMeta(): Result<VaultMetaResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.get("$url/api/v1/sync/vault/meta") {
                    httpHelper.attachCommonHeaders(this, includeJsonContentType = false)
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            CloudSyncJsonParser.parseVaultMeta(JSONObject(response.bodyAsText()))
        }
    }

    open suspend fun putVault(
        encryptedEnvelopeJson: String,
        payloadSha256: String,
        deviceName: String = "",
        appVersion: String = "",
        trackedAppsCount: Int = 0,
        profilesCount: Int = 0,
        usesCustomPassphrase: Boolean = false,
        ifMatchRevision: String? = null,
    ): Result<VaultSaveResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("encrypted_envelope", encryptedEnvelopeJson)
                put("payload_sha256", payloadSha256.trim())
                if (deviceName.isNotBlank()) put("device_name", deviceName.trim())
                if (appVersion.isNotBlank()) put("app_version", appVersion.trim())
                put("tracked_apps_count", trackedAppsCount.coerceAtLeast(0))
                put("profiles_count", profilesCount.coerceAtLeast(0))
                put("uses_custom_passphrase", usesCustomPassphrase)
            }
            val formattedIfMatch = ifMatchRevision?.trim()?.takeIf { it.isNotBlank() }?.let { rev ->
                if (rev.startsWith("\"") && rev.endsWith("\"")) rev else "\"$rev\""
            }
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.put("$url/api/v1/sync/vault") {
                    httpHelper.attachCommonHeaders(this)
                    if (formattedIfMatch != null) {
                        header("If-Match", formattedIfMatch)
                    }
                    setBody(payload.toString())
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            CloudSyncJsonParser.parseVaultSave(JSONObject(response.bodyAsText()))
        }
    }

    open suspend fun getVault(): Result<VaultDownloadResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.get("$url/api/v1/sync/vault") {
                    httpHelper.attachCommonHeaders(this, includeJsonContentType = false)
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            CloudSyncJsonParser.parseVaultDownload(JSONObject(response.bodyAsText()))
        }
    }

    open suspend fun createPairingCode(): Result<PairingCreateResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.post("$url/api/v1/sync/pair/create") {
                    httpHelper.attachCommonHeaders(this)
                    setBody("{}")
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            CloudSyncJsonParser.parsePairingCreate(JSONObject(response.bodyAsText()))
        }
    }

    open suspend fun claimPairing(
        pairingCode: String,
        deviceName: String,
        formFactor: String,
    ): Result<PairingClaimResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("pairing_code", pairingCode.trim().replace(" ", "").uppercase())
                put("device_name", deviceName.trim())
                put("form_factor", formFactor.trim())
            }
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.post("$url/api/v1/sync/pair/claim") {
                    httpHelper.attachCommonHeaders(this)
                    setBody(payload.toString())
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            CloudSyncJsonParser.parsePairingClaim(JSONObject(response.bodyAsText()))
        }
    }

    open suspend fun listDevicesWithQuota(): Result<LinkedDevicesResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.get("$url/api/v1/sync/devices") {
                    httpHelper.attachCommonHeaders(this, includeJsonContentType = false)
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            CloudSyncJsonParser.parseLinkedDevicesResponse(response.bodyAsText())
        }
    }

    open suspend fun listDevices(): Result<List<LinkedVaultDevice>> =
        listDevicesWithQuota().map { it.devices }

    open suspend fun setDeviceProSlot(
        linkId: String,
        enabled: Boolean,
    ): Result<DeviceProSlotResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedId = URLEncoder.encode(linkId.trim(), "UTF-8")
            val payload = JSONObject().apply { put("enabled", enabled) }
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.post("$url/api/v1/sync/devices/$encodedId/pro-slot") {
                    httpHelper.attachCommonHeaders(this)
                    setBody(payload.toString())
                }
            }
            if (!response.status.isSuccess()) {
                httpHelper.handleApiError(response)
            }
            CloudSyncJsonParser.parseDeviceProSlot(JSONObject(response.bodyAsText()))
        }
    }

    open suspend fun revokeDevice(linkId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedId = URLEncoder.encode(linkId.trim(), "UTF-8")
            val response = httpHelper.executeWithFallback { url ->
                httpHelper.client.delete("$url/api/v1/sync/devices/$encodedId") {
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
