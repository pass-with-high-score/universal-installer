package app.pwhs.universalinstaller.update

import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class InAppUpdateState {
    Idle,
    Downloading,
    Downloaded,
}

enum class InAppUpdateDecision {
    NONE,
    FLEXIBLE,
    IMMEDIATE,
}

/**
 * Pure decision logic for Play In-App Update mode selection and flexible-prompt cooldown.
 */
internal object InAppUpdatePolicy {
    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private const val IMMEDIATE_PRIORITY_THRESHOLD = 4

    fun decide(
        enabled: Boolean,
        configuredMode: String,
        updatePriority: Int,
        stalenessDays: Int?,
        minStalenessDaysForImmediate: Int,
        flexibleAllowed: Boolean,
        immediateAllowed: Boolean,
        lastDismissedAtMs: Long,
        cooldownDays: Int,
        nowMs: Long,
    ): InAppUpdateDecision {
        if (!enabled) return InAppUpdateDecision.NONE

        val normalizedMode = configuredMode.trim().lowercase()
        val staleForImmediate = minStalenessDaysForImmediate > 0 &&
            (stalenessDays ?: 0) >= minStalenessDaysForImmediate
        val wantsImmediate = normalizedMode == "immediate" ||
            updatePriority >= IMMEDIATE_PRIORITY_THRESHOLD ||
            staleForImmediate

        if (wantsImmediate && immediateAllowed) {
            return InAppUpdateDecision.IMMEDIATE
        }

        if (!flexibleAllowed) {
            return if (immediateAllowed && normalizedMode == "immediate") {
                InAppUpdateDecision.IMMEDIATE
            } else {
                InAppUpdateDecision.NONE
            }
        }

        val cooldownMs = cooldownDays.coerceAtLeast(0) * DAY_MS
        if (cooldownMs > 0L && lastDismissedAtMs > 0L && (nowMs - lastDismissedAtMs) < cooldownMs) {
            return InAppUpdateDecision.NONE
        }
        return InAppUpdateDecision.FLEXIBLE
    }
}

/**
 * Flavor-isolated contract for Google Play In-App Updates.
 *
 * The `play` source set binds this to Play Core's AppUpdateManager; the `opensource` source set
 * binds [NoOpInAppUpdateManager] so F-Droid / GitHub builds ship zero Play Services dependencies.
 */
interface InAppUpdateManager {
    val state: StateFlow<InAppUpdateState>

    suspend fun checkForUpdate(launcher: ActivityResultLauncher<IntentSenderRequest>)

    fun onResume(launcher: ActivityResultLauncher<IntentSenderRequest>)

    suspend fun onActivityResult(resultCode: Int)

    fun completeUpdate()

    fun dismissDownloadedPrompt()

    fun dispose()
}

object NoOpInAppUpdateManager : InAppUpdateManager {
    override val state: StateFlow<InAppUpdateState> = MutableStateFlow(InAppUpdateState.Idle)
    override suspend fun checkForUpdate(launcher: ActivityResultLauncher<IntentSenderRequest>) = Unit
    override fun onResume(launcher: ActivityResultLauncher<IntentSenderRequest>) = Unit
    override suspend fun onActivityResult(resultCode: Int) = Unit
    override fun completeUpdate() = Unit
    override fun dismissDownloadedPrompt() = Unit
    override fun dispose() = Unit
}
