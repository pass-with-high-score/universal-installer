package app.pwhs.universalinstaller.presentation.sync.quickdrop

import java.io.File

enum class QuickDropTier(val maxBytes: Long) {
    FREE(50L * 1024L * 1024L),
    TRIAL(200L * 1024L * 1024L),
    PRO(2L * 1024L * 1024L * 1024L),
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
)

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
    // Send state
    val isPreparingSend: Boolean = false,
    val isUploading: Boolean = false,
    val uploadProgressPct: Int = 0,
    val activeDrop: ActiveDropUi? = null,
    val isCancellingDrop: Boolean = false,
    val sendError: String? = null,
    val showSendProUpsell: Boolean = false,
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
)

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
