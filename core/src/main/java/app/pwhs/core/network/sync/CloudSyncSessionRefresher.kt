package app.pwhs.core.network.sync

import android.content.Context
import app.pwhs.core.billing.ProStatusStore
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.network.DeviceIdProvider
import app.pwhs.core.network.ProTokenStore
import app.pwhs.core.network.SyncTokenStore
import app.pwhs.core.network.VirusDetecApiException
import app.pwhs.core.network.VirusDetecService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight background refresher invoked on app startup/resume (Mobile & TV).
 * Reconciles three remote deactivation cases even if the user never opens Cloud Sync UI:
 * 1. Pro slot toggled OFF on another device (`is_pro = false`) -> downgrades local `IS_EMAIL_PRO`.
 * 2. Device revoked from another device (`401 / SYNC_AUTH_REQUIRED`) -> clears local sync session
 *    and immediately checks `/api/v1/billing/pro/status` so a bound Play purchase drops to Free.
 * 3. Guest mode with a local Play purchase / `X-Pro-Token` -> checks `/api/v1/billing/pro/status`
 *    and drops to Free if `pro_slot_required = true` (bound to a Cloud Sync email).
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
        val hasSyncToken = SyncTokenStore.hasValidToken(appContext)
        val hasProToken = !ProTokenStore.getValidToken(appContext).isNullOrBlank()
        val isPlayPro = appContext.dataStore.data.first()[SharedPrefsKeys.IS_PLAY_PRO] == true
        if (!hasSyncToken && !hasProToken && !isPlayPro) return@withContext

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

        if (!hasSyncToken) {
            refreshGuestProStatus(appContext)
            return@withContext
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
                    refreshGuestProStatus(appContext)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Ignore transient network errors; keep cached entitlement until reachable.
        }
    }

    /**
     * Checks `GET /api/v1/billing/pro/status` in guest mode (signed out) to see if the local
     * Play purchase / `X-Pro-Token` is bound to a Cloud Sync email (`pro_slot_required = true`).
     */
    suspend fun refreshGuestProStatus(context: Context) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        try {
            val service = VirusDetecService(
                deviceIdProvider = { DeviceIdProvider.getDeviceId(appContext) },
                proTokenProvider = { ProTokenStore.getValidToken(appContext) },
            )
            service.getProStatus().onSuccess { status ->
                ProStatusStore.updateBackendProStatus(
                    context = appContext,
                    isPro = status.isPro,
                    proSlotRequired = status.proSlotRequired,
                    boundEmail = status.boundEmail.ifBlank { null },
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Ignore transient network errors; keep cached entitlement until reachable.
        }
    }
}
