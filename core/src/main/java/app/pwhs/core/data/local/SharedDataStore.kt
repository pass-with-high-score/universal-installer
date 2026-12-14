package app.pwhs.core.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

object SharedPrefsKeys {
    val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")

    /** TV: when true (default) and root is available, install silently via the root shell. */
    val ROOT_SILENT_INSTALL = booleanPreferencesKey("tv_root_silent_install")
    val DELETE_APK_AFTER_INSTALL = booleanPreferencesKey("delete_apk_after_install")
    val TV_SHIZUKU_REPLACE = booleanPreferencesKey("tv_shizuku_replace")
    val TV_ROOT_REPLACE = booleanPreferencesKey("tv_root_replace")
    val TV_SHIZUKU_DOWNGRADE = booleanPreferencesKey("tv_shizuku_downgrade")
    val TV_ROOT_DOWNGRADE = booleanPreferencesKey("tv_root_downgrade")
    val TV_SHIZUKU_GRANT = booleanPreferencesKey("tv_shizuku_grant")
    val TV_ROOT_GRANT = booleanPreferencesKey("tv_root_grant")
    val TV_SHIZUKU_TEST = booleanPreferencesKey("tv_shizuku_test")
    val TV_ROOT_TEST = booleanPreferencesKey("tv_root_test")
    val TV_SHIZUKU_ALL_USERS = booleanPreferencesKey("tv_shizuku_all_users")
    val TV_ROOT_ALL_USERS = booleanPreferencesKey("tv_root_all_users")
    val TV_SHIZUKU_SET_INSTALL_SOURCE = booleanPreferencesKey("tv_shizuku_set_install_source")
    val TV_SHIZUKU_INSTALLER_PACKAGE = stringPreferencesKey("tv_shizuku_installer_package")
    val TV_ROOT_SET_INSTALL_SOURCE = booleanPreferencesKey("tv_root_set_install_source")
    val TV_ROOT_INSTALLER_PACKAGE = stringPreferencesKey("tv_root_installer_package")

    const val DEFAULT_INSTALLER_PACKAGE = "com.android.vending"

    /** Common installer source presets for Shizuku / Root `-i` spoofing on TV & Wear OS. */
    val INSTALL_SOURCE_PRESETS: List<Pair<String, String>> = listOf(
        "Google Play Store" to "com.android.vending",
        "Android Shell" to "com.android.shell",
        "Package Installer" to "com.google.android.packageinstaller",
        "F-Droid" to "org.fdroid.fdroid",
        "Aurora Store" to "com.aurora.store",
    )

    /**
     * "Normal" or "Strict". Declared here because onboarding lives in :core but the setting is
     * read by the phone app's install flow; both sides must agree on the key name.
     */
    val SECURITY_LEVEL = stringPreferencesKey("security_level")

    /** Legacy companion to [SECURITY_LEVEL], kept in step so older read sites still agree. */
    val STRICT_VIRUSTOTAL_CHECK = booleanPreferencesKey("strict_virustotal_check")

    /**
     * The VirusTotal API key. Onboarding writes it and the phone app's Settings screen reads and
     * writes the same preference, so the key name must match `SettingViewModel.PreferencesKeys`.
     */
    val VIRUSTOTAL_API_KEY = stringPreferencesKey("virustotal_api_key")

    /** Whether the user has seen the VirusTotal onboarding / story intro sheet before installing. */
    val VIRUSTOTAL_ONBOARDING_SEEN = booleanPreferencesKey("virustotal_onboarding_seen")

    /** Whether the user chose not to be prompted again for VirusTotal before installs. */
    val VIRUSTOTAL_DONT_ASK_AGAIN = booleanPreferencesKey("virustotal_dont_ask_again")

    /**
     * When true the whole VirusTotal integration is disabled: no scans are started and every
     * VirusTotal UI surface is hidden. Lives here (like the other VirusTotal keys) because both
     * the install flow and the Settings screen read it from the same preference store.
     */
    val DISABLE_VIRUSTOTAL = booleanPreferencesKey("disable_virustotal")

    /** Local day string (YYYY-MM-DD) for tracking daily fallback/trial VirusTotal scans. */
    val VT_TRIAL_USAGE_DAY = stringPreferencesKey("vt_trial_usage_day")

    /** Comma-separated SHA-256 hashes scanned today using Remote Config fallback keys. */
    val VT_TRIAL_SCANNED_HASHES = stringPreferencesKey("vt_trial_scanned_hashes")

    /** Local day string (YYYY-MM-DD) for tracking daily free AppShield built-in scans. */
    val APPSHIELD_USAGE_DAY = stringPreferencesKey("appshield_usage_day")

    /** Comma-separated SHA-256 hashes scanned today using the built-in AppShield engine. */
    val APPSHIELD_SCANNED_HASHES = stringPreferencesKey("appshield_scanned_hashes")

    /** Anonymous client device ID hash for rate limiting. */
    val ANONYMOUS_DEVICE_ID = stringPreferencesKey("anonymous_device_id")

    /** Monotonic timestamp tracking for anti-date-manipulation quota check. */
    val QUOTA_LAST_MAX_RECORDED_TIMESTAMP = longPreferencesKey("quota_last_max_recorded_timestamp")

    /** Whether the user has unlocked Universal Installer Pro (Play Billing OR Email Cloud Sync). */
    val IS_PRO_USER = booleanPreferencesKey("is_pro_user")
    /** Whether Google Play Billing currently reports an active Pro purchase on this device. */
    val IS_PLAY_PRO = booleanPreferencesKey("is_play_pro")
    /** Whether the signed-in Cloud Sync email account grants an active Pro slot on this device. */
    val IS_EMAIL_PRO = booleanPreferencesKey("is_email_pro")
    val PRO_PLAN_TYPE = stringPreferencesKey("pro_plan_type")
    /** Signed Pro JWT issued by VirusDetec backend after verifying Google Play purchase. */
    val PRO_TOKEN = stringPreferencesKey("pro_token")
    /** Expiration timestamp (epoch ms) of [PRO_TOKEN]. */
    val PRO_TOKEN_EXPIRES_AT = longPreferencesKey("pro_token_expires_at")

    /** Signed Sync JWT issued after Email OTP sign-in or secondary device pairing. */
    val SYNC_TOKEN = stringPreferencesKey("sync_token")
    /** Expiration timestamp (epoch ms) of [SYNC_TOKEN]. */
    val SYNC_TOKEN_EXPIRES_AT = longPreferencesKey("sync_token_expires_at")
    /** Server link_id for this device (used to mark "This device" and revoke on Sign Out). */
    val SYNC_LINK_ID = stringPreferencesKey("sync_link_id")
    /** Email address bound to the current Cloud Sync session. */
    val SYNC_EMAIL = stringPreferencesKey("sync_email")
    /** Last email address that was signed into Cloud Sync on this device (detects account switches). */
    val LAST_SYNC_EMAIL = stringPreferencesKey("last_sync_email")
    /** Masked email owning this device's Play Pro purchase when signed into a different Free account or signed out with slot required. */
    val PRO_BOUND_OWNER_EMAIL = stringPreferencesKey("pro_bound_owner_email")
    /** Whether the backend requires an active Cloud Sync Pro slot for this device's Play purchase (blocks guest Play Pro fallback). */
    val PRO_SLOT_REQUIRED = booleanPreferencesKey("pro_slot_required")
    /** Next epoch ms timestamp when the "Link email to protect Pro" reminder may be shown. */
    val PRO_LINK_EMAIL_NEXT_PROMPT_AT = longPreferencesKey("pro_link_email_next_prompt_at")
    /** Number of times the user dismissed the "Link email" reminder (powers 2d -> 4d -> 8d... backoff). */
    val PRO_LINK_EMAIL_DISMISS_COUNT = intPreferencesKey("pro_link_email_dismiss_count")
    /** Newline-delimited lowercase MD5 hashes of APKs already submitted to APKMirror (prevents duplicate spam). */
    val APKMIRROR_SUBMITTED_MD5_HISTORY = stringPreferencesKey("apkmirror_submitted_md5_history")
    /** JSON array of structured APKMirror submission records for tracking moderation/publish status & Cloud Sync. */
    val APKMIRROR_SUBMITTED_RECORDS = stringPreferencesKey("apkmirror_submitted_records")
    /** Server-issued 32-byte hex key used for 1-tap AES-256-GCM encryption/decryption. */
    val SYNC_KEY = stringPreferencesKey("sync_key")
    /** Epoch ms timestamp of the last privacy-preserving Play Store certificate contribution batch. */
    val LAST_CERT_CONTRIBUTE_AT = longPreferencesKey("last_cert_contribute_at")

    /** Whether the 3-day new user Pro trial has already been claimed on this device. */
    val NEW_USER_TRIAL_CLAIMED = booleanPreferencesKey("new_user_trial_claimed")

    /** Timestamp in ms when temporary Pro trial expires. 0 or absent if no trial active. */
    val PRO_TRIAL_EXPIRATION_TIMESTAMP = longPreferencesKey("pro_trial_expiration_timestamp")
    val PRO_TRIAL_WELCOME_SHOWN = booleanPreferencesKey("pro_trial_welcome_shown")

    /** Set of milestone IDs that have already granted their Pro trial hours. */
    val PRO_TRIAL_CLAIMED_MILESTONES = stringSetPreferencesKey("pro_trial_claimed_milestones")

    /** Whether the one-time soft reminder banner after free Pro trial expiration was dismissed. */
    val PRO_TRIAL_EXPIRED_BANNER_DISMISSED = booleanPreferencesKey("pro_trial_expired_banner_dismissed")

    /** Whether the one-tap Default APK Installer prompt card was dismissed. */
    val DEFAULT_INSTALLER_PROMPT_DISMISSED = booleanPreferencesKey("default_installer_prompt_dismissed")

    /** Set of milestone reward tier IDs (e.g. TIER_2, TIER_5) whose celebration sheet was dismissed. */
    val MILESTONE_CELEBRATION_DISMISSED_TIERS = stringSetPreferencesKey("milestone_celebration_dismissed_tiers")

    /** Set of BottomBarItem names hidden by the user in Settings (e.g. "Stats", "Manage", "Updates"). */
    val HIDDEN_BOTTOM_TABS = stringSetPreferencesKey("hidden_bottom_tabs")

    /**
     * Whether the Play build may report anonymous install statistics and crashes. Absent means
     * on — the onboarding page presents it opted in, and the open-source build ignores the key
     * entirely because it has nothing to report with.
     *
     * Lives here, like [SECURITY_LEVEL], because onboarding is in :core while the reporting it
     * governs is in :app; both sides have to agree on the key name.
     */
    val ANALYTICS_ENABLED = booleanPreferencesKey("analytics_enabled")

    /** Optional GitHub Personal Access Token to avoid rate limiting (60 req/hr -> 5000 req/hr). */
    val GITHUB_PAT_TOKEN = stringPreferencesKey("github_pat_token")

    /** Optional GitLab Personal Access Token. */
    val GITLAB_PAT_TOKEN = stringPreferencesKey("gitlab_pat_token")

    /** Optional Codeberg / Gitea Access Token. */
    val CODEBERG_PAT_TOKEN = stringPreferencesKey("codeberg_pat_token")

    /** Auto-update check interval in hours (6, 12, 24, or 0 for disabled). Default: 12 */
    val UPDATE_CHECK_INTERVAL_HOURS = stringPreferencesKey("update_check_interval_hours")

    /** Only check for updates when connected to Wi-Fi. Default: false */
    val UPDATE_CHECK_WIFI_ONLY = booleanPreferencesKey("update_check_wifi_only")

    /** Theme configuration keys */
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val THEME_PRESET = stringPreferencesKey("theme_preset")
    val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
    val AMOLED_MODE = booleanPreferencesKey("amoled_mode")

    /** Count of newly unlocked milestones not yet viewed in the Stats tab. */
    val UNSEEN_MILESTONE_COUNT = intPreferencesKey("stats_unseen_milestone_count")

    // --- Security & Malware Scanner Preferences ---

    /** Selected primary security scanner ("virusdetec", "virustotal", etc.). Default: "virusdetec" */
    val SECURITY_PRIMARY_SCANNER = stringPreferencesKey("security_primary_scanner")

    /** Selected backup security scanner ("virustotal", etc.). Default: "virustotal" */
    val SECURITY_BACKUP_SCANNER = stringPreferencesKey("security_backup_scanner")

    /** Whether to automatically fallback to backup scanner when primary fails (rate limit, offline, error). Default: true */
    val SECURITY_AUTO_FALLBACK = booleanPreferencesKey("security_auto_fallback")

    /** Whether to run offline static checks concurrently with cloud scanner. Default: false */
    val SECURITY_RUN_OFFLINE_CHECKS = booleanPreferencesKey("security_run_offline_checks")

    // --- APKMirror Contributor Preferences ---
    val APKMIRROR_FULLNAME = stringPreferencesKey("apkmirror_fullname")
    val APKMIRROR_EMAIL = stringPreferencesKey("apkmirror_email")

    // --- Backward Compatibility Helpers ---

    /**
     * Backward-compatible helper to check whether security scanning is globally disabled.
     */
    fun isSecurityScanningDisabled(preferences: Preferences): Boolean =
        preferences[DISABLE_VIRUSTOTAL] ?: false

    /**
     * Resolves the primary scanner ID from preferences, defaulting to "virusdetec".
     */
    fun getPrimaryScannerId(preferences: Preferences): String =
        preferences[SECURITY_PRIMARY_SCANNER] ?: "virusdetec"

    /**
     * Resolves the backup scanner ID from preferences, defaulting to "virustotal".
     */
    fun getBackupScannerId(preferences: Preferences): String =
        preferences[SECURITY_BACKUP_SCANNER] ?: "virustotal"

    /**
     * Resolves whether automatic fallback is enabled, defaulting to true.
     */
    fun isAutoFallbackEnabled(preferences: Preferences): Boolean =
        preferences[SECURITY_AUTO_FALLBACK] ?: true
}
