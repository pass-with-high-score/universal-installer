package app.pwhs.universalinstaller.presentation.manage.inspector

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InspectorSignatureTab(
    certificates: List<CertificateInfo>,
    signingSchemes: List<String> = emptyList(),
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val now = System.currentTimeMillis()

    if (certificates.isEmpty()) {
        Column(
            modifier = modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.inspector_cert_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (signingSchemes.isNotEmpty()) {
            item {
                InspectorSectionCard(title = stringResource(R.string.inspector_signing_scheme_title)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        signingSchemes.forEach { scheme ->
                            val label = if (scheme == "v1") "v1 JAR" else scheme
                            Surface(
                                color = if (scheme == "v1") {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer
                                },
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = if (scheme == "v1") {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        itemsIndexed(certificates) { index, cert ->
            val (badgeIcon, badgeBg, badgeFg, badgeTitle, badgeSubtitle) = when {
                cert.isDebugCert -> Quintuple(
                    Icons.Rounded.GppBad,
                    MaterialTheme.colorScheme.errorContainer,
                    MaterialTheme.colorScheme.onErrorContainer,
                    stringResource(R.string.inspector_cert_debug_title),
                    stringResource(R.string.inspector_cert_debug_desc),
                )
                cert.isPlayStoreInstalled -> Quintuple(
                    Icons.Rounded.VerifiedUser,
                    MaterialTheme.colorScheme.primaryContainer,
                    MaterialTheme.colorScheme.onPrimaryContainer,
                    stringResource(R.string.inspector_cert_play_title),
                    stringResource(R.string.inspector_cert_play_desc),
                )
                else -> Quintuple(
                    Icons.Rounded.GppMaybe,
                    MaterialTheme.colorScheme.secondaryContainer,
                    MaterialTheme.colorScheme.onSecondaryContainer,
                    stringResource(R.string.inspector_cert_sideload_title),
                    stringResource(R.string.inspector_cert_sideload_desc),
                )
            }

            Surface(
                color = badgeBg,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(badgeIcon, contentDescription = null, tint = badgeFg)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = badgeTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeFg,
                        )
                        Text(
                            text = badgeSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = badgeFg.copy(alpha = 0.85f),
                        )
                        cert.communityVote?.let { vote ->
                            Text(
                                text = stringResource(R.string.inspector_cert_community_vote, vote),
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeFg,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            InspectorSectionCard(
                title = stringResource(R.string.inspector_cert_card_title, index + 1),
            ) {
                CopyableInfoRow(context, "SHA-256", cert.sha256, monospace = true)
                CopyableInfoRow(context, "SHA-1", cert.sha1, monospace = true)
                CopyableInfoRow(context, "MD5", cert.md5, monospace = true)
                CopyableInfoRow(context, stringResource(R.string.inspector_cert_subject), cert.subject)
                CopyableInfoRow(context, stringResource(R.string.inspector_cert_issuer), cert.issuer)
                CopyableInfoRow(context, stringResource(R.string.inspector_cert_serial), cert.serialNumber, monospace = true)
                if (cert.sigAlgName.isNotBlank()) {
                    CopyableInfoRow(context, stringResource(R.string.inspector_cert_algorithm), cert.sigAlgName)
                }
                if (cert.validFromMillis > 0L && cert.validUntilMillis > 0L) {
                    val fmtFlags = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR
                    val from = DateUtils.formatDateTime(context, cert.validFromMillis, fmtFlags)
                    val until = DateUtils.formatDateTime(context, cert.validUntilMillis, fmtFlags)
                    CopyableInfoRow(context, stringResource(R.string.inspector_cert_validity), "$from → $until")
                    if (cert.validUntilMillis < now) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.inspector_cert_expired_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
                if (cert.hasSigningLineage) {
                    CopyableInfoRow(
                        context,
                        stringResource(R.string.inspector_cert_rotation),
                        stringResource(R.string.inspector_cert_rotation_yes),
                    )
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

private data class Quintuple<A, B, C, D, E>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
    val fifth: E,
)
