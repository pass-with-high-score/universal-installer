package app.pwhs.universalinstaller.presentation.sync.quickdrop

import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Dangerous
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pwhs.universalinstaller.R

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickDropReceiveCard(
    uiState: QuickDropUiState,
    onPinInputChanged: (String) -> Unit,
    onResolvePin: () -> Unit,
    onDownloadAndInstall: () -> Unit,
    onClearResolved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDownload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(10.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.quick_drop_receive_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.quick_drop_receive_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            OutlinedTextField(
                value = uiState.pinInput,
                onValueChange = onPinInputChanged,
                label = { Text(stringResource(R.string.quick_drop_pin_label)) },
                placeholder = { Text(stringResource(R.string.quick_drop_pin_placeholder)) },
                singleLine = true,
                enabled = !uiState.isResolving && !uiState.isDownloading,
                textStyle = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 4.sp,
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Search,
                ),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        if (uiState.pinInput.length == 6 && !uiState.isResolving) {
                            onResolvePin()
                        }
                    },
                ),
                trailingIcon = {
                    Row {
                        if (uiState.pinInput.isEmpty()) {
                            IconButton(
                                onClick = {
                                    clipboard.getText()?.text?.let { raw ->
                                        val digits = raw.filter { it.isDigit() }.take(6)
                                        if (digits.isNotEmpty()) onPinInputChanged(digits)
                                    }
                                },
                            ) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = null)
                            }
                        } else {
                            IconButton(onClick = onClearResolved) {
                                Icon(Icons.Rounded.Clear, contentDescription = null)
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            val resolved = uiState.resolvedDrop
            if (resolved == null) {
                Button(
                    onClick = onResolvePin,
                    enabled = uiState.pinInput.length == 6 && !uiState.isResolving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    if (uiState.isResolving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.quick_drop_resolving))
                    } else {
                        Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.quick_drop_resolve_btn),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            } else {
                ResolvedDropDetailsCard(
                    resolved = resolved,
                    formattedSize = Formatter.formatFileSize(context, resolved.fileSize),
                    isDownloading = uiState.isDownloading,
                    downloadProgressPct = uiState.downloadProgressPct,
                    onDownloadAndInstall = onDownloadAndInstall,
                    onClear = onClearResolved,
                )
            }

            if (uiState.receiveError != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = uiState.receiveError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResolvedDropDetailsCard(
    resolved: ResolvedDropUi,
    formattedSize: String,
    isDownloading: Boolean,
    downloadProgressPct: Int,
    onDownloadAndInstall: () -> Unit,
    onClear: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = resolved.appName.ifBlank { resolved.fileName },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val metaLine = buildString {
                if (resolved.packageName.isNotBlank()) append(resolved.packageName)
                if (resolved.versionName.isNotBlank()) {
                    if (isNotEmpty()) append(" • ")
                    append("v${resolved.versionName}")
                }
                if (isNotEmpty()) append(" • ")
                append(formattedSize)
            }
            Text(
                text = metaLine,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            // Security verdict & signature intel badges
            if (resolved.verdict != DropVerdictUi.UNKNOWN || resolved.signatureStatus != DropSignatureUi.UNKNOWN) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    VerdictBadgeChip(verdict = resolved.verdict)
                    SignatureBadgeChip(
                        status = resolved.signatureStatus,
                        developerLabel = resolved.developerLabel,
                    )
                }
            }

            if (isDownloading) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.quick_drop_downloading_status, downloadProgressPct),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    LinearProgressIndicator(
                        progress = { (downloadProgressPct / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onDownloadAndInstall,
                        modifier = Modifier.weight(1.4f),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.quick_drop_download_install_btn),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OutlinedButton(
                        onClick = onClear,
                        modifier = Modifier.weight(0.7f),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(stringResource(R.string.quick_drop_clear_btn), maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun VerdictBadgeChip(verdict: DropVerdictUi) {
    val (label, icon, container, content) = when (verdict) {
        DropVerdictUi.SAFE -> Quad(
            stringResource(R.string.quick_drop_badge_verdict_safe),
            Icons.Rounded.GppGood,
            Color(0xFF1B5E20).copy(alpha = 0.16f),
            Color(0xFF2E7D32),
        )
        DropVerdictUi.SUSPICIOUS -> Quad(
            stringResource(R.string.quick_drop_badge_verdict_suspicious),
            Icons.Rounded.WarningAmber,
            Color(0xFFE65100).copy(alpha = 0.16f),
            Color(0xFFEF6C00),
        )
        DropVerdictUi.MALICIOUS -> Quad(
            stringResource(R.string.quick_drop_badge_verdict_malicious),
            Icons.Rounded.Dangerous,
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
        DropVerdictUi.UNKNOWN -> return
    }
    AssistChip(
        onClick = {},
        label = { Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
        colors = AssistChipDefaults.assistChipColors(
            containerColor = container,
            labelColor = content,
            leadingIconContentColor = content,
        ),
        border = null,
    )
}

@Composable
private fun SignatureBadgeChip(
    status: DropSignatureUi,
    developerLabel: String,
) {
    val (label, icon, container, content) = when (status) {
        DropSignatureUi.VERIFIED_OFFICIAL -> Quad(
            if (developerLabel.isNotBlank()) {
                "${stringResource(R.string.quick_drop_badge_verified_official)} • $developerLabel"
            } else {
                stringResource(R.string.quick_drop_badge_verified_official)
            },
            Icons.Rounded.VerifiedUser,
            Color(0xFF1B5E20).copy(alpha = 0.16f),
            Color(0xFF2E7D32),
        )
        DropSignatureUi.MODIFIED_UNOFFICIAL -> Quad(
            stringResource(R.string.quick_drop_badge_modified_unofficial),
            Icons.Rounded.WarningAmber,
            Color(0xFFE65100).copy(alpha = 0.16f),
            Color(0xFFEF6C00),
        )
        DropSignatureUi.CRITICAL_IMPERSONATION -> Quad(
            stringResource(R.string.quick_drop_badge_critical_impersonation),
            Icons.Rounded.Dangerous,
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
        DropSignatureUi.UNKNOWN -> return
    }
    AssistChip(
        onClick = {},
        label = { Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
        colors = AssistChipDefaults.assistChipColors(
            containerColor = container,
            labelColor = content,
            leadingIconContentColor = content,
        ),
        border = null,
    )
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
