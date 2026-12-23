package app.pwhs.core.network

data class VtQuotaStatus(
    val hasPersonalKey: Boolean = false,
    val isProUser: Boolean = false,
    val isFallbackEnabled: Boolean = false,
    val usedToday: Int = 0,
    val dailyLimit: Int = VirusTotalKeyManager.DEFAULT_TRIAL_DAILY_LIMIT,
) {
    val isUnlimited: Boolean get() = hasPersonalKey || isProUser
    val remainingToday: Int get() = (dailyLimit - usedToday).coerceAtLeast(0)
    val isQuotaExhausted: Boolean get() = !isUnlimited && remainingToday <= 0
}

interface VtRemoteConfigSource {
    suspend fun ensureFetched()
    fun getDailyLimit(): Int
    fun isNewUserProTrialEnabled(): Boolean = true
    fun getNewUserProTrialDays(): Int = 3
    fun getReviewMinAgeDays(): Int = 0
    fun getReviewMinInstallsApk(): Int = 2
    fun getReviewMinInstallsComplex(): Int = 1
    fun getReviewMinGapDays(): Int = 30
    fun getReviewMaxPrompts(): Int = 5
    fun isReviewCustomUiEnabled(): Boolean = true
    fun isReviewDialogTriggerEnabled(): Boolean = true
    fun isOnboardingPaywallEnabled(): Boolean = false
    fun isInAppUpdateEnabled(): Boolean = false
    fun getInAppUpdateMode(): String = "flexible"
    fun getInAppUpdateMinStalenessDaysImmediate(): Int = 14
    fun getInAppUpdateCooldownDays(): Int = 3
}

object NoOpVtRemoteConfigSource : VtRemoteConfigSource {
    override suspend fun ensureFetched() = Unit
    override fun getDailyLimit(): Int = 0
    override fun isNewUserProTrialEnabled(): Boolean = false
    override fun getNewUserProTrialDays(): Int = 0
    override fun getReviewMinAgeDays(): Int = 0
    override fun getReviewMinInstallsApk(): Int = 2
    override fun getReviewMinInstallsComplex(): Int = 1
    override fun getReviewMinGapDays(): Int = 30
    override fun getReviewMaxPrompts(): Int = 5
    override fun isReviewCustomUiEnabled(): Boolean = false
    override fun isReviewDialogTriggerEnabled(): Boolean = false
    override fun isOnboardingPaywallEnabled(): Boolean = false
    override fun isInAppUpdateEnabled(): Boolean = false
    override fun getInAppUpdateMode(): String = "flexible"
    override fun getInAppUpdateMinStalenessDaysImmediate(): Int = 14
    override fun getInAppUpdateCooldownDays(): Int = 3
}
