package app.pwhs.universalinstaller.presentation.manage.inspector

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.ui.theme.LocalExtendedColors

internal enum class BulkActionKind {
    DisableAdsTrackers,
    DisableFiltered,
    EnableFiltered,
    RestoreAll,
}

internal data class PendingBulkAction(
    val kind: BulkActionKind,
    val targets: List<AppComponentItem>,
) {
    val enables: Boolean
        get() = kind == BulkActionKind.EnableFiltered || kind == BulkActionKind.RestoreAll
}

@Composable
internal fun InspectorComponentsBulkBar(
    allComponents: List<AppComponentItem>,
    filteredComponents: List<AppComponentItem>,
    hasActiveFilter: Boolean,
    bulkToggleState: BulkToggleProgress?,
    onConfirmBulkToggle: (List<AppComponentItem>, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingAction by remember { mutableStateOf<PendingBulkAction?>(null) }
    val extended = LocalExtendedColors.current

    if (bulkToggleState != null) {
        val labelRes = if (bulkToggleState.enabling) {
            R.string.inspector_bulk_enabling_progress
        } else {
            R.string.inspector_bulk_disabling_progress
        }
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
            ),
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(labelRes, bulkToggleState.completed, bulkToggleState.total),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                if (bulkToggleState.completed == 0) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(
                        progress = {
                            (bulkToggleState.completed.toFloat() / bulkToggleState.total.coerceAtLeast(1))
                                .coerceIn(0f, 1f)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        return
    }

    val enabledAdsTrackers = remember(allComponents) {
        allComponents.filter { it.enabled && it.libraryTag?.isTrackerOrAd == true }
    }
    val disabledAll = remember(allComponents) {
        allComponents.filter { !it.enabled }
    }
    val filteredToDisable = remember(filteredComponents, hasActiveFilter) {
        if (hasActiveFilter) filteredComponents.filter { it.enabled } else emptyList()
    }
    val filteredToEnable = remember(filteredComponents, hasActiveFilter) {
        if (hasActiveFilter) filteredComponents.filter { !it.enabled } else emptyList()
    }

    val adsKeys = remember(enabledAdsTrackers) { enabledAdsTrackers.mapTo(mutableSetOf()) { it.className } }
    val disabledAllKeys = remember(disabledAll) { disabledAll.mapTo(mutableSetOf()) { it.className } }
    val showFilteredDisable = filteredToDisable.isNotEmpty() &&
        filteredToDisable.mapTo(mutableSetOf()) { it.className } != adsKeys
    val showFilteredEnable = filteredToEnable.isNotEmpty() &&
        filteredToEnable.mapTo(mutableSetOf()) { it.className } != disabledAllKeys

    if (enabledAdsTrackers.isEmpty() && disabledAll.isEmpty() && !showFilteredDisable && !showFilteredEnable) {
        return
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (enabledAdsTrackers.isNotEmpty()) {
            BulkActionButton(
                label = stringResource(R.string.inspector_bulk_disable_ads, enabledAdsTrackers.size),
                icon = Icons.Rounded.Block,
                containerColor = extended.warningContainer,
                contentColor = extended.warning,
                onClick = {
                    pendingAction = PendingBulkAction(BulkActionKind.DisableAdsTrackers, enabledAdsTrackers)
                },
            )
        }
        if (showFilteredDisable) {
            BulkActionButton(
                label = stringResource(R.string.inspector_bulk_disable_filtered, filteredToDisable.size),
                icon = Icons.Rounded.LayersClear,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                onClick = {
                    pendingAction = PendingBulkAction(BulkActionKind.DisableFiltered, filteredToDisable)
                },
            )
        }
        if (showFilteredEnable) {
            BulkActionButton(
                label = stringResource(R.string.inspector_bulk_enable_filtered, filteredToEnable.size),
                icon = Icons.Rounded.CheckCircleOutline,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                onClick = {
                    pendingAction = PendingBulkAction(BulkActionKind.EnableFiltered, filteredToEnable)
                },
            )
        }
        if (disabledAll.isNotEmpty()) {
            BulkActionButton(
                label = stringResource(R.string.inspector_bulk_restore_all, disabledAll.size),
                icon = Icons.Rounded.Restore,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                onClick = {
                    pendingAction = PendingBulkAction(BulkActionKind.RestoreAll, disabledAll)
                },
            )
        }
    }

    pendingAction?.let { action ->
        BulkConfirmDialog(
            action = action,
            onDismiss = { pendingAction = null },
            onConfirm = {
                pendingAction = null
                onConfirmBulkToggle(action.targets, action.enables)
            },
        )
    }
}

@Composable
private fun BulkActionButton(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
) {
    FilledTonalButton(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text = label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun BulkConfirmDialog(
    action: PendingBulkAction,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val breakdown = remember(action.targets) { formatTypeBreakdown(action.targets) }
    val count = action.targets.size
    val title = when (action.kind) {
        BulkActionKind.DisableAdsTrackers -> stringResource(R.string.inspector_bulk_confirm_disable_ads_title, count)
        BulkActionKind.DisableFiltered -> stringResource(R.string.inspector_bulk_confirm_disable_filtered_title, count)
        BulkActionKind.EnableFiltered,
        BulkActionKind.RestoreAll,
        -> stringResource(R.string.inspector_bulk_confirm_enable_title, count)
    }
    val body = when (action.kind) {
        BulkActionKind.DisableAdsTrackers ->
            stringResource(R.string.inspector_bulk_confirm_disable_ads_body, breakdown)
        BulkActionKind.DisableFiltered -> {
            val allAds = action.targets.all { it.libraryTag?.isTrackerOrAd == true }
            stringResource(
                if (allAds) R.string.inspector_bulk_confirm_disable_ads_body
                else R.string.inspector_bulk_confirm_disable_filtered_body,
                breakdown,
            )
        }
        BulkActionKind.EnableFiltered,
        BulkActionKind.RestoreAll,
        -> stringResource(R.string.inspector_bulk_confirm_enable_body, breakdown)
    }
    val confirmLabel = stringResource(
        if (action.enables) R.string.inspector_bulk_confirm_enable_btn
        else R.string.inspector_bulk_confirm_disable_btn,
        count,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            FilledTonalButton(
                onClick = onConfirm,
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

private fun formatTypeBreakdown(targets: List<AppComponentItem>): String =
    ComponentType.entries.mapNotNull { type ->
        val n = targets.count { it.type == type }
        if (n == 0) null else "$n ${type.pluralLabel}"
    }.joinToString(" · ")

private val ComponentType.pluralLabel: String
    get() = when (this) {
        ComponentType.Activity -> "Activities"
        ComponentType.Service -> "Services"
        ComponentType.Receiver -> "Receivers"
        ComponentType.Provider -> "Providers"
    }
