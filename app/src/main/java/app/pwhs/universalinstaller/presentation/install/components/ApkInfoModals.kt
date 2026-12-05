package app.pwhs.universalinstaller.presentation.install.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import app.pwhs.universalinstaller.domain.model.ApkInfo
import app.pwhs.universalinstaller.domain.model.SplitType
import app.pwhs.universalinstaller.presentation.install.DialogTarget
import app.pwhs.universalinstaller.presentation.install.dialog.AbiIncompatibleDialog
import app.pwhs.universalinstaller.presentation.install.dialog.InstallSupportBottomSheet
import app.pwhs.universalinstaller.presentation.install.dialog.TrackersDetailDialog
import app.pwhs.universalinstaller.presentation.install.dialog.VirusScanProgressBottomSheet
import app.pwhs.universalinstaller.presentation.install.dialog.VirusTotalDetailSheet
import app.pwhs.universalinstaller.presentation.install.util.AbiCompatibilityHelper
import java.util.UUID

@Composable
internal fun ApkInfoModals(
    apkInfo: ApkInfo,
    vtDisabled: Boolean,
    installError: String?,
    showTrackersDialog: Boolean,
    onDismissTrackers: () -> Unit,
    showAbiWarningDialog: Boolean,
    onDismissAbiWarning: () -> Unit,
    showSupportSheet: Boolean,
    onDismissSupportSheet: () -> Unit,
    showScanProgressSheet: Boolean,
    scanSheetPendingInstall: Boolean,
    onDismissScanProgressSheet: () -> Unit,
    showVtDetailSheet: Boolean,
    onShowVtDetailSheet: () -> Unit,
    onDismissVtDetailSheet: () -> Unit,
    showQuotaUnlockDialog: Boolean,
    onDismissQuotaUnlockDialog: () -> Unit,
    showVtKeyDialog: Boolean,
    onDismissVtKeyDialog: () -> Unit,
    onInstall: () -> Unit,
    onCheckVirusTotal: () -> Unit,
    onToggleSplit: (Int) -> Unit = {},
    onUpgradeProClick: (() -> Unit)? = null,
) {
    if (showTrackersDialog && apkInfo.trackers.isNotEmpty()) {
        TrackersDetailDialog(
            trackers = apkInfo.trackers,
            onDismiss = onDismissTrackers,
        )
    }

    if (showAbiWarningDialog) {
        AbiIncompatibleDialog(
            apkAbis = apkInfo.supportedAbis,
            onDismiss = onDismissAbiWarning,
            onInstallAnyway = {
                onDismissAbiWarning()
                onInstall()
            },
        )
    }

    if (showSupportSheet && !installError.isNullOrBlank()) {
        val target = remember(apkInfo) {
            DialogTarget(
                sessionId = UUID.randomUUID(),
                packageName = apkInfo.packageName,
                appName = apkInfo.appName,
                iconPath = null,
                apkUri = null,
            )
        }
        val canStripAbiSplits = remember(apkInfo.splitEntries) {
            apkInfo.splitEntries.any { it.type == SplitType.Libs && it.selected }
        }
        InstallSupportBottomSheet(
            target = target,
            errorMessage = installError,
            onDismiss = onDismissSupportSheet,
            isUpdate = apkInfo.isUpdateInstalled,
            certMismatch = apkInfo.signatureMismatch == true,
            onRetryInstall = {
                onDismissSupportSheet()
                onInstall()
            },
            onStripIncompatibleSplits = if (canStripAbiSplits) {
                {
                    val deviceAbis = android.os.Build.SUPPORTED_ABIS.map { it.lowercase() }
                    apkInfo.splitEntries.forEachIndexed { idx, entry ->
                        if (entry.type == SplitType.Libs && entry.selected) {
                            val lowerName = entry.name.lowercase()
                            val matchesDevice = deviceAbis.any { abi ->
                                val normalized = abi.replace('-', '_')
                                abi in lowerName || normalized in lowerName
                            } || AbiCompatibilityHelper.isCompatible(apkInfo.supportedAbis)
                            if (!matchesDevice) {
                                onToggleSplit(idx)
                            }
                        }
                    }
                    onDismissSupportSheet()
                }
            } else {
                null
            },
        )
    }

    if (showScanProgressSheet && !vtDisabled) {
        VirusScanProgressBottomSheet(
            apkInfo = apkInfo,
            pendingInstall = scanSheetPendingInstall,
            onDismiss = onDismissScanProgressSheet,
            onProceedInstall = {
                onDismissScanProgressSheet()
                onInstall()
            },
            onViewDetails = onShowVtDetailSheet,
            onRetryScan = onCheckVirusTotal,
        )
    }

    if (showVtDetailSheet && !vtDisabled && apkInfo.vtResult != null) {
        VirusTotalDetailSheet(
            vt = apkInfo.vtResult,
            apkInfo = apkInfo,
            onDismiss = onDismissVtDetailSheet,
        )
    }

    if (showQuotaUnlockDialog) {
        SecurityQuotaUnlockSheet(
            onDismiss = onDismissQuotaUnlockDialog,
            onKeySaved = {
                onDismissQuotaUnlockDialog()
                onCheckVirusTotal()
            },
            onUpgradeProClick = onUpgradeProClick,
        )
    }

    if (showVtKeyDialog) {
        VirusTotalQuickKeyDialog(
            onDismiss = onDismissVtKeyDialog,
            onSaved = {
                onDismissVtKeyDialog()
                onCheckVirusTotal()
            },
        )
    }
}
