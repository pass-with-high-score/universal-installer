package app.pwhs.universalinstaller.domain.backup

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import app.pwhs.core.data.local.dataStore
import app.pwhs.universalinstaller.domain.stats.UserStatsTracker

/**
 * Exports and safely max-merges [UserStatsTracker] lifetime statistics & milestones
 * for local and Cloud Sync backups without ever decreasing existing counters.
 */
internal object UserStatsBackupHelper {

    fun export(prefs: Preferences): UserStatsBackupDto = UserStatsBackupDto(
        successInstalls = prefs[UserStatsTracker.KEY_SUCCESS_INSTALLS] ?: 0,
        failedInstalls = prefs[UserStatsTracker.KEY_FAILED_INSTALLS] ?: 0,
        newInstalls = prefs[UserStatsTracker.KEY_NEW_INSTALLS] ?: 0,
        updates = prefs[UserStatsTracker.KEY_UPDATES] ?: 0,
        downgrades = prefs[UserStatsTracker.KEY_DOWNGRADES] ?: 0,
        uninstalls = prefs[UserStatsTracker.KEY_UNINSTALLS] ?: 0,
        bytesInstalled = prefs[UserStatsTracker.KEY_BYTES_INSTALLED] ?: 0L,
        bytesCleaned = prefs[UserStatsTracker.KEY_BYTES_CLEANED] ?: 0L,
        filesCleaned = prefs[UserStatsTracker.KEY_FILES_CLEANED] ?: 0,
        singleApkCount = prefs[UserStatsTracker.KEY_SINGLE_APK_COUNT] ?: 0,
        splitBundleCount = prefs[UserStatsTracker.KEY_SPLIT_BUNDLE_COUNT] ?: 0,
        obbInstallCount = prefs[UserStatsTracker.KEY_OBB_INSTALL_COUNT] ?: 0,
        modeDefault = prefs[UserStatsTracker.KEY_MODE_DEFAULT] ?: 0,
        modeShizuku = prefs[UserStatsTracker.KEY_MODE_SHIZUKU] ?: 0,
        modeRoot = prefs[UserStatsTracker.KEY_MODE_ROOT] ?: 0,
        modeDhizuku = prefs[UserStatsTracker.KEY_MODE_DHIZUKU] ?: 0,
        vtScans = prefs[UserStatsTracker.KEY_VT_SCANS] ?: 0,
        trackerScans = prefs[UserStatsTracker.KEY_TRACKER_SCANS] ?: 0,
        trackersDetected = prefs[UserStatsTracker.KEY_TRACKERS_DETECTED] ?: 0,
        announcedMilestones = prefs[UserStatsTracker.KEY_ANNOUNCED_MILESTONES] ?: emptySet(),
        unseenMilestones = prefs[UserStatsTracker.KEY_UNSEEN_MILESTONES] ?: emptySet(),
    )

    suspend fun restoreMerge(context: Context, dto: UserStatsBackupDto) {
        context.dataStore.edit { prefs ->
            fun mergeInt(key: Preferences.Key<Int>, value: Int) {
                prefs[key] = maxOf(prefs[key] ?: 0, value.coerceAtLeast(0))
            }
            fun mergeLong(key: Preferences.Key<Long>, value: Long) {
                prefs[key] = maxOf(prefs[key] ?: 0L, value.coerceAtLeast(0L))
            }

            mergeInt(UserStatsTracker.KEY_SUCCESS_INSTALLS, dto.successInstalls)
            mergeInt(UserStatsTracker.KEY_FAILED_INSTALLS, dto.failedInstalls)
            mergeInt(UserStatsTracker.KEY_NEW_INSTALLS, dto.newInstalls)
            mergeInt(UserStatsTracker.KEY_UPDATES, dto.updates)
            mergeInt(UserStatsTracker.KEY_DOWNGRADES, dto.downgrades)
            mergeInt(UserStatsTracker.KEY_UNINSTALLS, dto.uninstalls)
            mergeLong(UserStatsTracker.KEY_BYTES_INSTALLED, dto.bytesInstalled)
            mergeLong(UserStatsTracker.KEY_BYTES_CLEANED, dto.bytesCleaned)
            mergeInt(UserStatsTracker.KEY_FILES_CLEANED, dto.filesCleaned)
            mergeInt(UserStatsTracker.KEY_SINGLE_APK_COUNT, dto.singleApkCount)
            mergeInt(UserStatsTracker.KEY_SPLIT_BUNDLE_COUNT, dto.splitBundleCount)
            mergeInt(UserStatsTracker.KEY_OBB_INSTALL_COUNT, dto.obbInstallCount)
            mergeInt(UserStatsTracker.KEY_MODE_DEFAULT, dto.modeDefault)
            mergeInt(UserStatsTracker.KEY_MODE_SHIZUKU, dto.modeShizuku)
            mergeInt(UserStatsTracker.KEY_MODE_ROOT, dto.modeRoot)
            mergeInt(UserStatsTracker.KEY_MODE_DHIZUKU, dto.modeDhizuku)
            mergeInt(UserStatsTracker.KEY_VT_SCANS, dto.vtScans)
            mergeInt(UserStatsTracker.KEY_TRACKER_SCANS, dto.trackerScans)
            mergeInt(UserStatsTracker.KEY_TRACKERS_DETECTED, dto.trackersDetected)

            val mergedAnnounced = (prefs[UserStatsTracker.KEY_ANNOUNCED_MILESTONES] ?: emptySet()) + dto.announcedMilestones
            if (mergedAnnounced.isNotEmpty()) {
                prefs[UserStatsTracker.KEY_ANNOUNCED_MILESTONES] = mergedAnnounced
            }
            val mergedUnseen = ((prefs[UserStatsTracker.KEY_UNSEEN_MILESTONES] ?: emptySet()) + dto.unseenMilestones) - mergedAnnounced
            if (mergedUnseen.isNotEmpty()) {
                prefs[UserStatsTracker.KEY_UNSEEN_MILESTONES] = mergedUnseen
            }
        }
    }
}
