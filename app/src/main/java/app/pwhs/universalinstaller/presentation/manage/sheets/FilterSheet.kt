@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package app.pwhs.universalinstaller.presentation.manage

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.presentation.composable.AppModalBottomSheet

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FilterSheet(
    sortBy: UninstallSortBy,
    direction: SortDirection,
    groupBy: GroupBy,
    appFilter: Set<AppFilter>,
    unusedFilter: UnusedFilter,
    techFilters: Set<TechFilter>,
    usageGranted: Boolean,
    onSortChange: (UninstallSortBy) -> Unit,
    onGroupByChange: (GroupBy) -> Unit,
    onUnusedFilterChange: (UnusedFilter) -> Unit,
    onToggleTechFilter: (TechFilter) -> Unit,
    onRequestUsageAccess: () -> Unit,
    onResetFilters: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val resource = LocalResources.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val isDefaultState = sortBy == UninstallSortBy.Name &&
        direction == SortDirection.Asc &&
        groupBy == GroupBy.None &&
        appFilter == setOf(AppFilter.User) &&
        unusedFilter == UnusedFilter.Off &&
        techFilters.isEmpty()

    AppModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.uninstall_filter_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onResetFilters, enabled = !isDefaultState) {
                    Text(stringResource(R.string.uninstall_filter_reset))
                }
            }
            Spacer(Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.uninstall_filter_sort_section),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SortChip(UninstallSortBy.Name, sortBy, direction, stringResource(R.string.uninstall_sort_name)) {
                    onSortChange(UninstallSortBy.Name)
                }
                SortChip(UninstallSortBy.Size, sortBy, direction, stringResource(R.string.uninstall_sort_size)) {
                    onSortChange(UninstallSortBy.Size)
                }
                SortChip(UninstallSortBy.InstalledAt, sortBy, direction, stringResource(R.string.uninstall_sort_installed)) {
                    onSortChange(UninstallSortBy.InstalledAt)
                }
                SortChip(UninstallSortBy.LastUpdated, sortBy, direction, stringResource(R.string.uninstall_sort_last_updated)) {
                    onSortChange(UninstallSortBy.LastUpdated)
                }
                SortChip(UninstallSortBy.LastUsed, sortBy, direction, stringResource(R.string.uninstall_sort_last_used)) {
                    if (!usageGranted) {
                        Toast.makeText(
                            context,
                            resource.getString(R.string.uninstall_sort_usage_toast),
                            Toast.LENGTH_LONG,
                        ).show()
                        onRequestUsageAccess()
                    } else {
                        onSortChange(UninstallSortBy.LastUsed)
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.manage_filter_unused_section),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                UnusedFilter.entries.forEach { option ->
                    FilterChip(
                        selected = unusedFilter == option,
                        onClick = {
                            if (option != UnusedFilter.Off && !usageGranted) {
                                Toast.makeText(
                                    context,
                                    resource.getString(R.string.uninstall_sort_usage_toast),
                                    Toast.LENGTH_LONG,
                                ).show()
                                onRequestUsageAccess()
                            } else {
                                onUnusedFilterChange(option)
                            }
                        },
                        label = { Text(unusedFilterLabel(option)) },
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.manage_filter_tech_section),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TechFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = filter in techFilters,
                        onClick = { onToggleTechFilter(filter) },
                        label = { Text(techFilterLabel(filter)) },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onGroupByChange(if (groupBy == GroupBy.Installer) GroupBy.None else GroupBy.Installer)
                    }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.manage_group_label),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = groupBy == GroupBy.Installer,
                    onCheckedChange = {
                        onGroupByChange(if (it) GroupBy.Installer else GroupBy.None)
                    },
                )
            }
        }
    }
}

@Composable
private fun unusedFilterLabel(option: UnusedFilter): String = when (option) {
    UnusedFilter.Off -> stringResource(R.string.manage_unused_off)
    UnusedFilter.Days30 -> stringResource(R.string.manage_unused_days, 30)
    UnusedFilter.Days60 -> stringResource(R.string.manage_unused_days, 60)
    UnusedFilter.Days90 -> stringResource(R.string.manage_unused_days, 90)
}

@Composable
private fun techFilterLabel(filter: TechFilter): String = when (filter) {
    TechFilter.SplitApk -> stringResource(R.string.manage_tech_split)
    TechFilter.Sideloaded -> stringResource(R.string.manage_tech_sideloaded)
    TechFilter.OldTargetSdk -> stringResource(R.string.manage_tech_old_sdk)
    TechFilter.Bit32Only -> stringResource(R.string.manage_tech_32bit)
}
