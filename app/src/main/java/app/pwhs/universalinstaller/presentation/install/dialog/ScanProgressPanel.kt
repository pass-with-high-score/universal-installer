package app.pwhs.universalinstaller.presentation.install.dialog

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pwhs.core.domain.model.VtScanPhase
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.model.VtResult
import app.pwhs.universalinstaller.domain.model.VtStatus
import app.pwhs.universalinstaller.ui.theme.LocalExtendedColors

@Composable
internal fun ScanProgressPanel(
    vt: VtResult?,
    sha256: String,
    fileSizeBytes: Long,
    statusLabel: String,
    statusColor: Color,
    barColor: Color,
    showStepHeader: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val inProgress = vt.isScanInProgress()
    val hasSha256 = sha256.isNotBlank()
    val uiProgress = computeScanUiProgress(vt, hasSha256)
    val animatedProgress by animateFloatAsState(
        targetValue = uiProgress.fraction,
        animationSpec = ProgressIndicatorDefaults.ProgressAnimationSpec,
        label = "VirusScanLinearProgress",
    )
    val isClean = vt?.status == VtStatus.CLEAN
    val isFlagged = vt?.status == VtStatus.MALICIOUS || vt?.status == VtStatus.SUSPICIOUS

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = statusColor,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.width(8.dp))
            if (showStepHeader && inProgress) {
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
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = "${(animatedProgress * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50)),
            color = barColor,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            strokeCap = StrokeCap.Round,
        )

        if (inProgress) {
            val eta = rememberLiveScanEta(
                vt = vt,
                hasSha256 = hasSha256,
                fileSizeBytes = fileSizeBytes,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = formatScanEtaLabel(eta),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val currentStep = uiProgress.stepIndex
                val allDone = isClean || isFlagged

                fun stateFor(stepNumber: Int): ScanStepVisualState = when {
                    allDone || currentStep > stepNumber -> ScanStepVisualState.DONE
                    inProgress && currentStep == stepNumber -> ScanStepVisualState.ACTIVE
                    else -> ScanStepVisualState.PENDING
                }

                ScanStepChecklistRow(
                    label = stringResource(R.string.vt_scan_step_hashing),
                    subtitle = if (hasSha256) sha256.take(16) + "…" else null,
                    state = stateFor(1),
                )
                ScanStepChecklistRow(
                    label = stringResource(R.string.vt_scan_step_lookup),
                    subtitle = if (vt?.scanPhase == VtScanPhase.FALLBACK) {
                        stringResource(R.string.vt_scan_step_fallback)
                    } else null,
                    state = stateFor(2),
                )
                if (uiProgress.isDeepScan) {
                    ScanStepChecklistRow(
                        label = if (vt?.status == VtStatus.UPLOADING && vt.uploadProgress > 0) {
                            stringResource(R.string.vt_scan_step_upload_progress, vt.uploadProgress)
                        } else {
                            stringResource(R.string.vt_scan_step_upload)
                        },
                        subtitle = null,
                        state = stateFor(3),
                    )
                    ScanStepChecklistRow(
                        label = stringResource(R.string.vt_scan_step_analyzing),
                        subtitle = vt?.stageDescription?.takeIf {
                            it.isNotBlank() && stateFor(4) == ScanStepVisualState.ACTIVE
                        },
                        state = stateFor(4),
                    )
                }
            }
        }
    }
}

@Composable
private fun ScanStepChecklistRow(
    label: String,
    subtitle: String?,
    state: ScanStepVisualState,
) {
    val extendedColors = LocalExtendedColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        when (state) {
            ScanStepVisualState.DONE -> {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = extendedColors.success,
                    modifier = Modifier.size(18.dp),
                )
            }
            ScanStepVisualState.ACTIVE -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            ScanStepVisualState.PENDING -> {
                Icon(
                    imageVector = Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (state == ScanStepVisualState.ACTIVE) FontWeight.SemiBold else FontWeight.Normal,
                color = when (state) {
                    ScanStepVisualState.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    else -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
