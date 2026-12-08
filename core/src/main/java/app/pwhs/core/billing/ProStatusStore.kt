package app.pwhs.core.billing

import android.content.Context
import androidx.datastore.preferences.core.edit
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.telemetry.AnalyticsHelper

/**
 * Reconciles the two independent Pro entitlement sources:
 * - [SharedPrefsKeys.IS_PLAY_PRO]: active Google Play Billing purchase on this device.
 * - [SharedPrefsKeys.IS_EMAIL_PRO]: active Pro device slot granted via Cloud Sync Email sign-in.
 *
 * Keeps [SharedPrefsKeys.IS_PRO_USER] in sync as `isPlayPro || isEmailPro` so Play Billing
 * queries on secondary/non-Play devices never wipe Email-restored Pro, and signing out of
 * Cloud Sync never wipes a local Play purchase.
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
            val emailPro = prefs[SharedPrefsKeys.IS_EMAIL_PRO] == true
            effectivePro = isPlayPro || emailPro
            prefs[SharedPrefsKeys.IS_PRO_USER] = effectivePro
            if (isPlayPro && planType != null) {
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
            effectivePro = playPro || isEmailPro
            prefs[SharedPrefsKeys.IS_PRO_USER] = effectivePro
            if (!effectivePro) {
                prefs.remove(SharedPrefsKeys.PRO_PLAN_TYPE)
            }
        }
        AnalyticsHelper.updateIsProUser(effectivePro)
        return effectivePro
    }
}
