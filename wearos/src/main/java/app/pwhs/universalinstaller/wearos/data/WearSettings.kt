package app.pwhs.universalinstaller.wearos.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking

data class WearInstallFlags(
    val replace: Boolean = true,
    val downgrade: Boolean = false,
    val grantPermissions: Boolean = false,
    val allowTest: Boolean = false,
    val allUsers: Boolean = false,
    val setInstallSource: Boolean = false,
    val installerPackageName: String = SharedPrefsKeys.DEFAULT_INSTALLER_PACKAGE,
)

/** Watch-side preferences, kept in the DataStore :core already owns. */
class WearSettings(private val context: Context) {

    /** Off by default, which is the behaviour the watch shipped with. */
    val keepAfterInstall: Flow<Boolean> =
        context.dataStore.data.map { it[KEEP_AFTER_INSTALL] ?: false }

    val securityScanEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[SECURITY_SCAN_ENABLED] ?: true }

    val accentId: Flow<String> = context.dataStore.data.map { it[ACCENT] ?: "" }

    /** Empty means "follow the watch", which is what an unset preference should do. */
    val languageTag: Flow<String> = context.dataStore.data.map { it[LANGUAGE] ?: "" }

    val useShizuku: Flow<Boolean> = context.dataStore.data.map { it[USE_SHIZUKU] ?: false }

    val useRoot: Flow<Boolean> = context.dataStore.data.map { it[USE_ROOT] ?: false }

    val installFlags: Flow<WearInstallFlags> = context.dataStore.data.map { prefs ->
        WearInstallFlags(
            replace = prefs[SharedPrefsKeys.TV_SHIZUKU_REPLACE] ?: true,
            downgrade = prefs[SharedPrefsKeys.TV_SHIZUKU_DOWNGRADE] ?: false,
            grantPermissions = prefs[SharedPrefsKeys.TV_SHIZUKU_GRANT] ?: false,
            allowTest = prefs[SharedPrefsKeys.TV_SHIZUKU_TEST] ?: false,
            allUsers = prefs[SharedPrefsKeys.TV_SHIZUKU_ALL_USERS] ?: false,
            setInstallSource = prefs[SharedPrefsKeys.TV_SHIZUKU_SET_INSTALL_SOURCE] ?: false,
            installerPackageName = prefs[SharedPrefsKeys.TV_SHIZUKU_INSTALLER_PACKAGE]
                ?.takeIf { it.isNotBlank() } ?: SharedPrefsKeys.DEFAULT_INSTALLER_PACKAGE,
        )
    }

    suspend fun setKeepAfterInstall(keep: Boolean) {
        context.dataStore.edit { it[KEEP_AFTER_INSTALL] = keep }
    }

    suspend fun setSecurityScanEnabled(enabled: Boolean) {
        context.dataStore.edit { it[SECURITY_SCAN_ENABLED] = enabled }
    }

    suspend fun setUseShizuku(enabled: Boolean) {
        context.dataStore.edit { it[USE_SHIZUKU] = enabled }
    }

    suspend fun setUseRoot(enabled: Boolean) {
        context.dataStore.edit { it[USE_ROOT] = enabled }
    }

    suspend fun updateInstallFlags(transform: (WearInstallFlags) -> WearInstallFlags) {
        context.dataStore.edit { prefs ->
            val current = WearInstallFlags(
                replace = prefs[SharedPrefsKeys.TV_SHIZUKU_REPLACE] ?: true,
                downgrade = prefs[SharedPrefsKeys.TV_SHIZUKU_DOWNGRADE] ?: false,
                grantPermissions = prefs[SharedPrefsKeys.TV_SHIZUKU_GRANT] ?: false,
                allowTest = prefs[SharedPrefsKeys.TV_SHIZUKU_TEST] ?: false,
                allUsers = prefs[SharedPrefsKeys.TV_SHIZUKU_ALL_USERS] ?: false,
                setInstallSource = prefs[SharedPrefsKeys.TV_SHIZUKU_SET_INSTALL_SOURCE] ?: false,
                installerPackageName = prefs[SharedPrefsKeys.TV_SHIZUKU_INSTALLER_PACKAGE]
                    ?.takeIf { it.isNotBlank() } ?: SharedPrefsKeys.DEFAULT_INSTALLER_PACKAGE,
            )
            val next = transform(current)
            // Keep both Shizuku and Root keys in sync so both backends honor the watch toggles.
            prefs[SharedPrefsKeys.TV_SHIZUKU_REPLACE] = next.replace
            prefs[SharedPrefsKeys.TV_ROOT_REPLACE] = next.replace
            prefs[SharedPrefsKeys.TV_SHIZUKU_DOWNGRADE] = next.downgrade
            prefs[SharedPrefsKeys.TV_ROOT_DOWNGRADE] = next.downgrade
            prefs[SharedPrefsKeys.TV_SHIZUKU_GRANT] = next.grantPermissions
            prefs[SharedPrefsKeys.TV_ROOT_GRANT] = next.grantPermissions
            prefs[SharedPrefsKeys.TV_SHIZUKU_TEST] = next.allowTest
            prefs[SharedPrefsKeys.TV_ROOT_TEST] = next.allowTest
            prefs[SharedPrefsKeys.TV_SHIZUKU_ALL_USERS] = next.allUsers
            prefs[SharedPrefsKeys.TV_ROOT_ALL_USERS] = next.allUsers
            prefs[SharedPrefsKeys.TV_SHIZUKU_SET_INSTALL_SOURCE] = next.setInstallSource
            prefs[SharedPrefsKeys.TV_ROOT_SET_INSTALL_SOURCE] = next.setInstallSource
            val cleanPkg = next.installerPackageName.trim().ifBlank { SharedPrefsKeys.DEFAULT_INSTALLER_PACKAGE }
            prefs[SharedPrefsKeys.TV_SHIZUKU_INSTALLER_PACKAGE] = cleanPkg
            prefs[SharedPrefsKeys.TV_ROOT_INSTALLER_PACKAGE] = cleanPkg
        }
    }

    suspend fun setAccent(id: String) {
        context.dataStore.edit { it[ACCENT] = id }
    }

    suspend fun setLanguage(tag: String) {
        context.dataStore.edit { it[LANGUAGE] = tag }
    }

    companion object {
        private val KEEP_AFTER_INSTALL = booleanPreferencesKey("wear_keep_apk_after_install")
        private val SECURITY_SCAN_ENABLED = booleanPreferencesKey("wear_security_scan_enabled")
        private val ACCENT = stringPreferencesKey("wear_accent")
        private val LANGUAGE = stringPreferencesKey("wear_language")
        private val USE_SHIZUKU = booleanPreferencesKey("wear_shizuku_enabled")
        private val USE_ROOT = booleanPreferencesKey("wear_root_enabled")

        /**
         * attachBaseContext runs before anything can suspend, and the locale has to be in place
         * before the first resource is resolved. One small read off a local file.
         */
        fun readLanguageBlocking(context: Context): String =
            runCatching { runBlocking { context.dataStore.data.first()[LANGUAGE] ?: "" } }
                .getOrDefault("")
    }
}
