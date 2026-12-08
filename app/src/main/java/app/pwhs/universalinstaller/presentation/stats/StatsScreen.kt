@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)
package app.pwhs.universalinstaller.presentation.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Alignment
import app.pwhs.core.presentation.adaptive.LocalAdaptiveLayoutInfo
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pwhs.core.telemetry.AnalyticsHelper
import app.pwhs.core.util.InstallationSourceHelper
import app.pwhs.universalinstaller.BuildConfig
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.presentation.stats.components.ActivityTimelineCard
import app.pwhs.universalinstaller.presentation.stats.components.InstallUninstallOverviewCard
import app.pwhs.universalinstaller.presentation.stats.components.MilestoneCategoryFilterRow
import app.pwhs.universalinstaller.presentation.stats.components.MilestoneItemCard
import app.pwhs.universalinstaller.presentation.stats.components.MilestoneRewardTrackCard
import app.pwhs.universalinstaller.presentation.stats.components.ModesAndSecurityCard
import app.pwhs.universalinstaller.presentation.stats.components.StorageFormatsCard
import app.pwhs.universalinstaller.presentation.stats.components.TopInstalledAppsCard
import app.pwhs.universalinstaller.presentation.stats.components.UserRankBannerCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun StatsScreen(
    viewModel: StatsViewModel,
    initialTab: Int = 0,
) {
    val summary by viewModel.summary.collectAsState()
    val selectedDays by viewModel.selectedPeriodDays.collectAsState()
    val selectedCategory by viewModel.selectedCategory.collectAsState()
    val claimedRewardTiers by viewModel.claimedRewardTiers.collectAsState()
    val isPurchasedPro by viewModel.isPurchasedPro.collectAsState()
    val milestoneRewardEnabled by viewModel.milestoneRewardEnabled.collectAsState()
    val claimingTierId by viewModel.claimingTierId.collectAsState()
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val isStoreUser = remember(context) {
        InstallationSourceHelper.isInstalledFromStore(context, isStoreFlavor = BuildConfig.FLAVOR == "play")
    }
    var activeTab by rememberSaveable { mutableIntStateOf(if (isStoreUser) initialTab else 0) }
    var showSoftReviewCard by remember { androidx.compose.runtime.mutableStateOf(false) }

    LaunchedEffect(isStoreUser, summary.unlockedCount) {
        if (isStoreUser && summary.unlockedCount >= 1) {
            val eligible = app.pwhs.universalinstaller.review.ReviewGate.isSoftCardEligible(
                context = context,
                requireInstallThreshold = false,
            )
            if (eligible) {
                app.pwhs.universalinstaller.review.AppReview.prepare()
            }
            showSoftReviewCard = eligible
        } else {
            showSoftReviewCard = false
        }
    }

    LaunchedEffect(isStoreUser) {
        if (isStoreUser && initialTab == 1) {
            AnalyticsHelper.logStatsTabChanged("milestones")
        }
    }

    val adaptiveInfo = LocalAdaptiveLayoutInfo.current
    val isTwoColumn = adaptiveInfo.useTwoPane

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.stats_screen_title),
                        fontWeight = FontWeight.Bold,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
            contentAlignment = Alignment.TopCenter,
        ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = if (isTwoColumn) 1080.dp else 680.dp),
            contentPadding = PaddingValues(
                top = 4.dp,
                bottom = 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (isStoreUser) {
                item(key = "rank_banner") {
                    UserRankBannerCard(
                        summary = summary,
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .animateItem(),
                    )
                }

                item(key = "tab_selector") {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .animateItem(),
                    ) {
                        SegmentedButton(
                            selected = activeTab == 0,
                            onClick = {
                                if (activeTab != 0) {
                                    activeTab = 0
                                    AnalyticsHelper.logStatsTabChanged("overview")
                                }
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.QueryStats,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.stats_tab_overview),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        SegmentedButton(
                            selected = activeTab == 1,
                            onClick = {
                                if (activeTab != 1) {
                                    activeTab = 1
                                    AnalyticsHelper.logStatsTabChanged("milestones")
                                }
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.EmojiEvents,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                        ) {
                            Text(
                                text = "${stringResource(R.string.stats_tab_milestones)} (${summary.unlockedCount}/${summary.totalMilestones})",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            if (!isStoreUser || activeTab == 0) {
                if (isTwoColumn) {
                    item(key = "overview_row_1") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max)
                                .padding(horizontal = 16.dp)
                                .animateItem(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            InstallUninstallOverviewCard(
                                summary = summary,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                            StorageFormatsCard(
                                summary = summary,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        }
                    }
                    item(key = "overview_row_2") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max)
                                .padding(horizontal = 16.dp)
                                .animateItem(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            ModesAndSecurityCard(
                                summary = summary,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                            ActivityTimelineCard(
                                summary = summary,
                                selectedDays = selectedDays,
                                onSelectDays = viewModel::selectPeriodDays,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        }
                    }
                } else {
                    item(key = "install_uninstall_card") {
                        InstallUninstallOverviewCard(
                            summary = summary,
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .animateItem(),
                        )
                    }
                    item(key = "storage_formats_card") {
                        StorageFormatsCard(
                            summary = summary,
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .animateItem(),
                        )
                    }
                    item(key = "modes_security_card") {
                        ModesAndSecurityCard(
                            summary = summary,
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .animateItem(),
                        )
                    }
                    item(key = "activity_timeline_card") {
                        ActivityTimelineCard(
                            summary = summary,
                            selectedDays = selectedDays,
                            onSelectDays = viewModel::selectPeriodDays,
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .animateItem(),
                        )
                    }
                }
                if (summary.topUpdatedApps.isNotEmpty()) {
                    item(key = "top_apps_card") {
                        TopInstalledAppsCard(
                            topApps = summary.topUpdatedApps,
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .animateItem(),
                        )
                    }
                }
            } else {
                if (isStoreUser && milestoneRewardEnabled && !isPurchasedPro) {
                    item(key = "milestone_reward_track") {
                        MilestoneRewardTrackCard(
                            unlockedCount = summary.unlockedCount,
                            claimedTiers = claimedRewardTiers,
                            baseRewardHours = viewModel.baseRewardHours,
                            claimingTierId = claimingTierId,
                            onClaimTier = viewModel::claimRewardTier,
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .animateItem(),
                        )
                    }
                }

                if (isStoreUser && showSoftReviewCard && summary.unlockedCount >= 1) {
                    item(key = "milestone_soft_review_card") {
                        app.pwhs.universalinstaller.review.SoftReviewCard(
                            compact = false,
                            onRateClick = {
                                showSoftReviewCard = false
                                val activity = context as? android.app.Activity
                                if (activity != null) {
                                    scope.launch {
                                        app.pwhs.universalinstaller.review.ReviewLauncher.handleSoftRateClick(
                                            activity = activity,
                                            source = "soft_card_milestone",
                                        )
                                    }
                                } else {
                                    app.pwhs.universalinstaller.review.ReviewLauncher.openPlayStoreForReview(context)
                                }
                            },
                            onReportIssueClick = {
                                showSoftReviewCard = false
                                scope.launch {
                                    app.pwhs.universalinstaller.review.ReviewGate.recordSoftPromptDismissed(context)
                                }
                                app.pwhs.universalinstaller.review.ReviewLauncher.openFeedbackChannel(context)
                            },
                            onDismissClick = {
                                showSoftReviewCard = false
                                scope.launch {
                                    app.pwhs.universalinstaller.review.ReviewGate.recordSoftPromptDismissed(context)
                                }
                            },
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .animateItem(),
                        )
                    }
                }

                val showPremiumMilestones = isStoreUser || isPurchasedPro
                item(key = "milestone_category_filter") {
                    MilestoneCategoryFilterRow(
                        selectedCategory = selectedCategory,
                        onSelectCategory = viewModel::selectCategory,
                        showPremiumCategory = showPremiumMilestones,
                        modifier = Modifier.animateItem(),
                    )
                }

                val filteredMilestones = summary.milestones
                    .filter { showPremiumMilestones || it.id.category != app.pwhs.universalinstaller.domain.stats.MilestoneCategory.PREMIUM }
                    .filter { selectedCategory == null || it.id.category == selectedCategory }
                    .sortedWith(
                        compareByDescending<app.pwhs.universalinstaller.domain.stats.MilestoneProgress> { it.isNewlyUnlocked }
                            .thenByDescending { it.isUnlocked }
                            .thenByDescending { it.progressFraction },
                    )

                if (isTwoColumn) {
                    val rows = filteredMilestones.chunked(2)
                    items(
                        items = rows,
                        key = { row -> "milestone_row_${row.first().id.name}" },
                    ) { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .animateItem(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            MilestoneItemCard(
                                item = row[0],
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (row[0].isNewlyUnlocked) {
                                        viewModel.markMilestoneSeen(row[0].id)
                                    }
                                    AnalyticsHelper.logMilestoneClicked(row[0].id.name, row[0].isUnlocked)
                                },
                            )
                            if (row.size > 1) {
                                MilestoneItemCard(
                                    item = row[1],
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        if (row[1].isNewlyUnlocked) {
                                            viewModel.markMilestoneSeen(row[1].id)
                                        }
                                        AnalyticsHelper.logMilestoneClicked(row[1].id.name, row[1].isUnlocked)
                                    },
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    items(
                        items = filteredMilestones,
                        key = { "milestone_${it.id.name}" },
                    ) { milestone ->
                        MilestoneItemCard(
                            item = milestone,
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .animateItem(),
                            onClick = {
                                if (milestone.isNewlyUnlocked) {
                                    viewModel.markMilestoneSeen(milestone.id)
                                }
                                AnalyticsHelper.logMilestoneClicked(milestone.id.name, milestone.isUnlocked)
                            },
                        )
                    }
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
        }
    }
}
