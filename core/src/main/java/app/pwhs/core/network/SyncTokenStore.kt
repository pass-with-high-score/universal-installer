package app.pwhs.core.network

import android.content.Context
import androidx.datastore.preferences.core.edit
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Persists and retrieves the `X-Sync-Token` JWT issued by the VirusDetec backend
 * when a secondary device (Android TV / FOSS build) pairs with a Pro Cloud Vault.
 */
object SyncTokenStore {
    private const val REFRESH_BUFFER_MS = 7L * 24 * 60 * 60 * 1000 // Refresh within 7 days of expiry

    suspend fun getValidToken(context: Context): String? {
        return try {
            val prefs = context.dataStore.data.first()
            val token = prefs[SharedPrefsKeys.SYNC_TOKEN]?.trim().orEmpty()
            if (token.isBlank()) return null
            val expiresAt = prefs[SharedPrefsKeys.SYNC_TOKEN_EXPIRES_AT] ?: 0L
            if (expiresAt > 0L && System.currentTimeMillis() >= expiresAt) {
                return null
            }
            token
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun hasValidToken(context: Context): Boolean = getValidToken(context) != null

    suspend fun needsRefresh(context: Context): Boolean {
        return try {
            val prefs = context.dataStore.data.first()
            val token = prefs[SharedPrefsKeys.SYNC_TOKEN]?.trim().orEmpty()
            if (token.isBlank()) return true
            val expiresAt = prefs[SharedPrefsKeys.SYNC_TOKEN_EXPIRES_AT] ?: 0L
            expiresAt <= 0L || (System.currentTimeMillis() + REFRESH_BUFFER_MS) >= expiresAt
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            true
        }
    }

    suspend fun saveToken(context: Context, token: String, expiresAt: Long = 0L) {
        if (token.isBlank()) return
        context.dataStore.edit { prefs ->
            prefs[SharedPrefsKeys.SYNC_TOKEN] = token.trim()
            prefs[SharedPrefsKeys.SYNC_TOKEN_EXPIRES_AT] = expiresAt
        }
    }

    suspend fun clearToken(context: Context) {
        context.dataStore.edit { prefs ->
            prefs.remove(SharedPrefsKeys.SYNC_TOKEN)
            prefs.remove(SharedPrefsKeys.SYNC_TOKEN_EXPIRES_AT)
        }
    }
}
