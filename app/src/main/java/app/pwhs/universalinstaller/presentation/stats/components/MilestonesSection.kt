package app.pwhs.universalinstaller.presentation.stats.components

import android.text.format.Formatter
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MilitaryTech
import androidx.compose.material.icons.rounded.MoveToInbox
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.stats.MilestoneCategory
import app.pwhs.universalinstaller.domain.stats.MilestoneId
import app.pwhs.universalinstaller.domain.stats.MilestoneProgress
import app.pwhs.universalinstaller.domain.stats.MilestoneRarity

@Composable
fun MilestoneCategoryFilterRow(
    selectedCategory: MilestoneCategory?,
    onSelectCategory: (MilestoneCategory?) -> Unit,
    modifier: Modifier = Modifier,
    showPremiumCategory: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = selectedCategory == null,
            onClick = { onSelectCategory(null) },
            label = { Text(stringResource(R.string.stats_category_all)) },
        )
        MilestoneCategory.entries
            .filter { showPremiumCategory || it != MilestoneCategory.PREMIUM }
            .forEach { category ->
                FilterChip(
                    selected = selectedCategory == category,
                    onClick = { onSelectCategory(category) },
                    label = { Text(stringResource(category.labelRes)) },
                )
            }
    }
}

@Composable
fun RarityLegendRow(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MilestoneRarity.entries.forEach { rarity ->
            val palette = rarity.palette()
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = palette.containerTint,
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
            ) {
                Text(
                    text = stringResource(rarity.labelRes),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = palette.accent,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}

/**
 * Reddit-inspired Trophy Showcase Tile for 3-column grids: layered HexagonalCrestBadge
 * colored by Rarity tier (Common / Rare / Epic / Legendary) instead of monochrome list rows.
 */
@Composable
fun MilestoneTrophyTile(
    item: MilestoneProgress,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val palette = item.id.rarity.palette()

    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }

    val animatedProgress by animateFloatAsState(
        targetValue = if (entered) item.progressFraction else 0f,
        animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
        label = "trophyProg_${item.id.name}",
    )
    val iconPopScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.72f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "trophyPop_${item.id.name}",
    )

    val shortProgress = if (item.id.isBytes) {
        Formatter.formatShortFileSize(context, item.currentValue.coerceAtMost(item.targetValue))
    } else {
        "${item.currentValue}/${item.targetValue}"
    }

    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (item.isUnlocked) colors.surfaceContainerLow else colors.surfaceContainerLowest,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(
            width = if (item.isUnlocked) 1.3.dp else 1.dp,
            color = if (item.isUnlocked) palette.accent.copy(alpha = 0.65f) else colors.outlineVariant.copy(alpha = 0.5f),
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
        ) {
            if (item.isNewlyUnlocked) {
                val pulse = rememberInfiniteTransition(label = "newPulse")
                val badgeScale by pulse.animateFloat(
                    initialValue = 1f,
                    targetValue = 1.12f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(650, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "newBadgeScale",
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = colors.tertiary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .graphicsLayer {
                            scaleX = badgeScale
                            scaleY = badgeScale
                        },
                ) {
                    Text(
                        text = stringResource(R.string.milestone_badge_new),
                        fontSize = 8.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.onTertiary,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            } else if (!item.isUnlocked) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(13.dp),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (item.isUnlocked) 1f else 0.62f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                HexagonalCrestBadge(
                    icon = item.id.iconVector(),
                    rarity = item.id.rarity,
                    unlocked = item.isUnlocked,
                    size = 56.dp,
                    iconSize = 24.dp,
                    modifier = Modifier.graphicsLayer {
                        scaleX = iconPopScale
                        scaleY = iconPopScale
                    },
                )

                Spacer(modifier = Modifier.height(7.dp))

                Surface(
                    shape = RoundedCornerShape(5.dp),
                    color = if (item.isUnlocked) palette.containerTint else colors.surfaceContainerHighest,
                ) {
                    Text(
                        text = stringResource(item.id.rarity.labelRes).uppercase(),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (item.isUnlocked) palette.accent else colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        maxLines = 1,
                    )
                }

                Spacer(modifier = Modifier.height(5.dp))

                Text(
                    text = stringResource(item.id.titleRes),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.height(6.dp))

                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = if (item.isUnlocked) palette.accent else colors.secondary,
                    trackColor = colors.surfaceContainerHighest,
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = shortProgress,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = if (item.isUnlocked) palette.accent else colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

fun MilestoneId.iconVector(): ImageVector = when (this) {
    MilestoneId.FIRST_INSTALL -> Icons.Rounded.MoveToInbox
    MilestoneId.TEN_INSTALLS -> Icons.Rounded.Verified
    MilestoneId.FIFTY_INSTALLS -> Icons.Rounded.MilitaryTech
    MilestoneId.HUNDRED_INSTALLS -> Icons.Rounded.EmojiEvents
    MilestoneId.SPLIT_BUNDLE -> Icons.Rounded.FolderZip
    MilestoneId.OBB_MASTER -> Icons.Rounded.SportsEsports
    MilestoneId.GIGABYTE_CLUB -> Icons.Rounded.Storage
    MilestoneId.TEN_GIGABYTES -> Icons.Rounded.Storage
    MilestoneId.PRIVILEGED_USER -> Icons.Rounded.AdminPanelSettings
    MilestoneId.TIME_TRAVELER -> Icons.Rounded.History
    MilestoneId.DEBLOAT_WARRIOR -> Icons.Rounded.DeleteSweep
    MilestoneId.SECURITY_GUARDIAN -> Icons.Rounded.Security
    MilestoneId.PRO_SUPPORTER -> Icons.Rounded.WorkspacePremium
    MilestoneId.PRO_VIRUSTOTAL_GUARDIAN -> Icons.Rounded.Shield
    MilestoneId.PRO_UNLIMITED_CHAMPION -> Icons.Rounded.AutoAwesome
}
