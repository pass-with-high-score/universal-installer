package app.pwhs.universalinstaller.presentation.manage.inspector

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.pwhs.core.R as CoreR
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.util.AppIconData
import coil3.compose.SubcomposeAsyncImage
import coil3.compose.SubcomposeAsyncImageContent
import coil3.request.ImageRequest
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun InspectorLoadingView(
    progress: Float,
    stageRes: Int,
    modifier: Modifier = Modifier,
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0.05f, 1f),
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "inspectorLoadProgress",
    )
    val infinite = rememberInfiniteTransition(label = "inspectorLoadPulse")
    val pulseScale by infinite.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseScale",
    )
    val orbitAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orbitAngle",
    )

    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val primaryColor = MaterialTheme.colorScheme.primary
    val accentStart = Color(0xFFFB923C)
    val accentEnd = Color(0xFFEA580C)
    val pct = (animatedProgress * 100f).toInt().coerceIn(0, 100)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(156.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 7.dp.toPx()
                val inset = strokeWidth / 2f + 10.dp.toPx()
                val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                val topLeft = Offset(inset, inset)
                val radius = arcSize.width / 2f
                val center = Offset(size.width / 2f, size.height / 2f)

                // Subtle outer halo orbit ring
                drawCircle(
                    color = primaryColor.copy(alpha = 0.12f),
                    radius = size.minDimension / 2f - 2.dp.toPx(),
                    style = Stroke(width = 1.5.dp.toPx()),
                )

                // Ambient background track
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )

                // Progress sweep arc
                val sweep = (animatedProgress * 360f).coerceAtLeast(10f)
                drawArc(
                    brush = Brush.sweepGradient(listOf(accentStart, accentEnd, accentStart)),
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )

                // Tip indicator dot at current progress angle
                val tipRad = ((-90f + sweep) * PI / 180.0)
                val tipCenter = Offset(
                    x = center.x + (cos(tipRad) * radius).toFloat(),
                    y = center.y + (sin(tipRad) * radius).toFloat(),
                )
                drawCircle(color = accentEnd, radius = 5.5.dp.toPx(), center = tipCenter)
                drawCircle(color = Color.White, radius = 2.2.dp.toPx(), center = tipCenter)

                // Subtle orbiting spark dot on outer halo
                val outerR = size.minDimension / 2f - 2.dp.toPx()
                val orbitRad = (orbitAngle * PI / 180.0)
                drawCircle(
                    color = accentStart.copy(alpha = 0.75f),
                    radius = 2.8.dp.toPx(),
                    center = Offset(
                        x = center.x + (cos(orbitRad) * outerR).toFloat(),
                        y = center.y + (sin(orbitRad) * outerR).toFloat(),
                    ),
                )
            }

            Image(
                painter = painterResource(CoreR.drawable.ic_shield_scanning),
                contentDescription = null,
                modifier = Modifier
                    .size(84.dp)
                    .graphicsLayer {
                        scaleX = pulseScale
                        scaleY = pulseScale
                    },
            )
        }

        Spacer(Modifier.height(20.dp))

        Text(
            text = "$pct%",
            style = MaterialTheme.typography.headlineSmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Spacer(Modifier.height(6.dp))

        Text(
            text = stringResource(if (stageRes != 0) stageRes else R.string.inspector_loading_package),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(16.dp))

        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier
                .width(220.dp)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = accentEnd,
            trackColor = trackColor,
        )
    }
}

@Composable
internal fun InspectorAppIcon(
    packageName: String,
    isExternalApk: Boolean,
    externalBitmap: android.graphics.Bitmap?,
) {
    val context = LocalContext.current
    val iconModifier = Modifier
        .size(34.dp)
        .clip(RoundedCornerShape(9.dp))

    if (isExternalApk) {
        if (externalBitmap != null) {
            Image(
                bitmap = remember(externalBitmap) { externalBitmap.asImageBitmap() },
                contentDescription = null,
                modifier = iconModifier,
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Android,
                contentDescription = null,
                modifier = iconModifier,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
            )
        }
    } else if (packageName.isNotBlank()) {
        SubcomposeAsyncImage(
            model = ImageRequest.Builder(context).data(AppIconData(packageName)).build(),
            contentDescription = null,
            modifier = iconModifier,
            error = {
                Icon(
                    imageVector = Icons.Rounded.Android,
                    contentDescription = null,
                    modifier = iconModifier,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                )
            },
            success = { SubcomposeAsyncImageContent() },
        )
    }
}
