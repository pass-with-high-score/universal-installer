package app.pwhs.universalinstaller.presentation.install.dialog

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import app.pwhs.core.data.local.dataStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.pwhs.core.util.PermissionMonitor
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.pwhs.core.presentation.adaptive.FoldablePosture
import app.pwhs.core.presentation.adaptive.LocalAdaptiveLayoutInfo
import app.pwhs.core.domain.AppThemePreset
import app.pwhs.core.domain.ThemeMode
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.data.remote.apkmirror.ApkMirrorTarget
import app.pwhs.universalinstaller.domain.model.InstallUiStyle
import app.pwhs.universalinstaller.domain.model.VtStatus
import app.pwhs.universalinstaller.presentation.apkmirror.ApkMirrorSubmitSheet
import app.pwhs.universalinstaller.presentation.install.DialogStage
import app.pwhs.universalinstaller.presentation.install.DialogTarget
import app.pwhs.universalinstaller.presentation.install.InstallUiState
import app.pwhs.universalinstaller.presentation.install.InstallViewModel
import app.pwhs.universalinstaller.ui.theme.UniversalInstallerTheme
import app.pwhs.universalinstaller.util.SystemIntentInstaller
import app.pwhs.universalinstaller.util.WindowBlurEffect
import app.pwhs.universalinstaller.bridge.AntiSplitBridge
import app.pwhs.universalinstaller.presentation.composable.AntiSplitPromptDialog
import timber.log.Timber

val FLOATING_SHEET_SHAPE = RoundedCornerShape(28.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetChrome(enabled: Boolean, content: @Composable () -> Unit) {
    if (!enabled) {
        content()
        return
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BottomSheetDefaults.DragHandle()
        content()
    }
}

@Composable
fun SheetEntryAnimation(enabled: Boolean, content: @Composable () -> Unit) {
    if (!enabled) {
        content()
        return
    }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
    ) {
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DialogInstallContent(
    uiState: InstallUiState,
    dialogTarget: DialogTarget?,
    uiStyle: InstallUiStyle,
    isApk: Boolean,
    themeMode: ThemeMode,
    dynamicColor: Boolean,
    amoledMode: Boolean,
    themePreset: AppThemePreset,
    autoOpenAfterInstall: Boolean,
    showKeepApkOption: Boolean = false,
    keepApk: Boolean = false,
    onKeepApkChanged: (Boolean) -> Unit = {},
    strictVirusTotalCheck: Boolean,
    vtDisabled: Boolean = false,
    blockOnTrackers: Boolean = false,
    autoBlockedRisks: List<InstallRisk> = emptyList(),
    canInstallPackages: () -> Boolean,
    viewModel: InstallViewModel,
    onOpenInstallPermissionSettings: () -> Unit,
    onProceedInstall: () -> Unit,
    onDismissAndFinish: () -> Unit,
    onCancelAndFinish: () -> Unit = onDismissAndFinish,
    onFinishAfterSuccess: (keepApk: Boolean, packageNameToOpen: String?) -> Unit,
    onScanVirusTotal: (Context) -> Unit,
) {
    val context = LocalContext.current
    val prefs by context.dataStore.data.collectAsState(initial = null)
    val isUsingSystemInstaller = prefs?.let {
        it[app.pwhs.universalinstaller.presentation.setting.PreferencesKeys.USE_SHIZUKU] != true &&
            it[app.pwhs.universalinstaller.presentation.setting.PreferencesKeys.USE_ROOT] != true &&
            it[app.pwhs.universalinstaller.presentation.setting.PreferencesKeys.USE_DHIZUKU] != true &&
            it[app.pwhs.universalinstaller.presentation.setting.PreferencesKeys.USE_CUSTOM_AUTHORIZER] != true &&
            it[app.pwhs.universalinstaller.presentation.setting.PreferencesKeys.USE_MICROG] != true
    } ?: true
    var pendingRisks by remember { mutableStateOf<List<InstallRisk>>(emptyList()) }

    LifecycleResumeEffect(uiState.dialogStage) {
        PermissionMonitor.stop()
        if (uiState.dialogStage == DialogStage.PermissionRequired && canInstallPackages()) {
            viewModel.dialogReturnToPrepare()
        }
        onPauseOrDispose {}
    }

    LaunchedEffect(autoBlockedRisks) {
        if (autoBlockedRisks.isNotEmpty() && pendingRisks.isEmpty()) {
            pendingRisks = autoBlockedRisks
        }
    }

    // Recompute the open risk dialog when the VirusTotal toggle changes (possible in
    // multi-window): risks are a pure function of the APK info and the settings, so this both
    // drops VirusTotal risks when the feature is turned off and restores them when it is
    // turned back on. Only adjust when the dialog is already up — never summon it here.
    LaunchedEffect(vtDisabled) {
        if (pendingRisks.isNotEmpty()) {
            uiState.pendingApkInfo?.let { info ->
                pendingRisks = detectInstallRisks(info, strictVirusTotalCheck, blockOnTrackers, vtDisabled)
            }
        }
    }

    val handleInstallTap = {
        val info = uiState.pendingApkInfo
        val risks = if (info != null) {
            detectInstallRisks(info, strictVirusTotalCheck, blockOnTrackers, vtDisabled)
        } else {
            emptyList()
        }
        when {
            !canInstallPackages() -> viewModel.dialogPermissionRequired()
            risks.isNotEmpty() -> pendingRisks = risks
            else -> onProceedInstall()
        }
    }

    val onObbPickerResult: (List<Uri>) -> Unit = { uris ->
        uris.forEach { viewModel.attachObbFile(context, it) }
    }
    val obbPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
        onObbPickerResult,
    )
    val fallbackObbPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents(),
        onObbPickerResult,
    )
    val safeLaunchObbPicker = {
        val launched = runCatching {
            obbPickerLauncher.launch(arrayOf("*/*"))
        }.isSuccess
        if (!launched) {
            val fallbackLaunched = runCatching {
                fallbackObbPickerLauncher.launch("*/*")
            }.isSuccess
            if (!fallbackLaunched) {
                Toast.makeText(
                    context,
                    context.getString(R.string.error_no_file_picker),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    val scope = rememberCoroutineScope()
    var showAntiSplitPrompt by remember { mutableStateOf(false) }
    var apkMirrorTarget by remember { mutableStateOf<ApkMirrorTarget?>(null) }
    val antiSplitLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val mergeResult = AntiSplitBridge.parseResult(result.resultCode, result.data)
            val outputUri = mergeResult?.outputUri
            if (outputUri != null) {
                scope.launch {
                    DialogInstallUriHelper.parseAndPush(context, outputUri, viewModel)
                }
                Toast.makeText(context, context.getString(R.string.antisplit_merge_success), Toast.LENGTH_SHORT).show()
            }
        }
    }

    val onMergeSplits: (() -> Unit)? = remember(uiState.pendingApkInfo, viewModel.pendingOriginalUri) {
        val originalUri = viewModel.pendingOriginalUri
        if (uiState.pendingApkInfo?.splitEntries?.isNotEmpty() == true && originalUri != null) {
            {
                val intent = AntiSplitBridge.createMergeFileIntent(originalUri, autoStart = false)
                if (!AntiSplitBridge.canResolveIntent(context, intent)) {
                    showAntiSplitPrompt = true
                } else {
                    runCatching {
                        antiSplitLauncher.launch(intent)
                    }.onFailure {
                        showAntiSplitPrompt = true
                    }
                }
            }
        } else null
    }

    val onSubmitToApkMirror: (() -> Unit)? = remember(uiState.pendingApkInfo, viewModel.pendingOriginalUri) {
        val info = uiState.pendingApkInfo
        val originalUri = viewModel.pendingOriginalUri
        if (info != null && originalUri != null && info.vtResult?.status != VtStatus.MALICIOUS) {
            {
                apkMirrorTarget = ApkMirrorTarget.UriTarget(
                    uri = originalUri,
                    appName = info.appName,
                    versionName = info.versionName,
                    fileFormat = info.fileFormat,
                )
            }
        } else null
    }

    val darkTheme = when (themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }

    UniversalInstallerTheme(
        darkTheme = darkTheme,
        dynamicColor = dynamicColor,
        amoledMode = amoledMode,
        themePreset = themePreset,
    ) {
        WindowBlurEffect(enabled = true)

        if (pendingRisks.isNotEmpty()) {
            RiskConfirmDialog(
                risks = pendingRisks,
                onConfirm = {
                    pendingRisks = emptyList()
                    onProceedInstall()
                },
                onCancel = {
                    pendingRisks = emptyList()
                    onCancelAndFinish()
                },
                onPrivilegedUninstall = viewModel::uninstallConflictingApp,
                onExistingAppUninstalled = {
                    viewModel.onConflictingAppUninstalled()
                    pendingRisks = pendingRisks.filterNot {
                        it is InstallRisk.SignatureMismatch || it is InstallRisk.Downgrade
                    }
                },
            )
        }

        var showEnginePicker by remember { mutableStateOf(false) }

        if (showEnginePicker) {
            val settingViewModel: app.pwhs.universalinstaller.presentation.setting.SettingViewModel = org.koin.androidx.compose.koinViewModel()
            app.pwhs.universalinstaller.presentation.composable.InstallPriorityBottomSheet(
                onDismissRequest = { showEnginePicker = false },
                settingViewModel = settingViewModel,
            )
        }

        if (uiState.dialogStage == DialogStage.None) return@UniversalInstallerTheme

        val isSheet = uiStyle == InstallUiStyle.Sheet
        val posture = LocalAdaptiveLayoutInfo.current.posture
        // Avoid placing the install dialog directly across a separating fold hinge:
        // - Tabletop (horizontal hinge): anchor to BottomCenter so controls stay in the lower half.
        // - Book (vertical hinge): anchor to CenterEnd so the card sits cleanly in the right half.
        val dialogAlignment = when {
            isSheet || posture is FoldablePosture.Tabletop -> Alignment.BottomCenter
            posture is FoldablePosture.Book -> Alignment.CenterEnd
            else -> Alignment.Center
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onTap = {
                        onDismissAndFinish()
                    })
                },
            contentAlignment = dialogAlignment,
        ) {
            val containerHeight = maxHeight
            val containerWidth = maxWidth
            val maxCardWidth = when (posture) {
                is FoldablePosture.Book -> (containerWidth * 0.46f).coerceAtMost(480.dp)
                else -> if (isSheet) 560.dp else 480.dp
            }
            val maxCardHeight = when (posture) {
                is FoldablePosture.Tabletop -> containerHeight * 0.46f
                else -> if (isSheet) containerHeight * 0.9f else containerHeight * 0.8f
            }

            SheetEntryAnimation(enabled = isSheet) {
                Surface(
                    modifier = (
                        if (isSheet) {
                            Modifier
                                .fillMaxWidth()
                                .widthIn(max = maxCardWidth)
                                .navigationBarsPadding()
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                                .heightIn(max = maxCardHeight)
                        } else {
                            Modifier
                                .padding(24.dp)
                                .widthIn(max = maxCardWidth)
                                .heightIn(max = maxCardHeight)
                        }
                    )
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = { /* consume clicks */ })
                        },
                    shape = if (isSheet) FLOATING_SHEET_SHAPE else AlertDialogDefaults.shape,
                    color = when {
                        darkTheme && amoledMode -> Color.Black
                        darkTheme -> androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow
                        else -> androidx.compose.material3.MaterialTheme.colorScheme.surface
                    },
                    tonalElevation = 0.dp,
                    shadowElevation = if (isSheet) 8.dp else 12.dp,
                    border = when {
                        darkTheme && amoledMode -> BorderStroke(1.dp, Color(0xFF262626))
                        darkTheme -> BorderStroke(1.dp, androidx.compose.material3.MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        else -> null
                    },
                ) {
                    SheetChrome(enabled = isSheet) {
                        val params = generateDialogParams(
                            uiState = uiState,
                            dialogTarget = dialogTarget,
                            autoOpenAfterInstall = autoOpenAfterInstall,
                            showKeepApkOption = showKeepApkOption,
                            keepApk = keepApk,
                            onKeepApkChanged = onKeepApkChanged,
                            onInstall = handleInstallTap,
                            onCancel = onCancelAndFinish,
                            onMenu = viewModel::dialogShowMenu,
                            onUnblock = viewModel::unblockPackage,
                            onMenuBack = viewModel::dialogBackToPrepare,
                            onGrantInstallPermission = onOpenInstallPermissionSettings,
                            onCheckVirusTotal = { onScanVirusTotal(context) },
                            onRemoveObb = { obb -> viewModel.removeAttachedObb(obb.uri) },
                            onToggleSplit = viewModel::toggleSplit,
                            onAttachObb = safeLaunchObbPicker,
                            onBackground = onDismissAndFinish,
                            onOpenInstalledApp = { pkg, keepApk ->
                                viewModel.getAppLaunchIntent(pkg)?.let { intent ->
                                    intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    runCatching {
                                        context.startActivity(intent)
                                    }.onFailure { e ->
                                        Timber.e(e, "Failed to launch app %s", pkg)
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.error_cannot_open_app),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                                onFinishAfterSuccess(keepApk, pkg)
                            },
                            onCloseAfterResult = { keepApk -> onFinishAfterSuccess(keepApk, null) },
                            onRetry = { viewModel.retryDialogInstall() },
                            onToggleAllUsers = viewModel::setAllUsers,
                            onSelectUserId = { viewModel.setUserId(it) },
                            onSelectAbiOverride = viewModel::setAbiOverride,
                            onSkipParse = if (isApk) {
                                { viewModel.skipParseAndInstallSingle() }
                            } else {
                                null
                            },
                            onFallbackInstall = {
                                val apkUri = dialogTarget?.apkUri ?: viewModel.pendingOriginalUri
                                if (apkUri != null) {
                                    val intent = SystemIntentInstaller.createInstallIntent(context, apkUri)
                                    val launched = runCatching { context.startActivity(intent) }
                                        .onFailure { Timber.e(it, "Failed to launch system installer fallback") }
                                        .isSuccess
                                    if (!launched) {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.dialog_fallback_install_unavailable),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                    onDismissAndFinish()
                                }
                            }.takeIf { !isUsingSystemInstaller && (dialogTarget?.apkUri ?: viewModel.pendingOriginalUri) != null },
                            onMergeSplits = onMergeSplits,
                            onSubmitToApkMirror = onSubmitToApkMirror,
                            uiStyle = uiStyle,
                            onChangeEngine = { showEnginePicker = true },
                            onOpenSecurity = { viewModel.dialogShowMenu(initialTab = 1) },
                            onOpenAdvanced = { viewModel.dialogShowMenu(initialTab = 3) },
                            onOpenDetails = { viewModel.dialogShowMenu(initialTab = 0) },
                            onProfileSelected = { profile ->
                                if (profile != null) viewModel.applyProfile(profile) else viewModel.selectProfile(null)
                            },
                            onMappingChanged = viewModel::setAppProfileMapping,
                        )

                        PositionDialog(
                            modifier = if (uiState.dialogStage !is DialogStage.Menu) {
                                Modifier.verticalScroll(rememberScrollState())
                            } else {
                                Modifier
                            },
                            centerIcon = dialogInnerWidget(params.icon),
                            centerTitle = dialogInnerWidget(params.title),
                            centerSubtitle = dialogInnerWidget(params.subtitle),
                            centerText = dialogInnerWidget(params.text),
                            centerContent = dialogInnerWidget(params.content),
                            centerButton = dialogInnerWidget(params.buttons),
                        )
                    }
                }
            }
        }

        if (showAntiSplitPrompt) {
            AntiSplitPromptDialog(
                onDismiss = { showAntiSplitPrompt = false },
                onDownload = { AntiSplitBridge.openDownloadPage(context) },
            )
        }

        apkMirrorTarget?.let { target ->
            ApkMirrorSubmitSheet(
                target = target,
                onDismiss = { apkMirrorTarget = null },
            )
        }
    }
}
