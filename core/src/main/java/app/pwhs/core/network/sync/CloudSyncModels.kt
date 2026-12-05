package app.pwhs.core.network.sync

import app.pwhs.core.network.optNullableString
import app.pwhs.core.network.optSafeString
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

data class VaultMetaResponse(
    val exists: Boolean = false,
    val revision: String = "",
    val payloadSha256: String = "",
    val payloadSizeBytes: Long = 0L,
    val updatedAt: String = "",
    val updatedByDeviceName: String = "",
    val appVersion: String = "",
    val trackedAppsCount: Int = 0,
    val profilesCount: Int = 0,
)

data class VaultSaveResponse(
    val revision: String = "",
    val updatedAt: String = "",
)

data class VaultDownloadResponse(
    val revision: String = "",
    val encryptedEnvelopeJson: String = "",
    val payloadSha256: String = "",
    val updatedAt: String = "",
    val updatedByDeviceName: String = "",
)

data class PairingCreateResponse(
    val pairingCode: String = "",
    val expiresInSeconds: Int = 600,
)

data class PairingClaimResponse(
    val syncToken: String = "",
    val expiresAt: Long = 0L,
    val vaultId: String = "",
)

data class LinkedVaultDevice(
    val linkId: String = "",
    val deviceName: String = "",
    val formFactor: String = "",
    val lastSyncAt: String = "",
    val createdAt: String = "",
)

object CloudSyncJsonParser {
    fun parseVaultMeta(json: JSONObject): VaultMetaResponse {
        return VaultMetaResponse(
            exists = json.optBoolean("exists", false),
            revision = json.optSafeString("revision"),
            payloadSha256 = json.optSafeString("payload_sha256"),
            payloadSizeBytes = json.optLong("payload_size_bytes", 0L),
            updatedAt = json.optSafeString("updated_at"),
            updatedByDeviceName = json.optSafeString("updated_by_device_name"),
            appVersion = json.optSafeString("app_version"),
            trackedAppsCount = json.optInt("tracked_apps_count", 0),
            profilesCount = json.optInt("profiles_count", 0),
        )
    }

    fun parseVaultSave(json: JSONObject): VaultSaveResponse {
        return VaultSaveResponse(
            revision = json.optSafeString("revision"),
            updatedAt = json.optSafeString("updated_at"),
        )
    }

    fun parseVaultDownload(json: JSONObject): VaultDownloadResponse {
        val envelopeJson = json.optJSONObject("encrypted_envelope")?.toString()
            ?: json.optNullableString("encrypted_envelope").orEmpty()
        return VaultDownloadResponse(
            revision = json.optSafeString("revision"),
            encryptedEnvelopeJson = envelopeJson,
            payloadSha256 = json.optSafeString("payload_sha256"),
            updatedAt = json.optSafeString("updated_at"),
            updatedByDeviceName = json.optSafeString("updated_by_device_name"),
        )
    }

    fun parsePairingCreate(json: JSONObject): PairingCreateResponse {
        return PairingCreateResponse(
            pairingCode = json.optSafeString("pairing_code"),
            expiresInSeconds = json.optInt("expires_in_seconds", 600),
        )
    }

    fun parsePairingClaim(json: JSONObject): PairingClaimResponse {
        return PairingClaimResponse(
            syncToken = json.optSafeString("sync_token"),
            expiresAt = parseEpochMillis(json, "expires_at"),
            vaultId = json.optSafeString("vault_id"),
        )
    }

    fun parseLinkedDevice(json: JSONObject): LinkedVaultDevice {
        return LinkedVaultDevice(
            linkId = json.optSafeString("link_id"),
            deviceName = json.optSafeString("device_name"),
            formFactor = json.optSafeString("form_factor"),
            lastSyncAt = json.optSafeString("last_sync_at"),
            createdAt = json.optSafeString("created_at"),
        )
    }

    fun parseLinkedDevicesBody(rawBody: String): List<LinkedVaultDevice> {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return emptyList()
        val array = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val obj = JSONObject(trimmed)
            obj.optJSONArray("devices") ?: obj.optJSONArray("items") ?: JSONArray()
        }
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                add(parseLinkedDevice(item))
            }
        }
    }

    internal fun parseEpochMillis(json: JSONObject, key: String): Long {
        if (!json.has(key) || json.isNull(key)) return 0L
        val numeric = json.optLong(key, -1L)
        if (numeric > 0L) {
            return if (numeric < 10_000_000_000L) numeric * 1000L else numeric
        }
        val str = json.optNullableString(key) ?: return 0L
        str.toLongOrNull()?.let { parsed ->
            return if (parsed > 0L && parsed < 10_000_000_000L) parsed * 1000L else parsed
        }
        return runCatching { Instant.parse(str).toEpochMilli() }.getOrDefault(0L)
    }
}
