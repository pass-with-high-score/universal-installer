package app.pwhs.universalinstaller.presentation.sync

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import app.pwhs.core.billing.BillingManager
import app.pwhs.core.presentation.adaptive.LocalAdaptiveLayoutInfo
import app.pwhs.core.presentation.adaptive.MaxWidthContainer
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.presentation.install.components.PackageDropZone
import app.pwhs.universalinstaller.presentation.pro.UpgradeProBottomSheet
import app.pwhs.universalinstaller.presentation.setting.components.SyncOptionsBottomSheet
import app.pwhs.universalinstaller.presentation.sync.quickdrop.QuickDropPinSheet
import app.pwhs.universalinstaller.presentation.sync.quickdrop.QuickDropRadarStage
import app.pwhs.universalinstaller.presentation.sync.quickdrop.QuickDropViewModel
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

private const val MODE_LAN = 0
private const val MODE_QUICK_DROP = 1

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncScreen(
    modifier: Modifier = Modifier,
    viewModel: SyncViewModel = koinViewModel(),
    quickDropViewModel: QuickDropViewModel = viewModel(),
    initialTab: Int = 0,
    initialQuickDropUri: Uri? = null,
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val qdState by quickDropViewModel.uiState.collectAsState()
    val recentlyReceived by viewModel.recentlyReceived.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    val initialMode = if (initialTab == SyncActivity.TAB_QUICK_DROP || initialQuickDropUri != null) {
        MODE_QUICK_DROP
    } else {
        MODE_LAN
    }
    var selectedMode by rememberSaveable { mutableIntStateOf(initialMode) }
    var lanQueueSegment by rememberSaveable {
        mutableIntStateOf(if (initialTab == SyncActivity.TAB_RECEIVE) 1 else 0)
    }
    var pendingQuickDropUri by remember(initialQuickDropUri) { mutableStateOf(initialQuickDropUri) }

    var showQrDialog by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showHelpSheet by remember { mutableStateOf(false) }
    var showLanQueueSheet by remember { mutableStateOf(false) }
    var showQuickDropHistorySheet by remember { mutableStateOf(false) }
    var showQuickDropPinSheet by remember { mutableStateOf(false) }
    var showUpgradeProSheet by rememberSaveable { mutableStateOf(false) }
    val billingManager: BillingManager = koinInject()

    // Discover nearby Android TVs on LAN to float as satellite nodes on the radar.
    val discoveredTvs by remember(context) { TvDiscovery.discover(context) }
        .collectAsState(initial = emptyList())

    // Storage permission check
    var hasStoragePermission by remember { mutableStateOf(checkStoragePermission()) }
    var showStorageDialog by remember { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        hasStoragePermission = checkStoragePermission()
        onPauseOrDispose {}
    }

    val settingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        hasStoragePermission = checkStoragePermission()
    }

    // Handle initial Quick Drop URI passed via intent
    LaunchedEffect(pendingQuickDropUri) {
        val uri = pendingQuickDropUri ?: return@LaunchedEffect
        pendingQuickDropUri = null
        selectedMode = MODE_QUICK_DROP
        quickDropViewModel.sendPackageUri(uri)
    }

    // Install APK downloaded from Quick Drop PIN sheet
    LaunchedEffect(qdState.downloadedFile) {
        val file = qdState.downloadedFile ?: return@LaunchedEffect
        showQuickDropPinSheet = false
        viewModel.installApk(context, file)
        quickDropViewModel.consumeDownloadedFile()
    }

    // Auto-open Pro paywall when Quick Drop hits a size / quota / active-drop limit (Play flavor)
    LaunchedEffect(qdState.pendingProPaywallTrigger) {
        if (qdState.pendingProPaywallTrigger > 0) {
            showUpgradeProSheet = true
        }
    }

    // Show Quick Drop toasts
    LaunchedEffect(qdState.toastMessage) {
        val msg = qdState.toastMessage ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        quickDropViewModel.clearToast()
    }

    // Snackbar notification when a file is received over LAN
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

    // File pickers for LAN share (multi-select) and Quick Drop (single-select)
    val onSyncFilesPicked: (List<Uri>) -> Unit = { uris ->
        if (uris.isNotEmpty()) viewModel.copyFilesToShareFolder(uris)
    }
    val lanFilePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
        onSyncFilesPicked,
    )
    val lanFallbackPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents(),
        onSyncFilesPicked,
    )
    val launchLanPicker = {
        if (!hasStoragePermission) {
            showStorageDialog = true
        } else {
            val launched = runCatching { lanFilePicker.launch(arrayOf("*/*")) }.isSuccess
            if (!launched && runCatching { lanFallbackPicker.launch("*/*") }.isFailure) {
                Toast.makeText(context, context.getString(R.string.error_no_file_picker), Toast.LENGTH_SHORT).show()
            }
        }
    }

    val onQuickDropUriPicked: (Uri?) -> Unit = { uri ->
        if (uri != null) quickDropViewModel.sendPackageUri(uri)
    }
    val qdFilePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
        onQuickDropUriPicked,
    )
    val qdFallbackPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
        onQuickDropUriPicked,
    )
    val launchQuickDropPicker = {
        val launched = runCatching { qdFilePicker.launch(arrayOf("*/*")) }.isSuccess
        if (!launched && runCatching { qdFallbackPicker.launch("*/*") }.isFailure) {
            Toast.makeText(context, context.getString(R.string.error_no_file_picker), Toast.LENGTH_SHORT).show()
        }
    }

    val toggleLanServer: (Boolean) -> Unit = { enabled ->
        if (enabled && !hasStoragePermission) {
            showStorageDialog = true
        } else {
            viewModel.toggleServer(enabled)
        }
    }

    // Dialogs & Sheets
    if (showStorageDialog) {
        SyncStoragePermissionDialog(
            context = context,
            onDismiss = { showStorageDialog = false },
            onLaunchSettings = { settingsLauncher.launch(it) },
        )
    }
    if (showSettingsSheet) {
        SyncOptionsBottomSheet(
            syncOptions = uiState.syncOptions,
            onDismiss = { showSettingsSheet = false },
            onSyncServerPortChanged = viewModel::setSyncServerPort,
            onSyncRequirePinChanged = viewModel::setSyncRequirePin,
            onSyncPinCodeChanged = viewModel::setSyncPinCode,
        )
    }
    val currentServerUrl = uiState.serverUrl
    if (showQrDialog && currentServerUrl != null) {
        SyncQrDialog(serverUrl = currentServerUrl, onDismiss = { showQrDialog = false })
    }
    if (showHelpSheet) {
        SyncHelpBottomSheet(onDismiss = { showHelpSheet = false })
    }
    if (showLanQueueSheet) {
        SyncLanQueueSheet(
            uiState = uiState,
            selectedSegment = lanQueueSegment,
            onSelectSegment = { lanQueueSegment = it },
            onPickFiles = launchLanPicker,
            onDeleteSharedFile = { viewModel.deleteSharedFile(it) },
            onInstallReceivedApk = {
                showLanQueueSheet = false
                viewModel.installApk(context, it)
            },
            onDeleteReceivedFile = { viewModel.deleteReceivedFile(it) },
            onToggleServer = toggleLanServer,
            onDismiss = { showLanQueueSheet = false },
        )
    }
    if (showQuickDropHistorySheet) {
        SyncQuickDropHistorySheet(
            items = qdState.recentDrops,
            deletingDropIds = qdState.deletingDropIds,
            onCopyPin = {
                Toast.makeText(context, context.getString(R.string.quick_drop_pin_copied), Toast.LENGTH_SHORT).show()
            },
            onDeleteItem = quickDropViewModel::deleteHistoryDrop,
            onClearExpired = quickDropViewModel::clearExpiredHistory,
            onDismiss = { showQuickDropHistorySheet = false },
        )
    }
    if (showQuickDropPinSheet) {
        QuickDropPinSheet(
            uiState = qdState,
            onPinInputChanged = quickDropViewModel::onPinInputChanged,
            onResolvePin = quickDropViewModel::resolvePin,
            onDownloadAndInstall = quickDropViewModel::downloadResolvedDrop,
            onClearResolved = quickDropViewModel::clearResolvedDrop,
            onDismiss = { showQuickDropPinSheet = false },
        )
    }
    if (showUpgradeProSheet) {
        UpgradeProBottomSheet(
            billingManager = billingManager,
            onDismissRequest = { showUpgradeProSheet = false },
            source = "quick_drop",
        )
    }

    val adaptiveInfo = LocalAdaptiveLayoutInfo.current

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.quick_transfer_sync_title),
                        fontWeight = FontWeight.Bold,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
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
                    IconButton(onClick = { showHelpSheet = true }) {
                        Icon(
                            Icons.AutoMirrored.Rounded.HelpOutline,
                            contentDescription = stringResource(R.string.sync_send_how_it_works),
                        )
                    }
                    if (selectedMode == MODE_LAN) {
                        IconButton(onClick = { showSettingsSheet = true }) {
                            Icon(
                                Icons.Rounded.Tune,
                                contentDescription = stringResource(R.string.sync_server_settings),
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            SyncBottomPeekBar(
                isQuickDropMode = selectedMode == MODE_QUICK_DROP,
                sharedCount = uiState.sharedFiles.size,
                receivedCount = uiState.receivedFiles.size,
                quickDropHistoryCount = qdState.recentDrops.size,
                onClick = {
                    if (selectedMode == MODE_QUICK_DROP) {
                        showQuickDropHistorySheet = true
                    } else {
                        showLanQueueSheet = true
                    }
                },
            )
        },
    ) { padding ->
        PackageDropZone(
            onUrisDropped = { uris ->
                if (selectedMode == MODE_QUICK_DROP) {
                    uris.firstOrNull()?.let { quickDropViewModel.sendPackageUri(it) }
                } else if (!hasStoragePermission) {
                    showStorageDialog = true
                } else {
                    onSyncFilesPicked(uris)
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            MaxWidthContainer(
                maxWidth = if (adaptiveInfo.useTwoPane) 900.dp else 620.dp,
                modifier = Modifier.fillMaxSize(),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Floating 2-Mode Capsule Switcher
                    SyncModeCapsuleSwitcher(
                        selectedMode = selectedMode,
                        onSelectMode = { selectedMode = it },
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                    )

                    AnimatedContent(
                        targetState = selectedMode,
                        transitionSpec = {
                            fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                        },
                        label = "SyncSpatialStage",
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) { mode ->
                        if (mode == MODE_LAN) {
                            SyncLanRadarStage(
                                uiState = uiState,
                                discoveredTvs = discoveredTvs,
                                onToggleServer = toggleLanServer,
                                onShowQr = { showQrDialog = true },
                                onOpenSettings = { showSettingsSheet = true },
                                onPickFiles = launchLanPicker,
                                onOpenSendToTv = {
                                    runCatching {
                                        context.startActivity(Intent(context, SendToTvActivity::class.java))
                                    }
                                },
                            )
                        } else {
                            QuickDropRadarStage(
                                uiState = qdState,
                                onPickPackage = launchQuickDropPicker,
                                onOpenPinSheet = { showQuickDropPinSheet = true },
                                onCancelUpload = quickDropViewModel::cancelOngoingUpload,
                                onCancelDrop = quickDropViewModel::cancelActiveDrop,
                                onUpgradePro = { showUpgradeProSheet = true },
                                onPinCopied = {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.quick_drop_pin_copied),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                },
                            )
                        }
                    }
                }
            }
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
