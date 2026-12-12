package app.pwhs.core.network.sync

import android.content.Context
import app.pwhs.core.billing.ProStatusStore
import app.pwhs.core.network.SyncTokenStore
import app.pwhs.core.network.VirusDetecApiException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight background refresher invoked on app startup/resume (Mobile & TV) when signed into
 * Cloud Sync. Reconciles two remote deactivation cases even if the user never opens Cloud Sync UI:
 * 1. Pro slot toggled OFF on another device (`is_pro = false`) -> downgrades local `IS_EMAIL_PRO`.
 * 2. Device revoked from another device (`401 / SYNC_AUTH_REQUIRED`) -> clears local sync session.
 *
 * Network/5xx errors are ignored so offline usage is never disrupted.
 */
object CloudSyncSessionRefresher {
    private const val MIN_REFRESH_INTERVAL_MS = 5L * 60 * 1000 // 5 minutes
    private val lastRefreshAtMs = AtomicLong(0L)

    suspend fun refreshIfSignedIn(
        context: Context,
        force: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        if (!SyncTokenStore.hasValidToken(appContext)) return@withContext

        val now = System.currentTimeMillis()
        val prev = lastRefreshAtMs.get()
        if (!force && prev > 0L && (now - prev) < MIN_REFRESH_INTERVAL_MS) {
            return@withContext
        }
        if (!force && !lastRefreshAtMs.compareAndSet(prev, now)) {
            return@withContext
        }
        if (force) {
            lastRefreshAtMs.set(now)
        }

        try {
            val result = CloudSyncService(appContext).getVaultMeta()
            result.onSuccess { meta ->
                SyncTokenStore.updateProBoundOwnerEmail(
                    appContext,
                    if (meta.proBoundToOtherAccount) meta.proOwnerMaskedEmail else null,
                )
                ProStatusStore.updateEmailPro(appContext, meta.isPro)
            }.onFailure { err ->
                val apiErr = err as? VirusDetecApiException
                if (apiErr != null && (apiErr.httpCode == 401 || apiErr.errorCode == "SYNC_AUTH_REQUIRED")) {
                    SyncTokenStore.clearToken(appContext)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Ignore transient network errors; keep cached entitlement until reachable.
        }
    }
}
