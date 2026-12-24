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
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.presentation.install.dialog.components.AdvancedToggle
import app.pwhs.universalinstaller.presentation.setting.PreferencesKeys

@Composable
internal fun ModeInfoSurface(
    title: String,
    note: String,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun ModeShellFlagsList(
    caps: ModeAdvancedCapabilities,
    opts: ModeAdvancedOptionsState,
    usesRootKeys: Boolean,
    onUpdateBool: (Preferences.Key<Boolean>, Boolean) -> Unit,
) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (caps.supportsReplaceExisting) {
            val key = if (usesRootKeys) PreferencesKeys.ROOT_REPLACE_EXISTING else PreferencesKeys.SHIZUKU_REPLACE_EXISTING
            AdvancedToggle(
                title = stringResource(R.string.dialog_menu_replace_existing),
                description = stringResource(R.string.dialog_menu_replace_existing_desc),
                checked = opts.replaceExisting,
                onCheckedChange = { onUpdateBool(key, it) },
            )
        }
        if (caps.supportsAllowTest) {
            val key = if (usesRootKeys) PreferencesKeys.ROOT_ALLOW_TEST else PreferencesKeys.SHIZUKU_ALLOW_TEST
            AdvancedToggle(
                title = stringResource(R.string.dialog_menu_allow_test),
                description = stringResource(R.string.dialog_menu_allow_test_desc),
                checked = opts.allowTest,
                onCheckedChange = { onUpdateBool(key, it) },
            )
        }
        if (caps.supportsBypassLowTargetSdk) {
            val key = if (usesRootKeys) PreferencesKeys.ROOT_BYPASS_LOW_TARGET_SDK else PreferencesKeys.SHIZUKU_BYPASS_LOW_TARGET_SDK
            AdvancedToggle(
                title = stringResource(R.string.dialog_menu_bypass_sdk),
                description = stringResource(R.string.dialog_menu_bypass_sdk_desc),
                checked = opts.bypassLowTargetSdk,
                onCheckedChange = { onUpdateBool(key, it) },
            )
        }
        if (caps.supportsRequestDowngrade) {
            val key = if (usesRootKeys) PreferencesKeys.ROOT_REQUEST_DOWNGRADE else PreferencesKeys.SHIZUKU_REQUEST_DOWNGRADE
            AdvancedToggle(
                title = stringResource(R.string.dialog_menu_request_downgrade),
                description = stringResource(R.string.dialog_menu_request_downgrade_desc),
                checked = opts.requestDowngrade,
                onCheckedChange = { onUpdateBool(key, it) },
            )
        }
        if (caps.supportsGrantAllPermissions) {
            val key = if (usesRootKeys) PreferencesKeys.ROOT_GRANT_ALL_PERMISSIONS else PreferencesKeys.SHIZUKU_GRANT_ALL_PERMISSIONS
            AdvancedToggle(
                title = stringResource(R.string.dialog_menu_grant_permissions),
                description = stringResource(R.string.dialog_menu_grant_permissions_desc),
                checked = opts.grantAllPermissions,
                onCheckedChange = { onUpdateBool(key, it) },
            )
        }
        if (caps.supportsAllowRestrictedPermissions) {
            val key = if (usesRootKeys) PreferencesKeys.ROOT_ALLOW_RESTRICTED_PERMISSIONS else PreferencesKeys.SHIZUKU_ALLOW_RESTRICTED_PERMISSIONS
            AdvancedToggle(
                title = stringResource(R.string.dialog_menu_allow_restricted_permissions),
                description = stringResource(R.string.dialog_menu_allow_restricted_permissions_desc),
                checked = opts.allowRestrictedPermissions,
                onCheckedChange = { onUpdateBool(key, it) },
            )
        }
        if (caps.supportsDontKillApp) {
            val key = if (usesRootKeys) PreferencesKeys.ROOT_DONT_KILL_APP else PreferencesKeys.SHIZUKU_DONT_KILL_APP
            AdvancedToggle(
                title = stringResource(R.string.dialog_menu_dont_kill_app),
                description = stringResource(R.string.dialog_menu_dont_kill_app_desc),
                checked = opts.dontKillApp,
                onCheckedChange = { onUpdateBool(key, it) },
            )
        }
        if (caps.supportsDisableVerification) {
            val key = if (usesRootKeys) PreferencesKeys.ROOT_DISABLE_VERIFICATION else PreferencesKeys.SHIZUKU_DISABLE_VERIFICATION
            AdvancedToggle(
                title = stringResource(R.string.dialog_menu_disable_verification),
                description = stringResource(R.string.dialog_menu_disable_verification_desc),
                checked = opts.disableVerification,
                onCheckedChange = { onUpdateBool(key, it) },
            )
        }
        if (caps.supportsEnableRollback) {
            val key = if (usesRootKeys) PreferencesKeys.ROOT_ENABLE_ROLLBACK else PreferencesKeys.SHIZUKU_ENABLE_ROLLBACK
            AdvancedToggle(
                title = stringResource(R.string.dialog_menu_enable_rollback),
                description = stringResource(R.string.dialog_menu_enable_rollback_desc),
                checked = opts.enableRollback,
                onCheckedChange = { onUpdateBool(key, it) },
            )
        }
        if (caps.supportsRequestUpdateOwnership) {
            val key = if (usesRootKeys) PreferencesKeys.ROOT_REQUEST_UPDATE_OWNERSHIP else PreferencesKeys.SHIZUKU_REQUEST_UPDATE_OWNERSHIP
            AdvancedToggle(
                title = stringResource(R.string.dialog_menu_request_update_ownership),
                description = stringResource(R.string.dialog_menu_request_update_ownership_desc),
                checked = opts.requestUpdateOwnership,
                onCheckedChange = { onUpdateBool(key, it) },
            )
        }
        if (caps.supportsDex2oat) {
            AdvancedToggle(
                title = stringResource(R.string.setting_dex2oat_optimization),
                description = stringResource(R.string.setting_dex2oat_optimization_sub),
                checked = opts.dex2oatOptimization,
                onCheckedChange = { onUpdateBool(PreferencesKeys.DEX2OAT_OPTIMIZATION, it) },
            )
        }
    }
}
