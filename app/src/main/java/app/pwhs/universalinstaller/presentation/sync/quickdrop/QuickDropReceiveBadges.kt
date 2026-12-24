package app.pwhs.universalinstaller.presentation.sync.quickdrop

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Dangerous
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import app.pwhs.core.install.isBundleFileName
import app.pwhs.universalinstaller.R

private const val APPSHIELD_REPORT_BASE_URL = "https://virusdetect.pwhs.app/r/"

@Composable
internal fun ResolvedDropAppIcon(
    packageName: String,
    fileName: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val installedBitmap = remember(packageName) {
        if (packageName.isBlank()) {
            null
        } else {
            runCatching {
                context.packageManager.getApplicationIcon(packageName).toBitmap(128, 128).asImageBitmap()
            }.getOrNull()
        }
    }

    if (installedBitmap != null) {
        Image(
            bitmap = installedBitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp)),
        )
    } else {
        val isBundle = fileName.isBundleFileName()
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = modifier.size(48.dp),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    imageVector = if (isBundle) Icons.Rounded.Inventory2 else Icons.Rounded.Android,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

@Composable
internal fun VerdictBadgeChip(
    verdict: DropVerdictUi,
    onClick: () -> Unit,
) {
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
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
        trailingIcon = {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
            )
        },
        colors = AssistChipDefaults.assistChipColors(
            containerColor = container,
            labelColor = content,
            leadingIconContentColor = content,
            trailingIconContentColor = content,
        ),
        border = null,
    )
}

@Composable
internal fun SignatureBadgeChip(
    status: DropSignatureUi,
    developerLabel: String,
    onClick: () -> Unit,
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
        onClick = onClick,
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
internal fun QuickDropSecurityDialog(
    resolved: ResolvedDropUi,
    onOpenWebReport: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val verdictLabel = when (resolved.verdict) {
        DropVerdictUi.SAFE -> stringResource(R.string.quick_drop_badge_verdict_safe)
        DropVerdictUi.SUSPICIOUS -> stringResource(R.string.quick_drop_badge_verdict_suspicious)
        DropVerdictUi.MALICIOUS -> stringResource(R.string.quick_drop_badge_verdict_malicious)
        DropVerdictUi.UNKNOWN -> null
    }
    val signatureLabel = when (resolved.signatureStatus) {
        DropSignatureUi.VERIFIED_OFFICIAL -> if (resolved.developerLabel.isNotBlank()) {
            "${stringResource(R.string.quick_drop_badge_verified_official)} (${resolved.developerLabel})"
        } else {
            stringResource(R.string.quick_drop_badge_verified_official)
        }
        DropSignatureUi.MODIFIED_UNOFFICIAL -> stringResource(R.string.quick_drop_badge_modified_unofficial)
        DropSignatureUi.CRITICAL_IMPERSONATION -> stringResource(R.string.quick_drop_badge_critical_impersonation)
        DropSignatureUi.UNKNOWN -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = 24.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        icon = { Icon(Icons.Rounded.Shield, contentDescription = null) },
        title = {
            Text(
                text = stringResource(R.string.quick_drop_security_dialog_title),
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = resolved.appName.ifBlank { resolved.fileName },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                if (verdictLabel != null) {
                    SecurityDetailRow(
                        label = stringResource(R.string.quick_drop_security_verdict_label),
                        value = verdictLabel,
                    )
                }
                if (signatureLabel != null) {
                    SecurityDetailRow(
                        label = stringResource(R.string.quick_drop_security_signature_label),
                        value = signatureLabel,
                    )
                }
                if (resolved.sha256.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.quick_drop_security_sha256_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = resolved.sha256,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (resolved.sha256.isNotBlank()) {
                Button(
                    onClick = {
                        onOpenWebReport("$APPSHIELD_REPORT_BASE_URL${resolved.sha256}")
                        onDismiss()
                    },
                ) {
                    Text(stringResource(R.string.quick_drop_security_open_report))
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.quick_drop_security_close))
            }
        },
    )
}

@Composable
private fun SecurityDetailRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

internal data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
