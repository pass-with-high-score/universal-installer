package app.pwhs.updater.presentation.component

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pwhs.core.ui.theme.LocalExtendedColors
import app.pwhs.core.ui.theme.Spacing
import app.pwhs.core.util.disableSceneTransition
import app.pwhs.updater.R
import app.pwhs.updater.domain.radar.CommunityRadarAppUpdate
import app.pwhs.updater.domain.radar.CommunityRadarLimits

@Composable
fun CommunityRadarSection(
    updates: List<CommunityRadarAppUpdate>,
    totalSideloadedCount: Int,
    checkedSideloadedCount: Int,
    isScanning: Boolean,
    hasScanned: Boolean,
    hasProAccess: Boolean,
    onScanClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (totalSideloadedCount <= 0 && updates.isEmpty() && !isScanning) return

    val context = LocalContext.current
    val showUpsell = !hasProAccess && totalSideloadedCount > CommunityRadarLimits.FREE_MAX_APPS

    OutlinedCard(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.L),
            verticalArrangement = Arrangement.spacedBy(Spacing.M),
        ) {
            RadarHeaderRow(
                hasProAccess = hasProAccess,
                totalSideloadedCount = totalSideloadedCount,
                checkedSideloadedCount = checkedSideloadedCount,
                hasScanned = hasScanned,
                isScanning = isScanning,
                onRefreshClick = onScanClick,
            )

            if (!hasProAccess) {
                Button(
                    onClick = onScanClick,
                    enabled = !isScanning,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Radar,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(Spacing.S))
                    Text(
                        text = stringResource(R.string.radar_btn_scan_manual),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else if (isScanning) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.S),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Text(
                        text = stringResource(R.string.radar_scanning_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (updates.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.S)) {
                    updates.forEach { item ->
                        CommunityRadarUpdateRow(item = item)
                    }
                }
            } else if (hasScanned && !isScanning && checkedSideloadedCount > 0) {
                val successColor = LocalExtendedColors.current.success
                    .takeIf { it != Color.Unspecified }
                    ?: MaterialTheme.colorScheme.primary
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.S),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = successColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.radar_all_up_to_date, checkedSideloadedCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (showUpsell) {
                RadarProUpsellBanner(
                    onUnlockClick = { openProSettings(context) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RadarHeaderRow(
    hasProAccess: Boolean,
    totalSideloadedCount: Int,
    checkedSideloadedCount: Int,
    hasScanned: Boolean,
    isScanning: Boolean,
    onRefreshClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Radar,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(modifier = Modifier.width(Spacing.M))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.S),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.radar_section_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (hasProAccess) {
                    Surface(
                        shape = MaterialTheme.shapes.extraSmall,
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = stringResource(R.string.radar_badge_pro_auto),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            val subtitle = if (hasScanned && checkedSideloadedCount > 0) {
                stringResource(R.string.radar_checked_summary, checkedSideloadedCount, totalSideloadedCount)
            } else if (hasProAccess) {
                stringResource(R.string.radar_section_subtitle_pro, CommunityRadarLimits.PRO_MAX_APPS)
            } else {
                stringResource(R.string.radar_section_subtitle_free, CommunityRadarLimits.FREE_MAX_APPS)
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (hasProAccess) {
            IconButton(
                onClick = onRefreshClick,
                enabled = !isScanning,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.radar_btn_rescan),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommunityRadarUpdateRow(
    item: CommunityRadarAppUpdate,
) {
    val successColor = LocalExtendedColors.current.success
        .takeIf { it != Color.Unspecified }
        ?: MaterialTheme.colorScheme.primary

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.M),
            verticalArrangement = Arrangement.spacedBy(Spacing.XS),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIconView(
                    packageName = item.packageName,
                    appName = item.appName,
                    isInstalled = true,
                    size = 38.dp,
                )
                Spacer(modifier = Modifier.width(Spacing.M))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.appName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val versionLine = if (item.hasNewerRelease) {
                        val currentLabel = item.currentVersionName.ifBlank { "v${item.currentVersionCode}" }
                        val latestLabel = item.latestVersionName.ifBlank { "v${item.latestVersionCode}" }
                        stringResource(R.string.radar_version_transition, currentLabel, latestLabel)
                    } else {
                        val currentLabel = item.currentVersionName.ifBlank { "v${item.currentVersionCode}" }
                        stringResource(R.string.radar_current_version_only, currentLabel)
                    }
                    Text(
                        text = versionLine,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (item.hasNewerRelease) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (item.hasNewerRelease) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.XS),
                verticalArrangement = Arrangement.spacedBy(Spacing.XS),
            ) {
                if (item.verifiedOfficial) {
                    RadarStatusChip(
                        icon = Icons.Rounded.Verified,
                        text = stringResource(R.string.radar_badge_verified_official),
                        containerColor = successColor.copy(alpha = 0.14f),
                        contentColor = successColor,
                    )
                } else if (item.certMatchesInstalled) {
                    RadarStatusChip(
                        icon = Icons.Rounded.CheckCircle,
                        text = stringResource(R.string.radar_badge_cert_matches),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }

                if (item.seenDevicesCount > 0) {
                    RadarStatusChip(
                        icon = Icons.Rounded.Devices,
                        text = stringResource(R.string.radar_seen_devices_count, item.seenDevicesCount),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (item.hasUnofficialNewerMod) {
                    RadarStatusChip(
                        icon = Icons.Rounded.WarningAmber,
                        text = stringResource(R.string.radar_warning_unofficial_mod),
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun RadarStatusChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = containerColor,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = Spacing.S, vertical = 4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = contentColor,
            )
        }
    }
}

@Composable
private fun RadarProUpsellBanner(
    onUnlockClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.M),
            verticalArrangement = Arrangement.spacedBy(Spacing.S),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.S),
            ) {
                Icon(
                    imageVector = Icons.Rounded.WorkspacePremium,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.radar_upsell_banner),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.weight(1f),
                )
            }
            FilledTonalButton(
                onClick = onUnlockClick,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(
                    text = stringResource(R.string.radar_upsell_cta),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

private fun openProSettings(context: Context) {
    runCatching {
        val intent = Intent()
            .setClassName(context.packageName, "app.pwhs.universalinstaller.presentation.setting.SettingActivity")
            .apply {
                flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_NO_ANIMATION
            }
        context.startActivity(intent)
        (context as? Activity)?.disableSceneTransition()
    }
}
