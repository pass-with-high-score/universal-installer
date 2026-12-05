package app.pwhs.universalinstaller.data.remote

import android.content.Context
import android.content.Intent
import android.os.Build
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.network.CommunityTrustService
import app.pwhs.core.network.VirusDetecService
import app.pwhs.core.network.VirusTotalQuotaStore
import app.pwhs.core.network.intel.DoctorRadarService
import app.pwhs.universalinstaller.R
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext
import timber.log.Timber
import java.util.Collections

/**
 * Provides configured `:core` Phase 1 & Phase 3 services (`CommunityTrustService`,
 * `DoctorRadarService`) and safe fire-and-forget community signal helpers for `:app`.
 */
object TrustDoctorServiceProvider {

    private const val PUBLIC_REPORT_BASE_URL = "https://virusdetect.pwhs.app/r"
    private val signalScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val reportedInstallKeys: MutableSet<String> =
        Collections.synchronizedSet( LinkedHashSet<String>() )

    private fun resolveHttpClient(): HttpClient {
        return runCatching {
            GlobalContext.getOrNull()?.getOrNull<HttpClient>()
        }.getOrNull() ?: VirusDetecService.defaultClient
    }

    fun communityTrustService(context: Context): CommunityTrustService {
        return CommunityTrustService(
            context = context.applicationContext ?: context,
            client = resolveHttpClient(),
        )
    }

    fun doctorRadarService(context: Context): DoctorRadarService {
        return DoctorRadarService(
            context = context.applicationContext ?: context,
            client = resolveHttpClient(),
        )
    }

    fun observeHasProOrTrialAccess(context: Context): Flow<Boolean> {
        return context.dataStore.data.map { prefs ->
            val now = VirusTotalQuotaStore.currentTrueTimeMillis()
            val isPurchased = prefs[SharedPrefsKeys.IS_PRO_USER] == true
            val isTrialActive = (prefs[SharedPrefsKeys.PRO_TRIAL_EXPIRATION_TIMESTAMP] ?: 0L) > now
            val syncToken = prefs[SharedPrefsKeys.SYNC_TOKEN]?.trim().orEmpty()
            val syncExpiresAt = prefs[SharedPrefsKeys.SYNC_TOKEN_EXPIRES_AT] ?: 0L
            val hasLinkedSyncVault = syncToken.isNotBlank() && (syncExpiresAt <= 0L || syncExpiresAt > now)
            isPurchased || isTrialActive || hasLinkedSyncVault
        }
    }

    fun resolveInstallerPackage(context: Context, packageName: String): String {
        if (packageName.isBlank()) return ""
        return try {
            val pm = context.packageManager ?: return ""
            val installer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(packageName)
            }
            installer?.trim().orEmpty()
        } catch (_: Throwable) {
            ""
        }
    }

    fun resolveShareReportUrl(sha256: String, shareUrl: String? = null): String {
        val explicit = shareUrl?.trim().orEmpty()
        if (explicit.startsWith("http://", ignoreCase = true) || explicit.startsWith("https://", ignoreCase = true)) {
            return explicit
        }
        val cleanHash = sha256.trim().lowercase()
        return if (cleanHash.isNotBlank()) "$PUBLIC_REPORT_BASE_URL/$cleanHash" else ""
    }

    fun shareSecurityReport(
        context: Context,
        appLabel: String,
        sha256: String,
        shareUrl: String? = null,
    ) {
        val resolvedUrl = resolveShareReportUrl(sha256, shareUrl)
        if (resolvedUrl.isBlank()) return
        val displayLabel = appLabel.ifBlank { "APK" }
        val subject = context.getString(R.string.trust_share_report_subject, displayLabel)
        val body = context.getString(R.string.trust_share_report_body, displayLabel, resolvedUrl)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        val chooser = Intent.createChooser(sendIntent, context.getString(R.string.trust_share_report_btn))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(chooser) }
            .onFailure { Timber.w(it, "Could not launch security report share chooser") }
    }

    /**
     * Safely submits an anonymous post-install outcome (`SUCCESS` or `FAILED`) when the APK's
     * `sha256` was already computed during security scanning. Swallows all network/offline errors.
     */
    fun reportInstallOutcomeAsync(
        context: Context,
        sha256: String,
        packageName: String,
        success: Boolean,
    ) {
        val cleanSha = sha256.trim().lowercase()
        val cleanPkg = packageName.trim()
        if (cleanSha.isBlank() || cleanPkg.isBlank()) return

        val outcome = if (success) {
            CommunityTrustService.OUTCOME_SUCCESS
        } else {
            CommunityTrustService.OUTCOME_FAILED
        }
        val dedupeKey = "$cleanSha|$cleanPkg|$outcome"
        synchronized(reportedInstallKeys) {
            if (!reportedInstallKeys.add(dedupeKey)) return
            if (reportedInstallKeys.size > 256) {
                val iter = reportedInstallKeys.iterator()
                if (iter.hasNext()) {
                    iter.next()
                    iter.remove()
                }
            }
        }

        val appCtx = context.applicationContext ?: context
        signalScope.launch {
            try {
                val disabled = runCatching {
                    val prefs = appCtx.dataStore.data.first()
                    SharedPrefsKeys.isSecurityScanningDisabled(prefs)
                }.getOrDefault(false)
                if (disabled) return@launch

                communityTrustService(appCtx).submitSignal(
                    sha256 = cleanSha,
                    packageName = cleanPkg,
                    installOutcome = outcome,
                    voteType = CommunityTrustService.VOTE_NONE,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Timber.d(t, "Post-install community signal skipped (offline or unavailable)")
            }
        }
    }
}
