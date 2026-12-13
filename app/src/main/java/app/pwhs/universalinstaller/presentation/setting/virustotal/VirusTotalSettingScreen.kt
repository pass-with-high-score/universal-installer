package app.pwhs.universalinstaller.presentation.setting.virustotal

import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import app.pwhs.core.billing.BillingManager
import app.pwhs.core.presentation.adaptive.MaxWidthContainer
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.data.remote.TrustDoctorServiceProvider
import app.pwhs.universalinstaller.presentation.pro.UpgradeProBottomSheet
import app.pwhs.universalinstaller.presentation.setting.components.SettingsCardGroup
import app.pwhs.universalinstaller.presentation.setting.components.SettingsSegmentedCard
import app.pwhs.universalinstaller.presentation.setting.components.SettingsSwitchRow
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

private const val VIRUSTOTAL_API_KEY_URL = "https://www.virustotal.com/gui/my-apikey"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VirusTotalSettingScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: VirusTotalSettingViewModel = koinViewModel(),
    billingManager: BillingManager = koinInject(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val proFlow = remember(context) { TrustDoctorServiceProvider.observeHasProOrTrialAccess(context) }
    val hasLocalPro by proFlow.collectAsState(initial = false)
    val billingPro by billingManager.isProUser.collectAsState()
    val isProOrTrial = uiState.quotaStatus.isProUser || hasLocalPro || billingPro

    val isBillingAvailable by billingManager.isBillingAvailable.collectAsState()
    var showCloudHistorySheet by remember { mutableStateOf(false) }
    var showCloudHistoryPreview by remember { mutableStateOf(false) }
    var showUpgradeProSheet by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.setting_security_scan_title),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back_cd),
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { innerPadding ->
        MaxWidthContainer(
            maxWidth = 680.dp,
            modifier = Modifier
                .padding(innerPadding)
                .navigationBarsPadding()
                .fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                // ── 1. Master Enable / Disable Toggle ────────────────────────
                item {
                    SettingsCardGroup(
                        title = "",
                        items = listOf(
                            {
                                SettingsSwitchRow(
                                    title = stringResource(R.string.setting_security_protection_title),
                                    subtitle = stringResource(
                                        if (!uiState.scanningDisabled) {
                                            R.string.setting_security_protection_on
                                        } else {
                                            R.string.setting_security_protection_off
                                        },
                                    ),
                                    icon = Icons.Rounded.Shield,
                                    checked = !uiState.scanningDisabled,
                                    onCheckedChange = { viewModel.setScanningDisabled(!it) },
                                )
                            },
                        ),
                    )
                }

                if (!uiState.scanningDisabled) {
                    // ── 2. Primary Scanner Selection ─────────────────────────────
                    item {
                        SettingsCardGroup(
                            title = stringResource(R.string.setting_primary_scanner_header),
                            items = listOf(
                                {
                                    ScannerOptionItem(
                                        title = stringResource(R.string.setting_scanner_appshield_title),
                                        subtitle = if (isBillingAvailable) {
                                            stringResource(R.string.setting_scanner_appshield_desc)
                                        } else {
                                            stringResource(
                                                R.string.setting_scanner_appshield_desc_opensource,
                                                uiState.quotaStatus.dailyLimit,
                                            )
                                        },
                                        isSelected = uiState.primaryScanner != "virustotal",
                                        logoRes = app.pwhs.core.R.drawable.ic_virusdetec_logo,
                                        onClick = { viewModel.setPrimaryScanner("virusdetec") },
                                    )
                                },
                                {
                                    ScannerOptionItem(
                                        title = stringResource(R.string.setting_scanner_virustotal_title),
                                        subtitle = stringResource(R.string.setting_scanner_virustotal_desc),
                                        isSelected = uiState.primaryScanner == "virustotal",
                                        logoRes = app.pwhs.core.R.drawable.ic_virustotal_logo,
                                        onClick = { viewModel.setPrimaryScanner("virustotal") },
                                    )
                                },
                            ),
                        )
                    }

                    // ── 3. Orchestration & Fallback Options ─────────────────────
                    item {
                        SettingsCardGroup(
                            title = stringResource(R.string.setting_fallback_section_header),
                            items = listOf(
                                {
                                    SettingsSwitchRow(
                                        title = stringResource(R.string.setting_auto_fallback_title),
                                        subtitle = stringResource(
                                            R.string.setting_auto_fallback_desc,
                                            if (uiState.primaryScanner == "virustotal") "AppShield" else "VirusTotal",
                                        ),
                                        icon = Icons.Rounded.CloudSync,
                                        checked = uiState.autoFallbackEnabled,
                                        onCheckedChange = { viewModel.setAutoFallbackEnabled(it) },
                                    )
                                },
                                {
                                    SettingsSwitchRow(
                                        title = stringResource(R.string.setting_offline_analysis_title),
                                        subtitle = stringResource(R.string.setting_offline_analysis_desc),
                                        icon = Icons.Rounded.Security,
                                        checked = uiState.offlineChecksEnabled,
                                        onCheckedChange = { viewModel.setOfflineChecksEnabled(it) },
                                    )
                                },
                            ),
                        )
                    }

                    // ── 4. Personal VirusTotal API Key ───────────────────────────
                    item {
                        SettingsCardGroup(
                            title = stringResource(R.string.setting_vt_key_section_header),
                            items = listOf(
                                {
                                    SettingsSegmentedCard {
                                        ApiKeySection(
                                            apiKey = uiState.apiKey,
                                            onApiKeyChange = { viewModel.setApiKey(it) },
                                            onPasteClick = {
                                                val clipboard = context.getSystemService<ClipboardManager>()
                                                val clipText = clipboard?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty().trim()
                                                if (clipText.isNotEmpty()) {
                                                    viewModel.setApiKey(clipText)
                                                }
                                            },
                                            onGetFreeKeyClick = {
                                                runCatching { uriHandler.openUri(VIRUSTOTAL_API_KEY_URL) }
                                            },
                                        )
                                    }
                                },
                            ),
                        )
                    }

                    // ── 5. Quota Status Card ─────────────────────────────────────
                    item {
                        val quota = uiState.quotaStatus
                        val infoItems = buildList<@Composable () -> Unit> {
                            add {
                                SettingsSegmentedCard {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Speed,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(24.dp),
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(R.string.setting_appshield_quota_header),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Medium,
                                            )
                                            Text(
                                                text = if (quota.isProUser) {
                                                    stringResource(R.string.setting_quota_pro_unlimited)
                                                } else {
                                                    stringResource(
                                                        R.string.setting_quota_used_format,
                                                        quota.usedToday,
                                                        quota.dailyLimit,
                                                    ) + if (quota.hasPersonalKey) {
                                                        stringResource(R.string.setting_quota_has_vt_backup)
                                                    } else {
                                                        ""
                                                    }
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                            // ── 6. Pro Cloud Scan History ────────────────────────────────
                            if (isBillingAvailable || isProOrTrial) {
                                add {
                                    CloudScanHistorySettingCard(
                                        onClick = {
                                            if (isProOrTrial) {
                                                showCloudHistorySheet = true
                                            } else {
                                                showCloudHistoryPreview = true
                                            }
                                        },
                                    )
                                }
                            }
                        }
                        SettingsCardGroup(
                            title = "",
                            items = infoItems,
                        )
                    }
                }
            }
        }
    }

    if (showCloudHistorySheet) {
        CloudScanHistorySheet(onDismiss = { showCloudHistorySheet = false })
    }

    if (showCloudHistoryPreview) {
        CloudScanHistoryPreviewSheet(
            isBillingAvailable = isBillingAvailable,
            onUnlockPro = {
                showCloudHistoryPreview = false
                showUpgradeProSheet = true
            },
            onDismiss = { showCloudHistoryPreview = false },
        )
    }

    if (showUpgradeProSheet) {
        UpgradeProBottomSheet(
            billingManager = billingManager,
            onDismissRequest = { showUpgradeProSheet = false },
            source = "security_settings_cloud_history",
        )
    }
}
