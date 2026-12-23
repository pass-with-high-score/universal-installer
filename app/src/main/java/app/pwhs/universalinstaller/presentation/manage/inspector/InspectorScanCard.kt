package app.pwhs.universalinstaller.presentation.manage.inspector

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pwhs.core.R as CoreR
import app.pwhs.core.domain.model.VtResult
import app.pwhs.core.domain.model.VtStatus
import app.pwhs.core.domain.scanner.ScannerProviderId
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.ui.theme.LocalExtendedColors

@Composable
internal fun VirusTotalActionCard(
    vtResult: VtResult?,
    activeScannerId: ScannerProviderId = ScannerProviderId.VIRUSDETEC,
    onScan: () -> Unit,
    onOpenReport: () -> Unit,
) {
    val extended = LocalExtendedColors.current
    val status = vtResult?.status
    val hasVtEngines = vtResult != null && vtResult.report == null && vtResult.engineResults.isNotEmpty()
    val isVirusTotal = hasVtEngines || activeScannerId == ScannerProviderId.VIRUSTOTAL
    val engineName = if (isVirusTotal) {
        stringResource(R.string.setting_scanner_virustotal_title)
    } else {
        "AppShield"
    }
    val isScanning = status in setOf(
        VtStatus.SCANNING,
        VtStatus.UPLOADING,
        VtStatus.QUEUED,
        VtStatus.ANALYZING,
    )
    val isThreat = status == VtStatus.MALICIOUS || status == VtStatus.SUSPICIOUS
    val isClean = status == VtStatus.CLEAN && vtResult.isPrecheckOnly.not()
    val hasReport = isClean || isThreat
    val isQuotaOrKeyBlocked = status in setOf(
        VtStatus.RATE_LIMITED,
        VtStatus.NO_API_KEY,
        VtStatus.INVALID_API_KEY,
    )
    val engineLogoRes = if (isVirusTotal) {
        CoreR.drawable.ic_virustotal_logo
    } else {
        CoreR.drawable.ic_virusdetec_logo
    }
    val bg = when {
        isScanning -> MaterialTheme.colorScheme.secondaryContainer
        isThreat -> MaterialTheme.colorScheme.errorContainer
        isClean -> MaterialTheme.colorScheme.primaryContainer
        isQuotaOrKeyBlocked || status == VtStatus.ERROR || status == VtStatus.TOO_LARGE -> extended.warningContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val fg = when {
        isScanning -> MaterialTheme.colorScheme.onSecondaryContainer
        isThreat -> MaterialTheme.colorScheme.onErrorContainer
        isClean -> MaterialTheme.colorScheme.onPrimaryContainer
        isQuotaOrKeyBlocked || status == VtStatus.ERROR || status == VtStatus.TOO_LARGE -> extended.warning
        else -> MaterialTheme.colorScheme.onSurface
    }
    val subtitle = when {
        isScanning -> stringResource(R.string.inspector_vt_scanning)
        isThreat -> stringResource(R.string.inspector_vt_threats, vtResult.malicious + vtResult.suspicious)
        isClean -> stringResource(R.string.inspector_vt_clean)
        status == VtStatus.NO_API_KEY -> stringResource(R.string.apk_info_vt_no_api_key)
        status == VtStatus.INVALID_API_KEY -> stringResource(R.string.apk_info_vt_invalid_key)
        status == VtStatus.RATE_LIMITED ->
            vtResult.errorMessage.takeIf { it.isNotBlank() } ?: stringResource(R.string.apk_info_vt_desc_rate_limited_default)
        status == VtStatus.ERROR || status == VtStatus.TOO_LARGE ->
            vtResult.errorMessage.takeIf { it.isNotBlank() } ?: stringResource(R.string.inspector_vt_card_idle, engineName)
        else -> stringResource(R.string.inspector_vt_card_idle, engineName)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = bg),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(
                    painter = painterResource(engineLogoRes),
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.inspector_vt_card_title, engineName),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = fg,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = (if (status == null) MaterialTheme.colorScheme.onSurfaceVariant else fg).copy(alpha = 0.85f),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                when {
                    isScanning -> {
                        Button(onClick = onOpenReport, shape = RoundedCornerShape(10.dp)) {
                            Text(stringResource(R.string.inspector_vt_btn_view))
                        }
                    }
                    hasReport -> {
                        TextButton(onClick = onScan, shape = RoundedCornerShape(10.dp)) {
                            Text(stringResource(R.string.inspector_vt_btn_retry))
                        }
                        Button(onClick = onOpenReport, shape = RoundedCornerShape(10.dp)) {
                            Text(stringResource(R.string.inspector_vt_btn_view))
                        }
                    }
                    isQuotaOrKeyBlocked -> {
                        TextButton(onClick = onScan, shape = RoundedCornerShape(10.dp)) {
                            Text(stringResource(R.string.inspector_vt_btn_retry))
                        }
                        Button(onClick = onOpenReport, shape = RoundedCornerShape(10.dp)) {
                            Text(stringResource(R.string.inspector_vt_btn_unlock))
                        }
                    }
                    else -> {
                        Button(onClick = onScan, shape = RoundedCornerShape(10.dp)) {
                            Text(stringResource(R.string.inspector_vt_btn_scan, engineName))
                        }
                    }
                }
            }
        }
    }
}
