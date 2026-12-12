package app.pwhs.universalinstaller.domain.stats

import androidx.datastore.preferences.core.Preferences
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.universalinstaller.data.local.DownloadHistoryEntity
import app.pwhs.universalinstaller.data.local.InstallHistoryEntity
import app.pwhs.universalinstaller.data.local.UninstallLogEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

internal object StatsSummaryBuilder {

    fun build(
        prefs: Preferences,
        installHistory: List<InstallHistoryEntity>,
        uninstallLogs: List<UninstallLogEntity>,
        downloadHistory: List<DownloadHistoryEntity>,
    ): UserStatsSummary {
        val successEntries = installHistory.filter { it.success }
        val failEntries = installHistory.filter { !it.success }

        val reviewInstalls = prefs[UserStatsTracker.REVIEW_SUCCESSFUL_INSTALLS] ?: 0
        val totalSuccess = maxOf(prefs[UserStatsTracker.KEY_SUCCESS_INSTALLS] ?: 0, successEntries.size, reviewInstalls)
        val totalFailed = max(prefs[UserStatsTracker.KEY_FAILED_INSTALLS] ?: 0, failEntries.size)
        val totalAttempts = totalSuccess + totalFailed
        val successRate = if (totalAttempts > 0) {
            ((totalSuccess.toDouble() / totalAttempts.toDouble()) * 100.0).roundToInt()
        } else {
            100
        }

        val histNew = successEntries.count { it.operationType == null || it.operationType == "INSTALL" }
        val histUpdate = successEntries.count { it.operationType == "UPDATE" }
        val histDowngrade = successEntries.count { it.operationType == "DOWNGRADE" }

        val newInstalls = max(prefs[UserStatsTracker.KEY_NEW_INSTALLS] ?: 0, histNew)
        val updates = max(prefs[UserStatsTracker.KEY_UPDATES] ?: 0, histUpdate)
        val downgrades = max(prefs[UserStatsTracker.KEY_DOWNGRADES] ?: 0, histDowngrade)
        val totalUninstalls = max(prefs[UserStatsTracker.KEY_UNINSTALLS] ?: 0, uninstallLogs.count { it.success })

        val histBytes = successEntries.sumOf { max(0L, it.fileSizeBytes) }
        val totalBytesInstalled = max(prefs[UserStatsTracker.KEY_BYTES_INSTALLED] ?: 0L, histBytes)
        val totalBytesCleaned = prefs[UserStatsTracker.KEY_BYTES_CLEANED] ?: 0L
        val totalFilesCleaned = prefs[UserStatsTracker.KEY_FILES_CLEANED] ?: 0

        val histSplit = successEntries.count { UserStatsTracker.isSplitFileName(it.fileName) }
        val histSingle = successEntries.size - histSplit
        val splitBundleCount = max(prefs[UserStatsTracker.KEY_SPLIT_BUNDLE_COUNT] ?: 0, histSplit)
        val singleApkCount = max(prefs[UserStatsTracker.KEY_SINGLE_APK_COUNT] ?: 0, histSingle)
        val obbInstallCount = prefs[UserStatsTracker.KEY_OBB_INSTALL_COUNT] ?: 0

        val shizukuCount = max(
            prefs[UserStatsTracker.KEY_MODE_SHIZUKU] ?: 0,
            successEntries.count { it.installerMode == "Shizuku" },
        )
        val rootCount = max(
            prefs[UserStatsTracker.KEY_MODE_ROOT] ?: 0,
            successEntries.count { it.installerMode == "Root" },
        )
        val dhizukuCount = max(
            prefs[UserStatsTracker.KEY_MODE_DHIZUKU] ?: 0,
            successEntries.count { it.installerMode == "Dhizuku" },
        )
        val defaultCount = max(
            prefs[UserStatsTracker.KEY_MODE_DEFAULT] ?: 0,
            successEntries.count {
                it.installerMode == null || it.installerMode == "Default" || it.installerMode == "Manual"
            },
        )

        val vtScans = prefs[UserStatsTracker.KEY_VT_SCANS] ?: 0
        val trackerScans = prefs[UserStatsTracker.KEY_TRACKER_SCANS] ?: 0
        val trackersDetected = prefs[UserStatsTracker.KEY_TRACKERS_DETECTED] ?: 0

        val unseenSet = prefs[UserStatsTracker.KEY_UNSEEN_MILESTONES].orEmpty()
        val unlockDateMap = parseUnlockDates(prefs[UserStatsTracker.KEY_MILESTONE_UNLOCK_DATES].orEmpty())
        val privilegedTotal = (shizukuCount + rootCount + dhizukuCount).toLong()
        val securityScansTotal = (vtScans + trackerScans).toLong()
        val isProUser = prefs[SharedPrefsKeys.IS_PRO_USER] ?: false
        val proStatusVal = if (isProUser) 1L else 0L
        val proVtScans = if (isProUser) vtScans.toLong() else 0L

        val milestones = MilestoneId.entries.map { id ->
            val currentVal = when (id) {
                MilestoneId.FIRST_INSTALL,
                MilestoneId.TEN_INSTALLS,
                MilestoneId.FIFTY_INSTALLS,
                MilestoneId.HUNDRED_INSTALLS -> totalSuccess.toLong()
                MilestoneId.SPLIT_BUNDLE -> splitBundleCount.toLong()
                MilestoneId.OBB_MASTER -> obbInstallCount.toLong()
                MilestoneId.GIGABYTE_CLUB,
                MilestoneId.TEN_GIGABYTES -> totalBytesInstalled
                MilestoneId.PRIVILEGED_USER -> privilegedTotal
                MilestoneId.TIME_TRAVELER -> downgrades.toLong()
                MilestoneId.DEBLOAT_WARRIOR -> totalUninstalls.toLong()
                MilestoneId.SECURITY_GUARDIAN -> securityScansTotal
                MilestoneId.PRO_SUPPORTER -> proStatusVal
                MilestoneId.PRO_VIRUSTOTAL_GUARDIAN,
                MilestoneId.PRO_UNLIMITED_CHAMPION -> proVtScans
            }
            val isUnlocked = currentVal >= id.targetValue
            MilestoneProgress(
                id = id,
                currentValue = currentVal,
                targetValue = id.targetValue,
                isUnlocked = isUnlocked,
                isNewlyUnlocked = id.name in unseenSet,
                unlockedAtMillis = if (isUnlocked) unlockDateMap[id.name] else null,
            )
        }

        val unlockedCount = milestones.count { it.isUnlocked }
        val (rank, nextRank) = UserRank.forUnlockedCount(unlockedCount)

        val last7Days = buildDailyStats(installHistory, days = 7)
        val last30Days = buildDailyStats(installHistory, days = 30)
        val heatmapDays = buildHeatmapDays(installHistory, days = 36)
        val busiestDay = last30Days.maxOfOrNull { it.totalCount } ?: 0
        val (currentStreak, longestStreak) = computeCleanStreaks(installHistory)
        val heaviest = successEntries.maxByOrNull { it.fileSizeBytes }?.takeIf { it.fileSizeBytes > 0L }

        val topApps = successEntries
            .filter { it.packageName.isNotBlank() }
            .groupBy { it.packageName }
            .map { (pkg, entries) ->
                val latest = entries.maxByOrNull { it.installedAt } ?: entries.first()
                TopAppStat(
                    packageName = pkg,
                    appName = latest.appName.ifBlank { pkg },
                    iconPath = entries.firstNotNullOfOrNull { it.iconPath },
                    totalInstalls = entries.size,
                    updateCount = entries.count { it.operationType == "UPDATE" },
                )
            }
            .sortedWith(compareByDescending<TopAppStat> { it.totalInstalls }.thenByDescending { it.updateCount })
            .take(5)

        val persona = resolvePersona(
            totalSuccess = totalSuccess,
            privilegedTotal = privilegedTotal.toInt(),
            splitBundleCount = splitBundleCount,
            obbInstallCount = obbInstallCount,
            securityScansTotal = securityScansTotal.toInt(),
            downgrades = downgrades,
            totalUninstalls = totalUninstalls,
            totalFilesCleaned = totalFilesCleaned,
        )

        return UserStatsSummary(
            totalSuccessInstalls = totalSuccess,
            totalFailedInstalls = totalFailed,
            successRatePercent = successRate,
            newInstallCount = newInstalls,
            updateCount = updates,
            downgradeCount = downgrades,
            totalUninstalls = totalUninstalls,
            totalDownloads = downloadHistory.size,
            totalBytesInstalled = totalBytesInstalled,
            totalBytesCleaned = totalBytesCleaned,
            totalFilesCleaned = totalFilesCleaned,
            singleApkCount = singleApkCount,
            splitBundleCount = splitBundleCount,
            obbInstallCount = obbInstallCount,
            defaultModeCount = defaultCount,
            shizukuModeCount = shizukuCount,
            rootModeCount = rootCount,
            dhizukuModeCount = dhizukuCount,
            virusTotalScans = vtScans,
            trackerScans = trackerScans,
            trackersDetectedCount = trackersDetected,
            last7DaysActivity = last7Days,
            last30DaysActivity = last30Days,
            heatmapDays = heatmapDays,
            busiestDayCount = busiestDay,
            cleanInstallStreak = currentStreak,
            longestCleanStreak = longestStreak,
            heaviestPackageName = heaviest?.appName?.ifBlank { heaviest.packageName },
            heaviestPackageBytes = heaviest?.fileSizeBytes ?: 0L,
            topUpdatedApps = topApps,
            rank = rank,
            nextRank = nextRank,
            persona = persona,
            milestones = milestones,
            unlockedCount = unlockedCount,
            totalMilestones = MilestoneId.entries.size,
        )
    }

    private fun parseUnlockDates(entries: Set<String>): Map<String, Long> =
        entries.mapNotNull { raw ->
            val sep = raw.indexOf(':')
            if (sep <= 0) return@mapNotNull null
            val key = raw.substring(0, sep)
            val ts = raw.substring(sep + 1).toLongOrNull() ?: return@mapNotNull null
            key to ts
        }.toMap()

    private fun computeCleanStreaks(history: List<InstallHistoryEntity>): Pair<Int, Int> {
        if (history.isEmpty()) return 0 to 0
        val sortedAsc = history.sortedBy { it.installedAt }
        var running = 0
        var longest = 0
        for (entry in sortedAsc) {
            if (entry.success) {
                running++
                if (running > longest) longest = running
            } else {
                running = 0
            }
        }
        return running to longest
    }

    private fun resolvePersona(
        totalSuccess: Int,
        privilegedTotal: Int,
        splitBundleCount: Int,
        obbInstallCount: Int,
        securityScansTotal: Int,
        downgrades: Int,
        totalUninstalls: Int,
        totalFilesCleaned: Int,
    ): SideloadPersona {
        if (totalSuccess <= 0 && totalUninstalls <= 0) return SideloadPersona.APP_EXPLORER
        val privilegedRatio = if (totalSuccess > 0) privilegedTotal.toFloat() / totalSuccess else 0f
        val splitRatio = if (totalSuccess > 0) splitBundleCount.toFloat() / totalSuccess else 0f
        return when {
            privilegedTotal >= 5 && privilegedRatio >= 0.45f -> SideloadPersona.PRIVILEGED_ALCHEMIST
            securityScansTotal >= 10 && securityScansTotal >= totalSuccess * 0.5f -> SideloadPersona.ZERO_TRUST_GUARDIAN
            (splitBundleCount >= 5 && splitRatio >= 0.35f) || obbInstallCount >= 2 -> SideloadPersona.BUNDLE_SURGEON
            downgrades >= 2 -> SideloadPersona.TIME_TRAVELER
            totalUninstalls >= 8 || totalFilesCleaned >= 10 -> SideloadPersona.MINIMALIST_TINKERER
            else -> SideloadPersona.APP_EXPLORER
        }
    }

    private fun buildDailyStats(
        history: List<InstallHistoryEntity>,
        days: Int,
    ): List<DailyInstallStat> {
        val cal = startOfTodayCalendar()
        val dayFmt = SimpleDateFormat("EEE", Locale.getDefault())
        val dateFmt = SimpleDateFormat("dd/MM", Locale.getDefault())

        return (days - 1 downTo 0).map { offset ->
            val startCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -offset) }
            val startMs = startCal.timeInMillis
            val endMs = startMs + DAY_MILLIS
            val dayEntries = history.filter { it.installedAt in startMs until endMs }
            DailyInstallStat(
                dayLabel = dayFmt.format(Date(startMs)),
                dateLabel = dateFmt.format(Date(startMs)),
                epochDay = startMs / DAY_MILLIS,
                successCount = dayEntries.count { it.success },
                failCount = dayEntries.count { !it.success },
            )
        }
    }

    private fun buildHeatmapDays(
        history: List<InstallHistoryEntity>,
        days: Int,
    ): List<HeatmapDayStat> {
        val cal = startOfTodayCalendar()
        val dateFmt = SimpleDateFormat("dd MMM", Locale.getDefault())
        return (days - 1 downTo 0).map { offset ->
            val startCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -offset) }
            val startMs = startCal.timeInMillis
            val endMs = startMs + DAY_MILLIS
            val dayEntries = history.filter { it.installedAt in startMs until endMs }
            HeatmapDayStat(
                dateLabel = dateFmt.format(Date(startMs)),
                successCount = dayEntries.count { it.success },
                failCount = dayEntries.count { !it.success },
            )
        }
    }

    private fun startOfTodayCalendar(): Calendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    private const val DAY_MILLIS = 24L * 60L * 60L * 1000L
}
