package app.pwhs.universalinstaller.presentation.stats.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.stats.UserStatsSummary
import java.util.Calendar

@Composable
internal fun rememberCountUpInt(target: Int, durationMillis: Int = 750): Int {
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val animated by animateIntAsState(
        targetValue = if (entered) target else 0,
        animationSpec = tween(durationMillis = durationMillis, easing = FastOutSlowInEasing),
        label = "countUpInt",
    )
    return animated
}

@Composable
internal fun rememberGrowFloat(target: Float, durationMillis: Int = 800): Float {
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val animated by animateFloatAsState(
        targetValue = if (entered) target else 0f,
        animationSpec = tween(durationMillis = durationMillis, easing = FastOutSlowInEasing),
        label = "growFloat",
    )
    return animated
}

/**
 * Frameless Hero header directly on the screen background — eliminates box-in-box clutter
 * by pairing giant tabular metrics with a Compose Canvas Radial Success Gauge & Reddit-style
 * Clean Sideload Streak flame pill.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatsHeroOverview(
    summary: UserStatsSummary,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme

    if (!summary.hasAnyActivity) {
        EmptyStatsHeroCard(modifier = modifier)
        return
    }

    val animInstalled = rememberCountUpInt(summary.totalSuccessInstalls)
    val animRate = rememberCountUpInt(summary.successRatePercent)
    val hasAttempts = (summary.totalSuccessInstalls + summary.totalFailedInstalls) > 0
    val rateFraction = if (hasAttempts) summary.successRatePercent / 100f else 0f
    val animArc = rememberGrowFloat(target = rateFraction, durationMillis = 900)
    val rankProgress = if (summary.totalMilestones > 0) {
        summary.unlockedCount.toFloat() / summary.totalMilestones.toFloat()
    } else 0f
    val animRankProgress = rememberGrowFloat(target = rankProgress, durationMillis = 850)
    val personaPalette = summary.persona.rarity.palette()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Status Pills Row: Rank + Clean Sideload Streak Flame
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = personaPalette.containerTint,
                border = BorderStroke(1.dp, personaPalette.accent.copy(alpha = 0.45f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WorkspacePremium,
                        contentDescription = null,
                        tint = personaPalette.accent,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = stringResource(summary.rank.titleRes),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                    )
                }
            }

            if (summary.cleanInstallStreak > 0) {
                val flameColor = streakFlameColor(summary.cleanInstallStreak)
                Surface(
                    shape = CircleShape,
                    color = flameColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, flameColor.copy(alpha = 0.4f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocalFireDepartment,
                            contentDescription = null,
                            tint = flameColor,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = stringResource(R.string.stats_clean_streak_badge, summary.cleanInstallStreak),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = flameColor,
                        )
                    }
                }
            }
        }

        // Main Hero Row: Big Display Number + Canvas Donut Ring Gauge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = animInstalled.toString(),
                        style = MaterialTheme.typography.displayMedium.copy(
                            fontSize = 48.sp,
                            lineHeight = 52.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.onBackground,
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.stats_hero_installed_suffix),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Clean inline breakdown instead of 4 boxy MiniStatPills
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    InlineStatToken(summary.newInstallCount, stringResource(R.string.stats_op_new))
                    InlineStatToken(summary.updateCount, stringResource(R.string.stats_op_update))
                    if (summary.downgradeCount > 0) {
                        InlineStatToken(summary.downgradeCount, stringResource(R.string.stats_op_downgrade))
                    }
                    if (summary.totalUninstalls > 0) {
                        InlineStatToken(summary.totalUninstalls, stringResource(R.string.stats_total_uninstalled))
                    }
                    if (summary.totalDownloads > 0) {
                        InlineStatToken(summary.totalDownloads, stringResource(R.string.stats_downloads_label, summary.totalDownloads), showNumber = false)
                    }
                    if (summary.totalFailedInstalls > 0) {
                        InlineStatToken(
                            count = summary.totalFailedInstalls,
                            label = stringResource(R.string.stats_failed_installs),
                            accent = colors.error,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Canvas Radial Success Ring
            RadialSuccessRing(
                progress = animArc,
                rateText = if (hasAttempts) "$animRate%" else "—",
                subLabel = stringResource(R.string.stats_hero_clean_label),
                ringColor = when {
                    !hasAttempts -> colors.outlineVariant
                    summary.successRatePercent >= 90 -> Color(0xFF22C55E)
                    summary.successRatePercent >= 70 -> colors.primary
                    else -> colors.error
                },
            )
        }

        // Sleek Rank Progression Strip (no outer box)
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val nextRank = summary.nextRank
                Text(
                    text = if (nextRank != null) {
                        val needed = (nextRank.minUnlockedMilestones - summary.unlockedCount).coerceAtLeast(1)
                        stringResource(R.string.stats_next_rank_hint, needed, stringResource(nextRank.titleRes))
                    } else {
                        stringResource(R.string.stats_max_rank_reached)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${summary.unlockedCount}/${summary.totalMilestones}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = colors.primary,
                )
            }
            LinearProgressIndicator(
                progress = { animRankProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = personaPalette.accent,
                trackColor = colors.surfaceContainerHighest,
                strokeCap = StrokeCap.Round,
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
        }
    }
}

@Composable
private fun InlineStatToken(
    count: Int,
    label: String,
    accent: Color? = null,
    showNumber: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (showNumber) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.ExtraBold,
                color = accent ?: colors.onSurface,
            )
            Text(
                text = label.lowercase(),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        } else {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RadialSuccessRing(
    progress: Float,
    rateText: String,
    subLabel: String,
    ringColor: Color,
) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(
        modifier = Modifier.size(86.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val strokeWidth = 8.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
            if (progress > 0f) {
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * progress.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = rateText,
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyStatsHeroCard(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = colors.primaryContainer,
                modifier = Modifier.size(52.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.RocketLaunch,
                        contentDescription = null,
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.stats_hero_empty_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                )
                Text(
                    text = stringResource(R.string.stats_hero_empty_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

