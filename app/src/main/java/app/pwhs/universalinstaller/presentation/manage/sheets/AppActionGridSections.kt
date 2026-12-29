package app.pwhs.universalinstaller.presentation.manage

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.telemetry.TelemetryEvents
import kotlinx.coroutines.flow.map
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pwhs.core.R as CoreR
import app.pwhs.core.util.copyToClipboard
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.bridge.AntiSplitBridge
import app.pwhs.universalinstaller.domain.model.InstalledApp
import app.pwhs.universalinstaller.presentation.apkmirror.ApkMirrorContributeCard
import app.pwhs.universalinstaller.presentation.install.DeviceUserProfile
import app.pwhs.universalinstaller.presentation.manage.inspector.AppInspectorActivity
import app.pwhs.universalinstaller.presentation.manage.inspector.InspectorTab
import app.pwhs.universalinstaller.presentation.manage.permissions.AppPermissionsActivity
import app.pwhs.universalinstaller.util.AndroidAutoCompat
import androidx.compose.material.icons.rounded.Policy

@Composable
internal fun AppUtilityActionsSection(
    app: InstalledApp,
    context: Context,
    secureFolderProfile: DeviceUserProfile?,
    extractInProgress: Boolean,
    vtDisabled: Boolean,
    onReinstall: () -> Unit,
    onCheckVirusTotal: () -> Unit,
    onAddToServer: () -> Unit,
    onSendToTv: () -> Unit,
    onSendToQuickDrop: () -> Unit,
    onSubmitToApkMirror: () -> Unit,
    onInstallToSecureFolder: ((userId: Int) -> Unit)?,
    onShowAntiSplitPrompt: () -> Unit,
    onDismiss: () -> Unit,
) {
    val storeInfo = remember(app.installerPackage, app.packageName) {
        resolveInstallerInfo(app.installerPackage, app.packageName)
    }
    val isAaApp = app.isAndroidAutoSupported
    val isAaInstalled = remember { AndroidAutoCompat.isAndroidAutoInstalled(context) }

    val utilityActions = buildList {
        add(
            AppActionItem(
                icon = Icons.Rounded.Refresh,
                iconTint = MaterialTheme.colorScheme.primary,
                label = stringResource(R.string.manage_action_reinstall),
                enabled = !extractInProgress,
                onClick = onReinstall,
            )
        )
        secureFolderProfile?.let { sf ->
            add(
                AppActionItem(
                    icon = Icons.Rounded.Lock,
                    iconTint = MaterialTheme.colorScheme.primary,
                    label = stringResource(R.string.manage_action_install_secure_folder),
                    subtitle = sf.displayName,
                    onClick = {
                        onInstallToSecureFolder?.invoke(sf.id)
                        onDismiss()
                    },
                )
            )
        }
        add(
            AppActionItem(
                icon = Icons.Rounded.Policy,
                iconTint = MaterialTheme.colorScheme.primary,
                label = stringResource(R.string.manage_action_permissions),
                onClick = {
                    val intent = Intent(context, AppPermissionsActivity::class.java)
                        .putExtra(AppPermissionsActivity.EXTRA_PACKAGE_NAME, app.packageName)
                    runCatching { context.startActivity(intent) }
                    onDismiss()
                },
            )
        )
        add(
            AppActionItem(
                icon = Icons.Rounded.Code,
                iconTint = MaterialTheme.colorScheme.primary,
                label = stringResource(R.string.manage_action_inspector),
                subtitle = stringResource(R.string.manage_action_inspector_sub),
                onClick = {
                    val intent = AppInspectorActivity.createIntent(
                        context,
                        app.packageName,
                        InspectorTab.Overview,
                        source = TelemetryEvents.INSPECTOR_SOURCE_MANAGE_APP,
                    )
                    runCatching { context.startActivity(intent) }
                    onDismiss()
                },
            )
        )
        add(
            AppActionItem(
                icon = Icons.Rounded.Extension,
                iconTint = MaterialTheme.colorScheme.primary,
                label = stringResource(R.string.manage_action_components),
                subtitle = stringResource(R.string.manage_action_components_sub),
                onClick = {
                    val intent = AppInspectorActivity.createIntent(
                        context,
                        app.packageName,
                        InspectorTab.Components,
                        source = TelemetryEvents.INSPECTOR_SOURCE_MANAGE_COMPONENTS,
                    )
                    runCatching { context.startActivity(intent) }
                    onDismiss()
                },
            )
        )
        if (!vtDisabled) {
            val ctx = LocalContext.current
            val primaryScanner by remember(ctx) {
                ctx.dataStore.data.map { SharedPrefsKeys.getPrimaryScannerId(it) }
            }.collectAsState(initial = "virusdetec")
            val useVirusTotal = primaryScanner == "virustotal"
            add(
                AppActionItem(
                    icon = Icons.Rounded.Search,
                    iconTint = MaterialTheme.colorScheme.primary,
                    logoRes = if (useVirusTotal) {
                        CoreR.drawable.ic_virustotal_logo
                    } else {
                        CoreR.drawable.ic_virusdetec_logo
                    },
                    label = stringResource(R.string.manage_action_check_vt),
                    subtitle = if (useVirusTotal) "VirusTotal" else "AppShield",
                    onClick = {
                        onCheckVirusTotal()
                        onDismiss()
                    },
                )
            )
        }
        add(
            AppActionItem(
                icon = Icons.Rounded.WifiTethering,
                iconTint = MaterialTheme.colorScheme.primary,
                label = stringResource(R.string.manage_action_add_to_server),
                subtitle = stringResource(R.string.manage_action_add_to_server_sub),
                enabled = !extractInProgress,
                onClick = onAddToServer,
            )
        )
        add(
            AppActionItem(
                icon = Icons.Rounded.Tv,
                iconTint = MaterialTheme.colorScheme.primary,
                label = stringResource(R.string.manage_action_send_to_tv),
                subtitle = stringResource(R.string.manage_action_send_to_tv_sub),
                enabled = !extractInProgress,
                onClick = onSendToTv,
            )
        )
        add(
            AppActionItem(
                icon = Icons.Rounded.Bolt,
                iconTint = MaterialTheme.colorScheme.primary,
                label = stringResource(R.string.manage_action_quickdrop),
                subtitle = stringResource(R.string.manage_action_quickdrop_sub),
                enabled = !extractInProgress,
                onClick = onSendToQuickDrop,
            )
        )
        if (app.hasSplits) {
            add(
                AppActionItem(
                    icon = Icons.AutoMirrored.Rounded.CallMerge,
                    iconTint = MaterialTheme.colorScheme.primary,
                    label = stringResource(R.string.manage_action_merge_antisplit),
                    subtitle = stringResource(R.string.manage_action_merge_antisplit_desc),
                    onClick = {
                        val intent = AntiSplitBridge.createMergeInstalledAppIntent(
                            app.packageName,
                            autoStart = false,
                            newTask = true,
                        )
                        if (!AntiSplitBridge.canResolveIntent(context, intent)) {
                            onShowAntiSplitPrompt()
                        } else {
                            runCatching {
                                context.startActivity(intent)
                                onDismiss()
                            }.onFailure {
                                onShowAntiSplitPrompt()
                            }
                        }
                    },
                )
            )
        }
        if (isAaApp && app.installerPackage != "com.android.vending" && isAaInstalled) {
            add(
                AppActionItem(
                    icon = Icons.Rounded.DirectionsCar,
                    iconTint = MaterialTheme.colorScheme.primary,
                    label = stringResource(R.string.aa_open_settings),
                    onClick = {
                        val aaIntent = AndroidAutoCompat.getSettingsIntent(context)
                        if (aaIntent != null) {
                            runCatching { context.startActivity(aaIntent) }
                        }
                        onDismiss()
                    },
                )
            )
        }
    }

    storeInfo?.let { info ->
        InstallerSourceCard(
            info = info,
            context = context,
            onDismiss = onDismiss,
        )
    }

    AppActionCardGrid(items = utilityActions)

    ApkMirrorContributeCard(
        onClick = onSubmitToApkMirror,
        enabled = !extractInProgress,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
    )
}

@Composable
internal fun AppAdvancedActionsSection(
    app: InstalledApp,
    onForceStop: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onClearData: () -> Unit,
) {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
    )
    Text(
        text = stringResource(R.string.manage_section_advanced),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
    )

    val advancedActions = listOf(
        AppActionItem(
            icon = Icons.Rounded.Block,
            iconTint = MaterialTheme.colorScheme.tertiary,
            label = stringResource(R.string.manage_action_force_stop),
            onClick = onForceStop,
        ),
        if (app.enabled) {
            AppActionItem(
                icon = Icons.Rounded.PowerSettingsNew,
                iconTint = MaterialTheme.colorScheme.tertiary,
                label = stringResource(R.string.manage_action_disable),
                onClick = { onSetEnabled(false) },
            )
        } else {
            AppActionItem(
                icon = Icons.Rounded.PlayCircle,
                iconTint = MaterialTheme.colorScheme.primary,
                label = stringResource(R.string.manage_action_enable),
                onClick = { onSetEnabled(true) },
            )
        },
        AppActionItem(
            icon = Icons.Rounded.DeleteForever,
            iconTint = MaterialTheme.colorScheme.error,
            label = stringResource(R.string.manage_action_clear_data),
            onClick = onClearData,
        ),
    )

    AppActionCardGrid(items = advancedActions)
}

@Composable
private fun InstallerSourceCard(
    info: InstallerInfo,
    context: Context,
    onDismiss: () -> Unit,
) {
    val hasIntent = info.intent != null
    val iconTint = if (hasIntent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val label = stringResource(
        if (hasIntent) R.string.manage_action_open_in_store else R.string.manage_action_installer_source,
        info.displayName,
    )
    val rawPackage = info.packageName?.takeIf { it.isNotBlank() && it != info.displayName }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable {
                if (info.intent != null) {
                    runCatching {
                        context.startActivity(info.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.onFailure {
                        info.intent.dataString?.let { url ->
                            context.copyToClipboard(url)
                            Toast.makeText(
                                context,
                                context.getString(CoreR.string.error_cannot_open_link_copied),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                    onDismiss()
                } else {
                    val value = info.packageName ?: info.displayName
                    context.copyToClipboard(value)
                    Toast.makeText(
                        context,
                        context.getString(R.string.manage_copied_toast, value),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconTint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (hasIntent) Icons.Rounded.Store else Icons.Rounded.Android,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (rawPackage != null) {
                    Text(
                        text = rawPackage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = if (hasIntent) Icons.AutoMirrored.Rounded.OpenInNew else Icons.Rounded.ContentCopy,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
