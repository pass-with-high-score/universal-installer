package app.pwhs.universalinstaller.presentation.install.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.util.SignatureCertInfo
import java.text.DateFormat
import java.util.Date

/**
 * Displays a compact, unified X.509 signing certificate comparison between the currently
 * installed app and the incoming APK whenever a signature mismatch is detected.
 */
@Composable
fun SignatureMismatchDetailsBox(
    installedCert: SignatureCertInfo?,
    apkCert: SignatureCertInfo?,
    modifier: Modifier = Modifier,
) {
    if (installedCert == null && apkCert == null) return

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (installedCert != null) {
                SignatureCertSection(
                    header = stringResource(R.string.sig_mismatch_installed_label),
                    cert = installedCert,
                    isIncoming = false,
                )
            }
            if (installedCert != null && apkCert != null) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
            }
            if (apkCert != null) {
                SignatureCertSection(
                    header = stringResource(R.string.sig_mismatch_new_apk_label),
                    cert = apkCert,
                    isIncoming = true,
                )
            }
        }
    }
}

@Composable
private fun SignatureCertSection(
    header: String,
    cert: SignatureCertInfo,
    isIncoming: Boolean,
) {
    val context = LocalContext.current
    val dateFmt = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val validity = remember(cert.validFromMs, cert.validUntilMs) {
        if (cert.validFromMs > 0L && cert.validUntilMs > 0L) {
            "${dateFmt.format(Date(cert.validFromMs))} – ${dateFmt.format(Date(cert.validUntilMs))}"
        } else {
            ""
        }
    }
    val ownerDisplay = remember(cert.subject) { formatX500Summary(cert.subject) }
    val issuerDisplay = remember(cert.issuer, ownerDisplay) {
        val parsed = formatX500Summary(cert.issuer)
        if (parsed.isNotBlank() && parsed != ownerDisplay) parsed else ""
    }
    val shortSha256 = remember(cert.formattedSha256) { compactSha256(cert.formattedSha256) }

    val accentColor = if (isIncoming) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }
    val shaBgColor = if (isIncoming) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // Header row: colored indicator dot + section label + compact algorithm badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                )
                Text(
                    text = header,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (cert.algorithm.isNotBlank()) {
                Spacer(Modifier.width(6.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        text = cert.algorithm,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }

        // Owner (parsed from X.500 CN / O)
        if (ownerDisplay.isNotBlank()) {
            Text(
                text = ownerDisplay,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Issuer (only when distinct from Owner)
        if (issuerDisplay.isNotBlank()) {
            Text(
                text = "${stringResource(R.string.sig_cert_issuer)}: $issuerDisplay",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Validity dates
        if (validity.isNotBlank()) {
            Text(
                text = "${stringResource(R.string.sig_cert_validity)}: $validity",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Single-line compact SHA-256 pill with 1-tap copy of full digest
        if (shortSha256.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = shaBgColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("SHA-256", cert.formattedSha256))
                        Toast.makeText(
                            context,
                            context.getString(R.string.dialog_menu_sha256_copied),
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "SHA-256",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = shortSha256,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.about_btn_copy),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}

/**
 * Extracts human-readable CN / O fields from an X.500 Distinguished Name string,
 * falling back to the raw string if neither is present.
 */
private fun formatX500Summary(dn: String): String {
    if (dn.isBlank()) return ""
    val parts = mutableMapOf<String, String>()
    // Split on unescaped commas separating RFC 2253 RDN attributes.
    dn.split(Regex("(?<!\\\\),")).forEach { token ->
        val idx = token.indexOf('=')
        if (idx > 0) {
            val key = token.substring(0, idx).trim().uppercase()
            val value = token.substring(idx + 1).trim().replace("\\,", ",")
            if (value.isNotBlank() && key !in parts) {
                parts[key] = value
            }
        }
    }
    val cn = parts["CN"]
    val org = parts["O"]
    val ou = parts["OU"]
    return when {
        !cn.isNullOrBlank() && !org.isNullOrBlank() && !cn.equals(org, ignoreCase = true) ->
            "$cn · $org"
        !cn.isNullOrBlank() -> cn
        !org.isNullOrBlank() -> org
        !ou.isNullOrBlank() -> ou
        else -> dn
    }
}

/**
 * Formats a colon-separated SHA-256 digest into a crisp single-line preview (first 5 bytes … last 4 bytes)
 * so byte pairs never split awkwardly across line wraps.
 */
private fun compactSha256(formatted: String): String {
    if (formatted.isBlank()) return ""
    val bytes = formatted.split(':')
    if (bytes.size <= 10) return formatted
    val head = bytes.take(5).joinToString(":")
    val tail = bytes.takeLast(4).joinToString(":")
    return "$head ··· $tail"
}
