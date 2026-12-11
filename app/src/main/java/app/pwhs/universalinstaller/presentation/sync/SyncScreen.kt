package app.pwhs.universalinstaller.presentation.sync

import android.net.Uri
import android.os.Build
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.pwhs.core.billing.BillingManager
import app.pwhs.core.presentation.adaptive.LocalAdaptiveLayoutInfo
import app.pwhs.core.presentation.adaptive.MaxWidthContainer
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.presentation.install.components.PackageDropZone
import app.pwhs.universalinstaller.presentation.pro.UpgradeProBottomSheet
import app.pwhs.universalinstaller.presentation.setting.components.SyncOptionsBottomSheet
import app.pwhs.universalinstaller.presentation.sync.quickdrop.QuickDropTab
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncScreen(
    modifier: Modifier = Modifier,
    viewModel: SyncViewModel = koinViewModel(),
    initialTab: Int = 0,
    initialQuickDropUri: Uri? = null,
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val recentlyReceived by viewModel.recentlyReceived.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    var pendingQuickDropUri by remember(initialQuickDropUri) { mutableStateOf(initialQuickDropUri) }
    var showQrDialog by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showUpgradeProSheet by rememberSaveable { mutableStateOf(false) }
    val billingManager: BillingManager = koinInject()

    // Storage permission check
    var hasStoragePermission by remember { mutableStateOf(checkStoragePermission()) }
    var showStorageDialog by remember { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        hasStoragePermission = checkStoragePermission()
        onPauseOrDispose {}
    }

    val settingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        hasStoragePermission = checkStoragePermission()
    }

    // Snackbar notification when a file is received
    LaunchedEffect(recentlyReceived) {
        recentlyReceived?.let { file ->
            val result = snackbarHostState.showSnackbar(
                message = context.getString(R.string.sync_receive_file_received_toast, file.name),
                actionLabel = context.getString(R.string.sync_receive_btn_install),
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.installApk(context, file)
            }
            viewModel.clearRecentlyReceived()
        }
    }

    // Storage permission dialog
    if (showStorageDialog) {
        SyncStoragePermissionDialog(
            context = context,
            onDismiss = { showStorageDialog = false },
            onLaunchSettings = { settingsLauncher.launch(it) },
        )
    }

    // Server Settings Bottom Sheet
    if (showSettingsSheet) {
        SyncOptionsBottomSheet(
            syncOptions = uiState.syncOptions,
            onDismiss = { showSettingsSheet = false },
            onSyncServerPortChanged = viewModel::setSyncServerPort,
            onSyncRequirePinChanged = viewModel::setSyncRequirePin,
            onSyncPinCodeChanged = viewModel::setSyncPinCode,
        )
    }

    // QR Code Dialog
    val currentServerUrl = uiState.serverUrl
    if (showQrDialog && currentServerUrl != null) {
        SyncQrDialog(
            serverUrl = currentServerUrl,
            onDismiss = { showQrDialog = false },
        )
    }

    if (showUpgradeProSheet) {
        UpgradeProBottomSheet(
            billingManager = billingManager,
            onDismissRequest = { showUpgradeProSheet = false },
            source = "quick_drop",
        )
    }

    val onSyncFilesPicked: (List<Uri>) -> Unit = { uris ->
        if (uris.isNotEmpty()) {
            viewModel.copyFilesToShareFolder(uris)
        }
    }
    val filePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
        onSyncFilesPicked,
    )
    val fallbackFilePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents(),
        onSyncFilesPicked,
    )
    val safeLaunchFilePicker = {
        val launched = runCatching {
            filePickerLauncher.launch(arrayOf("*/*"))
        }.isSuccess
        if (!launched) {
            val fallbackLaunched = runCatching {
                fallbackFilePickerLauncher.launch("*/*")
            }.isSuccess
            if (!fallbackLaunched) {
                Toast.makeText(
                    context,
                    context.getString(R.string.error_no_file_picker),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val adaptiveInfo = LocalAdaptiveLayoutInfo.current
    val useRail = adaptiveInfo.useNavigationRail

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(stringResource(R.string.quick_transfer_sync_title)) },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                    ),
                    navigationIcon = {
                        IconButton(onClick = { (context as? android.app.Activity)?.finish() }) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.back_cd),
                            )
                        }
                    },
                    actions = {
                        AnimatedVisibility(
                            visible = uiState.state == SyncState.RUNNING && uiState.serverUrl != null,
                            enter = fadeIn(),
                            exit = fadeOut(),
                        ) {
                            IconButton(onClick = { showQrDialog = true }) {
                                Icon(
                                    Icons.Rounded.QrCode,
                                    contentDescription = stringResource(R.string.sync_qr_code_title),
                                )
                            }
                        }

                        IconButton(onClick = { showSettingsSheet = true }) {
                            Icon(
                                Icons.Rounded.Tune,
                                contentDescription = stringResource(R.string.sync_server_settings),
                            )
                        }
                    }
                )

                if (!useRail) {
                    PrimaryTabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = Color.Transparent,
                        modifier = Modifier.fillMaxWidth(),
                        divider = {},
                    ) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = { Text(stringResource(R.string.sync_tab_send)) },
                            icon = {
                                Icon(Icons.Rounded.UploadFile, contentDescription = null)
                            },
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text(stringResource(R.string.sync_tab_receive)) },
                            icon = {
                                Icon(Icons.Rounded.FileDownload, contentDescription = null)
                            },
                        )
                        Tab(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            text = { Text(stringResource(R.string.quick_drop_tab_title)) },
                            icon = {
                                Icon(Icons.Rounded.Bolt, contentDescription = null)
                            },
                        )
                    }
                }
                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                )
            }
        }
    ) { padding ->
        val colors = MaterialTheme.colorScheme
        val isAmoled = colors.background == Color.Black && colors.surface == Color.Black
        val contentPane: @Composable (Modifier) -> Unit = { paneModifier ->
            PackageDropZone(
                onUrisDropped = { uris ->
                    if (!hasStoragePermission) {
                        showStorageDialog = true
                    } else {
                        onSyncFilesPicked(uris)
                    }
                },
                modifier = paneModifier,
            ) {
                MaxWidthContainer(
                    maxWidth = if (adaptiveInfo.useTwoPane) 1120.dp else 680.dp,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            if (targetState > initialState) {
                                (slideInHorizontally(animationSpec = tween(220)) { it } + fadeIn(animationSpec = tween(220)))
                                    .togetherWith(slideOutHorizontally(animationSpec = tween(220)) { -it } + fadeOut(animationSpec = tween(220)))
                            } else {
                                (slideInHorizontally(animationSpec = tween(220)) { -it } + fadeIn(animationSpec = tween(220)))
                                    .togetherWith(slideOutHorizontally(animationSpec = tween(220)) { it } + fadeOut(animationSpec = tween(220)))
                            }
                        },
                        label = "SyncTabContent",
                        modifier = Modifier.fillMaxSize(),
                    ) { tabIndex ->
                        when (tabIndex) {
                            0 -> SyncSendTab(
                                uiState = uiState,
                                onToggle = { enabled ->
                                    if (enabled && !hasStoragePermission) {
                                        showStorageDialog = true
                                    } else {
                                        viewModel.toggleServer(enabled)
                                    }
                                },
                                onShowQr = { showQrDialog = true },
                                onOpenSettings = { showSettingsSheet = true },
                                onPickFiles = {
                                    if (!hasStoragePermission) {
                                        showStorageDialog = true
                                    } else {
                                        safeLaunchFilePicker()
                                    }
                                },
                                onDeleteFile = { viewModel.deleteSharedFile(it) },
                            )

                            1 -> SyncReceiveTab(
                                uiState = uiState,
                                onToggleServer = { enabled ->
                                    if (enabled && !hasStoragePermission) {
                                        showStorageDialog = true
                                    } else {
                                        viewModel.toggleServer(enabled)
                                    }
                                },
                                onShowQr = { showQrDialog = true },
                                onOpenSettings = { showSettingsSheet = true },
                                onInstallApk = { file -> viewModel.installApk(context, file) },
                                onDeleteFile = { viewModel.deleteReceivedFile(it) },
                            )

                            2 -> QuickDropTab(
                                onInstallApk = { file -> viewModel.installApk(context, file) },
                                onUpgradePro = { showUpgradeProSheet = true },
                                initialPackageUri = pendingQuickDropUri,
                                onConsumeInitialUri = { pendingQuickDropUri = null },
                            )
                        }
                    }
                }
            }
        }

        if (useRail) {
            val railItemColors = NavigationRailItemDefaults.colors(
                selectedIconColor = colors.onPrimaryContainer,
                selectedTextColor = colors.primary,
                indicatorColor = colors.primaryContainer,
                unselectedIconColor = colors.onSurfaceVariant,
                unselectedTextColor = colors.onSurfaceVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                NavigationRail(
                    containerColor = if (isAmoled) Color.Black else NavigationRailDefaults.ContainerColor,
                    windowInsets = WindowInsets(0, 0, 0, 0),
                ) {
                    Column(
                        modifier = Modifier.fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        NavigationRailItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            colors = railItemColors,
                            icon = {
                                if (uiState.sharedFiles.isNotEmpty()) {
                                    BadgedBox(badge = { Badge { Text(uiState.sharedFiles.size.toString()) } }) {
                                        Icon(Icons.Rounded.UploadFile, contentDescription = stringResource(R.string.sync_tab_send))
                                    }
                                } else {
                                    Icon(Icons.Rounded.UploadFile, contentDescription = stringResource(R.string.sync_tab_send))
                                }
                            },
                            label = { Text(stringResource(R.string.sync_tab_send)) },
                        )
                        NavigationRailItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            colors = railItemColors,
                            icon = {
                                if (uiState.receivedFiles.isNotEmpty()) {
                                    BadgedBox(badge = { Badge { Text(uiState.receivedFiles.size.toString()) } }) {
                                        Icon(Icons.Rounded.FileDownload, contentDescription = stringResource(R.string.sync_tab_receive))
                                    }
                                } else {
                                    Icon(Icons.Rounded.FileDownload, contentDescription = stringResource(R.string.sync_tab_receive))
                                }
                            },
                            label = { Text(stringResource(R.string.sync_tab_receive)) },
                        )
                        NavigationRailItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            colors = railItemColors,
                            icon = {
                                Icon(Icons.Rounded.Bolt, contentDescription = stringResource(R.string.quick_drop_tab_title))
                            },
                            label = { Text(stringResource(R.string.quick_drop_tab_title)) },
                        )
                    }
                }
                VerticalDivider(
                    thickness = 1.dp,
                    color = colors.outlineVariant.copy(alpha = 0.5f),
                )
                contentPane(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
        } else {
            contentPane(
                Modifier
                    .fillMaxSize()
                    .padding(padding),
            )
        }
    }
}

private fun checkStoragePermission(): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        true
    }
}
