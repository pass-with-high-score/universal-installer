package app.pwhs.universalinstaller.presentation.manage.inspector

import android.widget.Toast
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pwhs.core.util.copyToClipboard
import app.pwhs.core.util.openUriSafely
import app.pwhs.universalinstaller.R

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InspectorSecurityTab(
    manifestFlags: ManifestSecurityFlags?,
    components: List<AppComponentItem>,
    analysis: AppSecurityAnalysis?,
    vtResult: app.pwhs.core.domain.model.VtResult? = null,
    vtDisabled: Boolean = false,
    activeScannerId: app.pwhs.core.domain.scanner.ScannerProviderId = app.pwhs.core.domain.scanner.ScannerProviderId.VIRUSDETEC,
    onScanVirusTotal: () -> Unit = {},
    onOpenVtSheet: () -> Unit = {},
    onInspectTaggedComponents: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showAllUnaligned by remember { mutableStateOf(false) }
    var showAllNativeLibs by remember { mutableStateOf(false) }

    val unprotectedExported = remember(components) {
        components.count { it.exported && it.permission.isNullOrBlank() }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!vtDisabled) {
            item {
                VirusTotalActionCard(
                    vtResult = vtResult,
                    activeScannerId = activeScannerId,
                    onScan = onScanVirusTotal,
                    onOpenReport = onOpenVtSheet,
                )
            }
        }

        if (manifestFlags != null) {
            item {
                InspectorSectionCard(title = stringResource(R.string.inspector_security_flags_title)) {
                    SecurityFlagRow(
                        label = stringResource(R.string.inspector_flag_debuggable),
                        statusText = stringResource(if (manifestFlags.isDebuggable) R.string.inspector_state_enabled else R.string.inspector_state_disabled),
                        severity = if (manifestFlags.isDebuggable) FlagSeverity.Danger else FlagSeverity.Safe,
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    SecurityFlagRow(
                        label = stringResource(R.string.inspector_flag_cleartext),
                        statusText = stringResource(if (manifestFlags.usesCleartextTraffic) R.string.inspector_state_allowed else R.string.inspector_state_blocked),
                        severity = if (manifestFlags.usesCleartextTraffic) FlagSeverity.Warning else FlagSeverity.Safe,
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    SecurityFlagRow(
                        label = stringResource(R.string.inspector_flag_backup),
                        statusText = stringResource(if (manifestFlags.allowBackup) R.string.inspector_state_enabled else R.string.inspector_state_disabled),
                        severity = if (manifestFlags.allowBackup) FlagSeverity.Warning else FlagSeverity.Safe,
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    SecurityFlagRow(
                        label = stringResource(R.string.inspector_flag_network_config),
                        statusText = stringResource(if (manifestFlags.hasNetworkSecurityConfig) R.string.inspector_state_configured else R.string.inspector_state_default),
                        severity = if (manifestFlags.hasNetworkSecurityConfig) FlagSeverity.Safe else FlagSeverity.Info,
                    )
                    if (manifestFlags.isTestOnly) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        SecurityFlagRow(
                            label = stringResource(R.string.inspector_flag_test_only),
                            statusText = stringResource(R.string.inspector_state_enabled),
                            severity = FlagSeverity.Warning,
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    SecurityFlagRow(
                        label = stringResource(R.string.inspector_flag_extract_native),
                        statusText = stringResource(if (manifestFlags.extractNativeLibs) R.string.inspector_state_yes else R.string.inspector_state_no),
                        severity = FlagSeverity.Info,
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    SecurityFlagRow(
                        label = stringResource(R.string.inspector_flag_unprotected_exported),
                        statusText = unprotectedExported.toString(),
                        severity = if (unprotectedExported > 0) FlagSeverity.Warning else FlagSeverity.Safe,
                    )
                }
            }
        }

        if (analysis != null) {
            item {
                PageAlignmentSection(
                    result = analysis.pageAlignment,
                    showAll = showAllUnaligned,
                    onToggleShowAll = { showAllUnaligned = !showAllUnaligned },
                )
            }

            item {
                TrackersSection(
                    trackers = analysis.trackers,
                    onOpenTracker = { tracker ->
                        val url = tracker.website
                        if (!url.isNullOrBlank()) {
                            context.openUriSafely(url)
                        } else {
                            context.copyToClipboard(tracker.name)
                            Toast.makeText(
                                context,
                                context.getString(R.string.manage_copied_toast, tracker.name),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                    onInspectTaggedComponents = onInspectTaggedComponents,
                )
            }

            item {
                InspectorSectionCard(title = stringResource(R.string.inspector_tech_title)) {
                    if (analysis.detectedTech.isEmpty()) {
                        Text(
                            text = stringResource(R.string.inspector_tech_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            analysis.detectedTech.forEach { tech ->
                                val (bg, fg) = when (tech.category) {
                                    TechCategory.Framework -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                                    TechCategory.Language -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
                                    TechCategory.Library -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurface
                                    TechCategory.Native -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
                                }
                                Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
                                    Text(
                                        text = tech.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = fg,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (analysis.nativeLibs.isNotEmpty()) {
                item {
                    NativeLibsSection(
                        libs = analysis.nativeLibs,
                        showAll = showAllNativeLibs,
                        onToggleShowAll = { showAllNativeLibs = !showAllNativeLibs },
                    )
                }
            }

            item {
                InspectorSectionCard(title = stringResource(R.string.inspector_integrity_title)) {
                    if (analysis.apkSha256.isNotBlank()) {
                        CopyableInfoRow(context, "Base APK SHA-256", analysis.apkSha256, monospace = true)
                    }
                    if (analysis.apkMd5.isNotBlank()) {
                        CopyableInfoRow(context, "Base APK MD5", analysis.apkMd5, monospace = true)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        StatMiniPill(
                            label = stringResource(R.string.inspector_integrity_dex_count, analysis.dexCount),
                            modifier = Modifier.weight(1f),
                        )
                        StatMiniPill(
                            label = stringResource(R.string.inspector_integrity_native_count, analysis.nativeLibCount),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}
