package app.pwhs.universalinstaller.presentation.setting.profile.edit

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.presentation.composable.SettingsSection

internal data class ProfileFlagsState(
    val replaceExisting: Boolean? = null,
    val allowTest: Boolean? = null,
    val requestDowngrade: Boolean? = null,
    val grantAllPermissions: Boolean? = null,
    val bypassLowTargetSdk: Boolean? = null,
    val allUsers: Boolean? = null,
    val allowRestrictedPermissions: Boolean? = null,
    val dontKillApp: Boolean? = null,
    val disableVerification: Boolean? = null,
    val enableRollback: Boolean? = null,
    val requestUpdateOwnership: Boolean? = null,
    val deleteApkAfterInstall: Boolean? = null,
    val autoOpenAfterInstall: Boolean? = null,
)

@Composable
internal fun ProfileInstallFlagsSection(
    flags: ProfileFlagsState,
    onFlagsChange: (ProfileFlagsState) -> Unit,
) {
    SettingsSection(
        title = stringResource(R.string.dialog_menu_title),
        icon = Icons.AutoMirrored.Rounded.List,
    ) {
        Column(modifier = Modifier.padding(vertical = 4.dp)) {
            ProfileFlagItem(
                label = stringResource(R.string.setting_shizuku_replace),
                checked = flags.replaceExisting,
                onCheckedChange = { onFlagsChange(flags.copy(replaceExisting = it)) },
            )
            ProfileFlagItem(
                label = stringResource(R.string.setting_shizuku_allow_test),
                checked = flags.allowTest,
                onCheckedChange = { onFlagsChange(flags.copy(allowTest = it)) },
            )
            ProfileFlagItem(
                label = stringResource(R.string.setting_shizuku_downgrade),
                checked = flags.requestDowngrade,
                onCheckedChange = { onFlagsChange(flags.copy(requestDowngrade = it)) },
            )
            ProfileFlagItem(
                label = stringResource(R.string.setting_shizuku_grant_permissions),
                checked = flags.grantAllPermissions,
                onCheckedChange = { onFlagsChange(flags.copy(grantAllPermissions = it)) },
            )
            ProfileFlagItem(
                label = stringResource(R.string.setting_shizuku_bypass_sdk),
                checked = flags.bypassLowTargetSdk,
                onCheckedChange = { onFlagsChange(flags.copy(bypassLowTargetSdk = it)) },
            )
            ProfileFlagItem(
                label = stringResource(R.string.setting_shizuku_all_users),
                checked = flags.allUsers,
                onCheckedChange = { onFlagsChange(flags.copy(allUsers = it)) },
            )
            ProfileFlagItem(
                label = stringResource(R.string.setting_shizuku_allow_restricted_permissions),
                subtitle = stringResource(R.string.setting_shizuku_allow_restricted_permissions_sub),
                checked = flags.allowRestrictedPermissions,
                onCheckedChange = { onFlagsChange(flags.copy(allowRestrictedPermissions = it)) },
            )
            ProfileFlagItem(
                label = stringResource(R.string.setting_shizuku_dont_kill_app),
                subtitle = stringResource(R.string.setting_shizuku_dont_kill_app_sub),
                checked = flags.dontKillApp,
                onCheckedChange = { onFlagsChange(flags.copy(dontKillApp = it)) },
            )
            ProfileFlagItem(
                label = stringResource(R.string.setting_shizuku_disable_verification),
                subtitle = stringResource(R.string.setting_shizuku_disable_verification_sub),
                checked = flags.disableVerification,
                onCheckedChange = { onFlagsChange(flags.copy(disableVerification = it)) },
            )
            ProfileFlagItem(
                label = stringResource(R.string.setting_shizuku_enable_rollback),
                subtitle = stringResource(R.string.setting_shizuku_enable_rollback_sub),
                checked = flags.enableRollback,
                onCheckedChange = { onFlagsChange(flags.copy(enableRollback = it)) },
            )
            ProfileFlagItem(
                label = stringResource(R.string.setting_shizuku_request_update_ownership),
                subtitle = stringResource(R.string.setting_shizuku_request_update_ownership_sub),
                checked = flags.requestUpdateOwnership,
                onCheckedChange = { onFlagsChange(flags.copy(requestUpdateOwnership = it)) },
            )
        }
    }
}

@Composable
internal fun ProfilePostInstallSection(
    flags: ProfileFlagsState,
    onFlagsChange: (ProfileFlagsState) -> Unit,
) {
    SettingsSection(
        title = stringResource(R.string.setting_section_install_options),
        icon = Icons.Rounded.AutoAwesome,
    ) {
        Column(modifier = Modifier.padding(vertical = 4.dp)) {
            ProfileFlagItem(
                label = stringResource(R.string.setting_delete_apk_title),
                checked = flags.deleteApkAfterInstall,
                onCheckedChange = { onFlagsChange(flags.copy(deleteApkAfterInstall = it)) },
            )
            ProfileFlagItem(
                label = stringResource(R.string.setting_auto_open_title),
                subtitle = stringResource(R.string.setting_auto_open_subtitle),
                checked = flags.autoOpenAfterInstall,
                onCheckedChange = { onFlagsChange(flags.copy(autoOpenAfterInstall = it)) },
            )
        }
    }
}

@Composable
internal fun ProfileFlagItem(
    label: String,
    checked: Boolean?,
    onCheckedChange: (Boolean?) -> Unit,
    subtitle: String? = null,
) {
    ListItem(
        headlineContent = {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = if (checked == null) {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        },
        supportingContent = if (subtitle != null) {
            {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            null
        },
        leadingContent = {
            val state = when (checked) {
                true -> ToggleableState.On
                false -> ToggleableState.Off
                null -> ToggleableState.Indeterminate
            }
            TriStateCheckbox(state = state, onClick = null)
        },
        modifier = Modifier.clickable {
            onCheckedChange(
                when (checked) {
                    true -> false
                    false -> null
                    null -> true
                },
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}
