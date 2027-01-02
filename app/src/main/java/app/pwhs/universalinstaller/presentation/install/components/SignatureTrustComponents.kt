package app.pwhs.universalinstaller.presentation.install.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Dangerous
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pwhs.core.billing.BillingManager
import app.pwhs.core.domain.model.CommunityTrust
import app.pwhs.core.domain.model.CommunityTrustProDetails
import app.pwhs.core.domain.model.SignatureIntel
import app.pwhs.core.domain.model.SignatureStatus
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.data.remote.TrustDoctorServiceProvider
import app.pwhs.universalinstaller.presentation.pro.UpgradeProBottomSheet
import app.pwhs.universalinstaller.ui.theme.LocalExtendedColors
import org.koin.compose.koinInject
import java.text.NumberFormat

@Composable
fun SignatureTrustPanel(
    sha256: String,
    packageName: String,
    appLabel: String,
    signatureIntel: SignatureIntel? = null,
    communityTrust: CommunityTrust? = null,
    shareUrl: String? = null,
    showSignatureBadge: Boolean = true,
    onUpgradeProClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    billingManager: BillingManager = koinInject(),
) {
    val context = LocalContext.current
    val proFlow = remember(context) { TrustDoctorServiceProvider.observeHasProOrTrialAccess(context) }
    val hasLocalPro by proFlow.collectAsState(initial = false)
    val billingPro by billingManager.isProUser.collectAsState()
    val isBillingAvailable by billingManager.isBillingAvailable.collectAsState()
    val isProOrTrial = hasLocalPro || billingPro

    var showFallbackPaywall by remember { mutableStateOf(false) }
    val effectiveUpgradeClick: (() -> Unit)? = if (isBillingAvailable) {
        onUpgradeProClick ?: { showFallbackPaywall = true }
    } else {
        null
    }

    val hasValidSignature = showSignatureBadge &&
        signatureIntel != null &&
        signatureIntel.status != SignatureStatus.UNKNOWN
    val hasTrustOrActions = communityTrust != null || sha256.isNotBlank() || !shareUrl.isNullOrBlank()
    if (!hasValidSignature && !hasTrustOrActions) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (hasValidSignature && signatureIntel != null) {
            SignatureIntelBadge(signatureIntel = signatureIntel)
        }
        if (hasTrustOrActions) {
            CommunityTrustSection(
                communityTrust = communityTrust,
                sha256 = sha256,
                packageName = packageName,
                appLabel = appLabel,
                shareUrl = shareUrl,
                isProOrTrial = isProOrTrial,
                onUpgradeProClick = effectiveUpgradeClick,
            )
        }
    }

    if (showFallbackPaywall) {
        UpgradeProBottomSheet(
            billingManager = billingManager,
            onDismissRequest = { showFallbackPaywall = false },
            source = "community_trust_upsell",
        )
    }
}

@Composable
fun SignatureIntelBadge(
    signatureIntel: SignatureIntel,
    modifier: Modifier = Modifier,
) {
    if (signatureIntel.status == SignatureStatus.UNKNOWN) return
    val extendedColors = LocalExtendedColors.current

    when (signatureIntel.status) {
        SignatureStatus.VERIFIED_OFFICIAL -> {
            val subtitle = if (signatureIntel.developerLabel.isNotBlank()) {
                stringResource(R.string.trust_sig_verified_subtitle, signatureIntel.developerLabel)
            } else {
                stringResource(R.string.trust_sig_verified_desc)
            }
            SignatureBannerSurface(
                icon = Icons.Rounded.Verified,
                title = stringResource(R.string.trust_sig_verified_title),
                subtitle = subtitle,
                accentColor = extendedColors.success,
                containerColor = extendedColors.success.copy(alpha = 0.12f),
                borderColor = extendedColors.success.copy(alpha = 0.35f),
                subtitleColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                modifier = modifier,
            )
        }

        SignatureStatus.MODIFIED_UNOFFICIAL -> {
            SignatureBannerSurface(
                icon = Icons.Rounded.Warning,
                title = stringResource(R.string.trust_sig_modified_title),
                subtitle = stringResource(R.string.trust_sig_modified_desc),
                accentColor = extendedColors.warning,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                borderColor = extendedColors.warning.copy(alpha = 0.45f),
                subtitleColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                modifier = modifier,
            )
        }

        SignatureStatus.CRITICAL_IMPERSONATION -> {
            val subtitle = if (signatureIntel.developerLabel.isNotBlank()) {
                stringResource(R.string.trust_sig_critical_desc, signatureIntel.developerLabel)
            } else {
                stringResource(R.string.trust_sig_critical_desc_generic)
            }
            SignatureBannerSurface(
                icon = Icons.Rounded.Dangerous,
                title = stringResource(R.string.trust_sig_critical_title),
                subtitle = subtitle,
                accentColor = MaterialTheme.colorScheme.onErrorContainer,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                borderColor = MaterialTheme.colorScheme.error,
                borderWidthDp = 1.5f,
                subtitleColor = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.92f),
                modifier = modifier,
            )
        }

        SignatureStatus.UNKNOWN -> Unit
    }
}

@Composable
private fun SignatureBannerSurface(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    accentColor: Color,
    containerColor: Color,
    borderColor: Color,
    borderWidthDp: Float = 1f,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(borderWidthDp.dp, borderColor),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = accentColor,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = subtitleColor,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommunityTrustSection(
    communityTrust: CommunityTrust?,
    sha256: String,
    packageName: String,
    appLabel: String,
    shareUrl: String? = null,
    isProOrTrial: Boolean = false,
    onUpgradeProClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val extendedColors = LocalExtendedColors.current
    var breakdownExpanded by rememberSaveable { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (communityTrust != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Groups,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.trust_community_header),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    val resolvedBadge = remember(communityTrust.verdictBadge, communityTrust.trustScore) {
                        CommunityVerdictBadgeFormatter.resolve(
                            verdictBadge = communityTrust.verdictBadge,
                            trustScore = communityTrust.trustScore,
                        )
                    }
                    val badgeColor = when (resolvedBadge.tone) {
                        CommunityBadgeTone.POSITIVE -> extendedColors.success
                        CommunityBadgeTone.WARNING -> extendedColors.warning
                        CommunityBadgeTone.NEGATIVE -> MaterialTheme.colorScheme.error
                        CommunityBadgeTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val badgeContainerColor = when (resolvedBadge.tone) {
                        CommunityBadgeTone.NEUTRAL -> MaterialTheme.colorScheme.surfaceContainerHighest
                        else -> badgeColor.copy(alpha = 0.14f)
                    }
                    val badgeText = when (val label = resolvedBadge.label) {
                        is CommunityBadgeLabel.Resource -> stringResource(label.resId)
                        is CommunityBadgeLabel.Literal -> label.text
                        is CommunityBadgeLabel.ScoreFallback -> stringResource(R.string.trust_community_score_badge, label.score)
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = badgeContainerColor,
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val formattedInstalls = remember(communityTrust.installSuccessCount) {
                        NumberFormat.getIntegerInstance().format(communityTrust.installSuccessCount)
                    }
                    val installsText = if (communityTrust.installSuccessCount > 0) {
                        stringResource(R.string.trust_safe_installs_count, formattedInstalls)
                    } else {
                        stringResource(R.string.trust_safe_installs_empty)
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = extendedColors.success.copy(alpha = 0.12f),
                    ) {
                        Text(
                            text = installsText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = extendedColors.success,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }

                    if (communityTrust.totalFlagsCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Flag,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(12.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.trust_flags_warning_count, communityTrust.totalFlagsCount),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }

                if (isProOrTrial) {
                    val details = communityTrust.proDetails ?: CommunityTrustProDetails()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { breakdownExpanded = !breakdownExpanded }) {
                            Text(
                                text = stringResource(
                                    if (breakdownExpanded) R.string.trust_pro_breakdown_hide
                                    else R.string.trust_pro_breakdown_show
                                ),
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = if (breakdownExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    AnimatedVisibility(visible = breakdownExpanded) {
                        CommunityProBreakdownGrid(details = details)
                    }
                } else if (onUpgradeProClick != null) {
                    Surface(
                        onClick = onUpgradeProClick,
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.trust_pro_upsell_chip),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            if (sha256.isNotBlank() || !shareUrl.isNullOrBlank()) {
                CommunityVoteAndShareRow(
                    sha256 = sha256,
                    packageName = packageName,
                    appLabel = appLabel,
                    shareUrl = shareUrl,
                )
            }
        }
    }
}
