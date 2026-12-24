package app.pwhs.universalinstaller.presentation.install.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import app.pwhs.core.data.local.dataStore
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.model.ApkInfo
import app.pwhs.universalinstaller.presentation.install.InstallTargetPicker
import app.pwhs.universalinstaller.presentation.install.dialog.InstallerOverrides
import app.pwhs.universalinstaller.presentation.install.dialog.components.AbiOverridePicker
import app.pwhs.universalinstaller.presentation.install.dialog.components.AdvancedToggle
import app.pwhs.universalinstaller.presentation.install.dialog.components.InstallerSourcePicker
import app.pwhs.universalinstaller.presentation.install.dialog.components.MenuCard
import app.pwhs.universalinstaller.presentation.install.dialog.components.rememberInstallerLabel
import app.pwhs.universalinstaller.presentation.install.rememberDeviceUserProfiles
import app.pwhs.universalinstaller.presentation.setting.InstallMode
import app.pwhs.universalinstaller.presentation.setting.PreferencesKeys
import kotlinx.coroutines.launch

@Composable
internal fun ModeSpecialOptionsSection(
    apkInfo: ApkInfo,
    allUsers: Boolean,
    selectedUserId: Int?,
    abiOverride: String?,
    onToggleAllUsers: (Boolean) -> Unit,
    onSelectUserId: (Int?) -> Unit,
    onSelectAbiOverride: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by context.dataStore.data.collectAsState(initial = null)
    val mode = remember(prefs) { resolveActiveInstallMode(prefs) }
    val caps = remember(mode) { resolveModeCapabilities(mode) }
    val opts = remember(prefs, mode, apkInfo.packageName) {
        readModeAdvancedOptions(prefs, mode, apkInfo.packageName)
    }

    val usesRootKeys = mode == InstallMode.ROOT || mode == InstallMode.CUSTOM
    val updateBool: (Preferences.Key<Boolean>, Boolean) -> Unit = { key, value ->
        scope.launch { context.dataStore.edit { it[key] = value } }
    }
    val updateString: (Preferences.Key<String>, String) -> Unit = { key, value ->
        scope.launch { context.dataStore.edit { it[key] = value } }
    }

    val onChangeInstallerPkg: (String) -> Unit = { pkg ->
        val key = if (usesRootKeys) {
            PreferencesKeys.ROOT_INSTALLER_PACKAGE_NAME
        } else {
            PreferencesKeys.SHIZUKU_INSTALLER_PACKAGE_NAME
        }
        updateString(key, pkg)
    }

    val onSetRemember: (Boolean) -> Unit = { rememberApp ->
        val pkg = apkInfo.packageName
        if (pkg.isNotBlank()) {
            scope.launch {
                context.dataStore.edit { p ->
                    val current = p[PreferencesKeys.INSTALLER_OVERRIDES]
                    p[PreferencesKeys.INSTALLER_OVERRIDES] = if (rememberApp) {
                        InstallerOverrides.put(current, pkg, opts.installerPackageName)
                    } else {
                        InstallerOverrides.remove(current, pkg)
                    }
                }
            }
        }
    }

    LaunchedEffect(apkInfo.packageName, opts.packageOverride, opts.spoofSource, caps.supportsSpoofSource) {
        val override = opts.packageOverride
        if (caps.supportsSpoofSource && opts.spoofSource && override != null && override != opts.installerPackageName) {
            onChangeInstallerPkg(override)
        }
    }

    LaunchedEffect(opts.installerPackageName, opts.spoofSource, caps.supportsSpoofSource) {
        if (caps.supportsSpoofSource && opts.spoofSource && opts.packageOverride != null && opts.packageOverride != opts.installerPackageName) {
            context.dataStore.edit { p ->
                p[PreferencesKeys.INSTALLER_OVERRIDES] = InstallerOverrides.put(
                    p[PreferencesKeys.INSTALLER_OVERRIDES],
                    apkInfo.packageName,
                    opts.installerPackageName,
                )
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (mode) {
            InstallMode.DEFAULT -> {
                ModeInfoSurface(
                    title = stringResource(R.string.advanced_mode_options_default_title),
                    note = stringResource(R.string.setting_install_options_unprivileged_note),
                )
            }

            InstallMode.MICROG -> {
                ModeInfoSurface(
                    title = stringResource(R.string.advanced_mode_options_microg_title),
                    note = stringResource(R.string.advanced_mode_options_microg_note),
                )
            }

            InstallMode.DHIZUKU -> {
                MenuCard(
                    title = stringResource(R.string.advanced_mode_options_dhizuku),
                    description = stringResource(R.string.dialog_menu_request_downgrade_desc),
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.AdminPanelSettings,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    },
                    expanded = true,
                    onClick = {},
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AdvancedToggle(
                            title = stringResource(R.string.dialog_menu_request_downgrade),
                            description = stringResource(R.string.dialog_menu_request_downgrade_desc),
                            checked = opts.requestDowngrade,
                            onCheckedChange = { updateBool(PreferencesKeys.DHIZUKU_REQUEST_DOWNGRADE, it) },
                        )
                        Text(
                            text = stringResource(R.string.setting_install_options_dhizuku_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            InstallMode.SHIZUKU,
            InstallMode.ROOT,
            InstallMode.CUSTOM,
            -> {
                if (caps.supportsCustomCommandPreview) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.advanced_mode_custom_cmd_label, opts.customAuthorizerCommand),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (caps.supportsInstallTarget) {
                    val profiles = rememberDeviceUserProfiles()
                    var targetExpanded by remember(profiles.size, allUsers, selectedUserId) {
                        mutableStateOf(profiles.size > 1 || allUsers || selectedUserId != null)
                    }
                    val allUsersDesc = if (allUsers) {
                        stringResource(R.string.dialog_menu_all_users_on)
                    } else {
                        stringResource(R.string.dialog_menu_all_users_off)
                    }
                    MenuCard(
                        title = stringResource(R.string.dialog_menu_install_target),
                        description = allUsersDesc,
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        expanded = targetExpanded,
                        onClick = { targetExpanded = !targetExpanded },
                    ) {
                        InstallTargetPicker(
                            profiles = profiles,
                            allUsers = allUsers,
                            selectedUserId = selectedUserId,
                            onSelectAllUsers = onToggleAllUsers,
                            onSelectUserId = onSelectUserId,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                        )
                    }
                }

                if (caps.supportsSpoofSource) {
                    val installerLabel = rememberInstallerLabel(opts.installerPackageName)
                    val description = if (opts.spoofSource) {
                        stringResource(R.string.dialog_menu_install_source_on, installerLabel)
                    } else {
                        stringResource(R.string.dialog_menu_install_source_desc)
                    }
                    val spoofKey = if (usesRootKeys) {
                        PreferencesKeys.ROOT_SET_INSTALL_SOURCE
                    } else {
                        PreferencesKeys.SHIZUKU_SET_INSTALL_SOURCE
                    }
                    MenuCard(
                        title = stringResource(R.string.dialog_menu_install_source),
                        description = description,
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Store,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        onClick = { updateBool(spoofKey, !opts.spoofSource) },
                        trailingContent = {
                            Switch(
                                checked = opts.spoofSource,
                                onCheckedChange = { updateBool(spoofKey, it) },
                            )
                        },
                        expanded = opts.spoofSource,
                    ) {
                        InstallerSourcePicker(
                            installerPackageName = opts.installerPackageName,
                            onInstallerChange = onChangeInstallerPkg,
                            rememberForThisApp = opts.rememberForThisApp,
                            onSetRemember = onSetRemember,
                            canRemember = apkInfo.packageName.isNotBlank(),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }

                if (caps.supportsAbiOverride) {
                    var abiExpanded by remember(abiOverride) { mutableStateOf(abiOverride != null) }
                    val description = if (abiOverride != null) {
                        stringResource(R.string.dialog_menu_abi_override_forced, abiOverride)
                    } else {
                        stringResource(R.string.dialog_menu_abi_override_auto)
                    }
                    MenuCard(
                        title = stringResource(R.string.dialog_menu_abi_override),
                        description = description,
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Memory,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        expanded = abiExpanded,
                        onClick = { abiExpanded = !abiExpanded },
                        badge = abiOverride,
                    ) {
                        AbiOverridePicker(
                            apkAbis = apkInfo.supportedAbis,
                            selectedAbi = abiOverride,
                            onSelectAbi = onSelectAbiOverride,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }

                if (caps.supportsAnyShellFlags) {
                    var flagsExpanded by remember { mutableStateOf(false) }
                    val activeCount = opts.activeSpecialFlagCount(caps)
                    val modeTitleRes = when (mode) {
                        InstallMode.SHIZUKU -> R.string.advanced_mode_options_shizuku
                        InstallMode.ROOT -> R.string.advanced_mode_options_root
                        else -> R.string.advanced_mode_options_custom
                    }
                    val badgeText = if (activeCount > 0) {
                        stringResource(R.string.advanced_mode_options_active_count, activeCount)
                    } else {
                        null
                    }
                    MenuCard(
                        title = stringResource(modeTitleRes),
                        description = stringResource(R.string.setting_shizuku_options_install_group),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.AdminPanelSettings,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        expanded = flagsExpanded,
                        onClick = { flagsExpanded = !flagsExpanded },
                        badge = badgeText,
                    ) {
                        ModeShellFlagsList(
                            caps = caps,
                            opts = opts,
                            usesRootKeys = usesRootKeys,
                            onUpdateBool = updateBool,
                        )
                    }
                }
            }
        }
    }
}
