package app.pwhs.universalinstaller.presentation.install.components

import android.content.Intent
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pwhs.core.util.AndroidVersionUtil
import app.pwhs.core.util.openUriSafely
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.model.ApkInfo
import app.pwhs.universalinstaller.presentation.install.util.VersionDisplayFormatter
import app.pwhs.universalinstaller.presentation.setting.SettingActivity

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ApkInfoChipsRow(
    apkInfo: ApkInfo,
    isExpanded: Boolean,
    isDowngrade: Boolean,
    vtDisabled: Boolean = false,
    onCheckVirusTotal: () -> Unit,
    onShowTrackers: () -> Unit,
    onExpandSection: (ApkDetailSection) -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenDetail: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        if (isDowngrade) {
            InfoChip(
                label = stringResource(R.string.dialog_chip_downgrade),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                onClick = { onExpandSection(ApkDetailSection.INFO) },
            )
        }
        UpdateDiffStatusChip(
            apkInfo = apkInfo,
            onClick = { onExpandSection(ApkDetailSection.INFO) },
        )
        if (apkInfo.isAbiIncompatible) {
            InfoChip(
                label = stringResource(R.string.dialog_chip_abi_incompatible),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                onClick = { onExpandSection(ApkDetailSection.INFO) },
            )
        }
        if (apkInfo.isAndroidAutoSupported) {
            InfoChip(
                label = stringResource(R.string.aa_compatibility_ok),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.DirectionsCar,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                onClick = { onExpandSection(ApkDetailSection.INFO) },
            )
        }
        if (apkInfo.isRootRequested) {
            InfoChip(
                label = stringResource(R.string.apk_info_root_requested),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.AdminPanelSettings,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                onClick = {
                    onExpandSection(
                        if (apkInfo.permissions.isNotEmpty()) ApkDetailSection.PERMISSIONS else ApkDetailSection.INFO,
                    )
                },
            )
        }
        if (apkInfo.isShizukuRequested) {
            InfoChip(
                label = stringResource(R.string.apk_info_shizuku_requested),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                },
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                onClick = {
                    onExpandSection(
                        if (apkInfo.permissions.isNotEmpty()) ApkDetailSection.PERMISSIONS else ApkDetailSection.INFO,
                    )
                },
            )
        }
        if (apkInfo.fileSizeBytes > 0) {
            InfoChip(
                label = Formatter.formatShortFileSize(context, apkInfo.fileSizeBytes),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Storage,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                onClick = { onExpandSection(ApkDetailSection.INFO) },
            )
        }
        if (apkInfo.targetSdkVersion > 0) {
            InfoChip(
                label = AndroidVersionUtil.formatAndroidVersion(apkInfo.targetSdkVersion),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Android,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                onClick = { onExpandSection(ApkDetailSection.INFO) },
            )
        }
        if (!apkInfo.isAbiIncompatible) {
            val abiLabel = when {
                apkInfo.supportedAbis.isEmpty() -> "Universal"
                apkInfo.supportedAbis.size == 1 -> apkInfo.supportedAbis.first()
                else -> "${apkInfo.supportedAbis.first()} +${apkInfo.supportedAbis.size - 1}"
            }
            InfoChip(
                label = abiLabel,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Memory,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                onClick = { onExpandSection(ApkDetailSection.INFO) },
            )
        }
        if (apkInfo.permissions.isNotEmpty()) {
            InfoChip(
                label = stringResource(R.string.apk_info_section_permissions, apkInfo.permissions.size),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                onClick = { onExpandSection(ApkDetailSection.PERMISSIONS) },
            )
        }
        if (isExpanded && (apkInfo.versionName.isNotBlank() || apkInfo.versionCode > 0L)) {
            InfoChip(
                label = VersionDisplayFormatter.format(
                    versionName = apkInfo.versionName,
                    versionCode = apkInfo.versionCode,
                    prefixV = true,
                ),
            )
        }
        if (apkInfo.splitCount > 1) {
            val savedBytes = apkInfo.savedSplitsSizeBytes
            val splitLabel = if (savedBytes > 0L) {
                "${stringResource(R.string.apk_info_splits_count, apkInfo.splitCount)} (-${Formatter.formatShortFileSize(context, savedBytes)})"
            } else {
                stringResource(R.string.apk_info_splits_count, apkInfo.splitCount)
            }
            InfoChip(
                label = splitLabel,
                onClick = { onExpandSection(ApkDetailSection.SPLITS_OBB) },
            )
        }
        if (apkInfo.obbFileNames.isNotEmpty()) {
            InfoChip(
                label = "OBB: ${apkInfo.obbFileNames.size}",
                onClick = { onExpandSection(ApkDetailSection.SPLITS_OBB) },
            )
        }
    }
}
