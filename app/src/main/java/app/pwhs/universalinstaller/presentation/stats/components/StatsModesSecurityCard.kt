package app.pwhs.universalinstaller.presentation.stats.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.stats.UserStatsSummary
import kotlin.math.roundToInt

private data class ModeEntry(
    val label: String,
    val count: Int,
    val color: Color,
)

@Composable
fun ModesAndSecurityCard(
    summary: UserStatsSummary,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val allModes = listOf(
        ModeEntry(stringResource(R.string.stats_mode_shizuku), summary.shizukuModeCount, Color(0xFF38BDF8)),
        ModeEntry(stringResource(R.string.stats_mode_default), summary.defaultModeCount, colors.primary),
        ModeEntry(stringResource(R.string.stats_mode_root), summary.rootModeCount, Color(0xFFC084FC)),
        ModeEntry(stringResource(R.string.stats_mode_dhizuku), summary.dhizukuModeCount, Color(0xFFEAB308)),
    )
    val activeModes = allModes.filter { it.count > 0 }.sortedByDescending { it.count }
    val totalModes = activeModes.sumOf { it.count }
    val privilegedCount = summary.shizukuModeCount + summary.rootModeCount + summary.dhizukuModeCount
    val privilegedPercent = if (totalModes > 0) ((privilegedCount.toFloat() / totalModes) * 100f).roundToInt() else 0

    StatsSectionCard(
        title = stringResource(R.string.stats_section_modes_security),
        icon = Icons.Rounded.AdminPanelSettings,
        mascotRes = app.pwhs.core.R.drawable.mascot_appshield_safe,
        modifier = modifier,
        trailingHeader = if (privilegedPercent > 0) {
            {
                Text(
                    text = stringResource(R.string.stats_privileged_ratio, privilegedPercent),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF38BDF8),
                )
            }
        } else null,
    ) {
        if (activeModes.isEmpty()) {
            Text(
                text = stringResource(R.string.stats_no_mode_data),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(colors.surfaceContainerHighest),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                activeModes.forEach { entry ->
                    val ratio = entry.count.toFloat() / totalModes.toFloat()
                    Box(
                        modifier = Modifier
                            .weight(ratio.coerceAtLeast(0.05f))
                            .fillMaxHeight()
                            .background(entry.color),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                activeModes.forEach { entry ->
                    val pct = ((entry.count.toFloat() / totalModes.toFloat()) * 100f).roundToInt()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(entry.color),
                            )
                            Text(
                                text = entry.label,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = colors.onSurface,
                            )
                        }
                        Text(
                            text = "${entry.count} ($pct%)",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.4f))
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.primary.copy(alpha = 0.14f),
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                Column {
                    Text(
                        text = summary.virusTotalScans.toString(),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.stats_vt_scans),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.tertiary.copy(alpha = 0.14f),
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = colors.tertiary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                Column {
                    Text(
                        text = summary.trackerScans.toString(),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.onSurface,
                    )
                    Text(
                        text = if (summary.trackersDetectedCount > 0) {
                            stringResource(R.string.stats_trackers_found, summary.trackersDetectedCount)
                        } else {
                            stringResource(R.string.stats_tracker_scans)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (summary.trackersDetectedCount > 0) colors.error else colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
