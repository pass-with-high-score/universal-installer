package app.pwhs.universalinstaller.presentation.stats.components

import android.text.format.Formatter
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.stats.SideloadPersona
import app.pwhs.universalinstaller.domain.stats.UserStatsSummary
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Interactive Reddit-Recap inspired Holographic Trading Card Dialog.
 * Uses a centered Dialog (avoiding ModalBottomSheet swipe-gesture deadlock) and
 * pure draw-phase Animatables so 3D tilt + holographic sheen run at 120fps with 0 recompositions.
 */
@Composable
fun StatsWrappedCardSheet(
    summary: UserStatsSummary,
    onShareCard: (hideAppNames: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val persona = summary.persona
    val palette = persona.rarity.palette()
    val year = remember { Calendar.getInstance().get(Calendar.YEAR) }

    var hideAppNames by rememberSaveable { mutableStateOf(false) }

    // Draw-phase Animatables — mutated in pointerInput without triggering recomposition
    val tiltX = remember { Animatable(0f) }
    val tiltY = remember { Animatable(0f) }

    val (floppyText, _) = remember(summary.totalBytesInstalled) {
        formatFunVolume(context, summary.totalBytesInstalled, unitMode = 1)
    }
    val volumeFormatted = remember(summary.totalBytesInstalled) {
        Formatter.formatShortFileSize(context, summary.totalBytesInstalled)
    }
    val topAppDisplay = when {
        hideAppNames -> stringResource(R.string.stats_wrapped_hidden_app)
        summary.topUpdatedApps.isNotEmpty() -> summary.topUpdatedApps.first().appName
        else -> "—"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = colors.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .widthIn(max = 440.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header with tilt hint + close button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.stats_wrapped_tilt_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = CircleShape,
                        color = colors.surfaceContainerHigh,
                        modifier = Modifier.size(32.dp),
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                // Non-rotated touch container so 3D rotation never distorts pointer coordinates
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragEnd = {
                                    scope.launch { tiltX.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow)) }
                                    scope.launch { tiltY.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow)) }
                                },
                                onDragCancel = {
                                    scope.launch { tiltX.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow)) }
                                    scope.launch { tiltY.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow)) }
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val nextY = (tiltY.value + dragAmount.x * 0.06f).coerceIn(-12f, 12f)
                                    val nextX = (tiltX.value - dragAmount.y * 0.06f).coerceIn(-12f, 12f)
                                    scope.launch { tiltY.snapTo(nextY) }
                                    scope.launch { tiltX.snapTo(nextX) }
                                },
                            )
                        },
                ) {
                    // Rotated inner card (pure GPU draw-phase transforms)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                rotationX = tiltX.value
                                rotationY = tiltY.value
                                cameraDistance = 14f * density
                            }
                            .clip(RoundedCornerShape(24.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(palette.accent, palette.secondary, Color(0xFF38BDF8)),
                                ),
                            )
                            .padding(2.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = colors.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .drawWithContent {
                                    drawContent()
                                    val shiftX = size.width * (0.5f + tiltY.value / 24f)
                                    val shiftY = size.height * (0.5f - tiltX.value / 24f)
                                    drawRect(
                                        brush = Brush.linearGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                palette.accent.copy(alpha = 0.12f),
                                                Color(0xFF38BDF8).copy(alpha = 0.10f),
                                                Color.Transparent,
                                            ),
                                            start = Offset(shiftX - size.width * 0.6f, shiftY - size.height * 0.6f),
                                            end = Offset(shiftX + size.width * 0.6f, shiftY + size.height * 0.6f),
                                        ),
                                    )
                                },
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                // TCG Header: Rarity + Persona + Clean Rate HP
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = palette.containerTint,
                                            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.55f)),
                                        ) {
                                            Text(
                                                text = "★ ${stringResource(persona.rarity.labelRes).uppercase()}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = palette.accent,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            )
                                        }
                                        Text(
                                            text = stringResource(persona.titleRes),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = colors.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        text = "${summary.successRatePercent}% ${stringResource(R.string.stats_hero_clean_label).uppercase()}",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color(0xFF22C55E),
                                    )
                                }

                                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))

                                // Framed Vector Emblem Window + Floppy Disk Metaphor
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = colors.surfaceContainerHigh.copy(alpha = 0.7f),
                                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.3f)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        HexagonalCrestBadge(
                                            icon = persona.iconVector(),
                                            rarity = persona.rarity,
                                            unlocked = true,
                                            size = 68.dp,
                                            iconSize = 32.dp,
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(
                                                text = stringResource(R.string.stats_wrapped_banner_title, year).uppercase(),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = colors.onSurfaceVariant,
                                            )
                                            Text(
                                                text = "${summary.totalSuccessInstalls} • $volumeFormatted",
                                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                                fontWeight = FontWeight.ExtraBold,
                                                color = colors.onSurface,
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = colors.surfaceContainerLow,
                                            ) {
                                                Text(
                                                    text = "≈ $floppyText",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = palette.accent,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }

                                // TCG Passive Ability Box
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = palette.containerTint,
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.stats_wrapped_ability_tag),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = palette.accent,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                                )
                                            }
                                            Text(
                                                text = stringResource(persona.abilityTitleRes),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = colors.onSurface,
                                            )
                                        }
                                        Text(
                                            text = stringResource(persona.abilityDescRes),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                }

                                // 3-Column TCG Bottom Stats
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    TcgFooterStat(
                                        label = stringResource(R.string.stats_wrapped_top_app_label),
                                        value = topAppDisplay,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TcgFooterStat(
                                        label = stringResource(R.string.stats_wrapped_streak_label),
                                        value = "${summary.longestCleanStreak.coerceAtLeast(summary.cleanInstallStreak)}",
                                        accent = Color(0xFFF97316),
                                        modifier = Modifier.weight(1f),
                                    )
                                    TcgFooterStat(
                                        label = stringResource(R.string.stats_wrapped_weakness_label),
                                        value = stringResource(persona.weaknessRes),
                                        accent = colors.error,
                                        modifier = Modifier.weight(1f),
                                    )
                                }

                                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.4f))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Lock,
                                            contentDescription = null,
                                            tint = colors.onSurfaceVariant,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Text(
                                            text = stringResource(R.string.stats_wrapped_on_device_footer),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        text = "Universal Installer",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }

                // Privacy Toggle Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.stats_wrapped_privacy_toggle),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface,
                    )
                    Switch(
                        checked = hideAppNames,
                        onCheckedChange = { hideAppNames = it },
                    )
                }

                Button(
                    onClick = { onShareCard(hideAppNames) },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = Color(0xFF0F172A),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.stats_wrapped_share_cta),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun TcgFooterStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: Color? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.surfaceContainer,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.ExtraBold,
                color = accent ?: colors.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun SideloadPersona.iconVector(): ImageVector = when (this) {
    SideloadPersona.PRIVILEGED_ALCHEMIST -> Icons.Rounded.Bolt
    SideloadPersona.BUNDLE_SURGEON -> Icons.Rounded.FolderZip
    SideloadPersona.ZERO_TRUST_GUARDIAN -> Icons.Rounded.Shield
    SideloadPersona.TIME_TRAVELER -> Icons.Rounded.History
    SideloadPersona.MINIMALIST_TINKERER -> Icons.Rounded.CleaningServices
    SideloadPersona.APP_EXPLORER -> Icons.Rounded.Explore
}
