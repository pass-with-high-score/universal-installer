package app.pwhs.universalinstaller.review

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import app.pwhs.core.telemetry.AnalyticsHelper
import app.pwhs.universalinstaller.telemetry.Telemetry
import app.pwhs.universalinstaller.telemetry.TelemetryEvents
import timber.log.Timber

/**
 * Shared helpers for launching either Google Play's In-App Review sheet, the Play Store listing
 * directly (`market://` with web fallback), or the support channel for issue reports.
 */
object ReviewLauncher {

    private const val PLAY_STORE_WEB_URL =
        "https://play.google.com/store/apps/details?id=app.pwhs.universalinstaller"
    private const val TELEGRAM_SUPPORT_URL = "https://t.me/blockads_android_chat"

    /**
     * Opens Universal Installer's Google Play page directly, trying the `market://` URI first and
     * falling back to the HTTPS Play Store URL if the Play Store app is unavailable.
     */
    fun openPlayStoreForReview(context: Context) {
        val packageName = context.packageName
        val marketIntent = Intent(
            Intent.ACTION_VIEW,
            "market://details?id=$packageName".toUri(),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val openedMarket = runCatching { context.startActivity(marketIntent) }.isSuccess
        if (!openedMarket) {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                PLAY_STORE_WEB_URL.toUri(),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(webIntent) }
                .onFailure { Timber.w(it, "Could not open Play Store review page") }
        }
    }

    /** Opens the Telegram support chat so unhappy users can report issues instead of leaving 1★. */
    fun openFeedbackChannel(context: Context) {
        val intent = Intent(Intent.ACTION_VIEW, TELEGRAM_SUPPORT_URL.toUri()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
            .onFailure { Timber.w(it, "Could not open support feedback channel") }
    }

    /**
     * Handles the positive "Rate 5★" action from [SoftReviewCard]:
     * - If the Play In-App Review API has NOT been used yet on this install, invokes it (and marks
     *   prompted so we stay within Play's quota).
     * - Otherwise falls back directly to `market://details?id=...` so a user who actively wants to
     *   rate is never met with a silent Play quota drop.
     */
    suspend fun handleSoftRateClick(activity: Activity, source: String) {
        AnalyticsHelper.logManualRateClicked(source)
        val alreadyUsedApi = ReviewGate.hasUsedInAppReviewApi(activity)
        ReviewGate.recordSoftPromptRated(activity)
        if (!alreadyUsedApi && AppReview.isAvailable) {
            AppReview.launch(activity)
            val installs = ReviewGate.getSuccessfulInstallCount(activity)
            ReviewGate.recordPrompted(activity)
            Telemetry.feature(TelemetryEvents.FEATURE_REVIEW_PROMPT)
            AnalyticsHelper.logReviewPromptTriggered(
                triggerReason = source,
                totalSuccessfulInstalls = installs,
            )
        } else {
            openPlayStoreForReview(activity)
        }
    }
}
