package app.pwhs.universalinstaller.presentation.install

import android.os.Bundle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import app.pwhs.universalinstaller.base.BaseActivity
import app.pwhs.universalinstaller.review.AppReview
import app.pwhs.universalinstaller.review.ReviewGate
import app.pwhs.universalinstaller.telemetry.Telemetry
import app.pwhs.universalinstaller.telemetry.TelemetryEvents
import app.pwhs.universalinstaller.presentation.composable.AdaptiveNavScaffold
import app.pwhs.universalinstaller.presentation.composable.BottomBarItem
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.androidx.viewmodel.ext.android.viewModel
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.datastore.preferences.core.edit
import app.pwhs.core.billing.BillingManager
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.network.VirusTotalKeyManager
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.bridge.AntiSplitBridge
import app.pwhs.universalinstaller.domain.pro.MilestoneRewardTier
import app.pwhs.universalinstaller.domain.pro.ProTrialManager
import app.pwhs.universalinstaller.domain.stats.MilestoneId
import app.pwhs.universalinstaller.domain.stats.UserStatsTracker
import app.pwhs.universalinstaller.presentation.composable.AntiSplitPromptDialog
import app.pwhs.universalinstaller.presentation.install.components.DefaultInstallerPromptCard
import app.pwhs.universalinstaller.presentation.install.controller.RootState
import app.pwhs.universalinstaller.presentation.setting.SettingViewModel
import app.pwhs.universalinstaller.presentation.setting.ShizukuState
import app.pwhs.universalinstaller.presentation.stats.StatsActivity
import app.pwhs.universalinstaller.presentation.stats.components.MilestoneCelebrationSheet
import app.pwhs.universalinstaller.presentation.stats.components.MilestoneUnlockBanner
import app.pwhs.universalinstaller.util.extension.disableSceneTransition
import kotlinx.coroutines.delay
import org.koin.android.ext.android.inject
import ru.solrudev.ackpine.splits.SplitPackage.Companion.toSplitPackage

class InstallActivity : BaseActivity() {

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* granted or not — uninstall flow works either way, notifications just won't show */ }

    private var showAntiSplitPrompt by mutableStateOf(false)

    val antiSplitLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val mergeResult = AntiSplitBridge.parseResult(result.resultCode, result.data)
            val outputUri = mergeResult?.outputUri
            if (outputUri != null) {
                val fileName = mergeResult.outputPath?.substringAfterLast('/')
                    ?: "${mergeResult.packageName ?: "app"}_merged.apk"
                val splitPackage = SingletonApkSequence(outputUri, this).toSplitPackage()
                viewModel.parseApkInfo(this, outputUri, splitPackage, fileName)
                Toast.makeText(this, getString(R.string.antisplit_merge_success), Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun requestMergeExternalFile(fileUri: Uri, autoStart: Boolean = false) {
        val intent = AntiSplitBridge.createMergeFileIntent(fileUri, autoStart = autoStart)
        if (!AntiSplitBridge.canResolveIntent(this, intent)) {
            showAntiSplitPrompt = true
            return
        }
        runCatching {
            antiSplitLauncher.launch(intent)
        }.onFailure {
            showAntiSplitPrompt = true
        }
    }

    fun requestMergeInstalledPackage(packageName: String, autoStart: Boolean = false) {
        val intent = AntiSplitBridge.createMergeInstalledAppIntent(packageName, autoStart = autoStart)
        if (!AntiSplitBridge.canResolveIntent(this, intent)) {
            showAntiSplitPrompt = true
            return
        }
        runCatching {
            antiSplitLauncher.launch(intent)
        }.onFailure {
            showAntiSplitPrompt = true
        }
    }

    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private val viewModel: InstallViewModel by viewModel()
    private val settingViewModel: SettingViewModel by viewModel()
    private val billingManager: BillingManager by inject()

    // Prompt Priority Arbiter state: max 1 prompt per install session (#1 Milestone > #2 Review > #3 Default Installer)
    private var promptClaimedInSession by mutableStateOf(false)
    private var celebrationTier by mutableStateOf<MilestoneRewardTier?>(null)
    private var celebrationUnlockedCount by mutableIntStateOf(0)
    private var isClaimingMilestoneReward by mutableStateOf(false)
    private var showDefaultInstallerPrompt by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        maybeRequestNotificationPermission()
        observeReviewOpportunities()
        setContentWithTheme {
            val isStoreUser = remember {
                app.pwhs.core.util.InstallationSourceHelper.isInstalledFromStore(
                    this@InstallActivity,
                    isStoreFlavor = app.pwhs.universalinstaller.BuildConfig.FLAVOR == "play",
                )
            }
            var unlockedMilestone by remember { mutableStateOf<MilestoneId?>(null) }
            var showProLinkEmailReminder by remember { mutableStateOf(false) }

            LaunchedEffect(Unit) {
                if (app.pwhs.universalinstaller.BuildConfig.FLAVOR != "play") return@LaunchedEffect
                delay(1_200L)
                if (celebrationTier == null && !showAntiSplitPrompt &&
                    app.pwhs.universalinstaller.presentation.pro.components.ProLinkEmailReminderHelper.shouldShow(this@InstallActivity)
                ) {
                    showProLinkEmailReminder = true
                }
            }

            LaunchedEffect(isStoreUser) {
                if (!isStoreUser) return@LaunchedEffect
                UserStatsTracker.milestoneEvents.collect { milestone ->
                    val tierMatch = findEligibleCelebrationTier()
                    if (tierMatch != null && !promptClaimedInSession) {
                        promptClaimedInSession = true
                        showDefaultInstallerPrompt = false
                        celebrationTier = tierMatch.first
                        celebrationUnlockedCount = tierMatch.second
                        return@collect
                    }
                    if (celebrationTier == null) {
                        unlockedMilestone = milestone
                        delay(6_000L)
                        if (unlockedMilestone == milestone) {
                            unlockedMilestone = null
                        }
                    }
                }
            }

            AdaptiveNavScaffold(currentTab = BottomBarItem.Install) {
                Box(modifier = Modifier.fillMaxSize()) {
                    InstallScreen(
                        viewModel = viewModel,
                        onMergeSplits = { uri -> requestMergeExternalFile(uri) },
                    )
                    MilestoneUnlockBanner(
                        milestone = unlockedMilestone,
                        onViewClick = {
                            val id = unlockedMilestone?.name
                            unlockedMilestone = null
                            app.pwhs.core.telemetry.AnalyticsHelper.logMilestoneBannerAction(
                                app.pwhs.core.telemetry.TelemetryEvents.ACTION_VIEW,
                                id,
                            )
                            openMilestonesTab()
                        },
                        onDismiss = {
                            val id = unlockedMilestone?.name
                            unlockedMilestone = null
                            app.pwhs.core.telemetry.AnalyticsHelper.logMilestoneBannerAction(
                                app.pwhs.core.telemetry.TelemetryEvents.ACTION_DISMISS,
                                id,
                            )
                        },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                    DefaultInstallerPromptCard(
                        visible = showDefaultInstallerPrompt && celebrationTier == null && unlockedMilestone == null,
                        onSetDefaultClick = {
                            showDefaultInstallerPrompt = false
                            lifecycleScope.launch {
                                runCatching {
                                    dataStore.edit { it[SharedPrefsKeys.DEFAULT_INSTALLER_PROMPT_DISMISSED] = true }
                                }
                            }
                            settingViewModel.toggleDefaultInstaller(true)
                        },
                        onDismissClick = {
                            showDefaultInstallerPrompt = false
                            app.pwhs.core.telemetry.AnalyticsHelper.logDefaultInstallerAction(
                                app.pwhs.core.telemetry.TelemetryEvents.DEFAULT_INSTALLER_CANCELLED,
                            )
                            lifecycleScope.launch {
                                runCatching {
                                    dataStore.edit { it[SharedPrefsKeys.DEFAULT_INSTALLER_PROMPT_DISMISSED] = true }
                                }
                            }
                        },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
            celebrationTier?.let { tier ->
                val baseHours = VirusTotalKeyManager.getMilestoneProTrialHours().coerceIn(1, 72)
                MilestoneCelebrationSheet(
                    tier = tier,
                    unlockedCount = celebrationUnlockedCount,
                    rewardHours = tier.durationHours(baseHours),
                    isClaiming = isClaimingMilestoneReward,
                    onClaimClick = {
                        if (isClaimingMilestoneReward) return@MilestoneCelebrationSheet
                        isClaimingMilestoneReward = true
                        app.pwhs.core.telemetry.AnalyticsHelper.logMilestoneBannerAction("claim", tier.tierId)
                        lifecycleScope.launch {
                            val claimed = ProTrialManager.claimRewardTier(
                                context = this@InstallActivity,
                                tier = tier,
                                unlockedCount = celebrationUnlockedCount,
                            )
                            isClaimingMilestoneReward = false
                            celebrationTier = null
                            if (claimed) {
                                Toast.makeText(
                                    this@InstallActivity,
                                    getString(R.string.milestone_celebration_claimed_toast, tier.durationHours(baseHours)),
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    },
                    onViewMilestonesClick = {
                        dismissCelebrationTier(tier.tierId, action = app.pwhs.core.telemetry.TelemetryEvents.ACTION_VIEW)
                        openMilestonesTab()
                    },
                    onDismiss = {
                        dismissCelebrationTier(tier.tierId, action = app.pwhs.core.telemetry.TelemetryEvents.ACTION_DISMISS)
                    },
                )
            }
            if (showAntiSplitPrompt) {
                AntiSplitPromptDialog(
                    onDismiss = { showAntiSplitPrompt = false },
                    onDownload = { AntiSplitBridge.openDownloadPage(this@InstallActivity) },
                )
            }
            if (showProLinkEmailReminder) {
                app.pwhs.universalinstaller.presentation.pro.components.ProLinkEmailReminderDialog(
                    onLinkEmail = {
                        showProLinkEmailReminder = false
                        lifecycleScope.launch {
                            app.pwhs.universalinstaller.presentation.pro.components.ProLinkEmailReminderHelper.recordDismissed(this@InstallActivity)
                        }
                        startActivity(
                            Intent(
                                this@InstallActivity,
                                app.pwhs.universalinstaller.presentation.setting.backup.CloudSyncActivity::class.java,
                            ),
                        )
                    },
                    onDismiss = {
                        showProLinkEmailReminder = false
                        lifecycleScope.launch {
                            app.pwhs.universalinstaller.presentation.pro.components.ProLinkEmailReminderHelper.recordDismissed(this@InstallActivity)
                        }
                    },
                )
            }
        }
    }

    private fun openMilestonesTab() {
        val intent = Intent(this, StatsActivity::class.java).apply {
            putExtra(StatsActivity.EXTRA_OPEN_MILESTONES, true)
            flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_NO_ANIMATION
        }
        startActivity(intent)
        disableSceneTransition()
    }

    private fun dismissCelebrationTier(tierId: String, action: String) {
        celebrationTier = null
        app.pwhs.core.telemetry.AnalyticsHelper.logMilestoneBannerAction(action, tierId)
        lifecycleScope.launch {
            runCatching {
                dataStore.edit { prefs ->
                    val current = prefs[SharedPrefsKeys.MILESTONE_CELEBRATION_DISMISSED_TIERS].orEmpty()
                    prefs[SharedPrefsKeys.MILESTONE_CELEBRATION_DISMISSED_TIERS] = current + tierId
                }
            }
        }
    }

    private suspend fun findEligibleCelebrationTier(): Pair<MilestoneRewardTier, Int>? {
        if (!billingManager.isAvailable) return null
        if (!VirusTotalKeyManager.isMilestoneProTrialEnabled()) return null
        val prefs = runCatching { dataStore.data.first() }.getOrNull() ?: return null
        if (prefs[SharedPrefsKeys.IS_PRO_USER] == true) return null
        val unlockedCount = prefs[UserStatsTracker.KEY_ANNOUNCED_MILESTONES]?.size ?: 0
        val claimed = prefs[SharedPrefsKeys.PRO_TRIAL_CLAIMED_MILESTONES].orEmpty()
        val dismissed = prefs[SharedPrefsKeys.MILESTONE_CELEBRATION_DISMISSED_TIERS].orEmpty()
        val tier = ProTrialManager.REWARD_TIERS
            .filter { it.tierId == "TIER_2" || it.tierId == "TIER_5" }
            .lastOrNull { unlockedCount >= it.requiredUnlocked && it.tierId !in claimed && it.tierId !in dismissed }
            ?: return null
        return tier to unlockedCount
    }

    private suspend fun maybeShowDefaultInstallerPrompt() {
        if (promptClaimedInSession || celebrationTier != null) return
        val prefs = runCatching { dataStore.data.first() }.getOrNull() ?: return
        if (prefs[SharedPrefsKeys.DEFAULT_INSTALLER_PROMPT_DISMISSED] == true) return
        val successInstalls = maxOf(
            prefs[UserStatsTracker.KEY_SUCCESS_INSTALLS] ?: 0,
            ReviewGate.getSuccessfulInstallCount(this),
        )
        if (successInstalls < 1) return
        settingViewModel.updateShizukuState()
        settingViewModel.refreshRootState()
        settingViewModel.updateDefaultInstallerStatus()
        delay(400L)
        val settings = settingViewModel.uiState.value
        val privilegedReady = settings.shizukuState == ShizukuState.READY || settings.rootState == RootState.READY
        if (!privilegedReady || settings.isDefaultInstaller) return
        if (promptClaimedInSession || celebrationTier != null) return
        promptClaimedInSession = true
        showDefaultInstallerPrompt = true
        app.pwhs.core.telemetry.AnalyticsHelper.logDefaultInstallerAction(
            app.pwhs.core.telemetry.TelemetryEvents.DEFAULT_INSTALLER_PROMPT_SHOWN,
        )
    }

    private fun observeReviewOpportunities() {
        lifecycleScope.launch {
            if (AppReview.isAvailable && ReviewGate.isEligible(this@InstallActivity)) {
                AppReview.prepare()
            }
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                // Priority Arbiter on RESUMED: #1 Milestone Celebration > #2 Pending Review > #3 Default Installer
                launch {
                    val tierMatch = findEligibleCelebrationTier()
                    if (tierMatch != null && !promptClaimedInSession) {
                        promptClaimedInSession = true
                        celebrationTier = tierMatch.first
                        celebrationUnlockedCount = tierMatch.second
                        return@launch
                    }
                    if (!promptClaimedInSession && AppReview.isAvailable && ReviewGate.hasPendingPrompt(this@InstallActivity)) {
                        AppReview.prepare()
                        delay(PENDING_RESUME_DELAY_MS)
                        if (!promptClaimedInSession && celebrationTier == null && ReviewGate.consumePendingPrompt(this@InstallActivity)) {
                            promptClaimedInSession = true
                            launchNativeReview(triggerReason = "pending_queue_resume")
                            return@launch
                        }
                    }
                    delay(1_000L)
                    maybeShowDefaultInstallerPrompt()
                }
                // Live install completion observer while InstallActivity is in the foreground.
                if (AppReview.isAvailable) {
                    ReviewGate.opportunities.collect {
                        val settled = withTimeoutOrNull(QUIET_TIMEOUT_MS) {
                            viewModel.uiState.first {
                                it.sessions.isEmpty() && it.pendingApkInfo == null
                            }
                        }
                        if (settled == null) return@collect
                        val tierMatch = findEligibleCelebrationTier()
                        if (tierMatch != null && !promptClaimedInSession) {
                            promptClaimedInSession = true
                            celebrationTier = tierMatch.first
                            celebrationUnlockedCount = tierMatch.second
                            return@collect
                        }
                        if (!promptClaimedInSession && celebrationTier == null && ReviewGate.consumePendingPrompt(this@InstallActivity)) {
                            promptClaimedInSession = true
                            launchNativeReview(
                                triggerReason = app.pwhs.core.telemetry.TelemetryEvents.TRIGGER_INSTALL_SUCCESS_MILESTONE,
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun launchNativeReview(triggerReason: String) {
        AppReview.launch(this@InstallActivity)
        val installs = ReviewGate.getSuccessfulInstallCount(this@InstallActivity)
        ReviewGate.recordPrompted(this@InstallActivity)
        Telemetry.feature(TelemetryEvents.FEATURE_REVIEW_PROMPT)
        app.pwhs.core.telemetry.AnalyticsHelper.logReviewPromptTriggered(
            triggerReason = triggerReason,
            totalSuccessfulInstalls = installs,
        )
    }

    private companion object {
        /** Long enough for a batch to finish, short enough that the ask stays connected to it. */
        const val QUIET_TIMEOUT_MS = 30_000L
        /** Brief pause on resume before surfacing a queued review so UI has settled. */
        const val PENDING_RESUME_DELAY_MS = 1_500L
    }
}
