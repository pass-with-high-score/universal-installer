package app.pwhs.universalinstaller.presentation.manage

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.model.InstalledApp
import app.pwhs.universalinstaller.presentation.manage.AppCard
import app.pwhs.universalinstaller.presentation.manage.GroupBy
import app.pwhs.universalinstaller.presentation.manage.GroupHeader
import app.pwhs.universalinstaller.presentation.manage.resolveInstallerInfo

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalFoundationApi::class,
)
@Composable
internal fun AppListLayout(
    filteredApps: List<InstalledApp>,
    isSelectionMode: Boolean,
    selectedPackages: Set<String>,
    blockedPackages: Set<String>,
    groupBy: GroupBy,
    isRefreshing: Boolean,
    listState: LazyListState,
    onRefresh: () -> Unit,
    onShowActions: (InstalledApp) -> Unit,
    onToggleSelection: (String) -> Unit,
    modifier: Modifier = Modifier,
    activePackageName: String? = null,
) {
    val sideloadLabel = stringResource(R.string.manage_group_other)
    val pullRefreshState = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = pullRefreshState,
        indicator = {
            PullToRefreshDefaults.LoadingIndicator(
                state = pullRefreshState,
                isRefreshing = isRefreshing,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        },
        modifier = modifier,
    ) {
        LazyColumn(
            state = listState,
            // Extra bottom space so the FAB doesn't overlap the last card's
            // Uninstall button — 56dp FAB + 16dp inset + breathing room.
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            item(key = "trial_expired_banner") {
                app.pwhs.universalinstaller.presentation.pro.components.TrialExpiredBanner()
            }
            if (groupBy == GroupBy.Installer) {
                // Group-by-installer view. We compute the bucket label per app
                // (known store → display name; everything else → sideload), then
                // sort groups by name so the order is stable across loads.
                val grouped = filteredApps.groupBy { app ->
                    resolveInstallerInfo(app.installerPackage, app.packageName)
                        ?.displayName ?: sideloadLabel
                }.toSortedMap()
                grouped.entries.forEachIndexed { groupIndex, (groupName, apps) ->
                    if (groupIndex > 0) {
                        item(key = "spacer:$groupName") {
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                    stickyHeader(key = "h:$groupName") {
                        GroupHeader(
                            title = groupName,
                            count = apps.size,
                        )
                    }
                    itemsIndexed(
                        items = apps,
                        key = { _, app -> app.packageName },
                    ) { index, app ->
                        AppCard(
                            app = app,
                            isSelectionMode = isSelectionMode,
                            isSelected = app.packageName in selectedPackages,
                            isBlocked = app.packageName in blockedPackages,
                            isActiveDetail = activePackageName != null && app.packageName == activePackageName,
                            onShowActions = { onShowActions(app) },
                            onLongClick = { onToggleSelection(app.packageName) },
                            onToggleSelect = { onToggleSelection(app.packageName) },
                            modifier = Modifier.animateItem(),
                            index = index,
                            count = apps.size,
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = filteredApps,
                    key = { _, app -> app.packageName },
                ) { index, app ->
                    AppCard(
                        app = app,
                        isSelectionMode = isSelectionMode,
                        isSelected = app.packageName in selectedPackages,
                        isBlocked = app.packageName in blockedPackages,
                        isActiveDetail = activePackageName != null && app.packageName == activePackageName,
                        onShowActions = { onShowActions(app) },
                        onLongClick = { onToggleSelection(app.packageName) },
                        onToggleSelect = { onToggleSelection(app.packageName) },
                        modifier = Modifier.animateItem(),
                        index = index,
                        count = filteredApps.size,
                    )
                }
            }
            item {
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}
