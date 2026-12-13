package app.pwhs.universalinstaller.presentation.setting.security

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pwhs.core.presentation.adaptive.MaxWidthContainer
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.presentation.setting.blacklist.BlacklistActivity
import app.pwhs.universalinstaller.presentation.setting.components.SettingsCardGroup
import app.pwhs.universalinstaller.presentation.setting.components.SettingsNavRow
import app.pwhs.universalinstaller.presentation.setting.components.SettingsSwitchRow
import app.pwhs.universalinstaller.presentation.setting.security.components.ParentalGuidanceCard
import app.pwhs.universalinstaller.presentation.setting.security.components.PinDialog
import app.pwhs.universalinstaller.presentation.setting.security.components.PinDialogMode
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SecurityViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    // Dialog state
    var activePinDialog by remember { mutableStateOf<PinDialogMode?>(null) }
    var showRevokeConfirmDialog by remember { mutableStateOf(false) }

    // If settings are protected by PIN and not yet unlocked in this session
    val isLockedOut = uiState.hasPinSet && uiState.pinLockProtectSettings && !uiState.isSettingsUnlocked

    if (isLockedOut) {
        PinDialog(
            mode = PinDialogMode.Verify(
                titleRes = R.string.pin_dialog_title_verify,
                descRes = R.string.pin_dialog_desc_settings,
            ),
            onDismiss = onBack,
            onVerifyPin = viewModel::verifyPin,
            onSuccess = viewModel::unlockSettings,
        )
    }

    // Interactive PIN Dialogs for user actions
    activePinDialog?.let { mode ->
        PinDialog(
            mode = mode,
            onDismiss = { activePinDialog = null },
            onVerifyPin = viewModel::verifyPin,
            onPinConfirmed = { pin ->
                when (mode) {
                    PinDialogMode.Setup -> {
                        viewModel.setupPin(pin)
                        Toast.makeText(context, context.getString(R.string.pin_dialog_success_set), Toast.LENGTH_SHORT).show()
                    }
                    PinDialogMode.Change -> {
                        viewModel.changePin(pin)
                        Toast.makeText(context, context.getString(R.string.pin_dialog_success_changed), Toast.LENGTH_SHORT).show()
                    }
                    else -> Unit
                }
                activePinDialog = null
            },
            onSuccess = {
                if (mode is PinDialogMode.Verify && mode.descRes == R.string.pin_dialog_desc_verify_current) {
                    // Disable PIN verified
                    viewModel.disablePin()
                    Toast.makeText(context, context.getString(R.string.pin_dialog_success_disabled), Toast.LENGTH_SHORT).show()
                }
                activePinDialog = null
            },
        )
    }

    if (showRevokeConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showRevokeConfirmDialog = false },
            title = { Text(stringResource(R.string.setting_revoke_other_installers_dialog_title)) },
            text = { Text(stringResource(R.string.setting_revoke_other_installers_dialog_desc)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRevokeConfirmDialog = false
                        viewModel.revokeOtherAppsInstallPermissions { count ->
                            val msg = if (count > 0) {
                                context.getString(R.string.setting_revoke_other_installers_toast_success, count)
                            } else {
                                context.getString(R.string.setting_revoke_other_installers_toast_none)
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRevokeConfirmDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.setting_security_screen_title),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back_cd),
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { innerPadding ->
        MaxWidthContainer(
            maxWidth = 680.dp,
            modifier = Modifier
                .padding(innerPadding)
                .navigationBarsPadding()
                .fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                // ── Option 3: Parental Guidance Card ───────────────────────
                item {
                    ParentalGuidanceCard()
                }

                // ── PIN Lock Group (Parental Control) ──────────────────────
                item {
                    val pinItems = buildList<@Composable () -> Unit> {
                        if (!uiState.hasPinSet) {
                            add {
                                SettingsNavRow(
                                    title = stringResource(R.string.setting_pin_lock_setup),
                                    subtitle = stringResource(R.string.setting_pin_lock_status_disabled),
                                    icon = Icons.Rounded.LockOpen,
                                    iconTint = MaterialTheme.colorScheme.primary,
                                    onClick = { activePinDialog = PinDialogMode.Setup },
                                )
                            }
                        } else {
                            add {
                                SettingsNavRow(
                                    title = stringResource(R.string.setting_pin_lock_status_enabled),
                                    subtitle = stringResource(R.string.setting_pin_lock_change),
                                    icon = Icons.Rounded.CheckCircle,
                                    iconTint = MaterialTheme.colorScheme.primary,
                                    onClick = { activePinDialog = PinDialogMode.Change },
                                )
                            }
                            add {
                                SettingsSwitchRow(
                                    title = stringResource(R.string.setting_pin_lock_install_title),
                                    subtitle = stringResource(R.string.setting_pin_lock_install_subtitle),
                                    checked = uiState.pinLockInstall,
                                    onCheckedChange = viewModel::setPinLockInstall,
                                )
                            }
                            add {
                                SettingsSwitchRow(
                                    title = stringResource(R.string.setting_pin_lock_uninstall_title),
                                    subtitle = stringResource(R.string.setting_pin_lock_uninstall_subtitle),
                                    checked = uiState.pinLockUninstall,
                                    onCheckedChange = viewModel::setPinLockUninstall,
                                )
                            }
                            add {
                                SettingsSwitchRow(
                                    title = stringResource(R.string.setting_pin_lock_app_open_title),
                                    subtitle = stringResource(R.string.setting_pin_lock_app_open_subtitle),
                                    checked = uiState.pinLockAppOpen,
                                    onCheckedChange = viewModel::setPinLockAppOpen,
                                )
                            }
                            add {
                                SettingsSwitchRow(
                                    title = stringResource(R.string.setting_pin_lock_protect_settings_title),
                                    subtitle = stringResource(R.string.setting_pin_lock_protect_settings_subtitle),
                                    checked = uiState.pinLockProtectSettings,
                                    onCheckedChange = viewModel::setPinLockProtectSettings,
                                )
                            }
                            add {
                                SettingsNavRow(
                                    title = stringResource(R.string.setting_pin_lock_disable),
                                    icon = Icons.Rounded.LockReset,
                                    iconTint = MaterialTheme.colorScheme.error,
                                    titleColor = MaterialTheme.colorScheme.error,
                                    showChevron = false,
                                    onClick = {
                                        activePinDialog = PinDialogMode.Verify(
                                            titleRes = R.string.pin_dialog_title_verify,
                                            descRes = R.string.pin_dialog_desc_verify_current,
                                        )
                                    },
                                )
                            }
                        }
                    }
                    SettingsCardGroup(
                        title = stringResource(R.string.setting_security_group_pin),
                        items = pinItems,
                    )
                }

                // ── Biometric Authentication Group ────────────────────────
                item {
                    SettingsCardGroup(
                        title = stringResource(R.string.setting_security_group_biometric),
                        items = listOf(
                            {
                                SettingsSwitchRow(
                                    title = stringResource(R.string.setting_lock_install_title),
                                    subtitle = stringResource(R.string.setting_lock_install_subtitle),
                                    icon = Icons.Rounded.Fingerprint,
                                    checked = uiState.biometricLockInstall,
                                    onCheckedChange = viewModel::setBiometricLockInstall,
                                    enabled = uiState.biometricEnrolmentAvailable,
                                )
                            },
                            {
                                SettingsSwitchRow(
                                    title = stringResource(R.string.setting_lock_uninstall_title),
                                    subtitle = stringResource(R.string.setting_lock_uninstall_subtitle),
                                    icon = Icons.Rounded.Fingerprint,
                                    checked = uiState.biometricLockUninstall,
                                    onCheckedChange = viewModel::setBiometricLockUninstall,
                                    enabled = uiState.biometricEnrolmentAvailable,
                                )
                            },
                        ),
                    )
                    if (!uiState.biometricEnrolmentAvailable) {
                        Text(
                            text = stringResource(R.string.setting_biometric_unavailable),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(start = 12.dp, top = 8.dp),
                        )
                    }
                }

                // ── Package Restrictions Group ────────────────────────────
                item {
                    SettingsCardGroup(
                        title = stringResource(R.string.setting_security_group_restrictions),
                        items = listOf(
                            {
                                SettingsNavRow(
                                    title = stringResource(R.string.setting_blacklist_title),
                                    subtitle = if (uiState.blacklistCount == 0) {
                                        stringResource(R.string.setting_blacklist_empty)
                                    } else {
                                        stringResource(R.string.setting_blacklist_count, uiState.blacklistCount)
                                    },
                                    icon = Icons.Rounded.Block,
                                    iconTint = MaterialTheme.colorScheme.primary,
                                    onClick = {
                                        context.startActivity(Intent(context, BlacklistActivity::class.java))
                                    },
                                )
                            },
                        ),
                    )
                }

                // ── Advanced Protection Group (Shizuku / Root) ────────────
                item {
                    SettingsCardGroup(
                        title = stringResource(R.string.setting_security_group_privileged),
                        items = listOf(
                            {
                                SettingsSwitchRow(
                                    title = stringResource(R.string.setting_disable_system_installer_title),
                                    subtitle = stringResource(R.string.setting_disable_system_installer_subtitle),
                                    checked = uiState.isSystemInstallerDisabled,
                                    onCheckedChange = { disable ->
                                        viewModel.toggleSystemInstaller(disable) { success ->
                                            if (success) {
                                                val msg = if (disable) {
                                                    context.getString(R.string.setting_disable_system_installer_toast_disabled)
                                                } else {
                                                    context.getString(R.string.setting_disable_system_installer_toast_enabled)
                                                }
                                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                            } else {
                                                Toast.makeText(context, context.getString(R.string.setting_disable_system_installer_toast_failed), Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    enabled = uiState.isPrivilegeAvailable,
                                )
                            },
                            {
                                SettingsNavRow(
                                    title = stringResource(R.string.setting_revoke_other_installers_title),
                                    subtitle = stringResource(R.string.setting_revoke_other_installers_subtitle),
                                    icon = Icons.Rounded.DeleteSweep,
                                    iconTint = MaterialTheme.colorScheme.primary,
                                    enabled = uiState.isPrivilegeAvailable,
                                    onClick = { showRevokeConfirmDialog = true },
                                )
                            },
                        ),
                    )
                    if (!uiState.isPrivilegeAvailable) {
                        Text(
                            text = stringResource(R.string.setting_security_privileged_not_running),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(start = 12.dp, top = 8.dp),
                        )
                    }
                }
            }
        }
    }
}
