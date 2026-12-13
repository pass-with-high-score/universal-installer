package app.pwhs.universalinstaller.presentation.sync.quickdrop

import app.pwhs.core.network.drop.DropQuota
import java.io.File

enum class QuickDropTier(val maxBytes: Long) {
    FREE(50L * 1024L * 1024L),
    TRIAL(200L * 1024L * 1024L),
    PRO(2L * 1024L * 1024L * 1024L);

    companion object {
        fun fromServerTier(raw: String?): QuickDropTier? = when (raw?.trim()?.uppercase()) {
            "PURCHASED_PRO", "PRO" -> PRO
            "TRIAL_PRO", "TRIAL" -> TRIAL
            "FREE" -> FREE
            else -> null
        }
    }
}

enum class DropVerdictUi {
    SAFE,
    SUSPICIOUS,
    MALICIOUS,
    UNKNOWN,
}

enum class DropSignatureUi {
    VERIFIED_OFFICIAL,
    MODIFIED_UNOFFICIAL,
    CRITICAL_IMPERSONATION,
    UNKNOWN,
}

data class ActiveDropUi(
    val dropId: String,
    val pinCode: String,
    val fileName: String,
    val appName: String,
    val fileSize: Long,
    val expiresAtEpochMs: Long,
    val remainingSeconds: Int,
    val packageName: String = "",
    val iconPath: String = "",
)

data class QuickDropHistoryItem(
    val dropId: String,
    val pinCode: String,
    val fileName: String,
    val appName: String,
    val fileSize: Long,
    val createdAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val remainingSeconds: Int,
    val packageName: String = "",
    val iconPath: String = "",
) {
    val isExpired: Boolean
        get() = remainingSeconds <= 0

    fun toActiveDropUi(): ActiveDropUi = ActiveDropUi(
        dropId = dropId,
        pinCode = pinCode,
        fileName = fileName,
        appName = appName,
        fileSize = fileSize,
        expiresAtEpochMs = expiresAtEpochMs,
        remainingSeconds = remainingSeconds,
        packageName = packageName,
        iconPath = iconPath,
    )
}

data class ResolvedDropUi(
    val dropId: String,
    val pinCode: String,
    val fileName: String,
    val fileSize: Long,
    val sha256: String,
    val packageName: String,
    val appName: String,
    val versionName: String,
    val downloadUrl: String,
    val expiresInSeconds: Int,
    val verdict: DropVerdictUi = DropVerdictUi.UNKNOWN,
    val signatureStatus: DropSignatureUi = DropSignatureUi.UNKNOWN,
    val developerLabel: String = "",
)

data class QuickDropUiState(
    val tier: QuickDropTier = QuickDropTier.FREE,
    val quota: DropQuota? = null,
    val isLoadingQuota: Boolean = false,
    // Send state
    val isPreparingSend: Boolean = false,
    val isUploading: Boolean = false,
    val uploadProgressPct: Int = 0,
    val activeDrop: ActiveDropUi? = null,
    val recentDrops: List<QuickDropHistoryItem> = emptyList(),
    val deletingDropIds: Set<String> = emptySet(),
    val isCancellingDrop: Boolean = false,
    val sendError: String? = null,
    val showSendProUpsell: Boolean = false,
    val pendingProPaywallTrigger: Int = 0,
    // Receive state
    val pinInput: String = "",
    val isResolving: Boolean = false,
    val resolvedDrop: ResolvedDropUi? = null,
    val isDownloading: Boolean = false,
    val downloadProgressPct: Int = 0,
    val downloadedFile: File? = null,
    val receiveError: String? = null,
    // Toast / transient feedback
    val toastMessage: String? = null,
) {
    val effectiveMaxBytes: Long
        get() = quota?.maxFileBytes?.takeIf { it > 0L } ?: tier.maxBytes
}

internal fun formatPinDisplay(rawPin: String): String {
    val digits = rawPin.filter { it.isDigit() }.take(6)
    return if (digits.length > 3) {
        "${digits.substring(0, 3)} ${digits.substring(3)}"
    } else {
        digits
    }
}

internal fun formatCountdownMmSs(seconds: Int): String {
    val clamped = seconds.coerceAtLeast(0)
    val mins = clamped / 60
    val secs = clamped % 60
    return "%02d:%02d".format(mins, secs)
}
