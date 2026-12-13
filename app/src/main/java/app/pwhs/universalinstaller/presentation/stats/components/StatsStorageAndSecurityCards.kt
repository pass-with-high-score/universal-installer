package app.pwhs.universalinstaller.presentation.stats.components

import android.text.format.Formatter
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.stats.UserStatsSummary
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Composable
fun StorageFormatsCard(
    summary: UserStatsSummary,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var unitMode by rememberSaveable { mutableIntStateOf(0) }
    val animFraction = rememberGrowFloat(target = 1f, durationMillis = 800)

    val animatedBytes = (summary.totalBytesInstalled * animFraction).roundToLong()
    val (volumeTitle, funSubtitle) = formatFunVolume(context, animatedBytes, unitMode)
    val cleanedFormatted = Formatter.formatFileSize(
        context,
        (summary.totalBytesCleaned * animFraction).roundToLong(),
    )

    val singleColor = colors.primary
    val splitColor = Color(0xFF38BDF8)
    val obbColor = Color(0xFFC084FC)

    StatsSectionCard(
        title = stringResource(R.string.stats_section_storage_formats),
        icon = Icons.Rounded.Storage,
        mascotRes = app.pwhs.core.R.drawable.mascot_stats_storage,
        modifier = modifier,
        trailingHeader = {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = colors.surfaceContainerHighest,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { unitMode = (unitMode + 1) % 3 },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(R.string.stats_unit_tap_hint),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                    )
                }
            }
        },
    ) {
        // Clickable Hero Volume + Sparkline Curve (No nested inner cards!)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { unitMode = (unitMode + 1) % 3 }
                .padding(vertical = 2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.stats_bytes_installed),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        text = volumeTitle,
                        style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (funSubtitle != null) {
                        Text(
                            text = funSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Storage Freed callout on the right
                Column(horizontalAlignment = Alignment.End) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CleaningServices,
                            contentDescription = null,
                            tint = Color(0xFF22C55E),
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(R.string.stats_bytes_cleaned),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = cleanedFormatted,
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF22C55E),
                    )
                    if (summary.totalFilesCleaned > 0) {
                        Text(
                            text = stringResource(R.string.stats_files_cleaned_sub, summary.totalFilesCleaned),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Smooth Canvas Area Sparkline derived from recent activity
            VolumeSparkline(
                activityCounts = summary.last7DaysActivity.map { it.totalCount },
                lineColor = colors.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.4f))
        Spacer(modifier = Modifier.height(12.dp))

        // Color-Coded Format Distribution Bar + Matching Dots Legend
        val totalFmt = (summary.singleApkCount + summary.splitBundleCount + summary.obbInstallCount).coerceAtLeast(1)
        val singleRatio = summary.singleApkCount.toFloat() / totalFmt
        val splitRatio = summary.splitBundleCount.toFloat() / totalFmt
        val obbRatio = summary.obbInstallCount.toFloat() / totalFmt

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(colors.surfaceContainerHighest),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (summary.singleApkCount > 0) {
                Box(
                    modifier = Modifier
                        .weight(singleRatio.coerceAtLeast(0.05f))
                        .fillMaxHeight()
                        .background(singleColor),
                )
            }
            if (summary.splitBundleCount > 0) {
                Box(
                    modifier = Modifier
                        .weight(splitRatio.coerceAtLeast(0.05f))
                        .fillMaxHeight()
                        .background(splitColor),
                )
            }
            if (summary.obbInstallCount > 0) {
                Box(
                    modifier = Modifier
                        .weight(obbRatio.coerceAtLeast(0.05f))
                        .fillMaxHeight()
                        .background(obbColor),
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            FormatLegendItem(
                color = singleColor,
                label = stringResource(R.string.stats_format_single_apk),
                count = summary.singleApkCount,
                modifier = Modifier.weight(1f),
            )
            FormatLegendItem(
                color = splitColor,
                label = stringResource(R.string.stats_format_split_bundle),
                count = summary.splitBundleCount,
                modifier = Modifier.weight(1f),
            )
            FormatLegendItem(
                color = obbColor,
                label = stringResource(R.string.stats_format_obb),
                count = summary.obbInstallCount,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun VolumeSparkline(
    activityCounts: List<Int>,
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val points = if (activityCounts.size >= 2 && activityCounts.any { it > 0 }) {
            var running = 0
            activityCounts.map { count ->
                running += count
                running.toFloat()
            }
        } else {
            listOf(0.15f, 0.25f, 0.22f, 0.4f, 0.55f, 0.7f, 0.85f)
        }
        val maxVal = points.maxOrNull()?.coerceAtLeast(1f) ?: 1f
        val stepX = size.width / (points.size - 1).coerceAtLeast(1)

        val linePath = Path()
        val fillPath = Path()
        points.forEachIndexed { idx, value ->
            val x = idx * stepX
            val normalized = (value / maxVal).coerceIn(0.06f, 1f)
            val y = size.height * (1f - normalized * 0.82f)
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                val prevX = (idx - 1) * stepX
                val prevNorm = (points[idx - 1] / maxVal).coerceIn(0.06f, 1f)
                val prevY = size.height * (1f - prevNorm * 0.82f)
                val ctrlX = (prevX + x) / 2f
                linePath.cubicTo(ctrlX, prevY, ctrlX, y, x, y)
                fillPath.cubicTo(ctrlX, prevY, ctrlX, y, x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.22f), Color.Transparent),
            ),
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun FormatLegendItem(
    color: Color,
    label: String,
    count: Int,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(end = 6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color),
            )
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

