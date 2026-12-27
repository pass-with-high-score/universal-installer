package app.pwhs.universalinstaller.wearos.presentation.detail

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import app.pwhs.core.R as CoreR
import app.pwhs.core.domain.model.Finding
import app.pwhs.core.domain.model.ScanReport
import app.pwhs.core.domain.model.SeverityLevel
import app.pwhs.core.domain.model.Verdict
import app.pwhs.core.domain.model.VtResult
import app.pwhs.core.domain.model.VtStatus
import app.pwhs.universalinstaller.wearos.R
import app.pwhs.universalinstaller.wearos.presentation.component.ThinProgressBar
import app.pwhs.universalinstaller.wearos.presentation.theme.UniversalInstallerTheme

@Composable
fun WearSecurityScanCard(
    result: VtResult?,
    onUploadAndScan: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    transformation: SurfaceTransformation? = null,
) {
    if (result == null) return

    val colors = MaterialTheme.colorScheme
    val (containerColor, contentColor) = when (result.status) {
        VtStatus.MALICIOUS -> colors.errorContainer to colors.onErrorContainer
        VtStatus.SUSPICIOUS -> colors.tertiaryContainer to colors.onTertiaryContainer
        VtStatus.CLEAN -> colors.primaryContainer.copy(alpha = 0.35f) to colors.onSurface
        else -> colors.surfaceContainer to colors.onSurface
    }

    val accentColor = when (result.status) {
        VtStatus.MALICIOUS -> colors.onErrorContainer
        VtStatus.SUSPICIOUS -> colors.onTertiaryContainer
        VtStatus.CLEAN -> colors.primary
        else -> colors.onSurfaceVariant
    }

    val isBusy = result.status == VtStatus.SCANNING ||
        result.status == VtStatus.QUEUED ||
        result.status == VtStatus.ANALYZING
    val isUploading = result.status == VtStatus.UPLOADING

    val titleText = when (result.status) {
        VtStatus.SCANNING -> stringResource(R.string.wear_scan_checking)
        VtStatus.UPLOADING -> stringResource(R.string.wear_scan_uploading, result.uploadProgress.coerceIn(0, 100))
        VtStatus.QUEUED, VtStatus.ANALYZING -> stringResource(R.string.wear_scan_analyzing)
        VtStatus.CLEAN -> stringResource(R.string.wear_scan_safe)
        VtStatus.SUSPICIOUS -> stringResource(R.string.wear_scan_suspicious)
        VtStatus.MALICIOUS -> stringResource(R.string.wear_scan_malicious)
        VtStatus.NOT_FOUND -> stringResource(R.string.wear_scan_not_found)
        VtStatus.RATE_LIMITED -> stringResource(R.string.wear_scan_rate_limited)
        VtStatus.ERROR, VtStatus.TOO_LARGE, VtStatus.NO_API_KEY, VtStatus.INVALID_API_KEY ->
            stringResource(R.string.wear_scan_error)
    }

    val showUploadBtn = result.status == VtStatus.NOT_FOUND ||
        (result.isPrecheckOnly && result.status in setOf(VtStatus.CLEAN, VtStatus.SUSPICIOUS, VtStatus.MALICIOUS))
    val showRetryBtn = result.status == VtStatus.ERROR
    val topFindings = result.report?.findings?.take(2).orEmpty()
    val riskScore = result.report?.riskScore ?: 0

    Card(
        onClick = {},
        enabled = false,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        transformation = transformation,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    val shieldRes = when {
                        result.status == VtStatus.CLEAN && !result.isPrecheckOnly -> CoreR.drawable.ic_shield_safe
                        result.status == VtStatus.MALICIOUS -> CoreR.drawable.ic_shield_danger
                        result.status == VtStatus.SUSPICIOUS ||
                            result.status == VtStatus.RATE_LIMITED ||
                            result.status == VtStatus.TOO_LARGE ||
                            result.status == VtStatus.ERROR ||
                            result.status == VtStatus.NO_API_KEY ||
                            result.status == VtStatus.INVALID_API_KEY -> CoreR.drawable.ic_shield_warning
                        result.status == VtStatus.NOT_FOUND -> CoreR.drawable.ic_shield_unknown
                        else -> CoreR.drawable.ic_shield_ready
                    }
                    Image(
                        painter = painterResource(shieldRes),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.labelMedium,
                    color = contentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }

            if (isUploading) {
                ThinProgressBar(
                    progress = (result.uploadProgress.coerceIn(0, 100)) / 100f,
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.primary,
                )
            }

            if (isBusy && result.stageDescription.isNotBlank()) {
                Text(
                    text = result.stageDescription,
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (riskScore > 0 && result.status in setOf(VtStatus.CLEAN, VtStatus.SUSPICIOUS, VtStatus.MALICIOUS)) {
                Text(
                    text = stringResource(R.string.wear_scan_risk_score, riskScore),
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                )
            }

            topFindings.forEach { finding ->
                Text(
                    text = "• ${finding.title}",
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (result.isPrecheckOnly && result.status in setOf(VtStatus.CLEAN, VtStatus.SUSPICIOUS, VtStatus.MALICIOUS)) {
                Text(
                    text = stringResource(R.string.wear_scan_precheck_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (showUploadBtn) {
                FilledTonalButton(
                    onClick = onUploadAndScan,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 36.dp),
                    label = {
                        Text(
                            text = stringResource(R.string.wear_scan_upload_btn),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            } else if (showRetryBtn) {
                FilledTonalButton(
                    onClick = onRetry,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 36.dp),
                    label = {
                        Text(
                            text = stringResource(R.string.retry),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
    }
}

@WearPreviewDevices
@Composable
private fun WearSecurityScanCardCleanPreview() {
    UniversalInstallerTheme {
        WearSecurityScanCard(
            result = VtResult(status = VtStatus.CLEAN, isPrecheckOnly = true),
            onUploadAndScan = {},
            onRetry = {},
        )
    }
}

@WearPreviewDevices
@Composable
private fun WearSecurityScanCardMaliciousPreview() {
    UniversalInstallerTheme {
        WearSecurityScanCard(
            result = VtResult(
                status = VtStatus.MALICIOUS,
                report = ScanReport(
                    sha256 = "abc",
                    verdict = Verdict.MALICIOUS,
                    riskScore = 92,
                    findings = listOf(
                        Finding(
                            scanner = "appshield",
                            ruleId = "r1",
                            severity = SeverityLevel.CRITICAL,
                            title = "Suspicious payload",
                            description = "Detected malicious payload signature",
                        ),
                        Finding(
                            scanner = "appshield",
                            ruleId = "r2",
                            severity = SeverityLevel.HIGH,
                            title = "Overlay abuse",
                            description = "Draws overlays over other apps",
                        ),
                    ),
                ),
            ),
            onUploadAndScan = {},
            onRetry = {},
        )
    }
}
