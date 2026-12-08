package app.pwhs.core.network

import android.content.Context
import androidx.datastore.preferences.core.edit
import app.pwhs.core.billing.ProStatusStore
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Persists and retrieves the `X-Sync-Token` JWT and Account-First Email Cloud Sync session
 * (`SYNC_LINK_ID`, `SYNC_EMAIL`, `SYNC_KEY`) issued by the VirusDetec backend.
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

    suspend fun getLinkId(context: Context): String? = runCatching {
        context.dataStore.data.first()[SharedPrefsKeys.SYNC_LINK_ID]?.trim()?.takeIf { it.isNotBlank() }
    }.getOrNull()

    suspend fun getBoundEmail(context: Context): String? = runCatching {
        context.dataStore.data.first()[SharedPrefsKeys.SYNC_EMAIL]?.trim()?.takeIf { it.isNotBlank() }
    }.getOrNull()

    suspend fun getSyncKey(context: Context): String? = runCatching {
        context.dataStore.data.first()[SharedPrefsKeys.SYNC_KEY]?.trim()?.takeIf { it.isNotBlank() }
    }.getOrNull()

    fun observeBoundEmail(context: Context): Flow<String?> =
        context.dataStore.data.map { prefs ->
            prefs[SharedPrefsKeys.SYNC_EMAIL]?.trim()?.takeIf { it.isNotBlank() }
        }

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

    suspend fun saveEmailSession(
        context: Context,
        token: String,
        expiresAt: Long,
        linkId: String,
        email: String,
        syncKey: String,
        isPro: Boolean? = null,
    ) {
        if (token.isBlank()) return
        context.dataStore.edit { prefs ->
            prefs[SharedPrefsKeys.SYNC_TOKEN] = token.trim()
            prefs[SharedPrefsKeys.SYNC_TOKEN_EXPIRES_AT] = expiresAt
            if (linkId.isNotBlank()) prefs[SharedPrefsKeys.SYNC_LINK_ID] = linkId.trim()
            if (email.isNotBlank()) prefs[SharedPrefsKeys.SYNC_EMAIL] = email.trim()
            if (syncKey.isNotBlank()) prefs[SharedPrefsKeys.SYNC_KEY] = syncKey.trim()
        }
        if (isPro != null) {
            ProStatusStore.updateEmailPro(context, isPro)
        }
    }

    suspend fun clearToken(context: Context) {
        context.dataStore.edit { prefs ->
            prefs.remove(SharedPrefsKeys.SYNC_TOKEN)
            prefs.remove(SharedPrefsKeys.SYNC_TOKEN_EXPIRES_AT)
            prefs.remove(SharedPrefsKeys.SYNC_LINK_ID)
            prefs.remove(SharedPrefsKeys.SYNC_EMAIL)
            prefs.remove(SharedPrefsKeys.SYNC_KEY)
        }
        ProStatusStore.updateEmailPro(context, false)
    }
}
