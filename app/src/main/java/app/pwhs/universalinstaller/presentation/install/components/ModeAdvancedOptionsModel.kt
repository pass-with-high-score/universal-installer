package app.pwhs.universalinstaller.presentation.install.components

import androidx.datastore.preferences.core.Preferences
import app.pwhs.universalinstaller.presentation.install.dialog.InstallerOverrides
import app.pwhs.universalinstaller.presentation.setting.DEFAULT_INSTALLER_PACKAGE_NAME
import app.pwhs.universalinstaller.presentation.setting.InstallMode
import app.pwhs.universalinstaller.presentation.setting.PreferencesKeys

internal data class ModeAdvancedCapabilities(
    val mode: InstallMode,
    val supportsInstallTarget: Boolean = false,
    val supportsSpoofSource: Boolean = false,
    val supportsAbiOverride: Boolean = false,
    val supportsReplaceExisting: Boolean = false,
    val supportsAllowTest: Boolean = false,
    val supportsRequestDowngrade: Boolean = false,
    val supportsGrantAllPermissions: Boolean = false,
    val supportsBypassLowTargetSdk: Boolean = false,
    val supportsAllowRestrictedPermissions: Boolean = false,
    val supportsDontKillApp: Boolean = false,
    val supportsDisableVerification: Boolean = false,
    val supportsEnableRollback: Boolean = false,
    val supportsRequestUpdateOwnership: Boolean = false,
    val supportsDex2oat: Boolean = false,
    val supportsCustomCommandPreview: Boolean = false,
) {
    val supportsAnyShellFlags: Boolean
        get() = supportsReplaceExisting ||
            supportsAllowTest ||
            supportsRequestDowngrade ||
            supportsGrantAllPermissions ||
            supportsBypassLowTargetSdk ||
            supportsAllowRestrictedPermissions ||
            supportsDontKillApp ||
            supportsDisableVerification ||
            supportsEnableRollback ||
            supportsRequestUpdateOwnership ||
            supportsDex2oat
}

internal data class ModeAdvancedOptionsState(
    val spoofSource: Boolean = false,
    val installerPackageName: String = DEFAULT_INSTALLER_PACKAGE_NAME,
    val rememberForThisApp: Boolean = false,
    val packageOverride: String? = null,
    val replaceExisting: Boolean = true,
    val allowTest: Boolean = false,
    val requestDowngrade: Boolean = false,
    val grantAllPermissions: Boolean = false,
    val bypassLowTargetSdk: Boolean = false,
    val allowRestrictedPermissions: Boolean = false,
    val dontKillApp: Boolean = false,
    val disableVerification: Boolean = false,
    val enableRollback: Boolean = false,
    val requestUpdateOwnership: Boolean = false,
    val dex2oatOptimization: Boolean = false,
    val customAuthorizerCommand: String = PreferencesKeys.DEFAULT_CUSTOM_AUTHORIZER_COMMAND,
) {
    fun activeSpecialFlagCount(capabilities: ModeAdvancedCapabilities): Int {
        var count = 0
        if (capabilities.supportsReplaceExisting && !replaceExisting) count++
        if (capabilities.supportsRequestDowngrade && requestDowngrade) count++
        if (capabilities.supportsGrantAllPermissions && grantAllPermissions) count++
        if (capabilities.supportsAllowTest && allowTest) count++
        if (capabilities.supportsBypassLowTargetSdk && bypassLowTargetSdk) count++
        if (capabilities.supportsAllowRestrictedPermissions && allowRestrictedPermissions) count++
        if (capabilities.supportsDontKillApp && dontKillApp) count++
        if (capabilities.supportsDisableVerification && disableVerification) count++
        if (capabilities.supportsEnableRollback && enableRollback) count++
        if (capabilities.supportsRequestUpdateOwnership && requestUpdateOwnership) count++
        if (capabilities.supportsDex2oat && dex2oatOptimization) count++
        return count
    }
}

internal fun resolveActiveInstallMode(prefs: Preferences?): InstallMode {
    if (prefs == null) return InstallMode.DEFAULT
    return InstallMode.from(
        useShizuku = prefs[PreferencesKeys.USE_SHIZUKU] ?: false,
        useRoot = prefs[PreferencesKeys.USE_ROOT] ?: false,
        useDhizuku = prefs[PreferencesKeys.USE_DHIZUKU] ?: false,
        useCustomAuthorizer = prefs[PreferencesKeys.USE_CUSTOM_AUTHORIZER] ?: false,
        useMicroG = prefs[PreferencesKeys.USE_MICROG] ?: false,
    )
}

internal fun resolveModeCapabilities(mode: InstallMode): ModeAdvancedCapabilities = when (mode) {
    InstallMode.SHIZUKU -> ModeAdvancedCapabilities(
        mode = mode,
        supportsInstallTarget = true,
        supportsSpoofSource = true,
        supportsAbiOverride = true,
        supportsReplaceExisting = true,
        supportsAllowTest = true,
        supportsRequestDowngrade = true,
        supportsGrantAllPermissions = true,
        supportsBypassLowTargetSdk = true,
        supportsAllowRestrictedPermissions = true,
        supportsDontKillApp = true,
        supportsDisableVerification = true,
        supportsEnableRollback = true,
        supportsRequestUpdateOwnership = true,
        supportsDex2oat = true,
    )

    InstallMode.ROOT -> ModeAdvancedCapabilities(
        mode = mode,
        supportsInstallTarget = true,
        supportsSpoofSource = true,
        supportsAbiOverride = true,
        supportsReplaceExisting = true,
        supportsAllowTest = true,
        supportsRequestDowngrade = true,
        supportsGrantAllPermissions = true,
        supportsBypassLowTargetSdk = true,
        supportsAllowRestrictedPermissions = true,
        supportsDontKillApp = true,
        supportsDisableVerification = true,
        supportsEnableRollback = true,
        supportsRequestUpdateOwnership = true,
        supportsDex2oat = true,
    )

    InstallMode.CUSTOM -> ModeAdvancedCapabilities(
        mode = mode,
        supportsInstallTarget = true,
        supportsSpoofSource = true,
        supportsAbiOverride = true,
        supportsReplaceExisting = true,
        supportsAllowTest = true,
        supportsRequestDowngrade = true,
        supportsGrantAllPermissions = true,
        supportsBypassLowTargetSdk = true,
        supportsAllowRestrictedPermissions = false,
        supportsDontKillApp = true,
        supportsDisableVerification = true,
        supportsEnableRollback = true,
        supportsRequestUpdateOwnership = true,
        supportsDex2oat = false,
        supportsCustomCommandPreview = true,
    )

    InstallMode.DHIZUKU -> ModeAdvancedCapabilities(
        mode = mode,
        supportsRequestDowngrade = true,
    )

    InstallMode.MICROG -> ModeAdvancedCapabilities(mode = mode)
    InstallMode.DEFAULT -> ModeAdvancedCapabilities(mode = mode)
}

internal fun readModeAdvancedOptions(
    prefs: Preferences?,
    mode: InstallMode,
    packageName: String,
): ModeAdvancedOptionsState {
    val overridesSerialized = prefs?.get(PreferencesKeys.INSTALLER_OVERRIDES)
    val packageOverride = if (packageName.isNotBlank()) {
        InstallerOverrides.get(overridesSerialized, packageName)
    } else {
        null
    }
    val customCmd = prefs?.get(PreferencesKeys.CUSTOM_AUTHORIZER_COMMAND)
        ?.trim()
        ?.ifBlank { null }
        ?: PreferencesKeys.DEFAULT_CUSTOM_AUTHORIZER_COMMAND

    return when (mode) {
        InstallMode.SHIZUKU -> ModeAdvancedOptionsState(
            spoofSource = prefs?.get(PreferencesKeys.SHIZUKU_SET_INSTALL_SOURCE) ?: false,
            installerPackageName = prefs?.get(PreferencesKeys.SHIZUKU_INSTALLER_PACKAGE_NAME)
                ?: DEFAULT_INSTALLER_PACKAGE_NAME,
            rememberForThisApp = packageOverride != null,
            packageOverride = packageOverride,
            replaceExisting = prefs?.get(PreferencesKeys.SHIZUKU_REPLACE_EXISTING) ?: true,
            allowTest = prefs?.get(PreferencesKeys.SHIZUKU_ALLOW_TEST) ?: false,
            requestDowngrade = prefs?.get(PreferencesKeys.SHIZUKU_REQUEST_DOWNGRADE) ?: false,
            grantAllPermissions = prefs?.get(PreferencesKeys.SHIZUKU_GRANT_ALL_PERMISSIONS) ?: false,
            bypassLowTargetSdk = prefs?.get(PreferencesKeys.SHIZUKU_BYPASS_LOW_TARGET_SDK) ?: false,
            allowRestrictedPermissions = prefs?.get(PreferencesKeys.SHIZUKU_ALLOW_RESTRICTED_PERMISSIONS) ?: false,
            dontKillApp = prefs?.get(PreferencesKeys.SHIZUKU_DONT_KILL_APP) ?: false,
            disableVerification = prefs?.get(PreferencesKeys.SHIZUKU_DISABLE_VERIFICATION) ?: false,
            enableRollback = prefs?.get(PreferencesKeys.SHIZUKU_ENABLE_ROLLBACK) ?: false,
            requestUpdateOwnership = prefs?.get(PreferencesKeys.SHIZUKU_REQUEST_UPDATE_OWNERSHIP) ?: false,
            dex2oatOptimization = prefs?.get(PreferencesKeys.DEX2OAT_OPTIMIZATION) ?: false,
            customAuthorizerCommand = customCmd,
        )

        InstallMode.ROOT,
        InstallMode.CUSTOM,
        -> ModeAdvancedOptionsState(
            spoofSource = prefs?.get(PreferencesKeys.ROOT_SET_INSTALL_SOURCE) ?: false,
            installerPackageName = prefs?.get(PreferencesKeys.ROOT_INSTALLER_PACKAGE_NAME)
                ?: DEFAULT_INSTALLER_PACKAGE_NAME,
            rememberForThisApp = packageOverride != null,
            packageOverride = packageOverride,
            replaceExisting = prefs?.get(PreferencesKeys.ROOT_REPLACE_EXISTING) ?: true,
            allowTest = prefs?.get(PreferencesKeys.ROOT_ALLOW_TEST) ?: false,
            requestDowngrade = prefs?.get(PreferencesKeys.ROOT_REQUEST_DOWNGRADE) ?: false,
            grantAllPermissions = prefs?.get(PreferencesKeys.ROOT_GRANT_ALL_PERMISSIONS) ?: false,
            bypassLowTargetSdk = prefs?.get(PreferencesKeys.ROOT_BYPASS_LOW_TARGET_SDK) ?: false,
            allowRestrictedPermissions = prefs?.get(PreferencesKeys.ROOT_ALLOW_RESTRICTED_PERMISSIONS) ?: false,
            dontKillApp = prefs?.get(PreferencesKeys.ROOT_DONT_KILL_APP) ?: false,
            disableVerification = prefs?.get(PreferencesKeys.ROOT_DISABLE_VERIFICATION) ?: false,
            enableRollback = prefs?.get(PreferencesKeys.ROOT_ENABLE_ROLLBACK) ?: false,
            requestUpdateOwnership = prefs?.get(PreferencesKeys.ROOT_REQUEST_UPDATE_OWNERSHIP) ?: false,
            dex2oatOptimization = prefs?.get(PreferencesKeys.DEX2OAT_OPTIMIZATION) ?: false,
            customAuthorizerCommand = customCmd,
        )

        InstallMode.DHIZUKU -> ModeAdvancedOptionsState(
            requestDowngrade = prefs?.get(PreferencesKeys.DHIZUKU_REQUEST_DOWNGRADE) ?: false,
            customAuthorizerCommand = customCmd,
        )

        InstallMode.MICROG,
        InstallMode.DEFAULT,
        -> ModeAdvancedOptionsState(customAuthorizerCommand = customCmd)
    }
}
