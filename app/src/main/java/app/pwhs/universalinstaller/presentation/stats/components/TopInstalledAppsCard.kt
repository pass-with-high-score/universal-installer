package app.pwhs.universalinstaller.presentation.stats.components

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.stats.TopAppStat
import coil3.compose.AsyncImage
import java.io.File

@Composable
fun TopInstalledAppsCard(
    topApps: List<TopAppStat>,
    modifier: Modifier = Modifier,
) {
    if (topApps.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val maxInstalls = (topApps.maxOfOrNull { it.totalInstalls } ?: 1).coerceAtLeast(1)

    StatsSectionCard(
        title = stringResource(R.string.stats_section_top_apps),
        icon = Icons.AutoMirrored.Rounded.TrendingUp,
        mascotRes = app.pwhs.core.R.drawable.mascot_stats_milestone,
        modifier = modifier,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            topApps.forEachIndexed { index, app ->
                val rankColor = when (index) {
                    0 -> Color(0xFFEAB308)
                    1 -> Color(0xFF94A3B8)
                    2 -> Color(0xFFCD7F32)
                    else -> colors.primary
                }
                val barFraction = (app.totalInstalls.toFloat() / maxInstalls.toFloat()).coerceIn(0.12f, 1f)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceContainerHigh.copy(alpha = 0.6f))
                        .drawBehind {
                            drawRect(
                                color = rankColor.copy(alpha = 0.10f),
                                size = Size(size.width * barFraction, size.height),
                            )
                        },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = rankColor.copy(alpha = 0.2f),
                            modifier = Modifier.size(26.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "#${index + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = rankColor,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))

                        val iconFile = app.iconPath?.let { File(it) }?.takeIf { it.exists() }
                        if (iconFile != null) {
                            AsyncImage(
                                model = iconFile,
                                contentDescription = app.appName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                        } else {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = colors.secondaryContainer,
                                modifier = Modifier.size(34.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Android,
                                        contentDescription = null,
                                        tint = colors.onSecondaryContainer,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.appName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(
                                    R.string.stats_top_app_meta,
                                    app.totalInstalls,
                                    app.updateCount,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
