package app.pwhs.universalinstaller.presentation.manage.inspector

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Launch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pwhs.core.util.copyToClipboard
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.ui.theme.LocalExtendedColors

private enum class ComponentSection { Activities, Services, Receivers, Providers, DeepLinks }

@Composable
internal fun InspectorComponentsTab(
    components: List<AppComponentItem>,
    deepLinks: List<DeepLinkInfo>,
    privilegedReady: Boolean,
    onLaunchActivity: (AppComponentItem) -> Unit,
    onToggleComponent: (AppComponentItem, Boolean) -> Unit,
    taggedOnly: Boolean = false,
    onTaggedOnlyChange: (Boolean) -> Unit = {},
    isExternalApk: Boolean = false,
    onOpenEngineSheet: () -> Unit = {},
    bulkToggleState: BulkToggleProgress? = null,
    onBatchToggleComponents: (List<AppComponentItem>, Boolean) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var section by remember { mutableStateOf(ComponentSection.Activities) }
    var query by remember { mutableStateOf("") }
    var exportedOnly by remember { mutableStateOf(false) }
    var disabledOnly by remember { mutableStateOf(false) }
    var bootOnly by remember { mutableStateOf(false) }

    val counts = remember(components, deepLinks) {
        mapOf(
            ComponentSection.Activities to components.count { it.type == ComponentType.Activity },
            ComponentSection.Services to components.count { it.type == ComponentType.Service },
            ComponentSection.Receivers to components.count { it.type == ComponentType.Receiver },
            ComponentSection.Providers to components.count { it.type == ComponentType.Provider },
            ComponentSection.DeepLinks to deepLinks.size,
        )
    }

    val filteredComponents = remember(components, section, query, exportedOnly, disabledOnly, bootOnly, taggedOnly) {
        val targetType = when (section) {
            ComponentSection.Activities -> ComponentType.Activity
            ComponentSection.Services -> ComponentType.Service
            ComponentSection.Receivers -> ComponentType.Receiver
            ComponentSection.Providers -> ComponentType.Provider
            ComponentSection.DeepLinks -> null
        } ?: return@remember emptyList()

        components.filter { item ->
            item.type == targetType &&
                (!exportedOnly || item.exported) &&
                (!disabledOnly || !item.enabled) &&
                (!bootOnly || item.isBootReceiver) &&
                (!taggedOnly || item.libraryTag != null) &&
                (query.isBlank() ||
                    item.className.contains(query, ignoreCase = true) ||
                    item.label.contains(query, ignoreCase = true) ||
                    item.libraryTag?.name?.contains(query, ignoreCase = true) == true)
        }
    }

    val filteredDeepLinks = remember(deepLinks, query) {
        deepLinks.filter { link ->
            query.isBlank() ||
                link.uriPattern.contains(query, ignoreCase = true) ||
                link.activityName.contains(query, ignoreCase = true)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.inspector_components_search_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = null)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ComponentSection.entries.forEach { sec ->
                val count = counts[sec] ?: 0
                FilterChip(
                    selected = section == sec,
                    onClick = {
                        section = sec
                        if (sec != ComponentSection.Receivers) bootOnly = false
                    },
                    label = { Text("${sectionLabel(sec)} ($count)") },
                )
            }
        }

        if (section != ComponentSection.DeepLinks) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = exportedOnly,
                    onClick = { exportedOnly = !exportedOnly },
                    label = { Text(stringResource(R.string.inspector_filter_exported)) },
                )
                FilterChip(
                    selected = disabledOnly,
                    onClick = { disabledOnly = !disabledOnly },
                    label = { Text(stringResource(R.string.manage_filter_disabled)) },
                )
                FilterChip(
                    selected = taggedOnly,
                    onClick = { onTaggedOnlyChange(!taggedOnly) },
                    label = { Text(stringResource(R.string.inspector_filter_tagged)) },
                )
                if (section == ComponentSection.Receivers) {
                    FilterChip(
                        selected = bootOnly,
                        onClick = { bootOnly = !bootOnly },
                        label = { Text(stringResource(R.string.inspector_filter_boot)) },
                    )
                }
            }
        }

        if (privilegedReady && !isExternalApk && section != ComponentSection.DeepLinks) {
            InspectorComponentsBulkBar(
                allComponents = components,
                filteredComponents = filteredComponents,
                hasActiveFilter = query.isNotBlank() || exportedOnly || disabledOnly || bootOnly || taggedOnly,
                bulkToggleState = bulkToggleState,
                onConfirmBulkToggle = onBatchToggleComponents,
            )
        }

        if (!privilegedReady && !isExternalApk && section != ComponentSection.DeepLinks) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.inspector_components_privileged_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        androidx.compose.material3.FilledTonalButton(
                            onClick = onOpenEngineSheet,
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(stringResource(R.string.inspector_btn_enable_privileged))
                        }
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (section == ComponentSection.DeepLinks) {
                if (filteredDeepLinks.isEmpty()) {
                    item { EmptyComponentsHint(stringResource(R.string.inspector_deeplinks_empty)) }
                } else {
                    items(filteredDeepLinks, key = { "${it.activityName}|${it.uriPattern}" }) { link ->
                        DeepLinkRow(
                            link = link,
                            onTest = {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link.uriPattern)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching { context.startActivity(intent) }.onFailure {
                                    context.copyToClipboard(link.uriPattern)
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.manage_copied_toast, link.uriPattern),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                        )
                    }
                }
            } else {
                if (filteredComponents.isEmpty()) {
                    item { EmptyComponentsHint(stringResource(R.string.inspector_components_empty)) }
                } else {
                    items(filteredComponents, key = { "${it.type.name}|${it.className}" }) { item ->
                        ComponentCard(
                            item = item,
                            privilegedReady = privilegedReady && !isExternalApk,
                            isExternalApk = isExternalApk,
                            switchEnabled = bulkToggleState == null,
                            onLaunch = { onLaunchActivity(item) },
                            onToggle = { enabled -> onToggleComponent(item, enabled) },
                            onCopy = {
                                context.copyToClipboard(item.className)
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.manage_copied_toast, item.shortName),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComponentCard(
    item: AppComponentItem,
    privilegedReady: Boolean,
    isExternalApk: Boolean = false,
    switchEnabled: Boolean = true,
    onLaunch: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onCopy: () -> Unit,
) {
    val extended = LocalExtendedColors.current
    Card(
        onClick = onCopy,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = item.shortName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.label.isNotBlank() && item.label != item.shortName) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                item.libraryTag?.description?.takeIf { it.isNotBlank() }?.let { desc ->
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                item.permission?.takeIf { it.isNotBlank() }?.let { perm ->
                    Text(
                        text = "Perm: ${perm.substringAfterLast('.')}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item.libraryTag?.let { tag ->
                        SmallTag(
                            text = tag.name,
                            bg = if (tag.isTrackerOrAd) extended.warningContainer else MaterialTheme.colorScheme.secondaryContainer,
                            fg = if (tag.isTrackerOrAd) extended.warning else MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                    if (item.exported) {
                        SmallTag(
                            text = stringResource(R.string.inspector_tag_exported),
                            bg = MaterialTheme.colorScheme.primaryContainer,
                            fg = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    if (!item.enabled) {
                        SmallTag(
                            text = stringResource(R.string.manage_disabled_badge),
                            bg = MaterialTheme.colorScheme.errorContainer,
                            fg = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                    if (item.isBootReceiver) {
                        SmallTag(
                            text = "BOOT",
                            bg = MaterialTheme.colorScheme.tertiaryContainer,
                            fg = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
            }

            if (!isExternalApk && item.type == ComponentType.Activity && item.enabled && (item.exported || privilegedReady)) {
                IconButton(onClick = onLaunch) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Launch,
                        contentDescription = stringResource(R.string.inspector_launch_activity_cd),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (privilegedReady && !isExternalApk) {
                Switch(
                    checked = item.enabled,
                    onCheckedChange = onToggle,
                    enabled = switchEnabled,
                )
            }
        }
    }
}

@Composable
private fun DeepLinkRow(link: DeepLinkInfo, onTest: () -> Unit) {
    Card(
        onClick = onTest,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                Icons.Rounded.Link,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = link.uriPattern,
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = link.activityName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.AutoMirrored.Rounded.Launch,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SmallTag(text: String, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color) {
    Surface(color = bg, shape = RoundedCornerShape(6.dp)) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun EmptyComponentsHint(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(24.dp),
    )
}

@Composable
private fun sectionLabel(section: ComponentSection): String = when (section) {
    ComponentSection.Activities -> stringResource(R.string.inspector_comp_activities)
    ComponentSection.Services -> stringResource(R.string.inspector_comp_services)
    ComponentSection.Receivers -> stringResource(R.string.inspector_comp_receivers)
    ComponentSection.Providers -> stringResource(R.string.inspector_comp_providers)
    ComponentSection.DeepLinks -> stringResource(R.string.inspector_comp_deeplinks)
}
