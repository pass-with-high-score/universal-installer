package app.pwhs.universalinstaller.presentation.stats.components

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.stats.MilestoneRarity
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin

internal data class RarityPalette(
    val accent: Color,
    val secondary: Color,
    val containerTint: Color,
)

internal fun MilestoneRarity.palette(): RarityPalette = when (this) {
    MilestoneRarity.COMMON -> RarityPalette(
        accent = Color(0xFF94A3B8),
        secondary = Color(0xFFCBD5E1),
        containerTint = Color(0x2494A3B8),
    )
    MilestoneRarity.RARE -> RarityPalette(
        accent = Color(0xFF38BDF8),
        secondary = Color(0xFF2563EB),
        containerTint = Color(0x2438BDF8),
    )
    MilestoneRarity.EPIC -> RarityPalette(
        accent = Color(0xFFC084FC),
        secondary = Color(0xFF9333EA),
        containerTint = Color(0x26C084FC),
    )
    MilestoneRarity.LEGENDARY -> RarityPalette(
        accent = Color(0xFFEAB308),
        secondary = Color(0xFFF97316),
        containerTint = Color(0x28EAB308),
    )
}

internal fun streakFlameColor(streak: Int): Color = when {
    streak >= 30 -> Color(0xFFC084FC)
    streak >= 10 -> Color(0xFF38BDF8)
    else -> Color(0xFFF97316)
}

@Composable
internal fun HexagonalCrestBadge(
    icon: ImageVector,
    rarity: MilestoneRarity,
    unlocked: Boolean,
    size: Dp = 56.dp,
    iconSize: Dp = 26.dp,
    modifier: Modifier = Modifier,
) {
    val palette = rarity.palette()
    val lockedBorder = MaterialTheme.colorScheme.outlineVariant
    val lockedIconTint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val outerRadius = this.size.minDimension / 2f - 3.dp.toPx()
            val innerRadius = outerRadius * 0.72f

            val hexPath = Path().apply {
                for (i in 0 until 6) {
                    val angle = (PI / 3.0 * i - PI / 2.0)
                    val x = cx + outerRadius * cos(angle).toFloat()
                    val y = cy + outerRadius * sin(angle).toFloat()
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }

            if (unlocked) {
                drawPath(
                    path = hexPath,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            palette.accent.copy(alpha = 0.28f),
                            palette.secondary.copy(alpha = 0.14f),
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(this.size.width, this.size.height),
                    ),
                )
                drawPath(
                    path = hexPath,
                    brush = Brush.linearGradient(
                        colors = listOf(palette.accent, palette.secondary),
                        start = Offset(0f, 0f),
                        end = Offset(this.size.width, this.size.height),
                    ),
                    style = Stroke(width = 2.4.dp.toPx()),
                )
                drawCircle(
                    color = palette.accent.copy(alpha = 0.45f),
                    radius = innerRadius * 0.85f,
                    center = Offset(cx, cy),
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f),
                    ),
                )
            } else {
                drawPath(
                    path = hexPath,
                    color = lockedBorder.copy(alpha = 0.14f),
                )
                drawPath(
                    path = hexPath,
                    color = lockedBorder.copy(alpha = 0.6f),
                    style = Stroke(
                        width = 1.6.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
                    ),
                )
            }
        }

        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (unlocked) palette.accent else lockedIconTint,
            modifier = Modifier.size(iconSize),
        )
    }
}

internal fun formatFunVolume(
    context: Context,
    bytes: Long,
    unitMode: Int,
): Pair<String, String?> {
    val safeBytes = bytes.coerceAtLeast(0L)
    val nf = NumberFormat.getNumberInstance(Locale.getDefault())
    return when (unitMode % 3) {
        1 -> {
            val floppies = (safeBytes / 1_474_560.0).roundToLong().coerceAtLeast(if (safeBytes > 0) 1L else 0L)
            context.getString(R.string.stats_unit_floppies, nf.format(floppies)) to
                context.getString(R.string.stats_unit_floppies_sub)
        }
        2 -> {
            val cds = (safeBytes / 734_003_200.0)
            val cdStr = if (cds >= 10.0) nf.format(cds.roundToLong()) else String.format(Locale.getDefault(), "%.1f", cds)
            context.getString(R.string.stats_unit_cds, cdStr) to
                context.getString(R.string.stats_unit_cds_sub)
        }
        else -> Formatter.formatFileSize(context, safeBytes) to null
    }
}
