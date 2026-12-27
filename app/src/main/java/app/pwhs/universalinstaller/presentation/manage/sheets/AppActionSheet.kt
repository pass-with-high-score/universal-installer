package app.pwhs.universalinstaller.presentation.manage

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Launch
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.bridge.AntiSplitBridge
import app.pwhs.universalinstaller.domain.model.InstalledApp
import app.pwhs.universalinstaller.presentation.composable.AntiSplitPromptDialog
import app.pwhs.universalinstaller.presentation.install.DeviceUserProfile
import app.pwhs.universalinstaller.presentation.install.isKnoxOrSecureFolder
import app.pwhs.universalinstaller.presentation.install.rememberDeviceUserProfiles
import app.pwhs.universalinstaller.presentation.composable.AppModalBottomSheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppActionSheet(
    app: InstalledApp,
    extractInProgress: Boolean,
    privilegedReady: Boolean,
    onOpenApp: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onShare: () -> Unit,
    onReinstall: () -> Unit,
    onCheckVirusTotal: () -> Unit,
    vtDisabled: Boolean = false,
    onAddToServer: () -> Unit,
    onSendToTv: () -> Unit,
    onSendToQuickDrop: () -> Unit,
    onSubmitToApkMirror: () -> Unit,
    onExtract: () -> Unit,
    onForceStop: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onClearData: () -> Unit,
    queryStorage: suspend (String) -> StorageBreakdown?,
    queryUsage: suspend (String) -> List<UsageBucket>,
    onUninstall: () -> Unit,
    onBlockPackage: () -> Unit,
    isBlocked: Boolean,
    onInstallToSecureFolder: ((userId: Int) -> Unit)? = null,
    asInlinePane: Boolean = false,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val launchable = remember(app.packageName) {
        context.packageManager.getLaunchIntentForPackage(app.packageName) != null
    }
    val profiles = rememberDeviceUserProfiles()
    val secureFolderProfile = remember(profiles) {
        profiles.firstOrNull { it.isSecureFolder || isKnoxOrSecureFolder(it.id) }
    }

    var storage by remember(app.packageName) { mutableStateOf<StorageBreakdown?>(null) }
    var usage by remember(app.packageName) { mutableStateOf<List<UsageBucket>>(emptyList()) }
    var showAntiSplitPrompt by remember { mutableStateOf(false) }

    LaunchedEffect(app.packageName) {
        storage = queryStorage(app.packageName)
        usage = queryUsage(app.packageName)
    }

    val sheetBody: @Composable (Modifier) -> Unit = { bodyModifier ->
        AppActionSheetBody(
            app = app,
            context = context,
            launchable = launchable,
            secureFolderProfile = secureFolderProfile,
            storage = storage,
            usage = usage,
            extractInProgress = extractInProgress,
            privilegedReady = privilegedReady,
            onOpenApp = onOpenApp,
            onOpenAppInfo = onOpenAppInfo,
            onShare = onShare,
            onReinstall = onReinstall,
            onCheckVirusTotal = onCheckVirusTotal,
            vtDisabled = vtDisabled,
            onAddToServer = onAddToServer,
            onSendToTv = onSendToTv,
            onSendToQuickDrop = onSendToQuickDrop,
            onSubmitToApkMirror = onSubmitToApkMirror,
            onExtract = onExtract,
            onForceStop = onForceStop,
            onSetEnabled = onSetEnabled,
            onClearData = onClearData,
            onUninstall = onUninstall,
            onBlockPackage = onBlockPackage,
            isBlocked = isBlocked,
            onInstallToSecureFolder = onInstallToSecureFolder,
            onDismiss = onDismiss,
            onShowAntiSplitPrompt = { showAntiSplitPrompt = true },
            asInlinePane = asInlinePane,
            modifier = bodyModifier,
        )
    }

    if (asInlinePane) {
        sheetBody(Modifier.fillMaxSize().padding(top = 12.dp))
    } else {
        AppModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
            sheetBody(Modifier)
        }
    }

    if (showAntiSplitPrompt) {
        AntiSplitPromptDialog(
            onDismiss = { showAntiSplitPrompt = false },
            onDownload = { AntiSplitBridge.openDownloadPage(context) },
        )
    }
}

@Composable
private fun AppActionSheetBody(
    app: InstalledApp,
    context: Context,
    launchable: Boolean,
    secureFolderProfile: DeviceUserProfile?,
    storage: StorageBreakdown?,
    usage: List<UsageBucket>,
    extractInProgress: Boolean,
    privilegedReady: Boolean,
    onOpenApp: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onShare: () -> Unit,
    onReinstall: () -> Unit,
    onCheckVirusTotal: () -> Unit,
    vtDisabled: Boolean,
    onAddToServer: () -> Unit,
    onSendToTv: () -> Unit,
    onSendToQuickDrop: () -> Unit,
    onSubmitToApkMirror: () -> Unit,
    onExtract: () -> Unit,
    onForceStop: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onClearData: () -> Unit,
    onUninstall: () -> Unit,
    onBlockPackage: () -> Unit,
    isBlocked: Boolean,
    onInstallToSecureFolder: ((userId: Int) -> Unit)?,
    onDismiss: () -> Unit,
    onShowAntiSplitPrompt: () -> Unit,
    asInlinePane: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val viewingArea: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            AppActionHeader(app = app, context = context, isBlocked = isBlocked)

            val totalUsageMs = remember(usage) { usage.sumOf { it.foregroundMillis } }
            if (totalUsageMs > 0L) {
                UsageChart(
                    buckets = usage,
                    totalMillis = totalUsageMs,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                )
            }

            storage?.let { s ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StorageChip(
                        label = stringResource(R.string.manage_storage_app),
                        value = android.text.format.Formatter.formatShortFileSize(context, s.appBytes),
                        weight = 1f,
                    )
                    StorageChip(
                        label = stringResource(R.string.manage_storage_data),
                        value = android.text.format.Formatter.formatShortFileSize(context, s.dataBytes),
                        weight = 1f,
                    )
                    StorageChip(
                        label = stringResource(R.string.manage_storage_cache),
                        value = android.text.format.Formatter.formatShortFileSize(context, s.cacheBytes),
                        weight = 1f,
                    )
                }
            }
        }
    }

    val interactionArea: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.height(4.dp))

            val quickActions = buildList {
                if (launchable) {
                    add(
                        AppActionItem(
                            icon = Icons.AutoMirrored.Rounded.Launch,
                            iconTint = MaterialTheme.colorScheme.primary,
                            label = stringResource(R.string.manage_action_open_app),
                            onClick = onOpenApp,
                        )
                    )
                }
                add(
                    AppActionItem(
                        icon = if (app.hasSplits) Icons.Rounded.FolderZip else Icons.Rounded.Inventory2,
                        iconTint = MaterialTheme.colorScheme.primary,
                        label = stringResource(R.string.extract_action),
                        enabled = !extractInProgress,
                        onClick = onExtract,
                    )
                )
                add(
                    AppActionItem(
                        icon = Icons.Rounded.Share,
                        iconTint = MaterialTheme.colorScheme.primary,
                        label = stringResource(R.string.manage_action_share),
                        enabled = !extractInProgress,
                        onClick = onShare,
                    )
                )
                add(
                    AppActionItem(
                        icon = Icons.Rounded.Info,
                        iconTint = MaterialTheme.colorScheme.primary,
                        label = stringResource(R.string.manage_action_app_info),
                        onClick = onOpenAppInfo,
                    )
                )
            }

            AppQuickActionsRow(items = quickActions)
            Spacer(Modifier.height(4.dp))

            AppUtilityActionsSection(
                app = app,
                context = context,
                secureFolderProfile = secureFolderProfile,
                extractInProgress = extractInProgress,
                vtDisabled = vtDisabled,
                onReinstall = onReinstall,
                onCheckVirusTotal = onCheckVirusTotal,
                onAddToServer = onAddToServer,
                onSendToTv = onSendToTv,
                onSendToQuickDrop = onSendToQuickDrop,
                onSubmitToApkMirror = onSubmitToApkMirror,
                onInstallToSecureFolder = onInstallToSecureFolder,
                onShowAntiSplitPrompt = onShowAntiSplitPrompt,
                onDismiss = onDismiss,
            )

            if (privilegedReady) {
                AppAdvancedActionsSection(
                    app = app,
                    onForceStop = onForceStop,
                    onSetEnabled = onSetEnabled,
                    onClearData = onClearData,
                )
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    val pinnedFooter: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
            AppActionDangerCard(
                onUninstall = onUninstall,
                onBlockPackage = onBlockPackage,
                isBlocked = isBlocked,
                modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
            )
        }
    }

    if (asInlinePane) {
        Column(modifier = modifier.fillMaxSize()) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                val viewportHeight = maxHeight
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = viewportHeight),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    viewingArea()
                    interactionArea()
                }
            }
            pinnedFooter()
        }
    } else {
        Column(modifier = modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
            ) {
                viewingArea()
                interactionArea()
            }
            pinnedFooter()
        }
    }
}
