package app.pwhs.universalinstaller.domain.manager

import androidx.datastore.preferences.core.Preferences
import app.pwhs.universalinstaller.domain.model.ExternalOpenMode
import app.pwhs.universalinstaller.presentation.setting.PreferencesKeys

/**
 * Per-app or default install UI mode for auto-approved caller apps (#280).
 */
enum class AutoApproveDisplayMode(val value: String) {
    FollowDefault("default"),
    Notification("notification"),
    Dialog("dialog");

    companion object {
        fun from(value: String?): AutoApproveDisplayMode =
            entries.find { it.value == value } ?: FollowDefault
    }
}

/**
 * Manages the whitelist of caller applications permitted to trigger automatic,
 * unprompted installations (when using a privileged backend like Shizuku or Root).
 */
object AutoApproveApps {

    data class PresetApp(
        val name: String,
        val packageName: String,
    )

    val PRESET_APPS = listOf(
        PresetApp(name = "F-Droid", packageName = "org.fdroid.fdroid"),
        PresetApp(name = "Obtainium", packageName = "dev.imranr.obtainium"),
        PresetApp(name = "Aurora Store", packageName = "com.aurora.store"),
        PresetApp(name = "MiXplorer", packageName = "com.mixplorer"),
        PresetApp(name = "Solid Explorer", packageName = "pl.solidexplorer2"),
        PresetApp(name = "Total Commander", packageName = "com.ghisler.android.TotalCommander"),
        PresetApp(name = "Files by Google", packageName = "com.google.android.apps.nbu.files"),
    )

    fun isEnabled(prefs: Preferences?): Boolean =
        prefs?.get(PreferencesKeys.AUTO_APPROVE_CALLER_APPS) ?: false

    fun read(prefs: Preferences?): Set<String> =
        prefs?.get(PreferencesKeys.AUTO_APPROVE_PACKAGES).orEmpty()

    /**
     * Checks if [callerPackage] is permitted to auto-install under the current preferences.
     * Returns true only if the auto-approve feature is enabled and [callerPackage] is non-blank
     * and in the approved set.
     */
    fun isAutoApproved(prefs: Preferences?, callerPackage: String?): Boolean {
        if (!isEnabled(prefs)) return false
        if (callerPackage.isNullOrBlank()) return false
        return callerPackage.trim() in read(prefs)
    }

    fun add(current: Set<String>, packageName: String): Set<String> =
        if (packageName.isBlank()) current else current + packageName.trim()

    fun remove(current: Set<String>, packageName: String): Set<String> =
        current - packageName.trim()

    fun readDefaultDisplayMode(prefs: Preferences?): AutoApproveDisplayMode =
        AutoApproveDisplayMode.from(prefs?.get(PreferencesKeys.AUTO_APPROVE_DEFAULT_DISPLAY_MODE))

    fun parseDisplayModes(raw: Set<String>): Map<String, AutoApproveDisplayMode> {
        val result = linkedMapOf<String, AutoApproveDisplayMode>()
        for (entry in raw) {
            val sep = entry.indexOf('=')
            if (sep <= 0 || sep >= entry.lastIndex) continue
            val pkg = entry.substring(0, sep).trim()
            val modeValue = entry.substring(sep + 1).trim()
            if (pkg.isEmpty()) continue
            val mode = AutoApproveDisplayMode.from(modeValue)
            if (mode != AutoApproveDisplayMode.FollowDefault) {
                result[pkg] = mode
            }
        }
        return result
    }

    fun serializeDisplayModes(modes: Map<String, AutoApproveDisplayMode>): Set<String> =
        modes.entries
            .filter { it.key.isNotBlank() && it.value != AutoApproveDisplayMode.FollowDefault }
            .map { "${it.key.trim()}=${it.value.value}" }
            .toSet()

    fun readDisplayModes(prefs: Preferences?): Map<String, AutoApproveDisplayMode> =
        parseDisplayModes(prefs?.get(PreferencesKeys.AUTO_APPROVE_DISPLAY_MODES).orEmpty())

    fun setDisplayMode(
        current: Map<String, AutoApproveDisplayMode>,
        packageName: String,
        mode: AutoApproveDisplayMode,
    ): Map<String, AutoApproveDisplayMode> {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return current
        return if (mode == AutoApproveDisplayMode.FollowDefault) {
            current - pkg
        } else {
            current + (pkg to mode)
        }
    }

    fun removeDisplayMode(
        current: Map<String, AutoApproveDisplayMode>,
        packageName: String,
    ): Map<String, AutoApproveDisplayMode> = current - packageName.trim()

    fun resolveEffectiveOpenMode(
        isAutoApproved: Boolean,
        perAppMode: AutoApproveDisplayMode?,
        defaultDisplayMode: AutoApproveDisplayMode,
        globalMode: ExternalOpenMode,
    ): ExternalOpenMode {
        if (!isAutoApproved) return globalMode
        val effective = perAppMode?.takeIf { it != AutoApproveDisplayMode.FollowDefault }
            ?: defaultDisplayMode
        return when (effective) {
            AutoApproveDisplayMode.Notification -> ExternalOpenMode.AutoNotification
            AutoApproveDisplayMode.Dialog -> ExternalOpenMode.Dialog
            AutoApproveDisplayMode.FollowDefault -> globalMode
        }
    }

    fun resolveEffectiveOpenMode(
        prefs: Preferences?,
        callerPackage: String?,
        globalMode: ExternalOpenMode,
    ): ExternalOpenMode {
        val approved = isAutoApproved(prefs, callerPackage)
        if (!approved || callerPackage.isNullOrBlank()) return globalMode
        val perAppMode = readDisplayModes(prefs)[callerPackage.trim()]
        val defaultMode = readDefaultDisplayMode(prefs)
        return resolveEffectiveOpenMode(
            isAutoApproved = true,
            perAppMode = perAppMode,
            defaultDisplayMode = defaultMode,
            globalMode = globalMode,
        )
    }
}
