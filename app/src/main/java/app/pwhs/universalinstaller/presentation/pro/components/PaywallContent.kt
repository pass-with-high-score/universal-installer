package app.pwhs.universalinstaller.presentation.pro.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pwhs.core.R
import app.pwhs.core.billing.BillingManager
import app.pwhs.core.billing.ProProductType
import app.pwhs.core.util.openUriSafely
import app.pwhs.universalinstaller.R as AppR

private const val PRIVACY_URL = "https://universal-installer.pwhs.app/privacy"
private const val TERMS_URL = "https://universal-installer.pwhs.app/terms"

@Composable
fun PaywallContent(
    billingManager: BillingManager,
    yearlyPrice: String?,
    lifetimePrice: String?,
    selectedPlan: ProProductType,
    isProcessing: Boolean,
    isRestoring: Boolean,
    onPlanSelected: (ProProductType) -> Unit,
    onPurchase: () -> Unit,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier,
    trialExpiresAtMillis: Long? = null,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val isBillingAvailable by billingManager.isBillingAvailable.collectAsState()

    val hasLifetime = lifetimePrice != null
    val hasYearly = yearlyPrice != null
    LaunchedEffect(hasLifetime, hasYearly, selectedPlan) {
        if (selectedPlan == ProProductType.YEARLY && !hasYearly && hasLifetime) {
            onPlanSelected(ProProductType.LIFETIME)
        } else if (selectedPlan == ProProductType.LIFETIME && !hasLifetime && hasYearly) {
            onPlanSelected(ProProductType.YEARLY)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Scrollable Upper 75%: Hero Glow + 5 Illustrated 3D Mascot Feature Cards
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = 22.dp)
                .padding(top = 16.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        // Soft radial hero glow behind mascot
        Box(
            modifier = Modifier
                .size(132.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                            Color.Transparent,
                        ),
                    ),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(app.pwhs.core.R.drawable.mascot_appshield_pro),
                contentDescription = null,
                modifier = Modifier.size(104.dp),
                contentScale = ContentScale.Fit,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = stringResource(R.string.pro_upgrade_sheet_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = stringResource(R.string.pro_upgrade_sheet_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        if (trialExpiresAtMillis != null) {
            Spacer(modifier = Modifier.height(10.dp))
            val remaining = app.pwhs.universalinstaller.presentation.setting.components.formatTrialRemaining(trialExpiresAtMillis)
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.tertiaryContainer,
            ) {
                Text(
                    text = stringResource(R.string.pro_trial_active_banner, remaining),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Illustrated 3D Mascot Feature List (frameless, rich visual hierarchy)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PaywallMascotBenefitRow(
                mascotRes = app.pwhs.core.R.drawable.mascot_appshield_safe,
                title = stringResource(R.string.pro_big_benefit_shield_title),
                desc = stringResource(R.string.pro_big_benefit_shield_desc),
            )
            PaywallMascotBenefitRow(
                mascotRes = app.pwhs.core.R.drawable.mascot_quick_drop,
                title = stringResource(R.string.pro_big_benefit_quick_drop_title),
                desc = stringResource(R.string.pro_big_benefit_quick_drop_desc),
            )
            PaywallMascotBenefitRow(
                mascotRes = app.pwhs.core.R.drawable.mascot_cloud_sync,
                title = stringResource(R.string.pro_big_benefit_cloud_sync_title),
                desc = stringResource(R.string.pro_big_benefit_cloud_sync_desc),
            )
            PaywallMascotBenefitRow(
                mascotRes = app.pwhs.core.R.drawable.mascot_doctor,
                title = stringResource(R.string.pro_big_benefit_doctor_radar_title),
                desc = stringResource(R.string.pro_big_benefit_doctor_radar_desc),
            )
            PaywallMascotBenefitRow(
                mascotRes = app.pwhs.core.R.drawable.mascot_stats_storage,
                title = stringResource(R.string.pro_big_benefit_debloater_support_title),
                desc = stringResource(R.string.pro_big_benefit_debloater_support_desc),
            )
        }
        }

        // Compact Pinned Bottom Dock (~25% height): 2 Side-by-Side Plans + CTA + 1-line Footer
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            shadowElevation = 8.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(top = 10.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    modifier = Modifier.padding(bottom = 10.dp),
                )

        if (!isBillingAvailable) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.vt_unlock_pro_coming_soon),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else {
            // Side-by-Side Plan Cards (Duolingo / Flighty style)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (hasLifetime || !hasYearly) {
                    SideBySidePlanCard(
                        title = stringResource(R.string.pro_plan_lifetime_title),
                        tag = stringResource(R.string.pro_plan_lifetime_tag),
                        price = lifetimePrice ?: stringResource(R.string.pro_plan_lifetime_default),
                        subtitle = stringResource(R.string.pro_plan_lifetime_desc_v2),
                        isSelected = selectedPlan == ProProductType.LIFETIME,
                        onClick = { onPlanSelected(ProProductType.LIFETIME) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }

                if (hasYearly || !hasLifetime) {
                    SideBySidePlanCard(
                        title = stringResource(R.string.pro_plan_yearly_title),
                        tag = stringResource(R.string.pro_plan_yearly_tag),
                        price = yearlyPrice ?: stringResource(R.string.pro_plan_yearly_default),
                        subtitle = stringResource(R.string.pro_plan_yearly_desc_v2),
                        isSelected = selectedPlan == ProProductType.YEARLY,
                        onClick = { onPlanSelected(ProProductType.YEARLY) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = onPurchase,
                enabled = !isProcessing && !isRestoring,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.5.dp,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.vt_unlock_pro_btn),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Single-line compact footer: Restore · Terms · Privacy
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isRestoring) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.pro_restore_btn),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(enabled = !isProcessing) { onRestore() }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
                FooterDot()
                Text(
                    text = stringResource(AppR.string.setting_terms_title),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { uriHandler.openUriSafely(context, TERMS_URL) }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
                FooterDot()
                Text(
                    text = stringResource(AppR.string.setting_privacy_title),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { uriHandler.openUriSafely(context, PRIVACY_URL) }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }
            }
        }
    }
}

@Composable
private fun FooterDot() {
    Text(
        text = "•",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.padding(horizontal = 2.dp),
    )
}

@Composable
private fun PaywallMascotBenefitRow(
    @DrawableRes mascotRes: Int,
    title: String,
    desc: String,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(mascotRes),
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                contentScale = ContentScale.Fit,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SideBySidePlanCard(
    title: String,
    tag: String?,
    price: String,
    subtitle: String?,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val borderColor by animateColorAsState(
        if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        label = "planBorderColor",
    )
    val bgColor by animateColorAsState(
        if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        label = "planBgColor",
    )

    Card(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (tag != null) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = price,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
