package app.pwhs.universalinstaller.presentation.sync.quickdrop

import android.content.Context
import app.pwhs.core.domain.model.SignatureStatus
import app.pwhs.core.domain.model.Verdict
import app.pwhs.core.network.SyncTokenStore
import app.pwhs.core.network.drop.DropInitRequest
import app.pwhs.core.network.drop.DropQuota
import app.pwhs.core.network.drop.QuickDropService
import java.io.File

internal data class QuickDropUploadPayload(
    val file: File,
    val fileName: String,
    val sha256: String,
    val packageName: String,
    val appName: String,
    val versionName: String,
    val senderLabel: String,
)

internal data class QuickDropCreatedResult(
    val dropId: String,
    val pinCode: String,
    val expiresInSeconds: Int,
    val quota: DropQuota? = null,
)

internal class QuickDropGateway(private val context: Context) {
    private val service by lazy { QuickDropService(context.applicationContext) }

    suspend fun hasLinkedSyncToken(): Boolean = SyncTokenStore.hasValidToken(context)

    suspend fun getQuota(): Result<DropQuota> = service.getQuota()

    suspend fun uploadPackage(
        payload: QuickDropUploadPayload,
        onProgress: (Int) -> Unit,
    ): Result<QuickDropCreatedResult> = runCatching {
        val init = service.initDrop(
            DropInitRequest(
                fileName = payload.fileName,
                fileSize = payload.file.length(),
                sha256 = payload.sha256,
                packageName = payload.packageName,
                appName = payload.appName,
                versionName = payload.versionName,
                senderLabel = payload.senderLabel,
            )
        ).getOrThrow()

        val completedParts = service.uploadDropFile(
            init = init,
            file = payload.file,
            onProgress = onProgress,
        ).getOrThrow()

        service.completeDrop(
            dropId = init.dropId,
            parts = completedParts,
        ).getOrThrow()

        QuickDropCreatedResult(
            dropId = init.dropId,
            pinCode = init.pinCode,
            expiresInSeconds = init.expiresInSeconds,
            quota = init.quota,
        )
    }

    suspend fun resolvePin(pinCode: String): Result<ResolvedDropUi> {
        return service.resolveDrop(pinCode).map { resp ->
            ResolvedDropUi(
                dropId = resp.dropId,
                pinCode = pinCode,
                fileName = resp.fileName,
                fileSize = resp.fileSize,
                sha256 = resp.sha256,
                packageName = resp.packageName,
                appName = resp.appName,
                versionName = resp.versionName,
                downloadUrl = resp.downloadUrl,
                expiresInSeconds = resp.expiresInSeconds,
                verdict = when (resp.verdict) {
                    Verdict.SAFE -> DropVerdictUi.SAFE
                    Verdict.RISKWARE, Verdict.SUSPICIOUS -> DropVerdictUi.SUSPICIOUS
                    Verdict.MALICIOUS -> DropVerdictUi.MALICIOUS
                    null -> DropVerdictUi.UNKNOWN
                },
                signatureStatus = when (resp.signatureIntel?.status) {
                    SignatureStatus.VERIFIED_OFFICIAL -> DropSignatureUi.VERIFIED_OFFICIAL
                    SignatureStatus.MODIFIED_UNOFFICIAL -> DropSignatureUi.MODIFIED_UNOFFICIAL
                    SignatureStatus.CRITICAL_IMPERSONATION -> DropSignatureUi.CRITICAL_IMPERSONATION
                    SignatureStatus.UNKNOWN, null -> DropSignatureUi.UNKNOWN
                },
                developerLabel = resp.signatureIntel?.developerLabel.orEmpty(),
            )
        }
    }

    suspend fun ackDrop(dropId: String): Result<Unit> = service.ackDrop(dropId)

    suspend fun deleteDrop(dropId: String): Result<Unit> = service.deleteDrop(dropId)
}
