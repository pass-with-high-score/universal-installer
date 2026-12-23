package app.pwhs.universalinstaller.presentation.manage.inspector

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pwhs.core.telemetry.AnalyticsHelper
import app.pwhs.core.telemetry.TelemetryEvents
import app.pwhs.core.util.copyToClipboard
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.model.InstalledApp
import app.pwhs.universalinstaller.presentation.composable.InstallPriorityBottomSheet
import app.pwhs.universalinstaller.presentation.manage.permissions.AppPermissionsActivity
import app.pwhs.universalinstaller.presentation.manage.sheets.ManageSecurityScanSheet
import app.pwhs.universalinstaller.presentation.setting.SettingViewModel
import app.pwhs.universalinstaller.util.AppIconData
import coil3.compose.SubcomposeAsyncImage
import coil3.compose.SubcomposeAsyncImageContent
import coil3.request.ImageRequest
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppInspectorScreen(
    packageName: String? = null,
    apkUri: Uri? = null,
    initialTab: Int = InspectorTab.Overview.index,
    source: String = TelemetryEvents.INSPECTOR_SOURCE_MANAGE_APP,
    onBack: () -> Unit,
    viewModel: AppInspectorViewModel = koinViewModel(),
    settingViewModel: SettingViewModel = koinViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsState()
    val settingState by settingViewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val pagerState = rememberPagerState(
        initialPage = initialTab.coerceIn(0, InspectorTab.entries.lastIndex),
        pageCount = { InspectorTab.entries.size },
    )
    var showMenu by remember { mutableStateOf(false) }
    var showEngineSheet by remember { mutableStateOf(false) }
    var componentsTaggedOnly by remember { mutableStateOf(false) }

    LaunchedEffect(packageName, apkUri) {
        AnalyticsHelper.logApkInspectorOpened(source = source, isExternalApk = apkUri != null)
        when {
            apkUri != null -> viewModel.loadExternalUri(apkUri)
            !packageName.isNullOrBlank() -> viewModel.load(packageName)
        }
    }

    LaunchedEffect(pagerState.currentPage, uiState.isLoading) {
        if (!uiState.isLoading) {
            AnalyticsHelper.logApkInspectorTabViewed(InspectorTab.entries[pagerState.currentPage].name.lowercase())
        }
    }

    LaunchedEffect(uiState.actionMessage) {
        val msg = uiState.actionMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeMessage()
    }

    LaunchedEffect(Unit) {
        settingViewModel.events.collect { stringRes ->
            Toast.makeText(context, context.getString(stringRes), Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(settingState.useShizuku, settingState.useRoot, settingState.shizukuState, settingState.rootState) {
        if (!uiState.isExternalApk && !uiState.isLoading) {
            viewModel.refreshPrivilegedReady()
        }
    }

    LifecycleResumeEffect(uiState.isExternalApk) {
        settingViewModel.updateShizukuState()
        if (!uiState.isLoading) {
            viewModel.refreshSecurityConfig()
            if (!uiState.isExternalApk) {
                viewModel.refreshPrivilegedReady()
            }
        }
        onPauseOrDispose {}
    }

    val displayPackage = uiState.overview?.packageName ?: packageName.orEmpty()
    val securityAlerts = remember(uiState.manifestFlags, uiState.securityAnalysis) {
        var count = 0
        if (uiState.manifestFlags?.isDebuggable == true) count++
        if (uiState.manifestFlags?.usesCleartextTraffic == true) count++
        if (uiState.manifestFlags?.isTestOnly == true) count++
        if (uiState.securityAnalysis?.pageAlignment?.status == PageAlignmentStatus.Incompatible) count++
        if ((uiState.securityAnalysis?.trackers?.size ?: 0) > 0) count++
        count
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            InspectorAppIcon(
                                packageName = displayPackage,
                                isExternalApk = uiState.isExternalApk,
                                externalBitmap = uiState.apkIconBitmap,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = uiState.overview?.appName ?: stringResource(R.string.inspector_screen_title),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (displayPackage.isNotBlank()) {
                                    Text(
                                        text = displayPackage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.back_cd),
                            )
                        }
                    },
                    actions = {
                        if (uiState.overview != null) {
                            IconButton(
                                onClick = {
                                    AnalyticsHelper.logApkInspectorAction(TelemetryEvents.INSPECTOR_ACTION_SHARE_REPORT)
                                    val report = viewModel.buildReportText()
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, uiState.overview?.appName ?: displayPackage)
                                        putExtra(Intent.EXTRA_TEXT, report)
                                    }
                                    context.startActivity(
                                        Intent.createChooser(
                                            shareIntent,
                                            context.getString(R.string.inspector_action_share_report),
                                        )
                                    )
                                },
                            ) {
                                Icon(
                                    Icons.Rounded.Share,
                                    contentDescription = stringResource(R.string.inspector_action_share_report),
                                )
                            }
                            Box {
                                IconButton(onClick = { showMenu = true }) {
                                    Icon(
                                        Icons.Rounded.MoreVert,
                                        contentDescription = stringResource(R.string.inspector_action_more_cd),
                                    )
                                }
                                DropdownMenu(
                                    expanded = showMenu,
                                    onDismissRequest = { showMenu = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.inspector_action_copy_report)) },
                                        leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            AnalyticsHelper.logApkInspectorAction(TelemetryEvents.INSPECTOR_ACTION_COPY_REPORT)
                                            context.copyToClipboard(viewModel.buildReportText())
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.inspector_report_copied_toast),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        },
                                    )
                                    if (!uiState.isExternalApk) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.inspector_action_backup_apk)) },
                                            leadingIcon = { Icon(Icons.Rounded.Archive, contentDescription = null) },
                                            enabled = !uiState.isBackingUp,
                                            onClick = {
                                                showMenu = false
                                                AnalyticsHelper.logApkInspectorAction(TelemetryEvents.INSPECTOR_ACTION_BACKUP_APK)
                                                viewModel.backupApk()
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.inspector_action_permissions)) },
                                            leadingIcon = { Icon(Icons.Rounded.Security, contentDescription = null) },
                                            onClick = {
                                                showMenu = false
                                                AnalyticsHelper.logApkInspectorAction(TelemetryEvents.INSPECTOR_ACTION_OPEN_PERMISSIONS)
                                                val intent = Intent(context, AppPermissionsActivity::class.java)
                                                    .putExtra(AppPermissionsActivity.EXTRA_PACKAGE_NAME, displayPackage)
                                                context.startActivity(intent)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                    ),
                )
                PrimaryScrollableTabRow(
                    selectedTabIndex = pagerState.currentPage,
                    edgePadding = 12.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val securityLabel = if (securityAlerts > 0) {
                        "${stringResource(R.string.inspector_tab_security)} ($securityAlerts)"
                    } else {
                        stringResource(R.string.inspector_tab_security)
                    }
                    Tab(
                        selected = pagerState.currentPage == InspectorTab.Overview.index,
                        onClick = { scope.launch { pagerState.animateScrollToPage(InspectorTab.Overview.index) } },
                        text = { Text(stringResource(R.string.inspector_tab_overview)) },
                    )
                    Tab(
                        selected = pagerState.currentPage == InspectorTab.Security.index,
                        onClick = { scope.launch { pagerState.animateScrollToPage(InspectorTab.Security.index) } },
                        text = { Text(securityLabel) },
                    )
                    Tab(
                        selected = pagerState.currentPage == InspectorTab.Signature.index,
                        onClick = { scope.launch { pagerState.animateScrollToPage(InspectorTab.Signature.index) } },
                        text = { Text(stringResource(R.string.inspector_tab_signature)) },
                    )
                    Tab(
                        selected = pagerState.currentPage == InspectorTab.Components.index,
                        onClick = { scope.launch { pagerState.animateScrollToPage(InspectorTab.Components.index) } },
                        text = { Text(stringResource(R.string.inspector_tab_components)) },
                    )
                    Tab(
                        selected = pagerState.currentPage == InspectorTab.Manifest.index,
                        onClick = { scope.launch { pagerState.animateScrollToPage(InspectorTab.Manifest.index) } },
                        text = { Text(stringResource(R.string.inspector_tab_manifest)) },
                    )
                }
                if (uiState.isBackingUp) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            AnimatedContent(
                targetState = when {
                    uiState.isLoading -> 0
                    uiState.error != null -> 1
                    else -> 2
                },
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "inspectorLoadTransition",
            ) { state ->
                when (state) {
                    0 -> InspectorLoadingView(
                        progress = uiState.loadProgress,
                        stageRes = uiState.loadStageRes,
                    )
                    1 -> Box(modifier = Modifier.fillMaxSize()) {
                        Text(
                            text = uiState.error.orEmpty(),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        )
                    }
                    else -> HorizontalPager(
                        state = pagerState,
                        beyondViewportPageCount = 1,
                        modifier = Modifier.fillMaxSize(),
                    ) { page ->
                        when (page) {
                            InspectorTab.Overview.index -> uiState.overview?.let { ov ->
                                InspectorOverviewTab(
                                    overview = ov,
                                    splits = uiState.splits,
                                    securityAnalysis = uiState.securityAnalysis,
                                    isExternalApk = uiState.isExternalApk,
                                )
                            }
                            InspectorTab.Security.index -> {
                                InspectorSecurityTab(
                                    manifestFlags = uiState.manifestFlags,
                                    components = uiState.components,
                                    analysis = uiState.securityAnalysis,
                                    vtResult = uiState.vtResult,
                                    vtDisabled = uiState.vtDisabled,
                                    activeScannerId = uiState.activeScannerId,
                                    onScanVirusTotal = {
                                        AnalyticsHelper.logApkInspectorAction(TelemetryEvents.INSPECTOR_ACTION_SCAN_SECURITY)
                                        viewModel.scanVirusTotal(context)
                                    },
                                    onOpenVtSheet = viewModel::openVtSheet,
                                    onInspectTaggedComponents = {
                                        AnalyticsHelper.logApkInspectorAction(TelemetryEvents.INSPECTOR_ACTION_JUMP_ADS_COMPONENTS)
                                        componentsTaggedOnly = true
                                        scope.launch { pagerState.animateScrollToPage(InspectorTab.Components.index) }
                                    },
                                )
                            }
                            InspectorTab.Signature.index -> {
                                InspectorSignatureTab(
                                    certificates = uiState.certificates,
                                    signingSchemes = uiState.securityAnalysis?.buildMetadata?.signingSchemes.orEmpty(),
                                )
                            }
                            InspectorTab.Components.index -> {
                                InspectorComponentsTab(
                                    components = uiState.components,
                                    deepLinks = uiState.deepLinks,
                                    privilegedReady = uiState.privilegedReady,
                                    onLaunchActivity = viewModel::launchActivity,
                                    onToggleComponent = viewModel::toggleComponent,
                                    taggedOnly = componentsTaggedOnly,
                                    onTaggedOnlyChange = { componentsTaggedOnly = it },
                                    isExternalApk = uiState.isExternalApk,
                                    onOpenEngineSheet = {
                                        AnalyticsHelper.logApkInspectorAction(TelemetryEvents.INSPECTOR_ACTION_OPEN_ENGINE_SHEET)
                                        showEngineSheet = true
                                    },
                                    bulkToggleState = uiState.bulkToggleState,
                                    onBatchToggleComponents = viewModel::toggleComponentsBatch,
                                )
                            }
                            InspectorTab.Manifest.index -> {
                                InspectorManifestTab(
                                    manifestXml = uiState.manifestXml,
                                    isLoading = uiState.isManifestLoading,
                                    error = uiState.manifestError,
                                    packageName = displayPackage,
                                    onRequestLoad = viewModel::loadManifestIfNeeded,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEngineSheet) {
        InstallPriorityBottomSheet(
            onDismissRequest = {
                showEngineSheet = false
                viewModel.refreshPrivilegedReady()
            },
            settingViewModel = settingViewModel,
        )
    }

    val ov = uiState.overview
    if (uiState.showVtSheet && ov != null) {
        ManageSecurityScanSheet(
            app = InstalledApp(
                packageName = ov.packageName,
                appName = ov.appName,
                versionName = ov.versionName,
                versionCode = ov.versionCode,
                isSystemApp = ov.isSystemApp,
                sizeBytes = ov.totalApkBytes,
                enabled = ov.enabled,
                targetSdk = ov.targetSdk,
                is32BitOnly = ov.is32BitOnly,
                hasSplits = uiState.splits.size > 1,
                installerPackage = ov.installerPackage,
            ),
            vtResult = uiState.vtResult,
            sha256 = uiState.vtSha256,
            onDismiss = viewModel::dismissVtSheet,
            onRescan = { viewModel.scanVirusTotal(context) },
        )
    }
}

@Composable
private fun InspectorAppIcon(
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
