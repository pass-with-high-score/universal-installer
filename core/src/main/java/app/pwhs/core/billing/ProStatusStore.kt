package app.pwhs.core.billing

import android.content.Context
import androidx.datastore.preferences.core.edit
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.telemetry.AnalyticsHelper

/**
 * Reconciles the two Pro entitlement sources using an Account-First model (VPN-style):
 * - When signed into a Cloud Sync email account ([SharedPrefsKeys.SYNC_TOKEN] is present),
 *   the signed-in account's entitlement ([SharedPrefsKeys.IS_EMAIL_PRO]) is authoritative:
 *   signing into a Free email drops the app to Free even if this device holds a Play purchase
 *   belonging to another email.
 * - When signed out (guest mode), falls back to the local Google Play entitlement
 *   ([SharedPrefsKeys.IS_PLAY_PRO]) so non-sync Play users keep their Pro access.
 */
object ProStatusStore {

    suspend fun updatePlayPro(
        context: Context,
        isPlayPro: Boolean,
        planType: ProProductType? = null,
    ): Boolean {
        var effectivePro = isPlayPro
        context.dataStore.edit { prefs ->
            prefs[SharedPrefsKeys.IS_PLAY_PRO] = isPlayPro
            val isSignedIn = !prefs[SharedPrefsKeys.SYNC_TOKEN].isNullOrBlank()
            val emailPro = prefs[SharedPrefsKeys.IS_EMAIL_PRO] == true
            val slotRequired = prefs[SharedPrefsKeys.PRO_SLOT_REQUIRED] == true
            effectivePro = if (isSignedIn) emailPro else (isPlayPro && !slotRequired)
            prefs[SharedPrefsKeys.IS_PRO_USER] = effectivePro
            if (effectivePro && isPlayPro && planType != null) {
                prefs[SharedPrefsKeys.PRO_PLAN_TYPE] = planType.name
            } else if (!effectivePro) {
                prefs.remove(SharedPrefsKeys.PRO_PLAN_TYPE)
            }
        }
        AnalyticsHelper.updateIsProUser(effectivePro)
        return effectivePro
    }

    suspend fun updateEmailPro(
        context: Context,
        isEmailPro: Boolean,
    ): Boolean {
        var effectivePro = isEmailPro
        context.dataStore.edit { prefs ->
            // Preserve legacy IS_PRO_USER for Play users who haven't migrated IS_PLAY_PRO yet.
            val playPro = prefs[SharedPrefsKeys.IS_PLAY_PRO]
                ?: (prefs[SharedPrefsKeys.IS_PRO_USER] == true && prefs[SharedPrefsKeys.IS_EMAIL_PRO] != true)
            prefs[SharedPrefsKeys.IS_EMAIL_PRO] = isEmailPro
            val isSignedIn = !prefs[SharedPrefsKeys.SYNC_TOKEN].isNullOrBlank()
            val slotRequired = prefs[SharedPrefsKeys.PRO_SLOT_REQUIRED] == true
            effectivePro = if (isSignedIn) isEmailPro else (playPro && !slotRequired)
            prefs[SharedPrefsKeys.IS_PRO_USER] = effectivePro
            if (!effectivePro) {
                prefs.remove(SharedPrefsKeys.PRO_PLAN_TYPE)
            }
        }
        AnalyticsHelper.updateIsProUser(effectivePro)
        return effectivePro
    }

    /**
     * Reconciles guest-mode Pro status with `/api/v1/billing/pro/status`.
     * When the backend reports `pro_slot_required = true` (Play purchase is already bound to a
     * Cloud Sync email account), guest mode drops to Free even if local Play Billing still sees
     * the purchase, and [boundEmail] is persisted so the UI can guide the user to sign back in.
     */
    suspend fun updateBackendProStatus(
        context: Context,
        isPro: Boolean,
        proSlotRequired: Boolean,
        boundEmail: String?,
    ): Boolean {
        var effectivePro = isPro
        context.dataStore.edit { prefs ->
            prefs[SharedPrefsKeys.PRO_SLOT_REQUIRED] = proSlotRequired
            if (!boundEmail.isNullOrBlank()) {
                prefs[SharedPrefsKeys.PRO_BOUND_OWNER_EMAIL] = boundEmail.trim()
            } else if (!proSlotRequired) {
                prefs.remove(SharedPrefsKeys.PRO_BOUND_OWNER_EMAIL)
            }
            val isSignedIn = !prefs[SharedPrefsKeys.SYNC_TOKEN].isNullOrBlank()
            val emailPro = prefs[SharedPrefsKeys.IS_EMAIL_PRO] == true
            val playPro = prefs[SharedPrefsKeys.IS_PLAY_PRO] == true
            effectivePro = when {
                isSignedIn -> emailPro
                proSlotRequired || !isPro -> false
                else -> playPro
            }
            prefs[SharedPrefsKeys.IS_PRO_USER] = effectivePro
            if (!effectivePro) {
                prefs.remove(SharedPrefsKeys.PRO_PLAN_TYPE)
            }
        }
        AnalyticsHelper.updateIsProUser(effectivePro)
        return effectivePro
    }
}
