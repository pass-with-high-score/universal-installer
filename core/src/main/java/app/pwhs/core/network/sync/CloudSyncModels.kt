package app.pwhs.core.network.sync

import app.pwhs.core.network.optNullableString
import app.pwhs.core.network.optSafeString
import app.pwhs.core.util.IsoTimestampParser
import org.json.JSONArray
import org.json.JSONObject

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
    val usesCustomPassphrase: Boolean = false,
    val boundEmail: String = "",
    val isPro: Boolean = false,
    val accountHasPro: Boolean = false,
    val maxProDevices: Int = 0,
    val activeProDevices: Int = 0,
    val extraDeviceSlots: Int = 0,
    val proBoundToOtherAccount: Boolean = false,
    val proOwnerMaskedEmail: String = "",
    val canTransferPro: Boolean = false,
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
    val usesCustomPassphrase: Boolean = false,
)

data class PairingCreateResponse(
    val pairingCode: String = "",
    val expiresInSeconds: Int = 600,
)

data class PairingClaimResponse(
    val syncToken: String = "",
    val expiresAt: Long = 0L,
    val vaultId: String = "",
    val linkId: String = "",
)

data class EmailOtpRequestResponse(
    val challengeId: String = "",
    val maskedEmail: String = "",
    val expiresInSeconds: Int = 600,
    val cooldownSeconds: Int = 60,
)

data class EmailOtpVerifyResponse(
    val syncToken: String = "",
    val linkId: String = "",
    val expiresAt: Long = 0L,
    val email: String = "",
    val accountId: String = "",
    val vaultId: String = "",
    val syncKey: String = "",
    val isPro: Boolean = false,
    val accountHasPro: Boolean = false,
    val proTier: String = "",
    val proDeviceLimitReached: Boolean = false,
    val maxProDevices: Int = 0,
    val activeProDevices: Int = 0,
    val extraDeviceSlots: Int = 0,
    val hasBackup: Boolean = false,
    val proBoundToOtherAccount: Boolean = false,
    val proOwnerMaskedEmail: String = "",
    val canTransferPro: Boolean = false,
)

data class TransferProResponse(
    val transferred: Boolean = false,
    val email: String = "",
    val isPro: Boolean = false,
    val accountHasPro: Boolean = false,
    val proTier: String = "",
    val maxProDevices: Int = 0,
    val activeProDevices: Int = 0,
    val extraDeviceSlots: Int = 0,
)

data class LinkedVaultDevice(
    val linkId: String = "",
    val deviceId: String = "",
    val deviceName: String = "",
    val formFactor: String = "",
    val proEnabled: Boolean = false,
    val revoked: Boolean = false,
    val lastSyncAt: String = "",
    val createdAt: String = "",
)

data class LinkedDevicesResponse(
    val devices: List<LinkedVaultDevice> = emptyList(),
    val maxDevices: Int = 0,
    val maxProDevices: Int = 0,
    val activeProDevices: Int = 0,
    val extraDeviceSlots: Int = 0,
)

data class DeviceProSlotResponse(
    val linkId: String = "",
    val proEnabled: Boolean = false,
    val activeProDevices: Int = 0,
    val maxProDevices: Int = 0,
    val extraDeviceSlots: Int = 0,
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
            usesCustomPassphrase = json.optBoolean("uses_custom_passphrase", false),
            boundEmail = json.optSafeString("bound_email"),
            isPro = json.optBoolean("is_pro", false),
            accountHasPro = json.optBoolean("account_has_pro", false),
            maxProDevices = json.optInt("max_pro_devices", 0),
            activeProDevices = json.optInt("active_pro_devices", 0),
            extraDeviceSlots = json.optInt("extra_device_slots", 0),
            proBoundToOtherAccount = json.optBoolean("pro_bound_to_other_account", false),
            proOwnerMaskedEmail = json.optSafeString("pro_owner_masked_email"),
            canTransferPro = json.optBoolean("can_transfer_pro", false),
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
            usesCustomPassphrase = json.optBoolean("uses_custom_passphrase", false),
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
            linkId = json.optSafeString("link_id"),
        )
    }

    fun parseEmailOtpRequest(json: JSONObject): EmailOtpRequestResponse {
        return EmailOtpRequestResponse(
            challengeId = json.optSafeString("challenge_id"),
            maskedEmail = json.optSafeString("masked_email"),
            expiresInSeconds = json.optInt("expires_in_seconds", 600),
            cooldownSeconds = json.optInt("cooldown_seconds", 60),
        )
    }

    fun parseEmailOtpVerify(json: JSONObject): EmailOtpVerifyResponse {
        return EmailOtpVerifyResponse(
            syncToken = json.optSafeString("sync_token"),
            linkId = json.optSafeString("link_id"),
            expiresAt = parseEpochMillis(json, "expires_at"),
            email = json.optSafeString("email"),
            accountId = json.optSafeString("account_id"),
            vaultId = json.optSafeString("vault_id"),
            syncKey = json.optSafeString("sync_key"),
            isPro = json.optBoolean("is_pro", false),
            accountHasPro = json.optBoolean("account_has_pro", false),
            proTier = json.optSafeString("pro_tier"),
            proDeviceLimitReached = json.optBoolean("pro_device_limit_reached", false),
            maxProDevices = json.optInt("max_pro_devices", 0),
            activeProDevices = json.optInt("active_pro_devices", 0),
            extraDeviceSlots = json.optInt("extra_device_slots", 0),
            hasBackup = json.optBoolean("has_backup", false),
            proBoundToOtherAccount = json.optBoolean("pro_bound_to_other_account", false),
            proOwnerMaskedEmail = json.optSafeString("pro_owner_masked_email"),
            canTransferPro = json.optBoolean("can_transfer_pro", false),
        )
    }

    fun parseTransferPro(json: JSONObject): TransferProResponse {
        return TransferProResponse(
            transferred = json.optBoolean("transferred", false),
            email = json.optSafeString("email"),
            isPro = json.optBoolean("is_pro", false),
            accountHasPro = json.optBoolean("account_has_pro", false),
            proTier = json.optSafeString("pro_tier"),
            maxProDevices = json.optInt("max_pro_devices", 0),
            activeProDevices = json.optInt("active_pro_devices", 0),
            extraDeviceSlots = json.optInt("extra_device_slots", 0),
        )
    }

    fun parseDeviceProSlot(json: JSONObject): DeviceProSlotResponse {
        return DeviceProSlotResponse(
            linkId = json.optSafeString("link_id"),
            proEnabled = json.optBoolean("pro_enabled", false),
            activeProDevices = json.optInt("active_pro_devices", 0),
            maxProDevices = json.optInt("max_pro_devices", 0),
            extraDeviceSlots = json.optInt("extra_device_slots", 0),
        )
    }

    fun parseLinkedDevice(json: JSONObject): LinkedVaultDevice {
        val lastUsed = json.optSafeString("last_used_at").ifBlank { json.optSafeString("last_sync_at") }
        return LinkedVaultDevice(
            linkId = json.optSafeString("link_id"),
            deviceId = json.optSafeString("device_id"),
            deviceName = json.optSafeString("device_name"),
            formFactor = json.optSafeString("form_factor"),
            proEnabled = json.optBoolean("pro_enabled", false),
            revoked = json.optBoolean("revoked", false),
            lastSyncAt = lastUsed,
            createdAt = json.optSafeString("created_at"),
        )
    }

    fun parseLinkedDevicesResponse(rawBody: String): LinkedDevicesResponse {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return LinkedDevicesResponse()
        if (trimmed.startsWith("[")) {
            val array = JSONArray(trimmed)
            return LinkedDevicesResponse(devices = parseDeviceArray(array))
        }
        val obj = JSONObject(trimmed)
        val array = obj.optJSONArray("devices") ?: obj.optJSONArray("items") ?: JSONArray()
        return LinkedDevicesResponse(
            devices = parseDeviceArray(array),
            maxDevices = obj.optInt("max_devices", 0),
            maxProDevices = obj.optInt("max_pro_devices", 0),
            activeProDevices = obj.optInt("active_pro_devices", 0),
            extraDeviceSlots = obj.optInt("extra_device_slots", 0),
        )
    }

    fun parseLinkedDevicesBody(rawBody: String): List<LinkedVaultDevice> =
        parseLinkedDevicesResponse(rawBody).devices

    private fun parseDeviceArray(array: JSONArray): List<LinkedVaultDevice> = buildList {
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            add(parseLinkedDevice(item))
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
        return IsoTimestampParser.parseToEpochMillis(str) ?: 0L
    }
}
