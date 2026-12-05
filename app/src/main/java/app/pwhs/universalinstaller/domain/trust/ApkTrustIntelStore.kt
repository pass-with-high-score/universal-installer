package app.pwhs.universalinstaller.domain.trust

import android.content.Context
import app.pwhs.core.network.CommunityTrustService
import app.pwhs.universalinstaller.data.remote.TrustDoctorServiceProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

/**
 * Tracks per-SHA256 user community feedback votes submitted during the current app session
 * so UI surfaces (`VirusTotalCard`, `ManageSecurityScanSheet`) reflect votes immediately.
 */
object ApkTrustIntelStore {

    private val _submittedVotes = MutableStateFlow<Map<String, String>>(emptyMap())
    val submittedVotes: StateFlow<Map<String, String>> = _submittedVotes.asStateFlow()

    fun getSubmittedVote(sha256: String): String? {
        if (sha256.isBlank()) return null
        return _submittedVotes.value[sha256.trim().lowercase(Locale.US)]
    }

    suspend fun submitVote(
        context: Context,
        sha256: String,
        packageName: String,
        voteType: String,
    ): Result<Unit> {
        val normalizedSha = sha256.trim().lowercase(Locale.US)
        if (normalizedSha.isBlank()) {
            return Result.failure(IllegalArgumentException("SHA-256 is required"))
        }
        val result = TrustDoctorServiceProvider.communityTrustService(context).submitSignal(
            sha256 = normalizedSha,
            packageName = packageName.trim(),
            installOutcome = CommunityTrustService.OUTCOME_NONE,
            voteType = voteType,
        )
        if (result.isSuccess) {
            _submittedVotes.update { current -> current + (normalizedSha to voteType) }
        }
        return result
    }

    internal fun clearForTesting() {
        _submittedVotes.value = emptyMap()
    }
}
