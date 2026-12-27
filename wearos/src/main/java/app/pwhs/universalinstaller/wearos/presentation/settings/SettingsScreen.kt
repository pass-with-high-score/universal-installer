package app.pwhs.universalinstaller.wearos.presentation.settings

import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import app.pwhs.core.R as CoreR
import app.pwhs.universalinstaller.wearos.R
import app.pwhs.universalinstaller.wearos.install.WearShizuku
import app.pwhs.universalinstaller.wearos.presentation.theme.UniversalInstallerTheme
import org.koin.androidx.compose.koinViewModel

@Composable
fun SettingsScreen(
    onAboutClick: () -> Unit,
    onLanguageClick: () -> Unit,
    onAccentClick: () -> Unit,
    onInstallEngineClick: () -> Unit,
    viewModel: SettingsViewModel = koinViewModel(),
) {
    val keep by viewModel.keepAfterInstall.collectAsState()
    val securityScanEnabled by viewModel.securityScanEnabled.collectAsState()
    val useShizuku by viewModel.useShizuku.collectAsState()
    val useRoot by viewModel.useRoot.collectAsState()
    val shizukuStatus by viewModel.shizukuStatus.collectAsState()
    val accent by viewModel.accent.collectAsState()
    val languageTag by viewModel.languageTag.collectAsState()
    val languageLabel = if (languageTag == AppLocale.SYSTEM) {
        stringResource(R.string.settings_language_system)
    } else {
        AppLocale.displayName(languageTag)
    }
    val engineLabel = when {
        useShizuku && shizukuStatus == WearShizuku.Status.Ready -> "Shizuku"
        useRoot -> "Root"
        else -> stringResource(R.string.engine_package_installer)
    }
    val queueBytes by viewModel.queueBytes.collectAsState()
    val freeBytes by viewModel.freeBytes.collectAsState()

    SettingsScreenContent(
        keepAfterInstall = keep,
        securityScanEnabled = securityScanEnabled,
        engineLabel = engineLabel,
        queueBytes = queueBytes,
        freeBytes = freeBytes,
        onKeepChange = viewModel::setKeepAfterInstall,
        onSecurityScanChange = viewModel::setSecurityScanEnabled,
        onInstallEngineClick = onInstallEngineClick,
        onClearQueue = viewModel::clearQueue,
        onOpenInstallPermission = viewModel::openInstallPermission,
        onAboutClick = onAboutClick,
        onLanguageClick = onLanguageClick,
        onAccentClick = onAccentClick,
        languageLabel = languageLabel,
        accentLabel = stringResource(accent.labelRes()),
    )
}

@Composable
fun SettingsScreenContent(
    keepAfterInstall: Boolean,
    engineLabel: String,
    queueBytes: Long,
    freeBytes: Long,
    onKeepChange: (Boolean) -> Unit,
    onInstallEngineClick: () -> Unit,
    onClearQueue: () -> Unit,
    onOpenInstallPermission: () -> Unit,
    onAboutClick: () -> Unit,
    onLanguageClick: () -> Unit,
    onAccentClick: () -> Unit,
    languageLabel: String,
    accentLabel: String,
    securityScanEnabled: Boolean = true,
    onSecurityScanChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    var confirmClear by remember { mutableStateOf(false) }

    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(contentPadding = contentPadding, state = listState) {
            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(
                            top = ListHeaderDefaults.minimumTopListContentPadding,
                            bottom = 0.dp
                        ),
                    transformation = SurfaceTransformation(spec),
                ) {
                    Text(stringResource(R.string.settings_title))
                }
            }

            item {
                SettingRow(
                    title = stringResource(R.string.settings_storage),
                    summary = stringResource(
                        R.string.settings_storage_summary,
                        Formatter.formatShortFileSize(context, queueBytes),
                        Formatter.formatShortFileSize(context, freeBytes),
                    ),
                    onClick = { confirmClear = true },
                    iconRes = R.drawable.ic_storage,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }

            item {
                SwitchButton(
                    checked = keepAfterInstall,
                    onCheckedChange = onKeepChange,
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_inventory),
                            contentDescription = null,
                        )
                    },
                    label = { Text(stringResource(R.string.settings_keep_after_install)) },
                    secondaryLabel = {
                        Text(
                            stringResource(
                                if (keepAfterInstall) R.string.settings_keep_after_install_on
                                else R.string.settings_keep_after_install_off
                            )
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }

            item {
                SwitchButton(
                    checked = securityScanEnabled,
                    onCheckedChange = onSecurityScanChange,
                    icon = {
                        Image(
                            painter = painterResource(CoreR.drawable.ic_virusdetec_logo),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    },
                    label = { Text(stringResource(R.string.settings_security_scan)) },
                    secondaryLabel = {
                        Text(
                            stringResource(
                                if (securityScanEnabled) R.string.settings_security_scan_on
                                else R.string.settings_security_scan_off
                            )
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }

            item {
                SettingRow(
                    title = stringResource(R.string.settings_language),
                    summary = languageLabel,
                    onClick = onLanguageClick,
                    iconRes = R.drawable.ic_language,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }

            item {
                SettingRow(
                    title = stringResource(R.string.settings_accent),
                    summary = accentLabel,
                    onClick = onAccentClick,
                    iconRes = R.drawable.ic_palette,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }

            item {
                SettingRow(
                    title = stringResource(R.string.settings_install_engine),
                    summary = engineLabel,
                    onClick = onInstallEngineClick,
                    iconRes = R.drawable.ic_memory,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }

            item {
                SettingRow(
                    title = stringResource(R.string.settings_install_permission),
                    summary = stringResource(R.string.settings_install_permission_summary),
                    onClick = onOpenInstallPermission,
                    iconRes = R.drawable.ic_shield,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                )
            }

            item {
                SettingRow(
                    title = stringResource(R.string.settings_about),
                    summary = stringResource(R.string.settings_about_summary),
                    onClick = onAboutClick,
                    iconRes = R.drawable.ic_info,
                    modifier = Modifier
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(
                            top = 0.dp,
                            bottom = ButtonDefaults.minimumVerticalListContentPadding
                        ),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }
    }

    AlertDialog(
        visible = confirmClear,
        onDismissRequest = { confirmClear = false },
        title = {
            Text(
                text = stringResource(R.string.settings_clear_queue_confirm),
                textAlign = TextAlign.Center,
            )
        },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(
                onClick = {
                    confirmClear = false
                    onClearQueue()
                }
            )
        },
        dismissButton = {
            AlertDialogDefaults.DismissButton(
                onClick = { confirmClear = false }
            )
        },
    )
}

@WearPreviewDevices
@Composable
private fun SettingsScreenPreview() {
    UniversalInstallerTheme {
        AppScaffold {
            SettingsScreenContent(
                keepAfterInstall = false,
                engineLabel = "Shizuku",
                queueBytes = 125_179_933L,
                freeBytes = 2_400_000_000L,
                onKeepChange = {},
                onInstallEngineClick = {},
                onClearQueue = {},
                onOpenInstallPermission = {},
                onAboutClick = {},
                onLanguageClick = {},
                onAccentClick = {},
                languageLabel = "Tiếng Việt",
                accentLabel = "Orange",
            )
        }
    }
}

@WearPreviewDevices
@Composable
private fun SettingsScreenKeepOnPreview() {
    UniversalInstallerTheme {
        AppScaffold {
            SettingsScreenContent(
                keepAfterInstall = true,
                engineLabel = "Package Installer",
                queueBytes = 0L,
                freeBytes = 2_400_000_000L,
                onKeepChange = {},
                onInstallEngineClick = {},
                onClearQueue = {},
                onOpenInstallPermission = {},
                onAboutClick = {},
                onLanguageClick = {},
                onAccentClick = {},
                languageLabel = "Watch language",
                accentLabel = "Blue",
            )
        }
    }
}
