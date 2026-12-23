package app.pwhs.core.telemetry

import java.util.Locale
import kotlin.math.round

/**
 * Type-safe analytics logging helpers conforming to the Universal Installer Tracking Plan.
 */
object AnalyticsHelper {

    // ── Giai đoạn 1: Onboarding & Cấp Quyền ────────────────────────────────
    fun logOnboardingStart() {
        Telemetry.event(TelemetryEvents.EVENT_ONBOARDING_START)
    }

    fun logOnboardingPageView(pageIndex: Int) {
        Telemetry.event(
            TelemetryEvents.EVENT_ONBOARDING_PAGE_VIEW,
            TelemetryEvents.PARAM_PAGE_INDEX to pageIndex.toString()
        )
    }

    fun logOnboardingSkipped(pageIndex: Int? = null) {
        val params = mutableMapOf<String, Any?>()
        if (pageIndex != null) {
            params[TelemetryEvents.PARAM_PAGE_INDEX] = pageIndex.toString()
        }
        Telemetry.event(TelemetryEvents.EVENT_ONBOARDING_SKIPPED, params)
    }

    fun logPermissionRequested(
        permissionName: String,
        source: String = TelemetryEvents.SOURCE_ONBOARDING
    ) {
        Telemetry.event(
            TelemetryEvents.EVENT_PERMISSION_REQUESTED,
            TelemetryEvents.PARAM_PERMISSION_NAME to permissionName,
            TelemetryEvents.PARAM_PERMISSION_TYPE to permissionName,
            TelemetryEvents.PARAM_SOURCE to source
        )
    }

    fun logPermissionResult(permissionName: String, granted: Boolean) {
        Telemetry.event(
            TelemetryEvents.EVENT_PERMISSION_RESULT,
            TelemetryEvents.PARAM_PERMISSION_NAME to permissionName,
            TelemetryEvents.PARAM_PERMISSION_TYPE to permissionName,
            TelemetryEvents.PARAM_GRANTED to granted,
            TelemetryEvents.PARAM_STATUS to if (granted) TelemetryEvents.STATUS_GRANTED else TelemetryEvents.STATUS_DENIED
        )
    }

    fun logPermissionResult(permissionType: String, status: String) {
        val granted = status == TelemetryEvents.STATUS_GRANTED
        Telemetry.event(
            TelemetryEvents.EVENT_PERMISSION_RESULT,
            TelemetryEvents.PARAM_PERMISSION_NAME to permissionType,
            TelemetryEvents.PARAM_PERMISSION_TYPE to permissionType,
            TelemetryEvents.PARAM_GRANTED to granted,
            TelemetryEvents.PARAM_STATUS to status
        )
    }

    fun logOnboardingComplete(stepCount: Int? = null, durationSec: Long? = null) {
        val params = mutableMapOf<String, Any?>()
        if (stepCount != null) params[TelemetryEvents.PARAM_STEP_COUNT] = stepCount
        if (durationSec != null) params[TelemetryEvents.PARAM_DURATION_SEC] = durationSec
        Telemetry.event(TelemetryEvents.EVENT_ONBOARDING_COMPLETE, params)
    }

    // ── Giai đoạn 2: Phễu Cài đặt Cốt lõi ──────────────────────────────────
    fun logScreenView(screenName: String, screenClass: String? = null) {
        val params = mutableMapOf<String, Any?>(
            TelemetryEvents.PARAM_SCREEN_NAME to screenName.take(50)
        )
        if (!screenClass.isNullOrBlank()) {
            params[TelemetryEvents.PARAM_SCREEN_CLASS] = screenClass.take(50)
        }
        Telemetry.event("screen_view", params)
    }

    fun logFilePicked(fileType: String, fileCount: Int, source: String) {
        Telemetry.event(
            TelemetryEvents.EVENT_FILE_PICKED,
            TelemetryEvents.PARAM_FILE_TYPE to fileType.normalizeFileType(),
            TelemetryEvents.PARAM_FILE_COUNT to fileCount,
            TelemetryEvents.PARAM_SOURCE to source
        )
        updatePreferredFileType(fileType)
    }

    fun logPackageParseResult(
        fileType: String,
        status: String,
        hasObb: Boolean,
        targetSdk: Int
    ) {
        Telemetry.event(
            TelemetryEvents.EVENT_PACKAGE_PARSE_RESULT,
            TelemetryEvents.PARAM_FILE_TYPE to fileType.normalizeFileType(),
            TelemetryEvents.PARAM_STATUS to status,
            TelemetryEvents.PARAM_HAS_OBB to hasObb,
            TelemetryEvents.PARAM_TARGET_SDK to targetSdk
        )
    }

    fun logInstallStarted(
        fileType: String,
        installMode: String,
        isSplit: Boolean,
        fileSizeBytes: Long,
        fileCount: Int = 1
    ) {
        val safeMode = installMode.ifBlank { "default" }
        val safeFileType = fileType.normalizeFileType().ifBlank { "apk" }
        val sizeMb = if (fileSizeBytes > 0) round((fileSizeBytes.toDouble() / (1024 * 1024)) * 10.0) / 10.0 else 0.0
        Telemetry.event(
            TelemetryEvents.EVENT_INSTALL_STARTED,
            TelemetryEvents.PARAM_FILE_TYPE to safeFileType,
            TelemetryEvents.PARAM_INSTALL_MODE to safeMode,
            TelemetryEvents.PARAM_METHOD to safeMode,
            TelemetryEvents.PARAM_IS_SPLIT to isSplit,
            TelemetryEvents.PARAM_FILE_SIZE_MB to sizeMb,
            TelemetryEvents.PARAM_FILE_COUNT to fileCount,
            TelemetryEvents.PARAM_APK_COUNT to fileCount
        )
        updateInstallerMode(safeMode)
    }

    private val recentFailureEvents = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private const val FAILURE_EVENT_COOLDOWN_MS = 15_000L

    fun logInstallResult(
        fileType: String = "apk",
        status: String,
        errorCode: String? = null,
        errorType: String? = null,
        errorReason: String? = null,
        installMode: String,
        durationMs: Long = 0L
    ) {
        val safeMode = installMode.ifBlank { "default" }
        val safeStatus = status.ifBlank { TelemetryEvents.RESULT_FAILURE }
        val safeFileType = fileType.normalizeFileType().ifBlank { "apk" }

        // Cooldown throttling for failure events to prevent telemetry floods (issue #162)
        if (safeStatus != TelemetryEvents.RESULT_SUCCESS) {
            val throttleKey = "$safeFileType:$safeMode:${errorCode.orEmpty()}:${errorType.orEmpty()}"
            val now = System.currentTimeMillis()
            val lastLogged = recentFailureEvents[throttleKey] ?: 0L
            if (now - lastLogged < FAILURE_EVENT_COOLDOWN_MS) {
                return
            }
            recentFailureEvents[throttleKey] = now
            if (recentFailureEvents.size > 50) {
                val cutoff = now - FAILURE_EVENT_COOLDOWN_MS * 2
                val iterator = recentFailureEvents.entries.iterator()
                while (iterator.hasNext()) {
                    if (iterator.next().value < cutoff) {
                        iterator.remove()
                    }
                }
            }
        }
        val params = mutableMapOf<String, Any?>(
            TelemetryEvents.PARAM_FILE_TYPE to safeFileType,
            TelemetryEvents.PARAM_STATUS to safeStatus,
            TelemetryEvents.PARAM_RESULT to safeStatus,
            TelemetryEvents.PARAM_INSTALL_MODE to safeMode,
            TelemetryEvents.PARAM_METHOD to safeMode,
            TelemetryEvents.PARAM_DURATION_MS to durationMs
        )
        if (!errorCode.isNullOrBlank()) {
            params[TelemetryEvents.PARAM_ERROR_CODE] = errorCode.take(60)
            params[TelemetryEvents.PARAM_FAILURE] = errorCode.take(60)
        }
        if (!errorType.isNullOrBlank()) {
            params[TelemetryEvents.PARAM_ERROR_TYPE] = errorType.take(40)
        }
        if (!errorReason.isNullOrBlank()) {
            params[TelemetryEvents.PARAM_ERROR_REASON] = errorReason.take(60)
        }
        Telemetry.event(TelemetryEvents.EVENT_INSTALL_RESULT, params)
    }

    // ── Giai đoạn 3: Tính năng Bổ trợ & Quản lý ───────────────────────────
    fun logAppManagementAction(actionType: String) {
        Telemetry.event(
            TelemetryEvents.EVENT_APP_MANAGEMENT_ACTION,
            TelemetryEvents.PARAM_ACTION_TYPE to actionType
        )
    }

    fun logCacheCleanStarted(cacheSizeBytes: Long) {
        val sizeMb = round((cacheSizeBytes.toDouble() / (1024 * 1024)) * 10.0) / 10.0
        Telemetry.event(
            TelemetryEvents.EVENT_CACHE_CLEAN_STARTED,
            TelemetryEvents.PARAM_CACHE_SIZE_MB to sizeMb
        )
    }

    fun logDefaultInstallerAction(action: String) {
        Telemetry.event(
            TelemetryEvents.EVENT_DEFAULT_INSTALLER_ACTION,
            TelemetryEvents.PARAM_ACTION to action
        )
    }

    fun logShizukuStatusChanged(status: String) {
        Telemetry.event(
            TelemetryEvents.EVENT_SHIZUKU_STATUS_CHANGED,
            TelemetryEvents.PARAM_STATUS to status
        )
    }

    fun logManageFilterChanged(filterName: String, isSelected: Boolean) {
        Telemetry.event(
            TelemetryEvents.EVENT_MANAGE_FILTER_CHANGED,
            TelemetryEvents.PARAM_FILTER_NAME to filterName,
            TelemetryEvents.PARAM_STATUS to if (isSelected) TelemetryEvents.STATUS_GRANTED else "unselected"
        )
    }

    fun logManageSortChanged(sortAxis: String, direction: String) {
        Telemetry.event(
            TelemetryEvents.EVENT_MANAGE_SORT_CHANGED,
            TelemetryEvents.PARAM_SORT_AXIS to sortAxis,
            TelemetryEvents.PARAM_DIRECTION to direction
        )
    }

    fun logManageGroupChanged(groupBy: String) {
        Telemetry.event(
            TelemetryEvents.EVENT_MANAGE_GROUP_CHANGED,
            TelemetryEvents.PARAM_GROUP_BY to groupBy
        )
    }

    fun logManageFiltersReset() {
        Telemetry.event(TelemetryEvents.EVENT_MANAGE_FILTERS_RESET)
    }

    // ── Giai đoạn 4: Đánh giá & Giữ chân ──────────────────────────────────
    fun logReviewPromptTriggered(triggerReason: String, totalSuccessfulInstalls: Int) {
        Telemetry.event(
            TelemetryEvents.EVENT_REVIEW_PROMPT_TRIGGERED,
            TelemetryEvents.PARAM_TRIGGER_REASON to triggerReason,
            TelemetryEvents.PARAM_TOTAL_SUCCESSFUL_INSTALLS to totalSuccessfulInstalls
        )
    }

    fun logInAppReviewRequested(status: String, errorMessage: String? = null) {
        val params = mutableMapOf<String, Any?>(
            TelemetryEvents.PARAM_STATUS to status
        )
        if (!errorMessage.isNullOrBlank()) {
            params[TelemetryEvents.PARAM_ERROR_MESSAGE] = errorMessage.take(40)
        }
        Telemetry.event(TelemetryEvents.EVENT_IN_APP_REVIEW_REQUESTED, params)
    }

    fun logInAppReviewDismissed(durationSec: Long) {
        Telemetry.event(
            TelemetryEvents.EVENT_IN_APP_REVIEW_DISMISSED,
            TelemetryEvents.PARAM_DURATION_SEC to durationSec
        )
    }

    fun logManualRateClicked(source: String) {
        Telemetry.event(
            TelemetryEvents.EVENT_MANUAL_RATE_CLICKED,
            TelemetryEvents.PARAM_SOURCE to source
        )
    }

    fun logInAppUpdateAction(action: String, mode: String? = null) {
        val params = mutableMapOf<String, Any?>(TelemetryEvents.PARAM_ACTION to action)
        if (!mode.isNullOrBlank()) params[TelemetryEvents.PARAM_STATUS] = mode
        Telemetry.event(TelemetryEvents.EVENT_IN_APP_UPDATE_ACTION, params)
    }

    // ── Giai đoạn 5: Chuyển đổi & Đơn hàng (Monetization) ─────────────────
    fun logPaywallViewed(source: String) {
        Telemetry.event(
            TelemetryEvents.EVENT_PAYWALL_VIEWED,
            TelemetryEvents.PARAM_SOURCE to source
        )
    }

    fun logPaywallPlanSelected(planType: String) {
        Telemetry.event(
            TelemetryEvents.EVENT_PAYWALL_PLAN_SELECTED,
            TelemetryEvents.PARAM_PLAN_TYPE to planType
        )
    }

    fun logCheckoutStarted(productId: String, source: String) {
        Telemetry.event(
            TelemetryEvents.EVENT_CHECKOUT_STARTED,
            TelemetryEvents.PARAM_PRODUCT_ID to productId,
            TelemetryEvents.PARAM_SOURCE to source
        )
    }

    fun logCheckoutCanceled(productId: String, source: String) {
        Telemetry.event(
            TelemetryEvents.EVENT_CHECKOUT_CANCELED,
            TelemetryEvents.PARAM_PRODUCT_ID to productId,
            TelemetryEvents.PARAM_SOURCE to source
        )
    }

    fun logProPurchaseCompleted(productId: String, source: String) {
        Telemetry.event(
            TelemetryEvents.EVENT_PRO_PURCHASE_COMPLETED,
            TelemetryEvents.PARAM_PRODUCT_ID to productId,
            TelemetryEvents.PARAM_SOURCE to source
        )
    }

    fun logPurchaseFailed(productId: String, errorCode: Int, errorMessage: String?) {
        val params = mutableMapOf<String, Any?>(
            TelemetryEvents.PARAM_PRODUCT_ID to productId,
            TelemetryEvents.PARAM_ERROR_CODE to TelemetryFormatters.formatBillingErrorCode(errorCode)
        )
        if (!errorMessage.isNullOrBlank()) {
            params[TelemetryEvents.PARAM_ERROR_MESSAGE] = errorMessage.take(50)
        }
        Telemetry.event(TelemetryEvents.EVENT_PURCHASE_FAILED, params)
    }

    fun logPurchaseRestored(success: Boolean) {
        Telemetry.event(
            TelemetryEvents.EVENT_PURCHASE_RESTORED,
            TelemetryEvents.PARAM_STATUS to if (success) TelemetryEvents.STATUS_GRANTED else "not_found"
        )
    }

    // ── Giai đoạn 6: Wear OS Transfer (Send to Watch) ────────────────────
    fun logWatchSendStarted(
        fileSizeBytes: Long,
        isWatchApp: Boolean,
        deviceName: String?,
    ) {
        val sizeMb = if (fileSizeBytes > 0) round((fileSizeBytes.toDouble() / (1024 * 1024)) * 10.0) / 10.0 else 0.0
        val params = mutableMapOf<String, Any?>(
            TelemetryEvents.PARAM_FILE_SIZE_MB to sizeMb,
            TelemetryEvents.PARAM_IS_WATCH_APP to isWatchApp,
        )
        if (!deviceName.isNullOrBlank()) {
            params[TelemetryEvents.PARAM_DEVICE_NAME] = deviceName
        }
        Telemetry.event(TelemetryEvents.EVENT_WATCH_SEND_STARTED, params)
    }

    fun logWatchSendResult(
        status: String,
        durationMs: Long,
        errorReason: String? = null,
    ) {
        val params = mutableMapOf<String, Any?>(
            TelemetryEvents.PARAM_STATUS to status,
            TelemetryEvents.PARAM_DURATION_MS to durationMs,
        )
        if (!errorReason.isNullOrBlank()) {
            params[TelemetryEvents.PARAM_ERROR_REASON] = errorReason
        }
        Telemetry.event(TelemetryEvents.EVENT_WATCH_SEND_RESULT, params)
    }

    // ── User Properties ───────────────────────────────────────────────────
    fun updateInstallerMode(mode: String) {
        Telemetry.setUserProperty(TelemetryEvents.PROPERTY_INSTALLER_MODE, mode)
    }

    fun updateIsDefaultInstaller(isDefault: Boolean) {
        Telemetry.setUserProperty(TelemetryEvents.PROPERTY_IS_DEFAULT_INSTALLER, isDefault.toString())
    }

    fun updateIsProUser(isPro: Boolean) {
        Telemetry.setUserProperty(TelemetryEvents.PROPERTY_IS_PRO_USER, isPro.toString())
    }

    fun updateTotalInstallsTier(totalInstalls: Int) {
        val tier = when {
            totalInstalls == 0 -> TelemetryEvents.TIER_0
            totalInstalls in 1..5 -> TelemetryEvents.TIER_1_5
            totalInstalls in 6..20 -> TelemetryEvents.TIER_6_20
            else -> TelemetryEvents.TIER_20_PLUS
        }
        Telemetry.setUserProperty(TelemetryEvents.PROPERTY_TOTAL_INSTALLS_TIER, tier)
    }

    fun updatePreferredFileType(fileType: String) {
        Telemetry.setUserProperty(TelemetryEvents.PROPERTY_PREFERRED_FILE_TYPE, fileType.normalizeFileType())
    }

    // ── Giai đoạn 7: VirusTotal Onboarding & Prompt ───────────────────────
    fun logVirusTotalPromptShown(isFirstTime: Boolean, source: String = "pre_install") {
        Telemetry.event(
            TelemetryEvents.EVENT_VIRUSTOTAL_PROMPT_SHOWN,
            TelemetryEvents.PARAM_IS_FIRST_TIME to isFirstTime,
            TelemetryEvents.PARAM_SOURCE to source
        )
    }

    fun logVirusTotalStoryStep(step: Int) {
        Telemetry.event(
            TelemetryEvents.EVENT_VIRUSTOTAL_STORY_STEP,
            TelemetryEvents.PARAM_STEP to step
        )
    }

    fun logVirusTotalAction(
        action: String,
        hasKey: Boolean = false,
        dontAskAgain: Boolean = false,
    ) {
        val params = mutableMapOf<String, Any?>(
            TelemetryEvents.PARAM_ACTION to action,
            "has_key" to hasKey,
        )
        if (dontAskAgain) {
            params["dont_ask_again"] = true
        }
        Telemetry.event(TelemetryEvents.EVENT_VIRUSTOTAL_ACTION, params)
    }

    // ── Giai đoạn 9: Khóa bảo mật (Security Lock) ────────────────────────
    fun updateSecurityLockEnabled(enabled: Boolean) =
        Telemetry.setUserProperty(TelemetryEvents.PROPERTY_SECURITY_LOCK_ENABLED, enabled.toString())

    fun logSecurityLockToggled(enabled: Boolean, method: String) {
        Telemetry.event(TelemetryEvents.EVENT_SECURITY_LOCK_TOGGLED, TelemetryEvents.PARAM_ENABLED to enabled, TelemetryEvents.PARAM_METHOD to method)
        if (enabled) Telemetry.feature(TelemetryEvents.FEATURE_SECURITY_LOCK)
    }

    fun logSecurityLockUnlocked(method: String, success: Boolean) =
        Telemetry.event(TelemetryEvents.EVENT_SECURITY_LOCK_UNLOCKED, TelemetryEvents.PARAM_METHOD to method, TelemetryEvents.PARAM_SUCCESS to success)

    fun updateAbTrialProperties(trialEnabled: Boolean, trialDays: Int) {
        val group = when { !trialEnabled -> "no_trial"; trialDays == 1 -> "short_1d"; trialDays == 3 -> "control_3d"; else -> "custom_${trialDays}d" }
        Telemetry.setUserProperty(TelemetryEvents.PROPERTY_AB_TRIAL_GROUP, group)
        Telemetry.setUserProperty(TelemetryEvents.PROPERTY_AB_TRIAL_DAYS, if (trialEnabled) trialDays.toString() else "0")
    }

    // ── APK Inspector ───────────────────────────────────────────────────
    fun logApkInspectorOpened(source: String, isExternalApk: Boolean) =
        Telemetry.event(
            TelemetryEvents.EVENT_APK_INSPECTOR_OPENED,
            TelemetryEvents.PARAM_SOURCE to source,
            TelemetryEvents.PARAM_IS_EXTERNAL_APK to isExternalApk,
        )

    fun logApkInspectorTabViewed(tabName: String) =
        Telemetry.event(
            TelemetryEvents.EVENT_APK_INSPECTOR_TAB_VIEWED,
            TelemetryEvents.PARAM_TAB_NAME to tabName,
        )

    fun logApkInspectorAction(action: String) =
        Telemetry.event(
            TelemetryEvents.EVENT_APK_INSPECTOR_ACTION,
            TelemetryEvents.PARAM_ACTION to action,
        )

    fun logApkInspectorComponentToggled(componentType: String, enabled: Boolean, isAdsSdk: Boolean, method: String, success: Boolean) =
        Telemetry.event(
            TelemetryEvents.EVENT_APK_INSPECTOR_COMPONENT_TOGGLED,
            TelemetryEvents.PARAM_COMPONENT_TYPE to componentType,
            TelemetryEvents.PARAM_ENABLED to enabled,
            TelemetryEvents.PARAM_IS_ADS_SDK to isAdsSdk,
            TelemetryEvents.PARAM_METHOD to method,
            TelemetryEvents.PARAM_STATUS to if (success) TelemetryEvents.RESULT_SUCCESS else TelemetryEvents.RESULT_FAILURE,
        )

    fun logApkInspectorActivityLaunched(exported: Boolean, success: Boolean) =
        Telemetry.event(
            TelemetryEvents.EVENT_APK_INSPECTOR_ACTIVITY_LAUNCHED,
            TelemetryEvents.PARAM_EXPORTED to exported,
            TelemetryEvents.PARAM_STATUS to if (success) TelemetryEvents.RESULT_SUCCESS else TelemetryEvents.RESULT_FAILURE,
        )

    private fun String.normalizeFileType(): String =
        TelemetryFormatters.normalizeFileType(this)
}
