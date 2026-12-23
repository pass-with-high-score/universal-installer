@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package app.pwhs.universalinstaller.presentation.manage

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.presentation.adaptive.AdaptiveTwoPane
import app.pwhs.core.presentation.adaptive.LocalAdaptiveLayoutInfo
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.data.remote.apkmirror.ApkMirrorTarget
import app.pwhs.universalinstaller.domain.model.InstalledApp
import app.pwhs.universalinstaller.presentation.apkmirror.ApkMirrorSubmitSheet
import app.pwhs.universalinstaller.presentation.composable.EmptyStateView
import app.pwhs.universalinstaller.presentation.install.controller.SystemAppMethod
import app.pwhs.universalinstaller.presentation.manage.export.DebloatApplyAction
import app.pwhs.universalinstaller.presentation.manage.export.ManageExportSheet
import kotlinx.coroutines.launch


@Composable
internal fun UninstallUi(
    modifier: Modifier = Modifier,
    uiState: ManageUiState = ManageUiState(),
    onSearchQueryChanged: (String) -> Unit = {},
    onToggleAppFilter: (AppFilter) -> Unit = {},
    onOpenAppPrivileged: (String, String) -> Unit = { _, _ -> },
    onUninstall: (String) -> Unit = {},
    onBlockPackage: (String) -> Unit = {},
    blockedPackages: Set<String> = emptySet(),
    onExtract: (String, String) -> Unit = { _, _ -> },
    onShare: (String, String) -> Unit = { _, _ -> },
    onReinstall: (String, String) -> Unit = { _, _ -> },
    onInstallToSecureFolder: (String, String, Int) -> Unit = { _, _, _ -> },
    onCheckVirusTotal: (InstalledApp) -> Unit = {},
    onAddToServer: (String, String) -> Unit = { _, _ -> },
    onSendToTv: (String, String) -> Unit = { _, _ -> },
    onSendToQuickDrop: (String, String) -> Unit = { _, _ -> },
    onForceStop: (String, String) -> Unit = { _, _ -> },
    onSetEnabled: (String, String, Boolean) -> Unit = { _, _, _ -> },
    onClearData: (String, String) -> Unit = { _, _ -> },
    queryStorage: suspend (String) -> StorageBreakdown? = { null },
    queryUsage: suspend (String) -> List<UsageBucket> = { emptyList() },
    onDismissExtractResult: () -> Unit = {},
    onDismissPrivilegedResult: () -> Unit = {},
    onRefreshPrivileged: () -> Unit = {},
    onToggleSelection: (String) -> Unit = {},
    onClearSelection: () -> Unit = {},
    onToggleSelectAll: () -> Unit = {},
    onUninstallSelected: () -> Unit = {},
    onForceStopSelected: () -> Unit = {},
    onEnableSelected: () -> Unit = {},
    onDisableSelected: () -> Unit = {},
    onClearDataSelected: () -> Unit = {},
    onExtractSelected: () -> Unit = {},
    onDismissBatchExtractResult: () -> Unit = {},
    onOpenLogs: () -> Unit = {},
    onOpenBackups: () -> Unit = {},
    onInspectApkFile: () -> Unit = {},
    onApplyDebloatPreset: (List<String>, DebloatApplyAction) -> Unit = { _, _ -> },
    onRefresh: () -> Unit = {},
    onSortChange: (UninstallSortBy) -> Unit = {},
    onGroupByChange: (GroupBy) -> Unit = {},
    onUnusedFilterChange: (UnusedFilter) -> Unit = {},
    onToggleTechFilter: (TechFilter) -> Unit = {},
    onSelectAllFiltered: () -> Unit = {},
    onResetFilters: () -> Unit = {},
    onRequestUsageAccess: () -> Unit = {},
    onRefreshUsageAccess: () -> Unit = {},
    onConfirmSystemApp: (SystemAppMethod?) -> Unit = {},
    onDismissSystemApp: () -> Unit = {},
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var showFilterSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showBatchConfirm by remember { mutableStateOf(false) }
    // Selection-mode overflow menu (privileged batch actions) + its destructive confirm.
    var showBatchMenu by remember { mutableStateOf(false) }
    var showBatchClearDataConfirm by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var actionTarget by remember { mutableStateOf<InstalledApp?>(null) }
    val storedPrefs by context.dataStore.data.collectAsState(initial = null)
    val vtDisabled = storedPrefs?.get(SharedPrefsKeys.DISABLE_VIRUSTOTAL) ?: false
    var confirmUninstallTarget by remember { mutableStateOf<InstalledApp?>(null) }

    BackHandler(enabled = uiState.isSelectionMode) {
        onClearSelection()
    }
    var confirmClearDataTarget by remember { mutableStateOf<InstalledApp?>(null) }
    var apkMirrorTarget by remember { mutableStateOf<ApkMirrorTarget?>(null) }
    val extractInProgress = uiState.extractState is ExtractState.Running
    // Biometric gate state — flag tracked per-attempt rather than per-target so toggling
    // the Settings switch applies on the next uninstall without re-composing.
    val uninstallGate = app.pwhs.universalinstaller.presentation.install.util.rememberUninstallSecurityGate(context)
    val gatedUninstall: (String) -> Unit = { pkg ->
        val name = uiState.apps.firstOrNull { it.packageName == pkg }?.appName ?: pkg
        uninstallGate(pkg, name, onUninstall)
    }

    // Action sheet — opens on card tap (when not in selection mode). Adding new actions
    // later is just appending another ActionRow; lifting the dialogs to this level avoided
    // duplicating them inside every card composition.

    app.pwhs.universalinstaller.presentation.manage.ManageDialogHost(
        confirmUninstallTarget = confirmUninstallTarget,
        onConfirmUninstall = { targetPkg ->
            confirmUninstallTarget = null
            gatedUninstall(targetPkg)
        },
        onDismissUninstall = { confirmUninstallTarget = null },
        confirmClearDataTarget = confirmClearDataTarget,
        onConfirmClearData = { pkg, name ->
            confirmClearDataTarget = null
            onClearData(pkg, name)
        },
        onDismissClearData = { confirmClearDataTarget = null },
        extractState = uiState.extractState,
        batchExtractState = uiState.batchExtractState,
        showBatchConfirm = showBatchConfirm,
        onConfirmBatchUninstall = {
            showBatchConfirm = false
            onUninstallSelected()
        },
        onDismissBatchConfirm = { showBatchConfirm = false },
        showBatchClearDataConfirm = showBatchClearDataConfirm,
        onConfirmBatchClearData = {
            showBatchClearDataConfirm = false
            onClearDataSelected()
        },
        onDismissBatchClearDataConfirm = { showBatchClearDataConfirm = false },
        systemAppPrompt = uiState.systemAppPrompt,
        onConfirmSystemApp = onConfirmSystemApp,
        onDismissSystemApp = onDismissSystemApp,
        selectedPackagesCount = uiState.selectedPackages.size,
    )
    apkMirrorTarget?.let { target ->
        ApkMirrorSubmitSheet(
            target = target,
            onDismiss = { apkMirrorTarget = null },
        )
    }

    val adaptiveInfo = LocalAdaptiveLayoutInfo.current
    val useTwoPane = adaptiveInfo.useTwoPane

    val renderActionSheet: @Composable (InstalledApp, Boolean) -> Unit = { target, asInline ->
        // Re-probe before each open in case Shizuku permission was just revoked or root
        // shell expired — the cached `privilegedReady` flag may be stale.
        LaunchedEffect(target.packageName) { onRefreshPrivileged() }
        AppActionSheet(
            app = target,
            extractInProgress = extractInProgress,
            privilegedReady = uiState.privilegedReady,
            onOpenApp = {
                if (!asInline) actionTarget = null
                if (uiState.privilegedReady) {
                    onOpenAppPrivileged(target.packageName, target.appName)
                } else {
                    launchInstalledApp(context, target.packageName)
                }
            },
            onOpenAppInfo = {
                if (!asInline) actionTarget = null
                openAppInfoSettings(context, target.packageName)
            },
            onShare = {
                if (!asInline) actionTarget = null
                onShare(target.packageName, target.appName)
            },
            onReinstall = {
                if (!asInline) actionTarget = null
                onReinstall(target.packageName, target.appName)
            },
            onCheckVirusTotal = {
                if (!asInline) actionTarget = null
                onCheckVirusTotal(target)
            },
            vtDisabled = vtDisabled,
            onExtract = {
                if (!asInline) actionTarget = null
                onExtract(target.packageName, target.appName)
            },
            onAddToServer = {
                if (!asInline) actionTarget = null
                onAddToServer(target.packageName, target.appName)
            },
            onSendToTv = {
                if (!asInline) actionTarget = null
                onSendToTv(target.packageName, target.appName)
            },
            onSendToQuickDrop = {
                if (!asInline) actionTarget = null
                onSendToQuickDrop(target.packageName, target.appName)
            },
            onSubmitToApkMirror = {
                if (!asInline) actionTarget = null
                apkMirrorTarget = ApkMirrorTarget.InstalledAppTarget(
                    packageName = target.packageName,
                    appName = target.appName,
                    versionName = target.versionName,
                )
            },
            onForceStop = {
                if (!asInline) actionTarget = null
                onForceStop(target.packageName, target.appName)
            },
            onSetEnabled = { enabled ->
                if (!asInline) actionTarget = null
                onSetEnabled(target.packageName, target.appName, enabled)
            },
            onClearData = {
                if (!asInline) actionTarget = null
                confirmClearDataTarget = target
            },
            queryStorage = queryStorage,
            queryUsage = queryUsage,
            onUninstall = {
                if (!asInline) actionTarget = null
                if (target.isSystemApp) gatedUninstall(target.packageName)
                else confirmUninstallTarget = target
            },
            onBlockPackage = {
                if (!asInline) actionTarget = null
                onBlockPackage(target.packageName)
            },
            isBlocked = target.packageName in blockedPackages,
            onInstallToSecureFolder = { userId ->
                onInstallToSecureFolder(target.packageName, target.appName, userId)
            },
            asInlinePane = asInline,
            onDismiss = { actionTarget = null },
        )
    }

    if (!useTwoPane) {
        actionTarget?.let { target -> renderActionSheet(target, false) }
    }

    app.pwhs.universalinstaller.presentation.manage.ManageSnackbars(
        batchExtractState = uiState.batchExtractState,
        privilegedActionResult = uiState.privilegedActionResult,
        extractState = uiState.extractState,
        snackbarHostState = snackbarHostState,
        onOpenBackups = onOpenBackups,
        onDismissBatchExtractResult = onDismissBatchExtractResult,
        onDismissPrivilegedResult = onDismissPrivilegedResult,
        onDismissExtractResult = onDismissExtractResult,
    )
    // Search bar visibility — toggled by the top-bar search button. Saved across config
    // changes so a rotation doesn't snap the user out of search. We auto-open it when the
    // VM still holds a query (e.g. process re-creation while searching).
    var searchActive by rememberSaveable { mutableStateOf(uiState.searchQuery.isNotBlank()) }
    val searchFocusRequester = remember { FocusRequester() }
    LaunchedEffect(searchActive) {
        if (searchActive) {
            // requestFocus throws if the node isn't laid out yet — AnimatedVisibility's
            // entrance handles that timing for us, but the very first frame is still racing.
            runCatching { searchFocusRequester.requestFocus() }
        }
    }
    // Lifted so the filter FAB's long-press can drive the list (scroll to top).
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    if (showExportSheet) {
        val exportList = if (uiState.selectedPackages.isNotEmpty()) {
            uiState.apps.filter { it.packageName in uiState.selectedPackages }
        } else {
            uiState.filteredApps
        }
        ManageExportSheet(
            appsToExport = exportList,
            allApps = uiState.apps,
            privilegedReady = uiState.privilegedReady,
            onApplyDebloatPreset = onApplyDebloatPreset,
            onDismiss = { showExportSheet = false },
        )
    }

    if (showFilterSheet) {
        FilterSheet(
            sortBy = uiState.sortBy,
            direction = uiState.sortDirection,
            groupBy = uiState.groupBy,
            appFilter = uiState.appFilter,
            unusedFilter = uiState.unusedFilter,
            techFilters = uiState.techFilters,
            usageGranted = uiState.usageAccessGranted,
            onSortChange = onSortChange,
            onGroupByChange = onGroupByChange,
            onUnusedFilterChange = onUnusedFilterChange,
            onToggleTechFilter = onToggleTechFilter,
            onRequestUsageAccess = onRequestUsageAccess,
            onResetFilters = onResetFilters,
            onDismiss = { showFilterSheet = false },
        )
    }

    val listPane: @Composable () -> Unit = {
        Scaffold(
            modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                app.pwhs.universalinstaller.presentation.manage.ManageHeader(
                    isSelectionMode = uiState.isSelectionMode,
                    selectedCount = uiState.selectedPackages.size,
                    isAllSelected = uiState.isAllSelected,
                    searchActive = searchActive,
                    privilegedReady = uiState.privilegedReady,
                    scrollBehavior = scrollBehavior,
                    onClearSelection = onClearSelection,
                    onToggleSelectAll = onToggleSelectAll,
                    onExtractSelected = onExtractSelected,
                    onRequestBatchUninstall = {
                        val hasSystem = uiState.apps
                            .filter { it.packageName in uiState.selectedPackages }
                            .any { it.isSystemApp }
                        if (hasSystem) onUninstallSelected() else showBatchConfirm = true
                    },
                    onForceStopSelected = onForceStopSelected,
                    onEnableSelected = onEnableSelected,
                    onDisableSelected = onDisableSelected,
                    onRequestBatchClearData = { showBatchClearDataConfirm = true },
                    onToggleSearch = {
                        if (searchActive) {
                            onSearchQueryChanged("")
                            searchActive = false
                        } else {
                            searchActive = true
                        }
                    },
                    onRefresh = onRefresh,
                    onOpenBackups = onOpenBackups,
                    onOpenLogs = onOpenLogs,
                    onOpenExport = { showExportSheet = true },
                    onInspectApkFile = onInspectApkFile,
                )
            },
            floatingActionButtonPosition = if (adaptiveInfo.useNavigationRail) FabPosition.Start else FabPosition.End,
            floatingActionButton = {
                if (!uiState.isSelectionMode && !uiState.isLoading) {
                    val haptic = LocalHapticFeedback.current
                    Surface(
                        shape = FloatingActionButtonDefaults.shape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .then(if (adaptiveInfo.useNavigationRail) Modifier.navigationBarsPadding() else Modifier)
                            .size(56.dp)
                            .clip(FloatingActionButtonDefaults.shape)
                            .combinedClickable(
                                role = Role.Button,
                                onClick = { showFilterSheet = true },
                                onLongClick = {
                                    haptic.performHapticFeedback(
                                        HapticFeedbackType.LongPress
                                    )
                                    coroutineScope.launch { listState.scrollToItem(0) }
                                },
                            ),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.FilterList,
                                contentDescription = stringResource(R.string.uninstall_filter_cd),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            app.pwhs.universalinstaller.presentation.manage.ManageScreenContent(
                uiState = uiState,
                searchActive = searchActive,
                searchFocusRequester = searchFocusRequester,
                blockedPackages = blockedPackages,
                listState = listState,
                onSearchQueryChanged = onSearchQueryChanged,
                onToggleSearchActive = { searchActive = it },
                onToggleAppFilter = onToggleAppFilter,
                onRefreshUsageAccess = onRefreshUsageAccess,
                onResetFilters = onResetFilters,
                onRefresh = onRefresh,
                onShowActions = { actionTarget = it },
                onToggleSelection = onToggleSelection,
                onSelectAllFiltered = onSelectAllFiltered,
                activePackageName = if (useTwoPane) actionTarget?.packageName else null,
                modifier = Modifier.padding(innerPadding),
            )
        }
    }

    if (useTwoPane) {
        AdaptiveTwoPane(
            firstWeight = 0.52f,
            first = listPane,
            second = {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding(),
                    ) {
                        val selected = actionTarget
                        if (selected != null) {
                            renderActionSheet(selected, true)
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(32.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                EmptyStateView(
                                    icon = Icons.Rounded.Android,
                                    title = stringResource(app.pwhs.core.R.string.nav_manage),
                                    subtitle = stringResource(R.string.uninstall_search_hint),
                                )
                            }
                        }
                    }
                }
            },
        )
    } else {
        listPane()
    }
}
