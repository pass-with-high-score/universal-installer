package app.pwhs.core.network

import android.content.Context
import androidx.datastore.preferences.core.edit
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

data class ProVerifyResponse(
    val proToken: String,
    val expiresAt: Long,
    val orderId: String = "",
    val productId: String = "",
    val status: String = "",
    val maskedEmail: String = "",
    val restoreTicket: String = "",
    val type: String = "",
    val slotsAdded: Int = 0,
    val extraDeviceSlots: Int = 0,
    val maxProDevices: Int = 0,
    val shouldConsume: Boolean = false,
)

/**
 * Persists and retrieves the HMAC-signed `X-Pro-Token` JWT issued by the VirusDetec backend
 * after verifying a Google Play purchase receipt.
 */
object ProTokenStore {
    private const val REFRESH_BUFFER_MS = 7L * 24 * 60 * 60 * 1000 // Refresh within 7 days of expiry
    private const val DEFAULT_SYNC_WAIT_MS = 8_000L

    private val syncLock = Any()

    @Volatile
    private var activeSync: CompletableDeferred<Unit>? = null

    fun beginSync(): CompletableDeferred<Unit> = synchronized(syncLock) {
        CompletableDeferred<Unit>().also { activeSync = it }
    }

    fun endSync(deferred: CompletableDeferred<Unit>) {
        deferred.complete(Unit)
        synchronized(syncLock) {
            if (activeSync === deferred) {
                activeSync = null
            }
        }
    }

    suspend fun awaitActiveSync(timeoutMs: Long = DEFAULT_SYNC_WAIT_MS) {
        val pending = activeSync ?: return
        if (!pending.isCompleted) {
            withTimeoutOrNull(timeoutMs) { pending.await() }
        }
    }

    internal fun isTokenExpired(
        expiresAt: Long,
        nowMillis: Long = VirusTotalQuotaStore.currentTrueTimeMillis(),
        hasSyncedServerTime: Boolean = VirusTotalQuotaStore.hasSyncedServerTime(),
    ): Boolean = hasSyncedServerTime && expiresAt > 0L && nowMillis >= expiresAt

    suspend fun getValidToken(context: Context): String? {
        return try {
            awaitActiveSync()
            val prefs = context.dataStore.data.first()
            val token = prefs[SharedPrefsKeys.PRO_TOKEN]?.trim().orEmpty()
            if (token.isBlank()) return null
            val expiresAt = prefs[SharedPrefsKeys.PRO_TOKEN_EXPIRES_AT] ?: 0L
            if (isTokenExpired(expiresAt)) {
                return null
            }
            token
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun needsRefresh(context: Context): Boolean {
        return try {
            val prefs = context.dataStore.data.first()
            val token = prefs[SharedPrefsKeys.PRO_TOKEN]?.trim().orEmpty()
            if (token.isBlank()) return true
            val expiresAt = prefs[SharedPrefsKeys.PRO_TOKEN_EXPIRES_AT] ?: 0L
            expiresAt <= 0L || (VirusTotalQuotaStore.currentTrueTimeMillis() + REFRESH_BUFFER_MS) >= expiresAt
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            true
        }
    }

    suspend fun saveToken(context: Context, token: String, expiresAt: Long) {
        if (token.isBlank()) return
        context.dataStore.edit { prefs ->
            prefs[SharedPrefsKeys.PRO_TOKEN] = token.trim()
            prefs[SharedPrefsKeys.PRO_TOKEN_EXPIRES_AT] = expiresAt
        }
    }

    suspend fun clearToken(context: Context) {
        context.dataStore.edit { prefs ->
            prefs.remove(SharedPrefsKeys.PRO_TOKEN)
            prefs.remove(SharedPrefsKeys.PRO_TOKEN_EXPIRES_AT)
        }
    }
}
