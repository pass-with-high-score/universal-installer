package app.pwhs.universalinstaller.presentation.manage

import app.pwhs.universalinstaller.domain.model.InstalledApp
import app.pwhs.universalinstaller.presentation.manage.export.AppExportFormat
import app.pwhs.universalinstaller.presentation.manage.export.AppListExporter
import app.pwhs.universalinstaller.presentation.manage.export.DebloatPresetManager
import app.pwhs.universalinstaller.presentation.manage.util.BackupRetentionHelper
import app.pwhs.universalinstaller.presentation.manage.util.BackupVersionStatus
import app.pwhs.universalinstaller.presentation.manage.util.ManageFilterHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ManageFeaturesTest {

    private val dayMs = 24L * 60L * 60L * 1000L
    private val now = 1_800_000_000_000L

    private val sampleApps = listOf(
        InstalledApp(
            packageName = "com.example.recent",
            appName = "Recent App",
            versionName = "2.0",
            versionCode = 20,
            isSystemApp = false,
            sizeBytes = 10_000L,
            targetSdk = 34,
            installedAt = now - 60 * dayMs,
            lastUsedAt = now - 5 * dayMs,
            hasSplits = true,
            installerPackage = "com.android.vending",
        ),
        InstalledApp(
            packageName = "com.example.old",
            appName = "Old Sideload",
            versionName = "1.0",
            versionCode = 10,
            isSystemApp = false,
            sizeBytes = 50_000L,
            targetSdk = 28,
            is32BitOnly = true,
            installedAt = now - 100 * dayMs,
            lastUsedAt = now - 45 * dayMs,
            hasSplits = false,
            installerPackage = "org.fdroid.fdroid",
        ),
        InstalledApp(
            packageName = "com.example.disabled",
            appName = "Disabled Bloat",
            versionName = "1.1",
            versionCode = 11,
            isSystemApp = true,
            enabled = false,
            targetSdk = 33,
            installedAt = now - 200 * dayMs,
        ),
    )

    @Test
    fun unusedFilter_matchesAppsBeyondThreshold() {
        val result = ManageFilterHelper.filterApps(
            apps = sampleApps,
            query = "",
            appFilter = setOf(AppFilter.User),
            blocked = emptySet(),
            sortBy = UninstallSortBy.Name,
            direction = SortDirection.Asc,
            unusedFilter = UnusedFilter.Days30,
            nowMillis = now,
        )
        assertEquals(listOf("com.example.old"), result.map { it.packageName })
    }

    @Test
    fun techFilters_narrowBySplitSideloadOldSdkAnd32Bit() {
        val splits = ManageFilterHelper.filterApps(
            apps = sampleApps,
            query = "",
            appFilter = setOf(AppFilter.User),
            blocked = emptySet(),
            sortBy = UninstallSortBy.Name,
            direction = SortDirection.Asc,
            techFilters = setOf(TechFilter.SplitApk),
        )
        assertEquals(listOf("com.example.recent"), splits.map { it.packageName })

        val legacy = ManageFilterHelper.filterApps(
            apps = sampleApps,
            query = "",
            appFilter = setOf(AppFilter.User),
            blocked = emptySet(),
            sortBy = UninstallSortBy.Name,
            direction = SortDirection.Asc,
            techFilters = setOf(TechFilter.Sideloaded, TechFilter.OldTargetSdk, TechFilter.Bit32Only),
        )
        assertEquals(listOf("com.example.old"), legacy.map { it.packageName })
    }

    @Test
    fun appListExporter_formatsMarkdownAndText() {
        val md = AppListExporter.formatAppList(sampleApps.take(2), AppExportFormat.Markdown, deviceLabel = "Pixel")
        assertTrue(md.contains("| Recent App | `com.example.recent` |"))
        assertTrue(md.contains("https://f-droid.org/packages/com.example.old/"))

        val txt = AppListExporter.formatAppList(sampleApps.take(1), AppExportFormat.Text, deviceLabel = "Pixel")
        assertTrue(txt.contains("Recent App (com.example.recent) v2.0"))
    }

    @Test
    fun backupRetention_comparesVersionsAndFindsOldFiles() {
        assertEquals(BackupVersionStatus.SameVersion, BackupRetentionHelper.compareWithInstalled(10, 10))
        assertEquals(BackupVersionStatus.NewerThanInstalled, BackupRetentionHelper.compareWithInstalled(12, 10))
        assertEquals(BackupVersionStatus.OlderThanInstalled, BackupRetentionHelper.compareWithInstalled(8, 10))
        assertEquals(BackupVersionStatus.NotInstalled, BackupRetentionHelper.compareWithInstalled(10, null))

        val backups = listOf(
            BackupFile(File("/tmp/a-v1.apk"), "a-v1.apk", 100, 1000, false, "com.a", "1.0", 1),
            BackupFile(File("/tmp/a-v3.apk"), "a-v3.apk", 100, 3000, false, "com.a", "3.0", 3),
            BackupFile(File("/tmp/a-v2.apk"), "a-v2.apk", 100, 2000, false, "com.a", "2.0", 2),
            BackupFile(File("/tmp/b-v1.apk"), "b-v1.apk", 100, 1000, false, "com.b", "1.0", 1),
        )
        val toDelete = BackupRetentionHelper.findOldBackupsToDelete(backups, maxPerPackage = 1)
        assertEquals(listOf("a-v2.apk", "a-v1.apk"), toDelete.map { it.name })
    }

    @Test
    fun debloatPreset_roundTripsJson() {
        val json = DebloatPresetManager.exportPresetJson(
            apps = sampleApps,
            uninstalledPackages = listOf("com.vendor.bloat"),
            createdAtMillis = 123456L,
            deviceLabel = "TestDevice",
            sdkInt = 35,
        )
        assertTrue(json.contains("com.example.disabled"))
        assertTrue(json.contains("com.vendor.bloat"))
    }
}
