package app.pwhs.universalinstaller.presentation.install

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.pwhs.core.domain.model.SignatureStatus
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.model.ApkInfo
import app.pwhs.universalinstaller.domain.model.InstallerProfile
import app.pwhs.universalinstaller.domain.model.VtStatus
import app.pwhs.universalinstaller.presentation.apkmirror.ApkMirrorContributeCard
import app.pwhs.universalinstaller.presentation.composable.InstallerModeBadge
import app.pwhs.universalinstaller.presentation.install.components.AbiIncompatibleBanner
import app.pwhs.universalinstaller.presentation.install.components.ApkCertificateDetailCard
import app.pwhs.universalinstaller.presentation.install.components.MinSdkIncompatibleBanner
import app.pwhs.universalinstaller.presentation.install.components.AbisCard
import app.pwhs.universalinstaller.presentation.install.components.ApkDetailSection
import app.pwhs.universalinstaller.presentation.install.components.ApkInfoDetailSectionBar
import app.pwhs.universalinstaller.presentation.install.components.ApkInfoHeader
import app.pwhs.universalinstaller.presentation.install.components.ApkInfoChipsRow
import app.pwhs.universalinstaller.presentation.install.components.ApkInfoFooter
import app.pwhs.universalinstaller.presentation.install.components.ApkInfoModals
import app.pwhs.universalinstaller.presentation.install.components.DetailsCard
import app.pwhs.universalinstaller.presentation.install.components.InstallBlockedBanner
import app.pwhs.universalinstaller.presentation.install.components.LegacyTargetSdkHintBanner
import app.pwhs.universalinstaller.presentation.install.components.TestOnlyPackageBanner
import app.pwhs.universalinstaller.presentation.install.components.ModeSpecialOptionsSection
import app.pwhs.universalinstaller.presentation.install.components.ObbAttachCard
import app.pwhs.universalinstaller.presentation.install.components.PermissionsCard
import app.pwhs.universalinstaller.presentation.install.components.ProfilePickerCard
import app.pwhs.universalinstaller.presentation.install.components.SignatureIntelBadge
import app.pwhs.universalinstaller.presentation.install.components.SplitsCard
import app.pwhs.universalinstaller.presentation.install.components.UpdateDiffCard
import app.pwhs.universalinstaller.presentation.install.components.VirusTotalCard
import app.pwhs.universalinstaller.presentation.install.dialog.DialogKeepApkOption
import app.pwhs.universalinstaller.presentation.install.dialog.TrackerScanCard
import app.pwhs.universalinstaller.presentation.install.dialog.VirusTotalInstallPrompt
import app.pwhs.universalinstaller.presentation.install.dialog.isScanInProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ApkInfoContent(
    apkInfo: ApkInfo,
    onInstall: () -> Unit,
    onCancel: () -> Unit,
    onCheckVirusTotal: () -> Unit = {},
    attachedObbFiles: List<AttachedObb> = emptyList(),
    onAttachObb: () -> Unit = {},
    onRemoveObb: (AttachedObb) -> Unit = {},
    onToggleSplit: (Int) -> Unit = {},
    confirmText: String? = null,
    cancelText: String? = null,
    profiles: List<InstallerProfile> = emptyList(),
    appProfileMapping: Map<String, String> = emptyMap(),
    allUsers: Boolean = false,
    selectedUserId: Int? = null,
    abiOverride: String? = null,
    onProfileSelected: (InstallerProfile?) -> Unit = {},
    onMappingChanged: (String, String?) -> Unit = { _, _ -> },
    onToggleAllUsers: (Boolean) -> Unit = {},
    onSelectUserId: (Int?) -> Unit = {},
    onSelectAbiOverride: (String?) -> Unit = {},
    startCompact: Boolean = true,
    initialSection: ApkDetailSection = ApkDetailSection.INFO,
    onUnblock: (String) -> Unit = {},
    strictSecurity: Boolean = false,
    showKeepApkOption: Boolean = false,
    keepApk: Boolean = false,
    onKeepApkChanged: (Boolean) -> Unit = {},
    onMergeSplits: (() -> Unit)? = null,
    onSubmitToApkMirror: (() -> Unit)? = null,
    onInspectApk: (() -> Unit)? = null,
    installError: String? = null,
    onUpgradeProClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val currentMappingProfileId = appProfileMapping[apkInfo.packageName]
    var isExpanded by rememberSaveable { mutableStateOf(!startCompact) }
    var selectedSection by rememberSaveable(initialSection) { mutableStateOf(initialSection) }
    var showTrackersDialog by rememberSaveable { mutableStateOf(false) }
    var showAbiWarningDialog by rememberSaveable { mutableStateOf(false) }
    var showSupportSheet by rememberSaveable { mutableStateOf(false) }
    var showVtDetailSheet by rememberSaveable { mutableStateOf(false) }
    var showScanProgressSheet by rememberSaveable { mutableStateOf(false) }
    var scanSheetPendingInstall by rememberSaveable { mutableStateOf(false) }
    var showVtKeyDialog by rememberSaveable { mutableStateOf(false) }
    var showQuotaUnlockDialog by rememberSaveable { mutableStateOf(false) }

    val storedPrefs by context.dataStore.data.collectAsState(initial = null)
    val vtDisabled = storedPrefs?.get(SharedPrefsKeys.DISABLE_VIRUSTOTAL) ?: false

    androidx.compose.runtime.LaunchedEffect(installError) {
        if (!installError.isNullOrBlank()) {
            isExpanded = true
        }
    }

    val iconBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = apkInfo.icon,
    ) {
        value = withContext(Dispatchers.IO) {
            apkInfo.icon?.toBitmap(128, 128)?.asImageBitmap()
        }
    }

    val isDowngrade = apkInfo.installedVersionCode != null &&
        apkInfo.installedVersionCode > 0 &&
        apkInfo.versionCode < apkInfo.installedVersionCode

    Column(modifier = Modifier.fillMaxWidth()) {
        // Engine badge pinned cleanly at top-left of the sheet.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val mappedProfile = profiles.find { it.id == currentMappingProfileId }
            InstallerModeBadge(overrideBackend = mappedProfile?.preferredBackend, overrideProfileName = mappedProfile?.name)
        }

        // Pinned top header + section action chips when expanded so users toggle
        // only the detail lens they want instead of scrolling through 10+ stacked cards.
        if (isExpanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ApkInfoHeader(
                    apkInfo = apkInfo,
                    icon = iconBitmap,
                    isExpanded = false,
                )
            }
            Spacer(Modifier.height(10.dp))
            ApkInfoDetailSectionBar(
                apkInfo = apkInfo,
                vtDisabled = vtDisabled,
                selected = selectedSection,
                onSelect = { selectedSection = it },
            )
            Spacer(Modifier.height(8.dp))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(top = if (isExpanded) 4.dp else 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!isExpanded) {
                ApkInfoHeader(
                    apkInfo = apkInfo,
                    icon = iconBitmap,
                    isExpanded = false,
                )

                Spacer(Modifier.height(14.dp))

                ApkInfoChipsRow(
                    apkInfo = apkInfo,
                    isExpanded = false,
                    isDowngrade = isDowngrade,
                    vtDisabled = vtDisabled,
                    onCheckVirusTotal = onCheckVirusTotal,
                    onShowTrackers = { showTrackersDialog = true },
                    onExpandSection = { section ->
                        selectedSection = section
                        isExpanded = true
                    },
                    onOpenSettings = { showQuotaUnlockDialog = true },
                    onOpenDetail = { showVtDetailSheet = true },
                    modifier = Modifier.fillMaxWidth(),
                )

                if (!vtDisabled) {
                    Spacer(Modifier.height(12.dp))
                    VirusTotalInstallPrompt(
                        apkInfo = apkInfo,
                        onScan = onCheckVirusTotal,
                        onOpenScanProgress = {
                            scanSheetPendingInstall = false
                            showScanProgressSheet = true
                        },
                    )
                    val sigIntel = apkInfo.vtResult?.signatureIntel ?: apkInfo.vtResult?.report?.signatureIntel
                    if (sigIntel != null && sigIntel.status != SignatureStatus.UNKNOWN) {
                        Spacer(Modifier.height(8.dp))
                        SignatureIntelBadge(signatureIntel = sigIntel)
                    }
                }

                TrackerScanCard(
                    apkInfo = apkInfo,
                    onShowTrackers = { showTrackersDialog = true },
                    modifier = Modifier.padding(top = 8.dp),
                )
                TestOnlyPackageBanner(apkInfo.isTestOnly, modifier = Modifier.padding(top = 8.dp))
                LegacyTargetSdkHintBanner(apkInfo.targetSdkVersion, Modifier.padding(top = 8.dp))
            } else {
                when (selectedSection) {
                    ApkDetailSection.INFO -> {
                        if (apkInfo.isUpdateInstalled) {
                            UpdateDiffCard(apkInfo = apkInfo)
                            Spacer(Modifier.height(12.dp))
                        }
                        DetailsCard(apkInfo = apkInfo)
                        if (apkInfo.supportedAbis.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            AbisCard(abis = apkInfo.supportedAbis)
                        }
                        if (onInspectApk != null) {
                            Spacer(Modifier.height(12.dp))
                            androidx.compose.material3.OutlinedButton(
                                onClick = onInspectApk,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(androidx.compose.ui.res.stringResource(app.pwhs.universalinstaller.R.string.manage_action_inspector))
                            }
                        }
                        if (onSubmitToApkMirror != null && apkInfo.vtResult?.status != VtStatus.MALICIOUS) {
                            Spacer(Modifier.height(12.dp))
                            ApkMirrorContributeCard(onClick = onSubmitToApkMirror)
                        }
                    }

                    ApkDetailSection.SECURITY -> {
                        if (!vtDisabled) {
                            val sigIntel = apkInfo.vtResult?.signatureIntel ?: apkInfo.vtResult?.report?.signatureIntel
                            if (sigIntel != null && sigIntel.status != SignatureStatus.UNKNOWN) {
                                SignatureIntelBadge(signatureIntel = sigIntel)
                                Spacer(Modifier.height(12.dp))
                            }
                            VirusTotalCard(
                                vt = apkInfo.vtResult,
                                fileSizeBytes = apkInfo.fileSizeBytes,
                                sha256 = apkInfo.sha256,
                                packageName = apkInfo.packageName,
                                appName = apkInfo.appName,
                                onCheck = onCheckVirusTotal,
                                onOpenSettings = { showVtKeyDialog = true },
                                onGetKey = { uriHandler.openUri("https://www.virustotal.com/gui/my-apikey") },
                                onUpgradeProClick = onUpgradeProClick,
                                onOpenLink = {
                                    if (apkInfo.vtResult?.status in setOf(VtStatus.CLEAN, VtStatus.MALICIOUS, VtStatus.SUSPICIOUS)) {
                                        showVtDetailSheet = true
                                    }
                                },
                            )
                            Spacer(Modifier.height(12.dp))
                        }
                        TrackerScanCard(
                            apkInfo = apkInfo,
                            onShowTrackers = { showTrackersDialog = true },
                        )
                    }

                    ApkDetailSection.CERTIFICATE -> {
                        ApkCertificateDetailCard(apkInfo = apkInfo)
                    }

                    ApkDetailSection.SPLITS_OBB -> {
                        if (apkInfo.splitEntries.size > 1) {
                            SplitsCard(
                                splits = apkInfo.splitEntries,
                                onToggle = onToggleSplit,
                                onMergeSplits = onMergeSplits,
                            )
                            Spacer(Modifier.height(12.dp))
                        }
                        ObbAttachCard(
                            attached = attachedObbFiles,
                            onAttach = onAttachObb,
                            onRemove = onRemoveObb,
                        )
                    }

                    ApkDetailSection.PERMISSIONS -> {
                        if (apkInfo.permissions.isNotEmpty()) {
                            PermissionsCard(
                                permissions = apkInfo.permissions,
                                defaultExpanded = true,
                            )
                        }
                    }

                    ApkDetailSection.OPTIONS -> {
                        ModeSpecialOptionsSection(
                            apkInfo = apkInfo,
                            allUsers = allUsers,
                            selectedUserId = selectedUserId,
                            abiOverride = abiOverride,
                            onToggleAllUsers = onToggleAllUsers,
                            onSelectUserId = onSelectUserId,
                            onSelectAbiOverride = onSelectAbiOverride,
                        )
                        Spacer(Modifier.height(12.dp))
                        ProfilePickerCard(
                            profiles = profiles,
                            currentMappingProfileId = currentMappingProfileId,
                            onProfileSelected = onProfileSelected,
                            onMappingToggle = { profileId ->
                                onMappingChanged(apkInfo.packageName, profileId)
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }

        if (apkInfo.isAbiIncompatible) {
            AbiIncompatibleBanner(
                apkAbis = apkInfo.supportedAbis,
                onClick = { showAbiWarningDialog = true },
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
            )
        }

        if (apkInfo.isMinSdkIncompatible) {
            MinSdkIncompatibleBanner(
                minSdkVersion = apkInfo.minSdkVersion,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
            )
        }

        if (apkInfo.isBlocked) {
            InstallBlockedBanner(
                packageName = apkInfo.packageName,
                onUnblock = onUnblock,
            )
        }

        if (!installError.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 6.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = installError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    TextButton(
                        onClick = { showSupportSheet = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SupportAgent,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.dialog_failed_get_support),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        if (showKeepApkOption) {
            DialogKeepApkOption(
                checked = keepApk,
                onCheckedChange = onKeepApkChanged,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
        }

        ApkInfoFooter(
            apkInfo = apkInfo,
            isExpanded = isExpanded,
            startCompact = startCompact,
            strictSecurity = strictSecurity,
            confirmText = confirmText,
            cancelText = cancelText,
            onExpand = { isExpanded = true },
            onCollapse = { isExpanded = false },
            onInstall = {
                when {
                    apkInfo.isAbiIncompatible -> showAbiWarningDialog = true
                    !vtDisabled && apkInfo.vtResult.isScanInProgress() -> {
                        scanSheetPendingInstall = true
                        showScanProgressSheet = true
                    }
                    else -> onInstall()
                }
            },
            onCancel = onCancel,
            onCheckVirusTotal = {
                onCheckVirusTotal()
                scanSheetPendingInstall = false
                showScanProgressSheet = true
            },
        )

        ApkInfoModals(
            apkInfo = apkInfo,
            vtDisabled = vtDisabled,
            installError = installError,
            showTrackersDialog = showTrackersDialog,
            onDismissTrackers = { showTrackersDialog = false },
            showAbiWarningDialog = showAbiWarningDialog,
            onDismissAbiWarning = { showAbiWarningDialog = false },
            showSupportSheet = showSupportSheet,
            onDismissSupportSheet = { showSupportSheet = false },
            showScanProgressSheet = showScanProgressSheet,
            scanSheetPendingInstall = scanSheetPendingInstall,
            onDismissScanProgressSheet = {
                showScanProgressSheet = false
                scanSheetPendingInstall = false
            },
            showVtDetailSheet = showVtDetailSheet,
            onShowVtDetailSheet = { showVtDetailSheet = true },
            onDismissVtDetailSheet = { showVtDetailSheet = false },
            showQuotaUnlockDialog = showQuotaUnlockDialog,
            onDismissQuotaUnlockDialog = { showQuotaUnlockDialog = false },
            showVtKeyDialog = showVtKeyDialog,
            onDismissVtKeyDialog = { showVtKeyDialog = false },
            onInstall = onInstall,
            onCheckVirusTotal = onCheckVirusTotal,
            onToggleSplit = onToggleSplit,
            onUpgradeProClick = onUpgradeProClick,
        )
    }
}
