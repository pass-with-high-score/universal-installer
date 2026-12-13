package app.pwhs.universalinstaller.presentation.stats.components

import android.text.format.Formatter
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.stats.HeatmapDayStat
import app.pwhs.universalinstaller.domain.stats.TopAppStat
import app.pwhs.universalinstaller.domain.stats.UserStatsSummary
import coil3.compose.AsyncImage
import java.io.File

@Composable
fun ActivityTimelineCard(
    summary: UserStatsSummary,
    selectedDays: Int,
    onSelectDays: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    var selectedBarIndex by remember(selectedDays) { mutableIntStateOf(-1) }
    var selectedHeatIndex by remember { mutableIntStateOf(-1) }

    StatsSectionCard(
        title = stringResource(R.string.stats_section_activity),
        icon = Icons.Rounded.BarChart,
        mascotRes = app.pwhs.core.R.drawable.mascot_stats_streak,
        modifier = modifier,
        trailingHeader = {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceContainerHighest)
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                PeriodToggleChip(
                    label = stringResource(R.string.stats_period_7d),
                    selected = selectedDays == 7,
                    onClick = { onSelectDays(7) },
                )
                PeriodToggleChip(
                    label = stringResource(R.string.stats_period_30d),
                    selected = selectedDays == 30,
                    onClick = { onSelectDays(30) },
                )
            }
        },
    ) {
        AnimatedContent(
            targetState = selectedDays,
            transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(180)) },
            label = "timelinePeriodSwitch",
        ) { periodDays ->
            val points = if (periodDays == 30) summary.last30DaysActivity else summary.last7DaysActivity
            val maxCount = (points.maxOfOrNull { it.totalCount } ?: 0).coerceAtLeast(1)

            var barsEntered by remember(periodDays) { mutableStateOf(false) }
            LaunchedEffect(periodDays) { barsEntered = true }

            if (points.all { it.totalCount == 0 }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(88.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.stats_activity_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            } else {
                Column {
                    // Interactive Tap-to-Inspect Bar Readout
                    val inspected = points.getOrNull(selectedBarIndex)
                    if (inspected != null) {
                        Text(
                            text = stringResource(
                                R.string.stats_bar_day_detail,
                                inspected.dayLabel,
                                inspected.dateLabel,
                                inspected.successCount,
                                inspected.failCount,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.primary,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(if (periodDays == 30) 3.dp else 8.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        points.forEachIndexed { index, stat ->
                            val isSelected = selectedBarIndex == index
                            val fraction = (stat.totalCount.toFloat() / maxCount.toFloat()).coerceIn(0f, 1f)
                            val targetHeightFraction = if (stat.totalCount > 0) fraction.coerceAtLeast(0.14f) else 0.05f
                            val animatedFraction by animateFloatAsState(
                                targetValue = if (barsEntered) targetHeightFraction else 0f,
                                animationSpec = tween(
                                    durationMillis = 520,
                                    delayMillis = index * (if (periodDays == 30) 10 else 35),
                                    easing = FastOutSlowInEasing,
                                ),
                                label = "bar_$index",
                            )

                            val barHeightDp = (80 * animatedFraction).dp
                            val failRatio = if (stat.totalCount > 0) stat.failCount.toFloat() / stat.totalCount else 0f

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        selectedBarIndex = if (selectedBarIndex == index) -1 else index
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                if (periodDays == 7) {
                                    Box(
                                        modifier = Modifier.height(16.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (stat.totalCount > 0) {
                                            Text(
                                                text = stat.totalCount.toString(),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) colors.tertiary else colors.primary,
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(80.dp),
                                    contentAlignment = Alignment.BottomCenter,
                                ) {
                                    if (stat.totalCount == 0) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(barHeightDp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(colors.outlineVariant.copy(alpha = 0.35f)),
                                        )
                                    } else {
                                        // Stacked Bar: Fail (top, error color) + Success (bottom, primary color)
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(barHeightDp)
                                                .clip(
                                                    RoundedCornerShape(
                                                        topStart = 6.dp,
                                                        topEnd = 6.dp,
                                                        bottomStart = 3.dp,
                                                        bottomEnd = 3.dp,
                                                    ),
                                                ),
                                        ) {
                                            if (failRatio > 0f) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .weight(failRatio.coerceAtLeast(0.15f))
                                                        .background(colors.error),
                                                )
                                            }
                                            val successRatio = 1f - failRatio
                                            if (successRatio > 0f) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .weight(successRatio.coerceAtLeast(0.15f))
                                                        .background(
                                                            if (isSelected) colors.tertiary else colors.primary,
                                                        ),
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                Box(
                                    modifier = Modifier.height(16.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (periodDays == 7 || index % 6 == 0 || index == points.lastIndex) {
                                        Text(
                                            text = if (periodDays == 7) stat.dayLabel else stat.dateLabel,
                                            fontSize = 10.sp,
                                            fontWeight = if (index == points.lastIndex || isSelected) FontWeight.Bold else FontWeight.Normal,
                                            maxLines = 1,
                                            color = if (index == points.lastIndex || isSelected) colors.primary else colors.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 36-Day GitHub/Reddit Activity Rhythm Heatmap
        if (summary.heatmapDays.isNotEmpty() && summary.heatmapDays.any { it.totalCount > 0 }) {
            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.4f))
            Spacer(modifier = Modifier.height(12.dp))

            ActivityHeatmapSection(
                days = summary.heatmapDays,
                selectedIndex = selectedHeatIndex,
                onSelectIndex = { idx ->
                    selectedHeatIndex = if (selectedHeatIndex == idx) -1 else idx
                },
            )
        }

        // Personal Bests Footer
        if (summary.busiestDayCount > 0 || summary.heaviestPackageName != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (summary.busiestDayCount > 0) {
                    Text(
                        text = stringResource(R.string.stats_busiest_day, summary.busiestDayCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                val heaviestName = summary.heaviestPackageName
                if (heaviestName != null && summary.heaviestPackageBytes > 0L) {
                    Text(
                        text = stringResource(
                            R.string.stats_personal_best_heaviest,
                            heaviestName,
                            Formatter.formatShortFileSize(context, summary.heaviestPackageBytes),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ActivityHeatmapSection(
    days: List<HeatmapDayStat>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val maxDay = (days.maxOfOrNull { it.totalCount } ?: 1).coerceAtLeast(1)
    val selected = days.getOrNull(selectedIndex)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.stats_heatmap_title),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
            )
            Text(
                text = if (selected != null) {
                    stringResource(
                        R.string.stats_heatmap_day_detail,
                        selected.dateLabel,
                        selected.successCount,
                        selected.failCount,
                    )
                } else {
                    stringResource(R.string.stats_heatmap_tap_hint)
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (selected != null) colors.primary else colors.onSurfaceVariant,
            )
        }

        val rows = days.chunked(12)
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            rows.forEachIndexed { rowIdx, rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    rowItems.forEachIndexed { colIdx, stat ->
                        val flatIdx = rowIdx * 12 + colIdx
                        val isSelected = selectedIndex == flatIdx
                        val alpha = if (stat.totalCount == 0) {
                            0f
                        } else {
                            (0.24f + (stat.totalCount.toFloat() / maxDay.toFloat()) * 0.76f).coerceIn(0.24f, 1f)
                        }
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = if (stat.totalCount == 0) {
                                colors.surfaceContainerHighest.copy(alpha = 0.65f)
                            } else {
                                colors.primary.copy(alpha = alpha)
                            },
                            border = if (isSelected) BorderStroke(1.5.dp, colors.tertiary) else null,
                            modifier = Modifier
                                .weight(1f)
                                .height(18.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .clickable { onSelectIndex(flatIdx) },
                        ) {}
                    }
                    repeat((12 - rowItems.size).coerceAtLeast(0)) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) colors.primary else colors.surfaceContainerHighest,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}
