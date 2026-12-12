package app.pwhs.universalinstaller.domain.stats

import androidx.annotation.StringRes
import app.pwhs.universalinstaller.R

enum class UserRank(
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int,
    val minUnlockedMilestones: Int,
) {
    NEWBIE(
        titleRes = R.string.stats_rank_newbie,
        subtitleRes = R.string.stats_rank_newbie_sub,
        minUnlockedMilestones = 0,
    ),
    TINKERER(
        titleRes = R.string.stats_rank_tinkerer,
        subtitleRes = R.string.stats_rank_tinkerer_sub,
        minUnlockedMilestones = 2,
    ),
    EXPLORER(
        titleRes = R.string.stats_rank_explorer,
        subtitleRes = R.string.stats_rank_explorer_sub,
        minUnlockedMilestones = 5,
    ),
    PRIVILEGED_PRO(
        titleRes = R.string.stats_rank_privileged_pro,
        subtitleRes = R.string.stats_rank_privileged_pro_sub,
        minUnlockedMilestones = 8,
    ),
    SIDELOAD_MASTER(
        titleRes = R.string.stats_rank_sideload_master,
        subtitleRes = R.string.stats_rank_sideload_master_sub,
        minUnlockedMilestones = 11,
    );

    companion object {
        fun forUnlockedCount(count: Int): Pair<UserRank, UserRank?> {
            val current = entries.lastOrNull { count >= it.minUnlockedMilestones } ?: NEWBIE
            val nextIndex = current.ordinal + 1
            val next = entries.getOrNull(nextIndex)
            return current to next
        }
    }
}

enum class MilestoneRarity(@StringRes val labelRes: Int) {
    COMMON(R.string.stats_rarity_common),
    RARE(R.string.stats_rarity_rare),
    EPIC(R.string.stats_rarity_epic),
    LEGENDARY(R.string.stats_rarity_legendary),
}

enum class SideloadPersona(
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int,
    @StringRes val abilityTitleRes: Int,
    @StringRes val abilityDescRes: Int,
    @StringRes val weaknessRes: Int,
    val rarity: MilestoneRarity,
) {
    PRIVILEGED_ALCHEMIST(
        titleRes = R.string.stats_persona_alchemist_title,
        subtitleRes = R.string.stats_persona_alchemist_sub,
        abilityTitleRes = R.string.stats_persona_alchemist_ability_title,
        abilityDescRes = R.string.stats_persona_alchemist_ability_desc,
        weaknessRes = R.string.stats_persona_weakness_signature,
        rarity = MilestoneRarity.LEGENDARY,
    ),
    BUNDLE_SURGEON(
        titleRes = R.string.stats_persona_surgeon_title,
        subtitleRes = R.string.stats_persona_surgeon_sub,
        abilityTitleRes = R.string.stats_persona_surgeon_ability_title,
        abilityDescRes = R.string.stats_persona_surgeon_ability_desc,
        weaknessRes = R.string.stats_persona_weakness_abi,
        rarity = MilestoneRarity.EPIC,
    ),
    ZERO_TRUST_GUARDIAN(
        titleRes = R.string.stats_persona_guardian_title,
        subtitleRes = R.string.stats_persona_guardian_sub,
        abilityTitleRes = R.string.stats_persona_guardian_ability_title,
        abilityDescRes = R.string.stats_persona_guardian_ability_desc,
        weaknessRes = R.string.stats_persona_weakness_trackers,
        rarity = MilestoneRarity.EPIC,
    ),
    TIME_TRAVELER(
        titleRes = R.string.stats_persona_traveler_title,
        subtitleRes = R.string.stats_persona_traveler_sub,
        abilityTitleRes = R.string.stats_persona_traveler_ability_title,
        abilityDescRes = R.string.stats_persona_traveler_ability_desc,
        weaknessRes = R.string.stats_persona_weakness_signature,
        rarity = MilestoneRarity.EPIC,
    ),
    MINIMALIST_TINKERER(
        titleRes = R.string.stats_persona_minimalist_title,
        subtitleRes = R.string.stats_persona_minimalist_sub,
        abilityTitleRes = R.string.stats_persona_minimalist_ability_title,
        abilityDescRes = R.string.stats_persona_minimalist_ability_desc,
        weaknessRes = R.string.stats_persona_weakness_storage,
        rarity = MilestoneRarity.RARE,
    ),
    APP_EXPLORER(
        titleRes = R.string.stats_persona_explorer_title,
        subtitleRes = R.string.stats_persona_explorer_sub,
        abilityTitleRes = R.string.stats_persona_explorer_ability_title,
        abilityDescRes = R.string.stats_persona_explorer_ability_desc,
        weaknessRes = R.string.stats_persona_weakness_storage,
        rarity = MilestoneRarity.COMMON,
    ),
}

enum class MilestoneCategory(@StringRes val labelRes: Int) {
    INSTALL(R.string.stats_category_install),
    STORAGE(R.string.stats_category_storage),
    POWER_USER(R.string.stats_category_power),
    SECURITY(R.string.stats_category_security),
    PREMIUM(R.string.stats_category_premium),
}

enum class MilestoneId(
    val category: MilestoneCategory,
    val rarity: MilestoneRarity,
    @StringRes val titleRes: Int,
    @StringRes val descRes: Int,
    val targetValue: Long,
    val isBytes: Boolean = false,
) {
    FIRST_INSTALL(
        category = MilestoneCategory.INSTALL,
        rarity = MilestoneRarity.COMMON,
        titleRes = R.string.milestone_first_install_title,
        descRes = R.string.milestone_first_install_desc,
        targetValue = 1L,
    ),
    TEN_INSTALLS(
        category = MilestoneCategory.INSTALL,
        rarity = MilestoneRarity.COMMON,
        titleRes = R.string.milestone_ten_installs_title,
        descRes = R.string.milestone_ten_installs_desc,
        targetValue = 10L,
    ),
    FIFTY_INSTALLS(
        category = MilestoneCategory.INSTALL,
        rarity = MilestoneRarity.RARE,
        titleRes = R.string.milestone_fifty_installs_title,
        descRes = R.string.milestone_fifty_installs_desc,
        targetValue = 50L,
    ),
    HUNDRED_INSTALLS(
        category = MilestoneCategory.INSTALL,
        rarity = MilestoneRarity.LEGENDARY,
        titleRes = R.string.milestone_hundred_installs_title,
        descRes = R.string.milestone_hundred_installs_desc,
        targetValue = 100L,
    ),
    SPLIT_BUNDLE(
        category = MilestoneCategory.STORAGE,
        rarity = MilestoneRarity.RARE,
        titleRes = R.string.milestone_split_bundle_title,
        descRes = R.string.milestone_split_bundle_desc,
        targetValue = 1L,
    ),
    OBB_MASTER(
        category = MilestoneCategory.STORAGE,
        rarity = MilestoneRarity.EPIC,
        titleRes = R.string.milestone_obb_master_title,
        descRes = R.string.milestone_obb_master_desc,
        targetValue = 1L,
    ),
    GIGABYTE_CLUB(
        category = MilestoneCategory.STORAGE,
        rarity = MilestoneRarity.RARE,
        titleRes = R.string.milestone_gigabyte_club_title,
        descRes = R.string.milestone_gigabyte_club_desc,
        targetValue = 1024L * 1024L * 1024L,
        isBytes = true,
    ),
    TEN_GIGABYTES(
        category = MilestoneCategory.STORAGE,
        rarity = MilestoneRarity.LEGENDARY,
        titleRes = R.string.milestone_ten_gigabytes_title,
        descRes = R.string.milestone_ten_gigabytes_desc,
        targetValue = 10L * 1024L * 1024L * 1024L,
        isBytes = true,
    ),
    PRIVILEGED_USER(
        category = MilestoneCategory.POWER_USER,
        rarity = MilestoneRarity.EPIC,
        titleRes = R.string.milestone_privileged_user_title,
        descRes = R.string.milestone_privileged_user_desc,
        targetValue = 1L,
    ),
    TIME_TRAVELER(
        category = MilestoneCategory.POWER_USER,
        rarity = MilestoneRarity.EPIC,
        titleRes = R.string.milestone_time_traveler_title,
        descRes = R.string.milestone_time_traveler_desc,
        targetValue = 1L,
    ),
    DEBLOAT_WARRIOR(
        category = MilestoneCategory.POWER_USER,
        rarity = MilestoneRarity.RARE,
        titleRes = R.string.milestone_debloat_warrior_title,
        descRes = R.string.milestone_debloat_warrior_desc,
        targetValue = 10L,
    ),
    SECURITY_GUARDIAN(
        category = MilestoneCategory.SECURITY,
        rarity = MilestoneRarity.RARE,
        titleRes = R.string.milestone_security_guardian_title,
        descRes = R.string.milestone_security_guardian_desc,
        targetValue = 5L,
    ),
    PRO_SUPPORTER(
        category = MilestoneCategory.PREMIUM,
        rarity = MilestoneRarity.EPIC,
        titleRes = R.string.milestone_pro_supporter_title,
        descRes = R.string.milestone_pro_supporter_desc,
        targetValue = 1L,
    ),
    PRO_VIRUSTOTAL_GUARDIAN(
        category = MilestoneCategory.PREMIUM,
        rarity = MilestoneRarity.EPIC,
        titleRes = R.string.milestone_pro_vt_guardian_title,
        descRes = R.string.milestone_pro_vt_guardian_desc,
        targetValue = 20L,
    ),
    PRO_UNLIMITED_CHAMPION(
        category = MilestoneCategory.PREMIUM,
        rarity = MilestoneRarity.LEGENDARY,
        titleRes = R.string.milestone_pro_unlimited_champion_title,
        descRes = R.string.milestone_pro_unlimited_champion_desc,
        targetValue = 50L,
    ),
}

data class MilestoneProgress(
    val id: MilestoneId,
    val currentValue: Long,
    val targetValue: Long,
    val isUnlocked: Boolean,
    val isNewlyUnlocked: Boolean,
    val unlockedAtMillis: Long? = null,
) {
    val progressFraction: Float
        get() = if (targetValue <= 0L) 1f else (currentValue.toFloat() / targetValue.toFloat()).coerceIn(0f, 1f)
}

data class DailyInstallStat(
    val dayLabel: String,
    val dateLabel: String,
    val epochDay: Long,
    val successCount: Int,
    val failCount: Int,
) {
    val totalCount: Int get() = successCount + failCount
}

data class HeatmapDayStat(
    val dateLabel: String,
    val successCount: Int,
    val failCount: Int,
) {
    val totalCount: Int get() = successCount + failCount
}

data class TopAppStat(
    val packageName: String,
    val appName: String,
    val iconPath: String?,
    val totalInstalls: Int,
    val updateCount: Int,
)

data class UserStatsSummary(
    // 1. Install & Uninstall Overview
    val totalSuccessInstalls: Int = 0,
    val totalFailedInstalls: Int = 0,
    val successRatePercent: Int = 100,
    val newInstallCount: Int = 0,
    val updateCount: Int = 0,
    val downgradeCount: Int = 0,
    val totalUninstalls: Int = 0,
    val totalDownloads: Int = 0,

    // 2. Storage & Formats
    val totalBytesInstalled: Long = 0L,
    val totalBytesCleaned: Long = 0L,
    val totalFilesCleaned: Int = 0,
    val singleApkCount: Int = 0,
    val splitBundleCount: Int = 0,
    val obbInstallCount: Int = 0,

    // 3. Modes & Security
    val defaultModeCount: Int = 0,
    val shizukuModeCount: Int = 0,
    val rootModeCount: Int = 0,
    val dhizukuModeCount: Int = 0,
    val virusTotalScans: Int = 0,
    val trackerScans: Int = 0,
    val trackersDetectedCount: Int = 0,

    // 4. Activity Over Time & Top Apps
    val last7DaysActivity: List<DailyInstallStat> = emptyList(),
    val last30DaysActivity: List<DailyInstallStat> = emptyList(),
    val heatmapDays: List<HeatmapDayStat> = emptyList(),
    val busiestDayCount: Int = 0,
    val cleanInstallStreak: Int = 0,
    val longestCleanStreak: Int = 0,
    val heaviestPackageName: String? = null,
    val heaviestPackageBytes: Long = 0L,
    val topUpdatedApps: List<TopAppStat> = emptyList(),

    // 5. Milestones, Rank & Persona
    val rank: UserRank = UserRank.NEWBIE,
    val nextRank: UserRank? = UserRank.TINKERER,
    val persona: SideloadPersona = SideloadPersona.APP_EXPLORER,
    val milestones: List<MilestoneProgress> = emptyList(),
    val unlockedCount: Int = 0,
    val totalMilestones: Int = MilestoneId.entries.size,
) {
    val hasAnyActivity: Boolean
        get() = totalSuccessInstalls > 0 || totalFailedInstalls > 0 || totalUninstalls > 0
}
