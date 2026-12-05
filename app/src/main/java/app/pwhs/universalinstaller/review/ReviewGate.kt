package app.pwhs.universalinstaller.review

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.network.VirusTotalKeyManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import timber.log.Timber

/**
 * Decides *when* asking for a review is appropriate, and announces or queues the moment.
 *
 * Thresholds are driven by Firebase Remote Config (via [VirusTotalKeyManager]) with Day-0
 * Aha!-moment defaults:
 * - `review_min_age_days` = 0 (allow Day-0 review right after a successful complex install)
 * - `review_min_installs_complex` = 1 (.xapk / .apks / .apkm / split / OBB)
 * - `review_min_installs_apk` = 2 (standard single .apk)
 * - `review_min_gap_days` = 30
 * - `review_max_prompts` = 5
 * - `review_custom_ui_enabled` = true (Soft Review Card on Success & Milestones)
 * - `review_dialog_trigger_enabled` = true (trigger from DialogInstallActivity as well)
 */
object ReviewGate {

    private val FIRST_LAUNCH_AT = longPreferencesKey("review_first_launch_at")
    private val LAST_PROMPT_AT = longPreferencesKey("review_last_prompt_at")
    private val PROMPT_COUNT = intPreferencesKey("review_prompt_count")

    /**
     * Counted here rather than read from `install_history`, which the user can clear from the
     * Install screen — that clears their history, not the fact that the app worked for them.
     */
    private val SUCCESSFUL_INSTALLS = intPreferencesKey("review_successful_installs")

    /** Set once the user completes a complex install (.xapk/.apks/.apkm/split/OBB). */
    private val HAS_COMPLEX_INSTALL = booleanPreferencesKey("review_has_complex_install")

    /**
     * Queued when an eligible install finishes in background / notification / DialogInstallActivity,
     * so the next resumed `InstallActivity` can surface the review smoothly.
     */
    private val PENDING_REVIEW_PROMPT = booleanPreferencesKey("review_pending_prompt")

    /** Tracks soft-card dismissal cooldown without burning [PROMPT_COUNT]. */
    private val SOFT_PROMPT_DISMISSED_AT = longPreferencesKey("review_soft_prompt_dismissed_at")

    /** Set once the user explicitly taps the Rate button on a Soft Review Card. */
    private val RATED_BY_USER = booleanPreferencesKey("review_rated_by_user")

    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val SOFT_DISMISS_COOLDOWN_MS = 14L * DAY_MS

    private val _opportunities = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val opportunities: SharedFlow<Unit> = _opportunities.asSharedFlow()

    private fun minAgeMs(): Long = VirusTotalKeyManager.getReviewMinAgeDays().coerceAtLeast(0) * DAY_MS
    private fun minInstallsApk(): Int = VirusTotalKeyManager.getReviewMinInstallsApk().coerceAtLeast(1)
    private fun minInstallsComplex(): Int = VirusTotalKeyManager.getReviewMinInstallsComplex().coerceAtLeast(1)
    private fun minGapMs(): Long = VirusTotalKeyManager.getReviewMinGapDays().coerceAtLeast(1) * DAY_MS
    private fun maxPrompts(): Int = VirusTotalKeyManager.getReviewMaxPrompts().coerceAtLeast(1)

    fun isCustomUiEnabled(): Boolean = AppReview.isAvailable && VirusTotalKeyManager.isReviewCustomUiEnabled()
    fun isDialogTriggerEnabled(): Boolean = AppReview.isAvailable && VirusTotalKeyManager.isReviewDialogTriggerEnabled()

    /** Records the install's age on first run. Later runs leave the original stamp alone. */
    suspend fun rememberFirstLaunch(context: Context) {
        if (!AppReview.isAvailable) return
        edit(context) { prefs ->
            if (prefs[FIRST_LAUNCH_AT] == null) prefs[FIRST_LAUNCH_AT] = now()
        }
    }

    /** Marks that the user succeeded with an OBB install (Aha! moment). */
    suspend fun markComplexInstall(context: Context) {
        if (!AppReview.isAvailable) return
        val prefs = edit(context) { prefs ->
            prefs[HAS_COMPLEX_INSTALL] = true
        } ?: return
        if (isEligible(prefs)) {
            edit(context) { it[PENDING_REVIEW_PROMPT] = true }
            _opportunities.tryEmit(Unit)
        }
    }

    /**
     * One install worked. Announces an opportunity and sets [PENDING_REVIEW_PROMPT] if eligible.
     */
    suspend fun recordSuccessfulInstall(
        context: Context,
        isComplexInstall: Boolean = false,
    ) {
        if (!AppReview.isAvailable) return
        val prefs = edit(context) {
            val total = (it[SUCCESSFUL_INSTALLS] ?: 0) + 1
            it[SUCCESSFUL_INSTALLS] = total
            if (isComplexInstall) {
                it[HAS_COMPLEX_INSTALL] = true
            }
            app.pwhs.core.telemetry.AnalyticsHelper.updateTotalInstallsTier(total)
        } ?: return
        if (isEligible(prefs)) {
            edit(context) { it[PENDING_REVIEW_PROMPT] = true }
            _opportunities.tryEmit(Unit)
        }
    }

    suspend fun getSuccessfulInstallCount(context: Context): Int {
        val prefs = runCatching { context.dataStore.data.first() }.getOrNull()
        return prefs?.get(SUCCESSFUL_INSTALLS) ?: 0
    }

    /** Whether an ask would be allowed right now, for deciding to pre-warm or trigger the review flow. */
    suspend fun isEligible(context: Context): Boolean {
        if (!AppReview.isAvailable) return false
        val prefs = runCatching { context.dataStore.data.first() }
            .onFailure { Timber.w(it, "Could not read the review preferences") }
            .getOrNull() ?: return false
        return isEligible(prefs)
    }

    /** Whether a pending review prompt is queued and currently eligible. */
    suspend fun hasPendingPrompt(context: Context): Boolean {
        if (!AppReview.isAvailable) return false
        val prefs = runCatching { context.dataStore.data.first() }.getOrNull() ?: return false
        return prefs[PENDING_REVIEW_PROMPT] == true && isEligible(prefs)
    }

    /** Atomically consumes the pending flag if eligible, returning true if caller should prompt. */
    suspend fun consumePendingPrompt(context: Context): Boolean {
        if (!AppReview.isAvailable) return false
        var shouldPrompt = false
        edit(context) { prefs ->
            if (prefs[PENDING_REVIEW_PROMPT] == true && isEligible(prefs)) {
                shouldPrompt = true
            }
            prefs[PENDING_REVIEW_PROMPT] = false
        }
        return shouldPrompt
    }

    suspend fun clearPendingPrompt(context: Context) {
        edit(context) { it[PENDING_REVIEW_PROMPT] = false }
    }

    /**
     * Whether the non-intrusive Soft Review Card should be displayed (e.g. on Install Success or
     * Stats Milestones). Respects Remote Config, user rating state, and soft-dismiss cooldown
     * without burning Google Play's API quota.
     */
    suspend fun isSoftCardEligible(context: Context, requireInstallThreshold: Boolean = true): Boolean {
        if (!isCustomUiEnabled()) return false
        val prefs = runCatching { context.dataStore.data.first() }.getOrNull() ?: return false
        if (prefs[RATED_BY_USER] == true) return false
        val dismissedAt = prefs[SOFT_PROMPT_DISMISSED_AT]
        if (dismissedAt != null && now() - dismissedAt < SOFT_DISMISS_COOLDOWN_MS) return false
        if (!requireInstallThreshold) return true
        return isEligible(prefs)
    }

    /** Whether we have already invoked Google Play's In-App Review API at least once. */
    suspend fun hasUsedInAppReviewApi(context: Context): Boolean {
        val prefs = runCatching { context.dataStore.data.first() }.getOrNull() ?: return false
        return (prefs[PROMPT_COUNT] ?: 0) > 0
    }

    /** Called when user taps "Not now" or "Report issue" on the Soft Card — does NOT burn quota. */
    suspend fun recordSoftPromptDismissed(context: Context) {
        edit(context) { prefs ->
            prefs[SOFT_PROMPT_DISMISSED_AT] = now()
            prefs[PENDING_REVIEW_PROMPT] = false
        }
    }

    /** Called when user taps "Rate 5★" on the Soft Card. */
    suspend fun recordSoftPromptRated(context: Context) {
        edit(context) { prefs ->
            prefs[RATED_BY_USER] = true
            prefs[PENDING_REVIEW_PROMPT] = false
        }
    }

    /** Called after the native Play sheet was asked for — whether or not Play actually showed anything. */
    suspend fun recordPrompted(context: Context) {
        edit(context) { prefs ->
            prefs[LAST_PROMPT_AT] = now()
            prefs[PROMPT_COUNT] = (prefs[PROMPT_COUNT] ?: 0) + 1
            prefs[PENDING_REVIEW_PROMPT] = false
        }
    }

    private fun isEligible(prefs: Preferences): Boolean {
        if (prefs[RATED_BY_USER] == true) return false
        val hasComplex = prefs[HAS_COMPLEX_INSTALL] == true
        val requiredInstalls = if (hasComplex) minInstallsComplex() else minInstallsApk()
        if ((prefs[SUCCESSFUL_INSTALLS] ?: 0) < requiredInstalls) return false
        if ((prefs[PROMPT_COUNT] ?: 0) >= maxPrompts()) return false
        val now = now()
        val requiredAgeMs = minAgeMs()
        if (requiredAgeMs > 0L) {
            val firstLaunch = prefs[FIRST_LAUNCH_AT] ?: now
            if (now - firstLaunch < requiredAgeMs) return false
        }
        val lastPrompt = prefs[LAST_PROMPT_AT] ?: return true
        return now - lastPrompt >= minGapMs()
    }

    private suspend fun edit(
        context: Context,
        block: (MutablePreferences) -> Unit,
    ): Preferences? = runCatching { context.dataStore.edit(block) }
        .onFailure { Timber.w(it, "Could not update the review preferences") }
        .getOrNull()

    private fun now() = System.currentTimeMillis()
}
