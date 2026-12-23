package app.pwhs.universalinstaller.remoteconfig

import app.pwhs.core.network.VirusTotalKeyManager
import app.pwhs.core.network.VtRemoteConfigSource
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.coroutines.resume

fun createVtRemoteConfigSource(isDebug: Boolean): VtRemoteConfigSource =
    FirebaseVtRemoteConfigSource(isDebug)

private class FirebaseVtRemoteConfigSource(isDebug: Boolean) : VtRemoteConfigSource {

    private val remoteConfig: FirebaseRemoteConfig? = runCatching {
        FirebaseRemoteConfig.getInstance()
    }.onFailure {
        Timber.w(it, "FirebaseRemoteConfig unavailable")
    }.getOrNull()

    @Volatile
    private var fetchAttempted = false

    init {
        remoteConfig?.let { rc ->
            val settings = FirebaseRemoteConfigSettings.Builder()
                .setMinimumFetchIntervalInSeconds(if (isDebug) 0L else 3600L)
                .setFetchTimeoutInSeconds(10L)
                .build()
            rc.setConfigSettingsAsync(settings)
            rc.setDefaultsAsync(
                mapOf(
                    VirusTotalKeyManager.RC_KEY_APPSHIELD_DAILY_LIMIT to VirusTotalKeyManager.DEFAULT_APPSHIELD_DAILY_LIMIT.toLong(),
                    VirusTotalKeyManager.RC_KEY_NEW_USER_PRO_TRIAL_ENABLED to false,
                    VirusTotalKeyManager.RC_KEY_NEW_USER_PRO_TRIAL_DAYS to 3L,
                    VirusTotalKeyManager.RC_KEY_REVIEW_MIN_AGE_DAYS to 0L,
                    VirusTotalKeyManager.RC_KEY_REVIEW_MIN_INSTALLS_APK to 2L,
                    VirusTotalKeyManager.RC_KEY_REVIEW_MIN_INSTALLS_COMPLEX to 1L,
                    VirusTotalKeyManager.RC_KEY_REVIEW_MIN_GAP_DAYS to 30L,
                    VirusTotalKeyManager.RC_KEY_REVIEW_MAX_PROMPTS to 5L,
                    VirusTotalKeyManager.RC_KEY_REVIEW_CUSTOM_UI_ENABLED to true,
                    VirusTotalKeyManager.RC_KEY_REVIEW_DIALOG_TRIGGER_ENABLED to true,
                    VirusTotalKeyManager.RC_KEY_ONBOARDING_PAYWALL_ENABLED to true,
                    VirusTotalKeyManager.RC_KEY_IN_APP_UPDATE_ENABLED to true,
                    VirusTotalKeyManager.RC_KEY_IN_APP_UPDATE_MODE to "flexible",
                    VirusTotalKeyManager.RC_KEY_IN_APP_UPDATE_MIN_STALENESS_DAYS_IMMEDIATE to 14L,
                    VirusTotalKeyManager.RC_KEY_IN_APP_UPDATE_COOLDOWN_DAYS to 3L,
                )
            )
            rc.fetchAndActivate().addOnCompleteListener { task ->
                fetchAttempted = task.isSuccessful
                syncAbTrialUserProperties()
            }
        }
    }

    private fun syncAbTrialUserProperties() {
        app.pwhs.core.telemetry.AnalyticsHelper.updateAbTrialProperties(
            trialEnabled = isNewUserProTrialEnabled(),
            trialDays = getNewUserProTrialDays(),
        )
    }

    override suspend fun ensureFetched() {
        val rc = remoteConfig ?: return
        if (fetchAttempted) {
            return
        }
        withTimeoutOrNull(5_000L) {
            suspendCancellableCoroutine { cont ->
                rc.fetchAndActivate().addOnCompleteListener { task ->
                    fetchAttempted = task.isSuccessful
                    syncAbTrialUserProperties()
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
    }

    override fun getDailyLimit(): Int {
        return runCatching {
            remoteConfig?.getLong(VirusTotalKeyManager.RC_KEY_APPSHIELD_DAILY_LIMIT)?.toInt()
                ?: VirusTotalKeyManager.DEFAULT_APPSHIELD_DAILY_LIMIT
        }.getOrDefault(VirusTotalKeyManager.DEFAULT_APPSHIELD_DAILY_LIMIT)
    }

    override fun isNewUserProTrialEnabled(): Boolean {
        return runCatching {
            remoteConfig?.getBoolean(VirusTotalKeyManager.RC_KEY_NEW_USER_PRO_TRIAL_ENABLED) ?: false
        }.getOrDefault(false)
    }

    override fun getNewUserProTrialDays(): Int {
        return runCatching {
            remoteConfig?.getLong(VirusTotalKeyManager.RC_KEY_NEW_USER_PRO_TRIAL_DAYS)?.toInt()?.takeIf { it > 0 } ?: 3
        }.getOrDefault(3)
    }

    override fun getReviewMinAgeDays(): Int {
        return runCatching {
            remoteConfig?.getLong(VirusTotalKeyManager.RC_KEY_REVIEW_MIN_AGE_DAYS)?.toInt()?.coerceAtLeast(0) ?: 0
        }.getOrDefault(0)
    }

    override fun getReviewMinInstallsApk(): Int {
        return runCatching {
            remoteConfig?.getLong(VirusTotalKeyManager.RC_KEY_REVIEW_MIN_INSTALLS_APK)?.toInt()?.coerceAtLeast(1) ?: 2
        }.getOrDefault(2)
    }

    override fun getReviewMinInstallsComplex(): Int {
        return runCatching {
            remoteConfig?.getLong(VirusTotalKeyManager.RC_KEY_REVIEW_MIN_INSTALLS_COMPLEX)?.toInt()?.coerceAtLeast(1) ?: 1
        }.getOrDefault(1)
    }

    override fun getReviewMinGapDays(): Int {
        return runCatching {
            remoteConfig?.getLong(VirusTotalKeyManager.RC_KEY_REVIEW_MIN_GAP_DAYS)?.toInt()?.coerceAtLeast(1) ?: 30
        }.getOrDefault(30)
    }

    override fun getReviewMaxPrompts(): Int {
        return runCatching {
            remoteConfig?.getLong(VirusTotalKeyManager.RC_KEY_REVIEW_MAX_PROMPTS)?.toInt()?.coerceAtLeast(1) ?: 5
        }.getOrDefault(5)
    }

    override fun isReviewCustomUiEnabled(): Boolean {
        return runCatching {
            remoteConfig?.getBoolean(VirusTotalKeyManager.RC_KEY_REVIEW_CUSTOM_UI_ENABLED) ?: true
        }.getOrDefault(true)
    }

    override fun isReviewDialogTriggerEnabled(): Boolean {
        return runCatching {
            remoteConfig?.getBoolean(VirusTotalKeyManager.RC_KEY_REVIEW_DIALOG_TRIGGER_ENABLED) ?: true
        }.getOrDefault(true)
    }

    override fun isOnboardingPaywallEnabled(): Boolean {
        return runCatching {
            remoteConfig?.getBoolean(VirusTotalKeyManager.RC_KEY_ONBOARDING_PAYWALL_ENABLED) ?: true
        }.getOrDefault(true)
    }

    override fun isInAppUpdateEnabled(): Boolean {
        return runCatching {
            remoteConfig?.getBoolean(VirusTotalKeyManager.RC_KEY_IN_APP_UPDATE_ENABLED) ?: true
        }.getOrDefault(true)
    }

    override fun getInAppUpdateMode(): String {
        return runCatching {
            remoteConfig?.getString(VirusTotalKeyManager.RC_KEY_IN_APP_UPDATE_MODE)
                ?.trim()?.lowercase()?.ifEmpty { "flexible" } ?: "flexible"
        }.getOrDefault("flexible")
    }

    override fun getInAppUpdateMinStalenessDaysImmediate(): Int {
        return runCatching {
            remoteConfig?.getLong(VirusTotalKeyManager.RC_KEY_IN_APP_UPDATE_MIN_STALENESS_DAYS_IMMEDIATE)
                ?.toInt()?.coerceAtLeast(0) ?: 14
        }.getOrDefault(14)
    }

    override fun getInAppUpdateCooldownDays(): Int {
        return runCatching {
            remoteConfig?.getLong(VirusTotalKeyManager.RC_KEY_IN_APP_UPDATE_COOLDOWN_DAYS)
                ?.toInt()?.coerceAtLeast(0) ?: 3
        }.getOrDefault(3)
    }
}
