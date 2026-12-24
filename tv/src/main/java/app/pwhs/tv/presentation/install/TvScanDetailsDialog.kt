package app.pwhs.tv.presentation.install

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import app.pwhs.core.domain.model.Finding
import app.pwhs.core.domain.model.SeverityLevel
import app.pwhs.core.domain.model.VtEngineResult
import app.pwhs.core.domain.model.VtResult
import app.pwhs.core.domain.model.VtStatus
import app.pwhs.tv.R

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvScanDetailsDialog(
    vtResult: VtResult,
    onDismiss: () -> Unit,
    reportMd5: String = "",
    reportFileSize: Long = 0L,
    reportSampleUri: Uri? = null,
    reportVersionName: String = "",
    reportVersionCode: Long = 0L,
) {
    val closeFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    var showReportFp by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { runCatching { closeFocus.requestFocus() } }

    val isThreat = vtResult.status == VtStatus.MALICIOUS || vtResult.status == VtStatus.SUSPICIOUS
    val isClean = vtResult.status == VtStatus.CLEAN && !vtResult.isPrecheckOnly
    val report = vtResult.report
    val sha256 = report?.sha256?.takeIf { it.isNotBlank() } ?: vtResult.analysisId
    val findings = report?.findings.orEmpty()
    val flaggedEngines = remember(vtResult.engineResults) {
        vtResult.engineResults.filter {
            it.category.equals("malicious", ignoreCase = true) ||
                it.category.equals("suspicious", ignoreCase = true)
        }
    }

    val accentColor = when {
        isThreat -> MaterialTheme.colorScheme.error
        isClean -> Color(0xFF4CAF50)
        else -> MaterialTheme.colorScheme.primary
    }

    if (showReportFp && sha256.isNotBlank()) {
        TvReportFalsePositiveDialog(
            sha256 = sha256,
            packageName = report?.packageName.orEmpty(),
            appName = report?.appName.orEmpty(),
            md5 = reportMd5,
            versionName = reportVersionName.ifBlank { report?.versionName.orEmpty() },
            versionCode = if (reportVersionCode > 0L) reportVersionCode else (report?.versionCode ?: 0L),
            fileSize = reportFileSize,
            vtResult = vtResult,
            sampleUri = reportSampleUri,
            onDismiss = { showReportFp = false },
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 560.dp, max = 680.dp)
                .heightIn(max = 580.dp),
            shape = RoundedCornerShape(28.dp),
            colors = SurfaceDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
        ) {
            Column(modifier = Modifier.padding(28.dp)) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(accentColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = when {
                                isThreat -> Icons.Rounded.Warning
                                isClean -> Icons.Rounded.GppGood
                                else -> Icons.Rounded.Security
                            },
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.tv_vt_details_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val subtitle = when {
                            vtResult.status == VtStatus.MALICIOUS ->
                                stringResource(R.string.tv_vt_status_malicious, vtResult.malicious.coerceAtLeast(1))
                            vtResult.status == VtStatus.SUSPICIOUS ->
                                stringResource(R.string.tv_vt_status_suspicious, vtResult.suspicious.coerceAtLeast(1))
                            isClean -> stringResource(R.string.tv_vt_status_clean)
                            else -> report?.verdict?.name ?: vtResult.status.name
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = accentColor,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (report != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(accentColor.copy(alpha = 0.16f))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.tv_vt_risk_score, report.riskScore),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = accentColor,
                            )
                        }
                    }
                }

                // Summary pills (counts / SHA-256)
                if (sha256.isNotBlank() || vtResult.engineResults.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (vtResult.malicious > 0) {
                            StatPill(
                                label = stringResource(R.string.tv_vt_stat_malicious, vtResult.malicious),
                                bg = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                                fg = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (vtResult.suspicious > 0) {
                            StatPill(
                                label = stringResource(R.string.tv_vt_stat_suspicious, vtResult.suspicious),
                                bg = Color(0xFFFF8B14).copy(alpha = 0.2f),
                                fg = Color(0xFFFFB74D),
                            )
                        }
                        val cleanTotal = vtResult.harmless + vtResult.undetected
                        if (cleanTotal > 0) {
                            StatPill(
                                label = stringResource(R.string.tv_vt_stat_clean, cleanTotal),
                                bg = Color(0xFF4CAF50).copy(alpha = 0.16f),
                                fg = Color(0xFF81C784),
                            )
                        }
                        if (sha256.isNotBlank()) {
                            Text(
                                text = "SHA-256: ${sha256.take(16)}…",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Bounded scrollable list: works with mouse wheel, touch drag, and D-pad Up/Down.
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (findings.isNotEmpty()) {
                        items(findings, key = { "${it.scanner}:${it.ruleId}:${it.title}" }) { finding ->
                            FindingRow(finding = finding)
                        }
                    } else if (flaggedEngines.isNotEmpty()) {
                        items(flaggedEngines, key = { "vt:${it.engineName}" }) { engine ->
                            EngineDetectionRow(engine = engine)
                        }
                    }

                    if (findings.isEmpty() && flaggedEngines.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                                    .padding(18.dp),
                            ) {
                                Text(
                                    text = stringResource(
                                        if (isClean) R.string.tv_vt_details_clean_empty
                                        else R.string.tv_vt_details_no_breakdown
                                    ),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                val btnShape = RoundedCornerShape(14.dp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (isThreat && sha256.isNotBlank()) {
                        Button(
                            onClick = { showReportFp = true },
                            modifier = Modifier.weight(1.2f).clip(btnShape),
                            shape = ButtonDefaults.shape(btnShape),
                            colors = ButtonDefaults.colors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Flag,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    text = stringResource(R.string.tv_vt_report_fp_btn),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .clip(btnShape)
                            .focusRequester(closeFocus),
                        shape = ButtonDefaults.shape(btnShape),
                        colors = ButtonDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text(
                            text = stringResource(R.string.tv_dialog_btn_done),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatPill(label: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun FindingRow(finding: Finding) {
    var focused by remember { mutableStateOf(false) }
    val (badgeBg, badgeFg) = when (finding.severity) {
        SeverityLevel.CRITICAL -> Color(0xFFD32F2F).copy(alpha = 0.25f) to Color(0xFFFF8A80)
        SeverityLevel.HIGH -> Color(0xFFF44336).copy(alpha = 0.20f) to Color(0xFFFF8A80)
        SeverityLevel.MEDIUM -> Color(0xFFFF8B14).copy(alpha = 0.22f) to Color(0xFFFFB74D)
        SeverityLevel.LOW -> Color(0xFF42A5F5).copy(alpha = 0.20f) to Color(0xFF90CAF9)
        SeverityLevel.INFO -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (focused) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            )
            .then(
                if (focused) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, shape)
                else Modifier
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .padding(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(badgeBg)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = finding.severity.name,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg,
                    )
                }
                Text(
                    text = finding.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
            if (finding.description.isNotBlank()) {
                Text(
                    text = finding.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val evidence = finding.evidence
            if (!evidence.isNullOrBlank()) {
                Text(
                    text = evidence,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun EngineDetectionRow(engine: VtEngineResult) {
    var focused by remember { mutableStateOf(false) }
    val isMalicious = engine.category.equals("malicious", ignoreCase = true)
    val badgeFg = if (isMalicious) Color(0xFFFF8A80) else Color(0xFFFFB74D)
    val shape = RoundedCornerShape(12.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (focused) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            )
            .then(
                if (focused) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, shape)
                else Modifier
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = engine.engineName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = engine.result?.takeIf { it.isNotBlank() } ?: engine.category,
                style = MaterialTheme.typography.bodyMedium,
                color = badgeFg,
            )
        }
    }
}
