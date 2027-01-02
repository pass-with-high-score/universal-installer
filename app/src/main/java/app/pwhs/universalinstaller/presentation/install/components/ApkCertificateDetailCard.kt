package app.pwhs.universalinstaller.presentation.install.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pwhs.core.domain.model.SignatureStatus
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.model.ApkInfo
import app.pwhs.universalinstaller.ui.theme.LocalExtendedColors
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ApkCertificateDetailCard(
    apkInfo: ApkInfo,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val extendedColors = LocalExtendedColors.current
    val cert = apkInfo.apkSignatureInfo
    val sigIntel = apkInfo.vtResult?.signatureIntel ?: apkInfo.vtResult?.report?.signatureIntel

    val copyValue: (String, String) -> Unit = { label, value ->
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(
            context,
            context.getString(R.string.apk_cert_copied_toast, label),
            Toast.LENGTH_SHORT,
        ).show()
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (apkInfo.signatureMismatch == true) {
            StatusBanner(
                icon = Icons.Rounded.ErrorOutline,
                text = stringResource(R.string.update_diff_sig_mismatch),
                accentColor = MaterialTheme.colorScheme.error,
                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
            )
            SignatureMismatchDetailsBox(
                installedCert = apkInfo.installedSignatureInfo,
                apkCert = apkInfo.apkSignatureInfo,
            )
        } else if (apkInfo.signatureMismatch == false && apkInfo.isUpdateInstalled) {
            StatusBanner(
                icon = Icons.Rounded.VerifiedUser,
                text = stringResource(R.string.apk_cert_matches_installed),
                accentColor = extendedColors.success,
                containerColor = extendedColors.success.copy(alpha = 0.12f),
            )
        }

        if (cert?.isDebugCertificate == true) {
            StatusBanner(
                icon = Icons.Rounded.Warning,
                text = stringResource(R.string.apk_cert_debug_warning),
                accentColor = extendedColors.warning,
                containerColor = extendedColors.warningContainer.copy(alpha = 0.55f),
            )
        }

        if (sigIntel != null && sigIntel.status != SignatureStatus.UNKNOWN) {
            SignatureIntelBadge(signatureIntel = sigIntel)
        }

        if (cert != null) {
            val dateFmt = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
            val nowMs = remember { System.currentTimeMillis() }
            val isExpired = cert.validUntilMs in 1L..<nowMs

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (cert.signingSchemes.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.apk_cert_signing_schemes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                cert.signingSchemes.forEach { scheme ->
                                    BadgeChip(
                                        text = scheme.uppercase(),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }

                    if (cert.subject.isNotBlank()) {
                        CertFieldRow(
                            label = stringResource(R.string.apk_cert_subject),
                            value = cert.subject,
                            onCopy = { copyValue("Subject", cert.subject) },
                        )
                    }

                    if (cert.issuer.isNotBlank()) {
                        CertFieldRow(
                            label = stringResource(R.string.apk_cert_issuer),
                            value = cert.issuer,
                            badgeText = if (cert.isSelfSigned) stringResource(R.string.apk_cert_self_signed) else null,
                            badgeColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            badgeBg = MaterialTheme.colorScheme.secondaryContainer,
                            onCopy = { copyValue("Issuer", cert.issuer) },
                        )
                    }

                    if (cert.validFromMs > 0L) {
                        CertFieldRow(
                            label = stringResource(R.string.apk_cert_valid_from),
                            value = dateFmt.format(Date(cert.validFromMs)),
                        )
                    }

                    if (cert.validUntilMs > 0L) {
                        CertFieldRow(
                            label = stringResource(R.string.apk_cert_valid_until),
                            value = dateFmt.format(Date(cert.validUntilMs)),
                            badgeText = if (isExpired) stringResource(R.string.apk_cert_expired_badge) else null,
                            badgeColor = MaterialTheme.colorScheme.onErrorContainer,
                            badgeBg = MaterialTheme.colorScheme.errorContainer,
                        )
                    }

                    if (cert.algorithm.isNotBlank()) {
                        CertFieldRow(
                            label = stringResource(R.string.apk_cert_algorithm),
                            value = cert.algorithm,
                        )
                    }

                    if (cert.publicKeyAlgorithm.isNotBlank()) {
                        val keyValue = if (cert.publicKeyBitLength > 0) {
                            "${cert.publicKeyAlgorithm} · ${cert.publicKeyBitLength}-bit"
                        } else {
                            cert.publicKeyAlgorithm
                        }
                        CertFieldRow(
                            label = stringResource(R.string.apk_cert_public_key),
                            value = keyValue,
                        )
                    }

                    if (cert.serialNumber.isNotBlank()) {
                        CertFieldRow(
                            label = stringResource(R.string.apk_cert_serial_number),
                            value = cert.serialNumber,
                            monospace = true,
                            onCopy = { copyValue("Serial", cert.serialNumber) },
                        )
                    }

                    if (cert.version > 0) {
                        CertFieldRow(
                            label = stringResource(R.string.apk_cert_version),
                            value = "v${cert.version}",
                        )
                    }
                }
            }

            FingerprintsCard(
                sha256 = cert.formattedSha256,
                sha1 = cert.formattedSha1,
                md5 = cert.formattedMd5,
                onCopy = copyValue,
            )
        } else if (apkInfo.certSha256.isNotBlank()) {
            val formatted = remember(apkInfo.certSha256) {
                apkInfo.certSha256.uppercase().chunked(2).joinToString(":")
            }
            FingerprintsCard(
                sha256 = formatted,
                sha1 = "",
                md5 = "",
                onCopy = copyValue,
            )
        } else {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = stringResource(R.string.apk_cert_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBanner(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    accentColor: Color,
    containerColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = accentColor,
            )
        }
    }
}

@Composable
private fun BadgeChip(
    text: String,
    color: Color,
    containerColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
            fontWeight = FontWeight.Bold,
            color = color,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun CertFieldRow(
    label: String,
    value: String,
    badgeText: String? = null,
    badgeColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    badgeBg: Color = MaterialTheme.colorScheme.primaryContainer,
    monospace: Boolean = false,
    onCopy: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onCopy != null) {
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onCopy)
                        .padding(vertical = 2.dp)
                } else {
                    Modifier
                },
            ),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (!badgeText.isNullOrBlank()) {
                BadgeChip(text = badgeText, color = badgeColor, containerColor = badgeBg)
            }
            if (onCopy != null) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.about_btn_copy),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
            ),
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun FingerprintsCard(
    sha256: String,
    sha1: String,
    md5: String,
    onCopy: (String, String) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Fingerprint,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.apk_cert_fingerprints),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            if (sha256.isNotBlank()) {
                FingerprintRow("SHA-256", sha256) { onCopy("SHA-256", sha256) }
            }
            if (sha1.isNotBlank()) {
                FingerprintRow("SHA-1", sha1) { onCopy("SHA-1", sha1) }
            }
            if (md5.isNotBlank()) {
                FingerprintRow("MD5", md5) { onCopy("MD5", md5) }
            }
        }
    }
}

@Composable
private fun FingerprintRow(
    label: String,
    digest: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.about_btn_copy),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(13.dp),
                )
            }
            Text(
                text = digest,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(1.dp))
        }
    }
}
