package app.pwhs.universalinstaller.presentation.setting.virustotal

import android.content.ClipboardManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import app.pwhs.core.billing.BillingManager
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.data.remote.TrustDoctorServiceProvider
import app.pwhs.universalinstaller.presentation.pro.UpgradeProBottomSheet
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
    val navBarPadding = WindowInsets.navigationBars.asPaddingValues()
    val proFlow = remember(context) { TrustDoctorServiceProvider.observeHasProOrTrialAccess(context) }
    val hasLocalPro by proFlow.collectAsState(initial = false)
    val billingPro by billingManager.isProUser.collectAsState()
    val isProOrTrial = uiState.quotaStatus.isProUser || hasLocalPro || billingPro

    val isBillingAvailable by billingManager.isBillingAvailable.collectAsState()
    var showCloudHistorySheet by remember { mutableStateOf(false) }
    var showCloudHistoryPreview by remember { mutableStateOf(false) }
    var showUpgradeProSheet by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.setting_security_scan_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(android.R.string.cancel),
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        modifier = modifier.fillMaxSize(),
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = navBarPadding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // ── 1. Master Enable / Disable Toggle ────────────────────────
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (!uiState.scanningDisabled) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.setScanningDisabled(!uiState.scanningDisabled) }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = if (!uiState.scanningDisabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(32.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.setting_security_protection_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(
                                    if (!uiState.scanningDisabled) {
                                        R.string.setting_security_protection_on
                                    } else {
                                        R.string.setting_security_protection_off
                                    }
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = !uiState.scanningDisabled,
                            onCheckedChange = { viewModel.setScanningDisabled(!it) },
                        )
                    }
                }
            }

            if (!uiState.scanningDisabled) {
                // ── 2. Primary Scanner Selection ─────────────────────────────
                item {
                    Text(
                        text = stringResource(R.string.setting_primary_scanner_header),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                    )

                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            ScannerOptionItem(
                                title = stringResource(R.string.setting_scanner_appshield_title),
                                subtitle = if (isBillingAvailable) {
                                    stringResource(
                                        R.string.setting_scanner_appshield_desc,
                                        uiState.quotaStatus.dailyLimit,
                                    )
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
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                            )
                            ScannerOptionItem(
                                title = stringResource(R.string.setting_scanner_virustotal_title),
                                subtitle = stringResource(R.string.setting_scanner_virustotal_desc),
                                isSelected = uiState.primaryScanner == "virustotal",
                                logoRes = app.pwhs.core.R.drawable.ic_virustotal_logo,
                                onClick = { viewModel.setPrimaryScanner("virustotal") },
                            )
                            AnimatedVisibility(visible = uiState.primaryScanner == "virustotal") {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                    )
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
                            }
                        }
                    }
                }

                // ── 3. Orchestration & Fallback Options ─────────────────────
                item {
                    Text(
                        text = stringResource(R.string.setting_fallback_section_header),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                    )

                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudSync,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.setting_auto_fallback_title),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.setting_auto_fallback_desc,
                                            if (uiState.primaryScanner == "virustotal") "AppShield" else "VirusTotal",
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = uiState.autoFallbackEnabled,
                                    onCheckedChange = { viewModel.setAutoFallbackEnabled(it) },
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Security,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.setting_offline_analysis_title),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = stringResource(R.string.setting_offline_analysis_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = uiState.offlineChecksEnabled,
                                    onCheckedChange = { viewModel.setOfflineChecksEnabled(it) },
                                )
                            }
                        }
                    }
                }

                // ── 4. Quota Status Card ─────────────────────────────────────
                item {
                    val quota = uiState.quotaStatus
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.setting_appshield_quota_header),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold,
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
                    item {
                        CloudScanHistorySettingCard(
                            showProBadge = isBillingAvailable,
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
