package app.pwhs.tv.presentation.install

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.pwhs.core.domain.model.VtResult
import app.pwhs.core.domain.model.VtStatus
import app.pwhs.tv.R

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvVirusTotalCard(
    vtResult: VtResult?,
    onUploadAndScan: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    reportMd5: String = "",
    reportFileSize: Long = 0L,
    reportSampleUri: Uri? = null,
    reportVersionName: String = "",
    reportVersionCode: Long = 0L,
) {
    if (vtResult == null) return

    val status = vtResult.status
    val isPrecheck = vtResult.isPrecheckOnly
    val isClean = status == VtStatus.CLEAN && !isPrecheck
    val isThreat = status == VtStatus.MALICIOUS || status == VtStatus.SUSPICIOUS
    val isBusy = status == VtStatus.SCANNING || status == VtStatus.UPLOADING ||
        status == VtStatus.QUEUED || status == VtStatus.ANALYZING
    val isNotFound = status == VtStatus.NOT_FOUND || isPrecheck
    val canViewDetails = isClean || isThreat
    var showDetailsDialog by remember { mutableStateOf(false) }

    if (showDetailsDialog && canViewDetails) {
        TvScanDetailsDialog(
            vtResult = vtResult,
            reportMd5 = reportMd5,
            reportFileSize = reportFileSize,
            reportSampleUri = reportSampleUri,
            reportVersionName = reportVersionName,
            reportVersionCode = reportVersionCode,
            onDismiss = { showDetailsDialog = false },
        )
    }

    val containerBg = when {
        isClean -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        isThreat -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
        status == VtStatus.ERROR || status == VtStatus.INVALID_API_KEY -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
        status == VtStatus.RATE_LIMITED || status == VtStatus.TOO_LARGE -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
    }

    val iconColor = when {
        isClean -> MaterialTheme.colorScheme.primary
        isThreat -> MaterialTheme.colorScheme.error
        status == VtStatus.ERROR || status == VtStatus.INVALID_API_KEY -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val titleText = when (status) {
        VtStatus.CLEAN -> if (isPrecheck) stringResource(R.string.tv_vt_status_not_found) else stringResource(R.string.tv_vt_status_clean)
        VtStatus.MALICIOUS -> stringResource(R.string.tv_vt_status_malicious, vtResult.malicious.coerceAtLeast(1))
        VtStatus.SUSPICIOUS -> stringResource(R.string.tv_vt_status_suspicious, vtResult.suspicious.coerceAtLeast(1))
        VtStatus.SCANNING -> stringResource(R.string.tv_vt_status_scanning)
        VtStatus.UPLOADING -> stringResource(R.string.tv_vt_status_uploading, vtResult.uploadProgress)
        VtStatus.QUEUED -> stringResource(R.string.tv_vt_status_queued)
        VtStatus.ANALYZING -> stringResource(R.string.tv_vt_status_analyzing)
        VtStatus.NOT_FOUND -> stringResource(R.string.tv_vt_status_not_found)
        VtStatus.RATE_LIMITED -> stringResource(R.string.tv_vt_status_rate_limited)
        VtStatus.TOO_LARGE -> stringResource(R.string.tv_vt_status_too_large)
        VtStatus.NO_API_KEY,
        VtStatus.INVALID_API_KEY,
        VtStatus.ERROR -> stringResource(R.string.tv_vt_status_error)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val cardContent: @Composable () -> Unit = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isBusy) {
                        Image(
                            painter = painterResource(app.pwhs.core.R.drawable.ic_shield_scanning),
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                        )
                    } else {
                        val iconRes = when {
                            isClean -> app.pwhs.core.R.drawable.ic_shield_safe
                            status == VtStatus.MALICIOUS -> app.pwhs.core.R.drawable.ic_shield_danger
                            status == VtStatus.SUSPICIOUS || status == VtStatus.RATE_LIMITED || status == VtStatus.TOO_LARGE ->
                                app.pwhs.core.R.drawable.ic_shield_warning
                            status == VtStatus.NOT_FOUND -> app.pwhs.core.R.drawable.ic_shield_unknown
                            else -> app.pwhs.core.R.drawable.ic_shield_ready
                        }
                        Image(
                            painter = painterResource(iconRes),
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                        )
                    }

                    Spacer(Modifier.width(10.dp))

                    Column {
                        Text(
                            text = titleText,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isThreat || isClean) FontWeight.Bold else FontWeight.Medium,
                            color = if (isThreat) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )

                        if ((status == VtStatus.ERROR || status == VtStatus.RATE_LIMITED ||
                                status == VtStatus.TOO_LARGE || status == VtStatus.INVALID_API_KEY) &&
                            vtResult.errorMessage.isNotBlank()
                        ) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = vtResult.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (status == VtStatus.UPLOADING) {
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { vtResult.uploadProgress / 100f },
                                modifier = Modifier
                                    .fillMaxWidth(0.8f)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp)),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            )
                        }
                    }
                }

                // Trailing action: Details chevron (when scan done), Upload (Not Found), or Retry (Error)
                if (canViewDetails) {
                    Spacer(Modifier.width(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.tv_details_action_details),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isThreat) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = if (isThreat) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else if (isNotFound) {
                    Spacer(Modifier.width(10.dp))
                    Button(
                        onClick = onUploadAndScan,
                        modifier = Modifier.heightIn(min = 34.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        colors = ButtonDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    ) {
                        Text(
                            stringResource(R.string.tv_vt_action_upload),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                } else if (status == VtStatus.ERROR || status == VtStatus.RATE_LIMITED) {
                    Spacer(Modifier.width(10.dp))
                    Button(
                        onClick = onRetry,
                        modifier = Modifier.heightIn(min = 34.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        colors = ButtonDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                stringResource(R.string.tv_vt_action_retry),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        }

        if (canViewDetails) {
            Surface(
                onClick = { showDetailsDialog = true },
                modifier = Modifier.fillMaxWidth(),
                scale = app.pwhs.tv.TvNoScale,
                border = app.pwhs.tv.TvCardBorder,
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = containerBg,
                    focusedContainerColor = if (isThreat) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                    },
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    focusedContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                cardContent()
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(containerBg),
            ) {
                cardContent()
            }
        }
    }
}
