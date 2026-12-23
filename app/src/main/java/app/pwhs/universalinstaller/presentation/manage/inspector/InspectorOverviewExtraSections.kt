package app.pwhs.universalinstaller.presentation.manage.inspector

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.ui.theme.LocalExtendedColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OverviewFeatureBadges(
    overview: AppTechnicalOverview,
    splitCount: Int,
    analysis: AppSecurityAnalysis?,
    isExternalApk: Boolean = false,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (isExternalApk) {
            FeaturePill(
                text = stringResource(R.string.inspector_badge_apk_file),
                bg = MaterialTheme.colorScheme.secondaryContainer,
                fg = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        if (overview.abis.isNotEmpty()) {
            val is64 = !overview.is32BitOnly
            FeaturePill(
                text = if (is64) "64-bit" else "32-bit only",
                bg = if (is64) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                fg = if (is64) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
            )
        }
        if (splitCount > 1) {
            FeaturePill(
                text = "Split ×$splitCount",
                bg = MaterialTheme.colorScheme.secondaryContainer,
                fg = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        analysis?.buildMetadata?.agpVersion?.let { agp ->
            FeaturePill(
                text = "AGP $agp",
                bg = MaterialTheme.colorScheme.surfaceContainerHighest,
                fg = MaterialTheme.colorScheme.onSurface,
            )
        }
        analysis?.pageAlignment?.let { align ->
            when (align.status) {
                PageAlignmentStatus.Compatible -> FeaturePill(
                    text = "16 KB Ready",
                    bg = MaterialTheme.colorScheme.primaryContainer,
                    fg = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                PageAlignmentStatus.Incompatible -> FeaturePill(
                    text = "Not 16 KB",
                    bg = MaterialTheme.colorScheme.errorContainer,
                    fg = MaterialTheme.colorScheme.onErrorContainer,
                )
                else -> Unit
            }
        }
        analysis?.buildMetadata?.signingSchemes?.takeIf { it.isNotEmpty() }?.let { schemes ->
            FeaturePill(
                text = schemes.joinToString("+"),
                bg = MaterialTheme.colorScheme.surfaceContainerHighest,
                fg = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        analysis?.detectedTech
            ?.filter { it.category == TechCategory.Framework }
            ?.take(2)
            ?.forEach { fw ->
                FeaturePill(
                    text = fw.name,
                    bg = MaterialTheme.colorScheme.tertiaryContainer,
                    fg = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
    }
}

@Composable
internal fun SizeBreakdownCard(
    context: Context,
    breakdown: ApkSizeBreakdown,
) {
    val total = breakdown.totalBytes
    if (total <= 0L) return
    val extended = LocalExtendedColors.current

    val segments = listOf(
        SizeSegment(stringResource(R.string.inspector_size_dex), breakdown.dexBytes, MaterialTheme.colorScheme.primary),
        SizeSegment(stringResource(R.string.inspector_size_native), breakdown.nativeBytes, MaterialTheme.colorScheme.tertiary),
        SizeSegment(stringResource(R.string.inspector_size_resources), breakdown.resourcesBytes, extended.warning),
        SizeSegment(stringResource(R.string.inspector_size_assets), breakdown.assetsBytes, MaterialTheme.colorScheme.secondary),
        SizeSegment(stringResource(R.string.inspector_size_other), breakdown.otherBytes, MaterialTheme.colorScheme.outline),
    ).filter { it.bytes > 0L }

    InspectorSectionCard(title = stringResource(R.string.inspector_size_breakdown_title)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            segments.forEach { seg ->
                val weight = (seg.bytes.toFloat() / total.toFloat()).coerceAtLeast(0.015f)
                Box(
                    modifier = Modifier
                        .weight(weight)
                        .fillMaxHeight()
                        .background(seg.color),
                )
            }
        }
        Column(
            modifier = Modifier.padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            segments.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    pair.forEach { seg ->
                        val pct = ((seg.bytes * 100.0) / total).coerceIn(0.0, 100.0)
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(seg.color),
                            )
                            Text(
                                text = seg.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${Formatter.formatShortFileSize(context, seg.bytes)} (${pct.toInt()}%)",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                    if (pair.size == 1) {
                        Box(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
internal fun BuildMetadataSection(
    context: Context,
    buildMeta: ApkBuildMetadata,
    showAllVersions: Boolean,
    onToggleShowAll: () -> Unit,
) {
    InspectorSectionCard(title = stringResource(R.string.inspector_build_meta_title)) {
        buildMeta.agpVersion?.let { agp ->
            CopyableInfoRow(context, stringResource(R.string.inspector_field_agp), agp, monospace = true)
        }
        if (buildMeta.libraryVersions.isNotEmpty()) {
            val visible = if (showAllVersions) buildMeta.libraryVersions else buildMeta.libraryVersions.take(8)
            visible.forEachIndexed { idx, lv ->
                if (idx > 0 || buildMeta.agpVersion != null) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 5.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = lv.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = lv.version,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (buildMeta.libraryVersions.size > 8) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(
                        onClick = onToggleShowAll,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            stringResource(
                                if (showAllVersions) R.string.inspector_show_less else R.string.inspector_show_all_libs,
                                buildMeta.libraryVersions.size,
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FeaturePill(text: String, bg: Color, fg: Color) {
    Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

private data class SizeSegment(
    val label: String,
    val bytes: Long,
    val color: Color,
)
