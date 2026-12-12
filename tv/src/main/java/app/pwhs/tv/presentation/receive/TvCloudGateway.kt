package app.pwhs.tv.presentation.receive

import android.content.Context
import app.pwhs.core.billing.ProStatusStore
import app.pwhs.core.domain.model.Verdict
import app.pwhs.core.network.SyncTokenStore
import app.pwhs.core.network.drop.QuickDropService
import app.pwhs.core.network.sync.CloudSyncService
import app.pwhs.tv.R

data class TvResolvedDrop(
    val dropId: String,
    val fileName: String,
    val fileSize: Long,
    val sha256: String,
    val packageName: String,
    val appName: String,
    val versionName: String,
    val downloadUrl: String,
    val expiresInSeconds: Int,
    val verdictLabel: String? = null,
    val isVerdictRisk: Boolean = false,
    val signatureStatusName: String = "UNKNOWN",
    val developerLabel: String = "",
)

data class TvQuickDropState(
    val isResolving: Boolean = false,
    val resolved: TvResolvedDrop? = null,
    val isDownloading: Boolean = false,
    val downloadProgressPct: Int = 0,
    val error: String? = null,
)

data class TvCloudAccountStatus(
    val boundEmail: String = "",
    val isProDevice: Boolean = false,
    val accountHasPro: Boolean = false,
    val proDeviceLimitReached: Boolean = false,
    val activeProDevices: Int = 0,
    val maxProDevices: Int = 0,
)

data class TvCloudPairState(
    val isLinked: Boolean = false,
    val boundEmail: String = "",
    val isProDevice: Boolean = false,
    val accountHasPro: Boolean = false,
    val proDeviceLimitReached: Boolean = false,
    val activeProDevices: Int = 0,
    val maxProDevices: Int = 0,
    val isClaiming: Boolean = false,
    val challengeId: String? = null,
    val maskedEmail: String = "",
    val statusMessage: String? = null,
    val error: String? = null,
)

internal class TvCloudGateway(private val context: Context) {
    private val appContext = context.applicationContext
    private val quickDropService by lazy { QuickDropService(appContext) }
    private val cloudSyncService by lazy { CloudSyncService(appContext) }

    suspend fun isVaultLinked(): Boolean = SyncTokenStore.hasValidToken(appContext)

    suspend fun getBoundEmail(): String = SyncTokenStore.getBoundEmail(appContext).orEmpty()

    suspend fun clearSyncToken() {
        val linkId = SyncTokenStore.getLinkId(appContext)
        if (!linkId.isNullOrBlank()) {
            runCatching { cloudSyncService.revokeDevice(linkId) }
        }
        SyncTokenStore.clearToken(appContext)
    }

    suspend fun requestEmailOtp(email: String) = cloudSyncService.requestEmailOtp(email = email)

    suspend fun verifyEmailOtp(
        email: String,
        otp: String,
        challengeId: String,
        deviceName: String,
    ): Result<TvCloudAccountStatus> = runCatching {
        val resp = cloudSyncService.verifyEmailOtp(
            email = email,
            otp = otp,
            challengeId = challengeId,
            deviceName = deviceName,
            formFactor = "TV",
        ).getOrThrow()
        val resolvedEmail = resp.email.ifBlank { email.trim() }
        SyncTokenStore.saveEmailSession(
            context = appContext,
            token = resp.syncToken,
            expiresAt = resp.expiresAt,
            linkId = resp.linkId,
            email = resolvedEmail,
            syncKey = resp.syncKey,
            isPro = resp.isPro,
        )
        TvCloudAccountStatus(
            boundEmail = resolvedEmail,
            isProDevice = resp.isPro,
            accountHasPro = resp.accountHasPro,
            proDeviceLimitReached = resp.proDeviceLimitReached,
            activeProDevices = resp.activeProDevices,
            maxProDevices = resp.maxProDevices,
        )
    }

    suspend fun fetchAccountStatus(): Result<TvCloudAccountStatus> = runCatching {
        val meta = cloudSyncService.getVaultMeta().getOrThrow()
        ProStatusStore.updateEmailPro(appContext, meta.isPro)
        val email = meta.boundEmail.ifBlank { SyncTokenStore.getBoundEmail(appContext).orEmpty() }
        if (email.isNotBlank()) {
            val token = SyncTokenStore.getValidToken(appContext).orEmpty()
            if (token.isNotBlank() && SyncTokenStore.getBoundEmail(appContext).isNullOrBlank()) {
                SyncTokenStore.saveEmailSession(
                    context = appContext,
                    token = token,
                    expiresAt = 0L,
                    linkId = SyncTokenStore.getLinkId(appContext).orEmpty(),
                    email = email,
                    syncKey = SyncTokenStore.getSyncKey(appContext).orEmpty(),
                    isPro = meta.isPro,
                )
            }
        }
        TvCloudAccountStatus(
            boundEmail = email,
            isProDevice = meta.isPro,
            accountHasPro = meta.accountHasPro,
            proDeviceLimitReached = meta.accountHasPro && !meta.isPro && meta.maxProDevices > 0 && meta.activeProDevices >= meta.maxProDevices,
            activeProDevices = meta.activeProDevices,
            maxProDevices = meta.maxProDevices,
        )
    }

    suspend fun resolveDrop(pinCode: String): Result<TvResolvedDrop> {
        return quickDropService.resolveDrop(pinCode).map { resp ->
            val (verdictLabel, isRisk) = when (resp.verdict) {
                Verdict.SAFE -> appContext.getString(R.string.tv_quick_drop_badge_safe) to false
                Verdict.RISKWARE, Verdict.SUSPICIOUS, Verdict.MALICIOUS ->
                    appContext.getString(R.string.tv_quick_drop_badge_risk) to true
                null -> null to false
            }
            TvResolvedDrop(
                dropId = resp.dropId,
                fileName = resp.fileName,
                fileSize = resp.fileSize,
                sha256 = resp.sha256,
                packageName = resp.packageName,
                appName = resp.appName,
                versionName = resp.versionName,
                downloadUrl = resp.downloadUrl,
                expiresInSeconds = resp.expiresInSeconds,
                verdictLabel = verdictLabel,
                isVerdictRisk = isRisk,
                signatureStatusName = resp.signatureIntel?.status?.name ?: "UNKNOWN",
                developerLabel = resp.signatureIntel?.developerLabel.orEmpty(),
            )
        }
    }

    suspend fun ackDrop(dropId: String): Result<Unit> = quickDropService.ackDrop(dropId)

    suspend fun claimPairing(pairingCode: String, deviceName: String): Result<TvCloudAccountStatus> = runCatching {
        val resp = cloudSyncService.claimPairing(
            pairingCode = pairingCode,
            deviceName = deviceName,
            formFactor = "TV",
        ).getOrThrow()
        SyncTokenStore.saveToken(appContext, resp.syncToken, resp.expiresAt, linkId = resp.linkId)
        // Immediately pull vault metadata so boundEmail & Pro entitlement sync to TV right away.
        fetchAccountStatus().getOrDefault(TvCloudAccountStatus())
    }
}
