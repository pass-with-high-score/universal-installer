package app.pwhs.universalinstaller.presentation.manage.inspector

import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pwhs.core.util.AndroidVersionUtil
import app.pwhs.core.util.copyToClipboard
import app.pwhs.universalinstaller.R

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InspectorOverviewTab(
    overview: AppTechnicalOverview,
    splits: List<SplitApkItem>,
    securityAnalysis: AppSecurityAnalysis? = null,
    isExternalApk: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showAllVersions by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            OverviewFeatureBadges(
                overview = overview,
                splitCount = splits.size,
                analysis = securityAnalysis,
                isExternalApk = isExternalApk,
            )
        }

        val breakdown = securityAnalysis?.sizeBreakdown
        if (breakdown != null && breakdown.totalBytes > 0L) {
            item {
                SizeBreakdownCard(context = context, breakdown = breakdown)
            }
        }

        if (overview.is32BitOnly) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.inspector_32bit_warning_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = stringResource(R.string.inspector_32bit_warning_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                            )
                        }
                    }
                }
            }
        }

        item {
            InspectorSectionCard(title = stringResource(R.string.inspector_section_package)) {
                CopyableInfoRow(context, stringResource(R.string.inspector_field_package), overview.packageName, monospace = true)
                CopyableInfoRow(
                    context,
                    stringResource(R.string.inspector_field_version),
                    "${overview.versionName.ifBlank { "—" }} (${overview.versionCode})",
                )
                CopyableInfoRow(
                    context,
                    stringResource(R.string.inspector_field_sdk),
                    buildString {
                        append("Min ${formatSdk(overview.minSdk)}")
                        append(" · Target ${formatSdk(overview.targetSdk)}")
                        if (overview.compileSdk > 0) append(" · Compile ${overview.compileSdk}")
                    },
                )
                if (overview.uid > 0) {
                    CopyableInfoRow(context, "UID", overview.uid.toString())
                }
                if (overview.firstInstallTime > 0L) {
                    CopyableInfoRow(
                        context,
                        stringResource(R.string.inspector_field_installed),
                        DateUtils.formatDateTime(
                            context,
                            overview.firstInstallTime,
                            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME,
                        ),
                    )
                }
                if (overview.lastUpdateTime > 0L) {
                    CopyableInfoRow(
                        context,
                        stringResource(R.string.inspector_field_updated),
                        DateUtils.formatDateTime(
                            context,
                            overview.lastUpdateTime,
                            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME,
                        ),
                    )
                }
                overview.installerPackage?.let {
                    CopyableInfoRow(context, stringResource(R.string.inspector_field_installer), it, monospace = true)
                }
                overview.initiatingPackage?.takeIf { it != overview.installerPackage }?.let {
                    CopyableInfoRow(context, stringResource(R.string.inspector_field_initiating), it, monospace = true)
                }
                CopyableInfoRow(context, stringResource(R.string.inspector_field_source_dir), overview.sourceDir, monospace = true)
                if (overview.dataDir.isNotBlank()) {
                    CopyableInfoRow(context, stringResource(R.string.inspector_field_data_dir), overview.dataDir, monospace = true)
                }
            }
        }

        item {
            InspectorSectionCard(title = stringResource(R.string.inspector_section_abi)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 8.dp),
                ) {
                    Icon(
                        Icons.Rounded.Memory,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = if (overview.abis.isEmpty()) {
                            stringResource(R.string.inspector_abi_arch_independent)
                        } else {
                            stringResource(R.string.inspector_abi_count, overview.abis.size)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (overview.abis.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        overview.abis.forEach { abi ->
                            val is64 = abi == "arm64-v8a" || abi == "x86_64"
                            Surface(
                                color = if (is64) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = abi,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (is64) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            InspectorSectionCard(
                title = stringResource(
                    R.string.inspector_section_splits,
                    splits.size,
                    Formatter.formatShortFileSize(context, overview.totalApkBytes),
                ),
            ) {
                splits.forEachIndexed { idx, split ->
                    if (idx > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                context.copyToClipboard(split.path)
                                Toast.makeText(context, context.getString(R.string.manage_copied_toast, split.name), Toast.LENGTH_SHORT).show()
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            Icons.Rounded.FolderZip,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = split.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = splitCategoryLabel(split.category),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = Formatter.formatShortFileSize(context, split.sizeBytes),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        val buildMeta = securityAnalysis?.buildMetadata
        if (buildMeta != null && (buildMeta.agpVersion != null || buildMeta.libraryVersions.isNotEmpty())) {
            item {
                BuildMetadataSection(
                    context = context,
                    buildMeta = buildMeta,
                    showAllVersions = showAllVersions,
                    onToggleShowAll = { showAllVersions = !showAllVersions },
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
internal fun InspectorSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 10.dp),
            )
            content()
        }
    }
}

@Composable
internal fun CopyableInfoRow(
    context: Context,
    label: String,
    value: String,
    monospace: Boolean = false,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable {
                context.copyToClipboard(value)
                Toast.makeText(context, context.getString(R.string.manage_copied_toast, label), Toast.LENGTH_SHORT).show()
            }
            .padding(vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
                Icons.Rounded.ContentCopy,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun formatSdk(sdk: Int): String {
    if (sdk <= 0) return "—"
    val version = AndroidVersionUtil.versionNameOrNull(sdk)
    return if (!version.isNullOrBlank()) "$sdk (Android $version)" else sdk.toString()
}

@Composable
private fun splitCategoryLabel(category: SplitCategory): String = when (category) {
    SplitCategory.Base -> stringResource(R.string.inspector_split_base)
    SplitCategory.Abi -> stringResource(R.string.inspector_split_abi)
    SplitCategory.Density -> stringResource(R.string.inspector_split_density)
    SplitCategory.Language -> stringResource(R.string.inspector_split_language)
    SplitCategory.Feature -> stringResource(R.string.inspector_split_feature)
}
