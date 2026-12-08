package app.pwhs.universalinstaller.presentation.install.dialog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.pwhs.core.billing.BillingManager
import app.pwhs.universalinstaller.domain.model.ApkInfo
import app.pwhs.universalinstaller.presentation.pro.UpgradeProBottomSheet
import org.koin.compose.koinInject

@Composable
fun DialogPrepareModals(
    apkInfo: ApkInfo,
    showTrackersDialog: Boolean,
    onDismissTrackersDialog: () -> Unit,
    showAbiWarningDialog: Boolean,
    onDismissAbiWarningDialog: () -> Unit,
    onInstallAnyway: () -> Unit,
    showScanProgressSheet: Boolean = false,
    scanSheetPendingInstall: Boolean = false,
    onDismissScanProgressSheet: () -> Unit = {},
    onProceedInstallFromScan: () -> Unit = {},
    onRetryScan: () -> Unit = {},
    billingManager: BillingManager = koinInject(),
) {
    var showUpgradeProSheet by remember { mutableStateOf(false) }
    var showVtDetailFromScanSheet by remember { mutableStateOf(false) }

    if (showTrackersDialog && apkInfo.trackers.isNotEmpty()) {
        TrackersDetailDialog(
            trackers = apkInfo.trackers,
            onDismiss = onDismissTrackersDialog,
        )
    }

    if (showAbiWarningDialog) {
        AbiIncompatibleDialog(
            apkAbis = apkInfo.supportedAbis,
            onDismiss = onDismissAbiWarningDialog,
            onInstallAnyway = onInstallAnyway,
        )
    }

    if (showScanProgressSheet) {
        VirusScanProgressBottomSheet(
            apkInfo = apkInfo,
            pendingInstall = scanSheetPendingInstall,
            onDismiss = onDismissScanProgressSheet,
            onProceedInstall = onProceedInstallFromScan,
            onViewDetails = { showVtDetailFromScanSheet = true },
            onRetryScan = onRetryScan,
        )
    }

    val detailVt = apkInfo.vtResult
    if (showVtDetailFromScanSheet && detailVt != null) {
        VirusTotalDetailSheet(
            vt = detailVt,
            apkInfo = apkInfo,
            onDismiss = { showVtDetailFromScanSheet = false },
        )
    }

    if (showUpgradeProSheet) {
        UpgradeProBottomSheet(
            billingManager = billingManager,
            onDismissRequest = { showUpgradeProSheet = false },
            source = app.pwhs.core.telemetry.TelemetryEvents.SOURCE_INSTALL_DIALOG,
        )
    }
}

@Composable
internal fun DialogMenuSecuritySheets(
    apkInfo: ApkInfo,
    vtDisabled: Boolean,
    showDetailSheet: Boolean,
    showScanProgressSheet: Boolean,
    showQuotaSheet: Boolean,
    onDismissDetail: () -> Unit,
    onOpenDetail: () -> Unit,
    onDismissScanProgress: () -> Unit,
    onOpenScanProgress: () -> Unit,
    onDismissQuota: () -> Unit,
    onInstall: () -> Unit,
    onCheckVirusTotal: () -> Unit,
    billingManager: BillingManager = koinInject(),
) {
    var showUpgradeProSheet by remember { mutableStateOf(false) }

    if (showDetailSheet && !vtDisabled && apkInfo.vtResult != null) {
        VirusTotalDetailSheet(
            vt = apkInfo.vtResult,
            apkInfo = apkInfo,
            onDismiss = onDismissDetail,
        )
    }
    if (showScanProgressSheet && !vtDisabled) {
        VirusScanProgressBottomSheet(
            apkInfo = apkInfo,
            pendingInstall = false,
            onDismiss = onDismissScanProgress,
            onProceedInstall = {
                onDismissScanProgress()
                onInstall()
            },
            onViewDetails = onOpenDetail,
            onRetryScan = onCheckVirusTotal,
        )
    }
    if (showQuotaSheet) {
        val isBillingAvailable by billingManager.isBillingAvailable.collectAsState()
        app.pwhs.universalinstaller.presentation.install.components.SecurityQuotaUnlockSheet(
            onDismiss = onDismissQuota,
            onKeySaved = {
                onDismissQuota()
                onCheckVirusTotal()
                onOpenScanProgress()
            },
            onUpgradeProClick = if (isBillingAvailable) {
                { showUpgradeProSheet = true }
            } else null,
        )
    }
    if (showUpgradeProSheet) {
        UpgradeProBottomSheet(
            billingManager = billingManager,
            onDismissRequest = { showUpgradeProSheet = false },
            source = app.pwhs.core.telemetry.TelemetryEvents.SOURCE_INSTALL_DIALOG,
        )
    }
}
