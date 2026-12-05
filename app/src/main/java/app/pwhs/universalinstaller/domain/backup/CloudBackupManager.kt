package app.pwhs.universalinstaller.domain.backup

import android.content.Context
import android.os.Build
import app.pwhs.core.network.SyncTokenStore
import app.pwhs.core.network.sync.CloudSyncService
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
    val deviceName: String,
    val formFactor: String,
    val lastSyncAt: String,
    val createdAt: String,
)

class VaultPayloadTooLargeException(val sizeKb: Int) :
    IllegalStateException("Encrypted backup ($sizeKb KB) exceeds the 512 KB cloud vault limit.")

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

    suspend fun fetchVaultMeta(): Result<CloudVaultMetaUi> = service.getVaultMeta().map { resp ->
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
        )
    }

    suspend fun encryptAndUploadVault(
        passphrase: String,
        expectedRevision: String?,
        options: BackupExportOptions = BackupExportOptions(),
    ): Result<CloudVaultSaveUi> = withContext(Dispatchers.IO) {
        runCatching {
            val plainJson = backupRestoreManager.createBackup(options, password = null)
            val parsed = runCatching {
                json.decodeFromString(UniversalInstallerBackup.serializer(), plainJson)
            }.getOrNull()
            val trackedAppsCount = parsed?.trackedApps?.size ?: 0
            val profilesCount = countProfiles(parsed?.settings?.installerProfiles)

            val envelope = BackupCryptoHelper.encrypt(plainJson, passphrase)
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
                ifMatchRevision = expectedRevision?.takeIf { it.isNotBlank() },
            ).getOrThrow()

            CloudVaultSaveUi(revision = saved.revision, updatedAt = saved.updatedAt)
        }
    }

    suspend fun downloadAndRestoreVault(
        passphrase: String,
        options: BackupRestoreOptions = BackupRestoreOptions(),
    ): Result<BackupRestoreSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val downloaded = service.getVault().getOrThrow()
            val envelope = json.decodeFromString(
                EncryptedBackupEnvelope.serializer(),
                downloaded.encryptedEnvelopeJson,
            )
            val plainText = BackupCryptoHelper.decrypt(envelope, passphrase)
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
        SyncTokenStore.saveToken(context, resp.syncToken, resp.expiresAt)
    }

    suspend fun listDevices(): Result<List<CloudLinkedDeviceUi>> = service.listDevices().map { list ->
        list.map { item ->
            CloudLinkedDeviceUi(
                linkId = item.linkId,
                deviceName = item.deviceName,
                formFactor = item.formFactor,
                lastSyncAt = item.lastSyncAt,
                createdAt = item.createdAt,
            )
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
