package app.pwhs.universalinstaller.presentation.install

import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Dangerous
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import app.pwhs.universalinstaller.presentation.install.util.VersionDisplayFormatter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.pwhs.core.domain.scanner.impl.VirusDetecScanner
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.model.ApkInfo
import app.pwhs.universalinstaller.domain.model.VtStatus
import app.pwhs.universalinstaller.ui.theme.LocalExtendedColors

@Composable
internal fun EntryRow(
    entry: BatchApkEntry,
    vtDisabled: Boolean,
    onToggle: () -> Unit,
    onDetail: () -> Unit,
    onScan: () -> Unit,
    onOpenSecurityDetail: () -> Unit,
) {
    val context = LocalContext.current
    val failed = entry.parseError != null
    val warning = entry.conflictLabel != null
    val isMalicious = entry.apkInfo.vtResult?.status == VtStatus.MALICIOUS
    val rowColor = when {
        failed || isMalicious -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
        warning -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f)
        entry.selected -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = !failed) { onToggle() },
        color = rowColor,
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(28.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (failed) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Icon(
                        imageVector = if (entry.selected) Icons.Rounded.CheckBox
                        else Icons.Rounded.CheckBoxOutlineBlank,
                        contentDescription = null,
                        tint = if (entry.selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))

            val icon = entry.apkInfo.icon
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center,
            ) {
                if (icon != null) {
                    Image(
                        bitmap = icon.toBitmap(96, 96).asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.size(44.dp),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Android,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = entry.apkInfo.appName.ifBlank {
                        entry.fileName.substringBeforeLast('.')
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when {
                        failed -> entry.parseError
                        warning -> "${entry.conflictLabel} · ${entry.apkInfo.packageName}"
                        else -> entry.apkInfo.packageName
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        failed -> MaterialTheme.colorScheme.error
                        warning -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                AnimatedVisibility(visible = !failed, enter = fadeIn(), exit = fadeOut()) {
                    val detail = buildList {
                        val verText = if (entry.apkInfo.isUpdateInstalled) {
                            val oldVer = VersionDisplayFormatter.format(
                                versionName = entry.apkInfo.installedVersionName,
                                versionCode = entry.apkInfo.installedVersionCode,
                                prefixV = true,
                                fallbackWhenBlank = "?",
                            )
                            val newVer = VersionDisplayFormatter.format(
                                versionName = entry.apkInfo.versionName,
                                versionCode = entry.apkInfo.versionCode,
                                prefixV = true,
                                fallbackWhenBlank = "?",
                            )
                            "$oldVer → $newVer"
                        } else {
                            VersionDisplayFormatter.format(
                                versionName = entry.apkInfo.versionName,
                                versionCode = entry.apkInfo.versionCode,
                                prefixV = true,
                            )
                        }
                        if (verText.isNotBlank()) add(verText)
                        if (entry.apkInfo.fileSizeBytes > 0) {
                            add(Formatter.formatShortFileSize(context, entry.apkInfo.fileSizeBytes))
                        }
                        if (entry.apkInfo.splitCount > 1) add("${entry.apkInfo.splitCount} splits")
                    }.joinToString(" · ")
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!failed && !vtDisabled) {
                    BatchEntrySecurityRow(
                        apkInfo = entry.apkInfo,
                        onScan = onScan,
                        onOpenSecurityDetail = onOpenSecurityDetail,
                    )
                }
            }

            if (!failed) {
                Spacer(Modifier.width(4.dp))
                IconButton(
                    onClick = onDetail,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = stringResource(R.string.dialog_tab_info),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BatchEntrySecurityRow(
    apkInfo: ApkInfo,
    onScan: () -> Unit,
    onOpenSecurityDetail: () -> Unit,
) {
    val vt = apkInfo.vtResult
    val status = vt?.status
    val extendedColors = LocalExtendedColors.current
    val isPrecheckClean = status == VtStatus.CLEAN && vt.isPrecheckOnly
    val isTooLargeForDeepScan = apkInfo.fileSizeBytes > VirusDetecScanner.MAX_FILE_SIZE_BYTES

    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        when (status) {
            VtStatus.SCANNING,
            VtStatus.UPLOADING,
            VtStatus.QUEUED,
            VtStatus.ANALYZING -> {
                val label = when (status) {
                    VtStatus.UPLOADING -> stringResource(R.string.apk_info_vt_uploading, vt.uploadProgress)
                    VtStatus.QUEUED -> stringResource(R.string.apk_info_vt_queued)
                    VtStatus.ANALYZING -> stringResource(R.string.apk_info_vt_analyzing)
                    else -> stringResource(R.string.apk_info_vt_chip_scanning)
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpenSecurityDetail() }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 1.5.dp,
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            VtStatus.CLEAN -> {
                if (isPrecheckClean) {
                    if (isTooLargeForDeepScan) {
                        SecurityStatusText(
                            icon = Icons.Rounded.Warning,
                            label = stringResource(R.string.apk_info_vt_chip_precheck_too_large),
                            tint = extendedColors.warning,
                            onClick = onOpenSecurityDetail,
                        )
                    } else {
                        SecurityStatusText(
                            icon = Icons.Rounded.Shield,
                            label = stringResource(R.string.apk_info_vt_chip_clean),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            onClick = onOpenSecurityDetail,
                        )
                        InlineScanPill(
                            icon = Icons.Rounded.CloudUpload,
                            label = stringResource(R.string.apk_info_vt_btn_deep_scan),
                            onClick = onScan,
                        )
                    }
                } else {
                    SecurityStatusText(
                        icon = Icons.Rounded.GppGood,
                        label = stringResource(R.string.apk_info_vt_chip_clean),
                        tint = extendedColors.success,
                        onClick = onOpenSecurityDetail,
                    )
                }
            }

            VtStatus.MALICIOUS -> SecurityStatusText(
                icon = Icons.Rounded.Dangerous,
                label = stringResource(R.string.apk_info_vt_chip_flagged, vt.malicious.coerceAtLeast(1)),
                tint = MaterialTheme.colorScheme.error,
                onClick = onOpenSecurityDetail,
            )

            VtStatus.SUSPICIOUS -> SecurityStatusText(
                icon = Icons.Rounded.Warning,
                label = stringResource(R.string.apk_info_vt_suspicious, vt.suspicious.coerceAtLeast(1)),
                tint = extendedColors.warning,
                onClick = onOpenSecurityDetail,
            )

            VtStatus.NOT_FOUND -> {
                InlineScanPill(
                    icon = Icons.Rounded.CloudUpload,
                    label = stringResource(R.string.apk_info_vt_btn_upload_and_scan),
                    onClick = onScan,
                )
            }

            VtStatus.ERROR -> {
                SecurityStatusText(
                    icon = Icons.Rounded.ErrorOutline,
                    label = stringResource(R.string.apk_info_vt_error),
                    tint = MaterialTheme.colorScheme.error,
                    onClick = onOpenSecurityDetail,
                )
                InlineScanPill(
                    icon = Icons.Rounded.Refresh,
                    label = stringResource(R.string.dialog_failed_retry),
                    onClick = onScan,
                )
            }

            VtStatus.RATE_LIMITED -> SecurityStatusText(
                icon = Icons.Rounded.Warning,
                label = stringResource(R.string.apk_info_vt_chip_rate_limited),
                tint = extendedColors.warning,
                onClick = onOpenSecurityDetail,
            )

            VtStatus.INVALID_API_KEY -> SecurityStatusText(
                icon = Icons.Rounded.Warning,
                label = stringResource(R.string.apk_info_vt_chip_invalid_key),
                tint = extendedColors.warning,
                onClick = onOpenSecurityDetail,
            )

            VtStatus.NO_API_KEY -> SecurityStatusText(
                icon = Icons.Rounded.Warning,
                label = stringResource(R.string.apk_info_vt_chip_need_key),
                tint = extendedColors.warning,
                onClick = onOpenSecurityDetail,
            )

            VtStatus.TOO_LARGE -> SecurityStatusText(
                icon = Icons.Rounded.Warning,
                label = stringResource(R.string.apk_info_vt_too_large, vt.errorMessage.orEmpty()),
                tint = extendedColors.warning,
                onClick = onOpenSecurityDetail,
            )

            null -> InlineScanPill(
                icon = Icons.Rounded.Radar,
                label = stringResource(R.string.scan_virustotal_btn),
                onClick = onScan,
            )
        }
    }
}

@Composable
private fun SecurityStatusText(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun InlineScanPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable { onClick() },
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
