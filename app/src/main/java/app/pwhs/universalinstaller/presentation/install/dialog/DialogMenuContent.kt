package app.pwhs.universalinstaller.presentation.install.dialog

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.scale
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import app.pwhs.universalinstaller.presentation.install.components.ApkCertificateDetailCard
import app.pwhs.universalinstaller.presentation.install.dialog.components.DialogMenuTabRow
import app.pwhs.universalinstaller.presentation.install.dialog.components.DialogTabItem
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.model.ApkInfo
import app.pwhs.universalinstaller.domain.model.InstallerProfile
import app.pwhs.universalinstaller.domain.model.SplitEntry
import app.pwhs.universalinstaller.domain.model.SplitType
import app.pwhs.universalinstaller.domain.model.VtStatus
import app.pwhs.universalinstaller.presentation.install.AttachedObb
import app.pwhs.universalinstaller.presentation.install.PermissionEntry
import app.pwhs.universalinstaller.ui.theme.LocalExtendedColors
import app.pwhs.universalinstaller.presentation.install.displayLanguage
import app.pwhs.universalinstaller.presentation.install.resolvePermissionEntries
import app.pwhs.universalinstaller.presentation.setting.DEFAULT_INSTALLER_PACKAGE_NAME
import app.pwhs.universalinstaller.presentation.setting.PreferencesKeys
import app.pwhs.universalinstaller.presentation.install.InstallTargetPicker
import app.pwhs.universalinstaller.presentation.install.rememberDeviceUserProfiles
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import kotlinx.coroutines.launch
import app.pwhs.universalinstaller.presentation.install.dialog.tabs.advancedTab
import app.pwhs.universalinstaller.presentation.install.dialog.tabs.infoTab
import app.pwhs.universalinstaller.presentation.install.dialog.tabs.securityTab
import androidx.compose.material.icons.rounded.Shield

/**
 * Stage 3: Extended Menu — full-featured option panel using a Tabbed Pager.
 * Inspired by InstallerX-Revived's App Info UI.
 *
 * Tabs:
 *  1. Info (App Details, Architectures, Languages, SHA-256)
 *  2. Security (VirusTotal Scan, Permissions)
 *  3. Advanced (OBB Files / Attach OBB, Split APK selector)
 */
@Composable
fun DialogMenuContent(
    apkInfo: ApkInfo,
    attachedObbFiles: List<AttachedObb>,
    allUsers: Boolean,
    selectedUserId: Int?,
    abiOverride: String? = null,
    onBack: () -> Unit,
    onInstall: () -> Unit,
    onCheckVirusTotal: () -> Unit,
    onRemoveObb: (AttachedObb) -> Unit,
    onToggleSplit: (Int) -> Unit,
    onAttachObb: () -> Unit = {},
    onToggleAllUsers: (Boolean) -> Unit = {},
    onSelectUserId: (Int?) -> Unit = {},
    onSelectAbiOverride: (String?) -> Unit = {},
    onMergeSplits: (() -> Unit)? = null,
    onSubmitToApkMirror: (() -> Unit)? = null,
    initialTab: Int = 0,
    profiles: List<InstallerProfile> = emptyList(),
    selectedProfileId: String? = null,
    onProfileSelected: (InstallerProfile?) -> Unit = {},
    onMappingChanged: (String, String?) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showVtDetailSheet by remember { mutableStateOf(false) }
    var showScanProgressSheet by remember { mutableStateOf(false) }
    var showQuotaSheet by remember { mutableStateOf(false) }
    
    val prefs by context.dataStore.data.collectAsState(initial = null)
    val vtDisabled = prefs?.get(PreferencesKeys.DISABLE_VIRUSTOTAL) ?: false
    val isPro = prefs?.get(SharedPrefsKeys.IS_PRO_USER) ?: false
    val hasCustomKey = !prefs?.get(PreferencesKeys.VIRUSTOTAL_API_KEY).isNullOrBlank()
    
    val tabs = listOf(
        DialogTabItem(stringResource(R.string.dialog_tab_info), Icons.Rounded.Info),
        DialogTabItem(stringResource(R.string.dialog_tab_security), Icons.Rounded.Shield),
        DialogTabItem(stringResource(R.string.apk_detail_section_certificate), Icons.Rounded.VerifiedUser),
        DialogTabItem(stringResource(R.string.dialog_tab_advanced), Icons.Rounded.Tune),
    )
    val clampedInitialPage = initialTab.coerceIn(0, tabs.size - 1)
    val pagerState = rememberPagerState(initialPage = clampedInitialPage, pageCount = { tabs.size })
    androidx.compose.runtime.LaunchedEffect(clampedInitialPage) {
        if (pagerState.currentPage != clampedInitialPage) {
            pagerState.scrollToPage(clampedInitialPage)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // ── Tabs ──
        DialogMenuTabRow(
            tabs = tabs,
            selectedIndex = pagerState.currentPage,
            onTabSelected = { index ->
                scope.launch {
                    pagerState.animateScrollToPage(index)
                }
            },
        )

        Spacer(modifier = Modifier.height(12.dp)) // Reduced spacer

        // ── Pager Content ──
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f), // Allow it to take all available space
            verticalAlignment = Alignment.Top,
        ) { page ->
            // Use a LazyColumn inside each page for scrolling
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                when (page) {
                    0 -> infoTab(apkInfo, context, onSubmitToApkMirror)
                    1 -> securityTab(
                        apkInfo = apkInfo,
                        context = context,
                        vtDisabled = vtDisabled,
                        isPro = isPro,
                        hasCustomKey = hasCustomKey,
                        onCheckVirusTotal = onCheckVirusTotal,
                        onOpenDetail = { showVtDetailSheet = true },
                        onOpenScanProgress = { showScanProgressSheet = true },
                        onOpenQuotaSheet = { showQuotaSheet = true },
                    )
                    2 -> item(key = "certificate_detail") {
                        ApkCertificateDetailCard(apkInfo = apkInfo)
                    }
                    3 -> advancedTab(
                        apkInfo = apkInfo,
                        attachedObbFiles = attachedObbFiles,
                        onRemoveObb = onRemoveObb,
                        onAttachObb = onAttachObb,
                        onToggleSplit = onToggleSplit,
                        onMergeSplits = onMergeSplits,
                        allUsers = allUsers,
                        selectedUserId = selectedUserId,
                        abiOverride = abiOverride,
                        onToggleAllUsers = onToggleAllUsers,
                        onSelectUserId = onSelectUserId,
                        onSelectAbiOverride = onSelectAbiOverride,
                        profiles = profiles,
                        selectedProfileId = selectedProfileId,
                        onProfileSelected = onProfileSelected,
                        onMappingChanged = onMappingChanged,
                    )
                }
                
                // Add a bottom spacer so the last item isn't clipped
                item { Spacer(modifier = Modifier.height(8.dp)) }
            }
        }

        Spacer(modifier = Modifier.height(12.dp)) // Reduced spacer

        // ── Buttons: [Back] [Install] ──
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.weight(1f),
                border = androidx.compose.foundation.BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.primary
                )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.dialog_back_btn),
                    maxLines = 1,
                    modifier = Modifier.basicMarquee()
                )
            }

            Button(
                onClick = onInstall,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(R.string.dialog_install_btn),
                    maxLines = 1,
                    modifier = Modifier.basicMarquee()
                )
            }
        }
        
        Spacer(modifier = Modifier.height(16.dp)) // Padding from card bottom

        DialogMenuSecuritySheets(
            apkInfo = apkInfo,
            vtDisabled = vtDisabled,
            showDetailSheet = showVtDetailSheet,
            showScanProgressSheet = showScanProgressSheet,
            showQuotaSheet = showQuotaSheet,
            onDismissDetail = { showVtDetailSheet = false },
            onOpenDetail = { showVtDetailSheet = true },
            onDismissScanProgress = { showScanProgressSheet = false },
            onOpenScanProgress = { showScanProgressSheet = true },
            onDismissQuota = { showQuotaSheet = false },
            onInstall = onInstall,
            onCheckVirusTotal = onCheckVirusTotal,
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────
// Tab Contents (Extension functions on LazyListScope)
// ─────────────────────────────────────────────────────────────────────────

