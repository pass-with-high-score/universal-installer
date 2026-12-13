package app.pwhs.universalinstaller.domain.backup

import android.content.Context
import android.os.Build
import app.pwhs.core.billing.ProStatusStore
import app.pwhs.core.network.SyncTokenStore
import app.pwhs.core.network.sync.CloudSyncService
import app.pwhs.core.network.sync.DeviceProSlotResponse
import app.pwhs.core.network.sync.EmailOtpRequestResponse
import app.pwhs.core.network.sync.EmailOtpVerifyResponse
import app.pwhs.core.network.sync.TransferProResponse
import app.pwhs.universalinstaller.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.json.JSONArray
import java.security.MessageDigest

data class CloudVaultMetaUi(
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

data class CloudVaultSaveUi(
    val revision: String,
    val updatedAt: String,
)

data class CloudPairingCodeUi(
    val pairingCode: String,
    val expiresInSeconds: Int,
)

data class CloudLinkedDeviceUi(
    val linkId: String,
    val deviceId: String = "",
    val deviceName: String,
    val formFactor: String,
    val proEnabled: Boolean = false,
    val lastSyncAt: String,
    val createdAt: String,
)

data class CloudDevicesQuotaUi(
    val devices: List<CloudLinkedDeviceUi> = emptyList(),
    val maxProDevices: Int = 0,
    val activeProDevices: Int = 0,
    val extraDeviceSlots: Int = 0,
)

class VaultPayloadTooLargeException(val sizeKb: Int) :
    IllegalStateException("Encrypted backup ($sizeKb KB) exceeds the 512 KB cloud sync limit.")

class CustomPassphraseRequiredException :
    IllegalStateException("This backup is protected with a custom passphrase.")

class CloudBackupManager(
    private val context: Context,
    private val backupRestoreManager: BackupRestoreManager,
) {
    companion object {
        const val MAX_VAULT_PAYLOAD_BYTES = 512 * 1024
    }

    private val service by lazy { CloudSyncService(context.applicationContext) }
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    suspend fun hasLinkedSyncToken(): Boolean = SyncTokenStore.hasValidToken(context)

    suspend fun getBoundEmail(): String? = SyncTokenStore.getBoundEmail(context)

    suspend fun getLastSyncEmail(): String? = SyncTokenStore.getLastSyncEmail(context)

    suspend fun markLastSyncEmail(email: String) = SyncTokenStore.markLastSyncEmail(context, email)

    suspend fun getCurrentLinkId(): String? = SyncTokenStore.getLinkId(context)

    suspend fun getSyncKey(): String? = SyncTokenStore.getSyncKey(context)

    suspend fun requestEmailOtp(
        email: String? = null,
        restoreTicket: String? = null,
    ): Result<EmailOtpRequestResponse> = service.requestEmailOtp(email = email, restoreTicket = restoreTicket)

    suspend fun verifyEmailOtp(
        email: String? = null,
        restoreTicket: String? = null,
        otp: String,
        challengeId: String,
        formFactor: String = "PHONE",
    ): Result<EmailOtpVerifyResponse> = runCatching {
        val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(64)
        val resp = service.verifyEmailOtp(
            email = email,
            restoreTicket = restoreTicket,
            otp = otp,
            challengeId = challengeId,
            deviceName = deviceName,
            formFactor = formFactor,
        ).getOrThrow()
        SyncTokenStore.saveEmailSession(
            context = context,
            token = resp.syncToken,
            expiresAt = resp.expiresAt,
            linkId = resp.linkId,
            email = resp.email.ifBlank { email.orEmpty() },
            syncKey = resp.syncKey,
            isPro = resp.isPro,
            proBoundOwnerEmail = if (resp.proBoundToOtherAccount) resp.proOwnerMaskedEmail else null,
        )
        resp
    }

    suspend fun transferProToCurrentAccount(): Result<TransferProResponse> = runCatching {
        val resp = service.transferPro().getOrThrow()
        SyncTokenStore.updateProBoundOwnerEmail(context, null)
        ProStatusStore.updateEmailPro(context, resp.isPro)
        resp
    }

    suspend fun signOut(): Result<Unit> = runCatching {
        val linkId = SyncTokenStore.getLinkId(context)
        if (!linkId.isNullOrBlank()) {
            runCatching { service.revokeDevice(linkId) }
        }
        SyncTokenStore.clearToken(context)
        app.pwhs.core.network.sync.CloudSyncSessionRefresher.refreshGuestProStatus(context)
    }

    suspend fun clearLocalSession() {
        SyncTokenStore.clearToken(context)
        app.pwhs.core.network.sync.CloudSyncSessionRefresher.refreshGuestProStatus(context)
    }

    suspend fun fetchVaultMeta(): Result<CloudVaultMetaUi> = service.getVaultMeta().map { resp ->
        SyncTokenStore.updateProBoundOwnerEmail(
            context,
            if (resp.proBoundToOtherAccount) resp.proOwnerMaskedEmail else null,
        )
        ProStatusStore.updateEmailPro(context, resp.isPro)
        CloudVaultMetaUi(
            exists = resp.exists,
            revision = resp.revision,
            payloadSha256 = resp.payloadSha256,
            payloadSizeBytes = resp.payloadSizeBytes,
            updatedAt = resp.updatedAt,
            updatedByDeviceName = resp.updatedByDeviceName,
            appVersion = resp.appVersion,
            trackedAppsCount = resp.trackedAppsCount,
            profilesCount = resp.profilesCount,
            usesCustomPassphrase = resp.usesCustomPassphrase,
            boundEmail = resp.boundEmail,
            isPro = resp.isPro,
            accountHasPro = resp.accountHasPro,
            maxProDevices = resp.maxProDevices,
            activeProDevices = resp.activeProDevices,
            extraDeviceSlots = resp.extraDeviceSlots,
            proBoundToOtherAccount = resp.proBoundToOtherAccount,
            proOwnerMaskedEmail = resp.proOwnerMaskedEmail,
            canTransferPro = resp.canTransferPro,
        )
    }

    suspend fun encryptAndUploadVault(
        customPassphrase: String? = null,
        expectedRevision: String?,
        options: BackupExportOptions = BackupExportOptions(),
    ): Result<CloudVaultSaveUi> = withContext(Dispatchers.IO) {
        runCatching {
            val isCustom = !customPassphrase.isNullOrBlank()
            val effectiveKey = if (isCustom) {
                customPassphrase!!.trim()
            } else {
                SyncTokenStore.getSyncKey(context)
                    ?: throw CustomPassphraseRequiredException()
            }

            val plainJson = backupRestoreManager.createBackup(options, password = null)
            val parsed = runCatching {
                json.decodeFromString(UniversalInstallerBackup.serializer(), plainJson)
            }.getOrNull()
            val trackedAppsCount = parsed?.trackedApps?.size ?: 0
            val profilesCount = countProfiles(parsed?.settings?.installerProfiles)

            val envelope = BackupCryptoHelper.encrypt(plainJson, effectiveKey)
            val envelopeJson = json.encodeToString(EncryptedBackupEnvelope.serializer(), envelope)
            val bytes = envelopeJson.toByteArray(Charsets.UTF_8)
            if (bytes.size > MAX_VAULT_PAYLOAD_BYTES) {
                throw VaultPayloadTooLargeException((bytes.size + 1023) / 1024)
            }

            val sha256 = sha256Hex(bytes)
            val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(64)

            val saved = service.putVault(
                encryptedEnvelopeJson = envelopeJson,
                payloadSha256 = sha256,
                deviceName = deviceName,
                appVersion = BuildConfig.VERSION_NAME,
                trackedAppsCount = trackedAppsCount,
                profilesCount = profilesCount,
                usesCustomPassphrase = isCustom,
                ifMatchRevision = expectedRevision?.takeIf { it.isNotBlank() },
            ).getOrThrow()

            CloudVaultSaveUi(revision = saved.revision, updatedAt = saved.updatedAt)
        }
    }

    suspend fun downloadAndRestoreVault(
        customPassphrase: String? = null,
        options: BackupRestoreOptions = BackupRestoreOptions(),
    ): Result<BackupRestoreSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val downloaded = service.getVault().getOrThrow()
            val envelope = json.decodeFromString(
                EncryptedBackupEnvelope.serializer(),
                downloaded.encryptedEnvelopeJson,
            )
            val plainText = if (!customPassphrase.isNullOrBlank()) {
                BackupCryptoHelper.decrypt(envelope, customPassphrase.trim())
            } else {
                val defaultKey = SyncTokenStore.getSyncKey(context)
                if (defaultKey.isNullOrBlank()) {
                    throw CustomPassphraseRequiredException()
                }
                try {
                    BackupCryptoHelper.decrypt(envelope, defaultKey)
                } catch (_: InvalidPasswordException) {
                    throw CustomPassphraseRequiredException()
                }
            }
            val inspected = backupRestoreManager.inspectBackupFile(plainText)
            val summaryInfo = when (inspected) {
                is BackupInspectResult.Ready -> inspected.summary
                is BackupInspectResult.Error -> throw IllegalStateException(inspected.message)
                is BackupInspectResult.Encrypted -> throw IllegalStateException("Unexpected nested encryption")
            }
            backupRestoreManager.restoreBackup(summaryInfo.backup, options)
        }
    }

    suspend fun createPairingCode(): Result<CloudPairingCodeUi> = service.createPairingCode().map { resp ->
        CloudPairingCodeUi(pairingCode = resp.pairingCode, expiresInSeconds = resp.expiresInSeconds)
    }

    suspend fun claimPairingCode(code: String): Result<Unit> = runCatching {
        val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(64)
        val resp = service.claimPairing(
            pairingCode = code.trim().uppercase(),
            deviceName = deviceName,
            formFactor = "PHONE",
        ).getOrThrow()
        SyncTokenStore.saveToken(context, resp.syncToken, resp.expiresAt, linkId = resp.linkId)
    }

    suspend fun listDevicesWithQuota(): Result<CloudDevicesQuotaUi> =
        service.listDevicesWithQuota().map { resp ->
            CloudDevicesQuotaUi(
                devices = resp.devices.filterNot { it.revoked }.map { item ->
                    CloudLinkedDeviceUi(
                        linkId = item.linkId,
                        deviceId = item.deviceId,
                        deviceName = item.deviceName,
                        formFactor = item.formFactor,
                        proEnabled = item.proEnabled,
                        lastSyncAt = item.lastSyncAt,
                        createdAt = item.createdAt,
                    )
                },
                maxProDevices = resp.maxProDevices,
                activeProDevices = resp.activeProDevices,
                extraDeviceSlots = resp.extraDeviceSlots,
            )
        }

    suspend fun setDeviceProSlot(linkId: String, enabled: Boolean): Result<DeviceProSlotResponse> =
        service.setDeviceProSlot(linkId, enabled).onSuccess { resp ->
            val currentLinkId = SyncTokenStore.getLinkId(context)
            if (currentLinkId == linkId) {
                ProStatusStore.updateEmailPro(context, resp.proEnabled)
            }
        }

    suspend fun revokeDevice(linkId: String): Result<Unit> = service.revokeDevice(linkId)

    private fun countProfiles(profilesJson: String?): Int {
        if (profilesJson.isNullOrBlank()) return 0
        return runCatching { JSONArray(profilesJson).length() }.getOrDefault(0)
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
