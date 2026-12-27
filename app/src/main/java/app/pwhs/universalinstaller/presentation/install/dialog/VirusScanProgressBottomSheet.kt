package app.pwhs.universalinstaller.presentation.install.dialog

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import kotlinx.coroutines.flow.map
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.model.ApkInfo
import app.pwhs.universalinstaller.domain.model.VtStatus
import app.pwhs.universalinstaller.ui.theme.LocalExtendedColors
import kotlinx.coroutines.delay
import app.pwhs.universalinstaller.presentation.composable.AppModalBottomSheet

/**
 * Dedicated BottomSheet showing live virus scan progress with a LinearProgressIndicator
 * and a step-by-step checklist. Shown when the user taps the scan card, triggers a deep scan,
 * or taps Install while a security scan is still running.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VirusScanProgressBottomSheet(
    apkInfo: ApkInfo,
    pendingInstall: Boolean,
    onDismiss: () -> Unit,
    onProceedInstall: () -> Unit,
    onViewDetails: () -> Unit,
    onRetryScan: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val extendedColors = LocalExtendedColors.current
    val vt = apkInfo.vtResult
    val inProgress = vt.isScanInProgress()
    val hasSha256 = apkInfo.sha256.isNotBlank()
    val uiProgress = computeScanUiProgress(vt, hasSha256)

    val isClean = vt?.status == VtStatus.CLEAN
    val isFlagged = vt?.status == VtStatus.MALICIOUS || vt?.status == VtStatus.SUSPICIOUS
    val isError = vt?.status in setOf(
        VtStatus.ERROR,
        VtStatus.TOO_LARGE,
        VtStatus.RATE_LIMITED,
        VtStatus.NO_API_KEY,
        VtStatus.INVALID_API_KEY,
    )

    // Auto-proceed to install shortly after scan finishes clean when opened from Install button.
    LaunchedEffect(pendingInstall, vt?.status) {
        if (pendingInstall && vt?.status == VtStatus.CLEAN) {
            delay(500)
            onProceedInstall()
        }
    }

    AppModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
        ) {
            // ── Header ──
            val context = LocalContext.current
            val primaryScanner by remember(context) {
                context.dataStore.data.map { SharedPrefsKeys.getPrimaryScannerId(it) }
            }.collectAsState(initial = "virusdetec")
            val useVirusTotal = primaryScanner == "virustotal"
            val brandLogoRes = if (useVirusTotal) {
                app.pwhs.core.R.drawable.ic_virustotal_logo
            } else {
                app.pwhs.core.R.drawable.ic_virusdetec_logo
            }
            val brandName = if (useVirusTotal) "VirusTotal" else "AppShield"

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (!useVirusTotal) {
                    val iconRes = when {
                        inProgress -> app.pwhs.core.R.drawable.ic_shield_scanning
                        isClean -> app.pwhs.core.R.drawable.ic_shield_safe
                        vt?.status == VtStatus.MALICIOUS -> app.pwhs.core.R.drawable.ic_shield_danger
                        vt?.status == VtStatus.SUSPICIOUS || isError -> app.pwhs.core.R.drawable.ic_shield_warning
                        vt?.status == VtStatus.NOT_FOUND -> app.pwhs.core.R.drawable.ic_shield_unknown
                        else -> app.pwhs.core.R.drawable.ic_shield_ready
                    }
                    Image(
                        painter = painterResource(iconRes),
                        contentDescription = brandName,
                        modifier = Modifier.size(44.dp),
                    )
                } else if (!isClean && !isFlagged && !isError) {
                    Image(
                        painter = painterResource(brandLogoRes),
                        contentDescription = brandName,
                        modifier = Modifier.size(44.dp),
                    )
                } else {
                    val (iconBg, iconTint, iconVector) = when {
                        isClean -> Triple(
                            extendedColors.success.copy(alpha = 0.14f),
                            extendedColors.success,
                            Icons.Rounded.GppGood,
                        )
                        isFlagged -> Triple(
                            MaterialTheme.colorScheme.errorContainer,
                            MaterialTheme.colorScheme.error,
                            Icons.Rounded.Warning,
                        )
                        else -> Triple(
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                            MaterialTheme.colorScheme.error,
                            Icons.Rounded.ErrorOutline,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(iconBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = iconVector,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.vt_scan_sheet_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = apkInfo.appName.ifBlank { apkInfo.packageName },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isClean || isFlagged || isError) {
                            Text(
                                text = "·",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Image(
                                painter = painterResource(brandLogoRes),
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = brandName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }

                if (inProgress) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = stringResource(
                                R.string.vt_scan_step_counter,
                                uiProgress.stepIndex,
                                uiProgress.totalSteps,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // ── Linear Progress Bar + ETA + Step Checklist ──
            val statusLabel = when {
                inProgress -> activeScanStepLabel(vt, hasSha256)
                isClean && pendingInstall -> stringResource(R.string.vt_scan_sheet_clean_proceeding)
                isClean -> stringResource(R.string.apk_info_vt_clean)
                isFlagged -> stringResource(
                    R.string.apk_info_vt_chip_flagged,
                    (vt?.malicious ?: 0) + (vt?.suspicious ?: 0),
                )
                vt?.status == VtStatus.NOT_FOUND -> stringResource(R.string.apk_info_vt_not_found)
                else -> resolveVtErrorMessage(vt?.errorMessage)
            }
            val statusColor = when {
                isClean -> extendedColors.success
                isFlagged || isError -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurface
            }
            val barColor = when {
                isClean -> extendedColors.success
                isFlagged || isError -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.primary
            }

            ScanProgressPanel(
                vt = vt,
                sha256 = apkInfo.sha256,
                fileSizeBytes = apkInfo.fileSizeBytes,
                statusLabel = statusLabel,
                statusColor = statusColor,
                barColor = barColor,
                showStepHeader = false,
            )

            Spacer(modifier = Modifier.height(20.dp))

            // ── Action Buttons ──
            when {
                inProgress && pendingInstall -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.dialog_cancel_btn))
                        }
                        OutlinedButton(
                            onClick = onProceedInstall,
                            modifier = Modifier.weight(1.4f),
                        ) {
                            Text(
                                text = stringResource(R.string.vt_scan_sheet_skip_install),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                inProgress -> {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.vt_scan_sheet_run_background))
                    }
                }
                isFlagged -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onViewDetails()
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.apk_info_vt_view_details), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Button(
                            onClick = onProceedInstall,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                        ) {
                            Text(stringResource(R.string.vt_scan_sheet_install_now), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                isError -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = onRetryScan,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.dialog_failed_retry))
                        }
                        if (pendingInstall) {
                            Button(
                                onClick = onProceedInstall,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(R.string.vt_scan_sheet_install_now))
                            }
                        } else {
                            Button(
                                onClick = onDismiss,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(R.string.dialog_cancel_btn))
                            }
                        }
                    }
                }
                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (vt != null && vt.status == VtStatus.CLEAN) {
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onViewDetails()
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(R.string.apk_info_vt_view_details), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Button(
                            onClick = if (pendingInstall) onProceedInstall else onDismiss,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = if (pendingInstall) stringResource(R.string.vt_scan_sheet_install_now)
                                else stringResource(android.R.string.ok),
                            )
                        }
                    }
                }
            }
        }
    }
}
