package app.pwhs.updater.domain

import app.pwhs.updater.domain.matcher.SemVerComparator
import app.pwhs.updater.domain.model.TrackedApp
import app.pwhs.updater.domain.model.UpdateSourceType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackedAppTest {

    @Test
    fun hasUpdate_karingStyleTagWithVersionCodeSuffix_returnsFalse() {
        val app = trackedApp(
            currentVersionName = "1.2.24",
            currentVersionCode = 2709,
            latestVersionName = "1.2.24.2709",
        )

        assertFalse(app.hasUpdate)
    }

    @Test
    fun hasUpdate_semverPatchIncrease_returnsTrue() {
        val app = trackedApp(
            currentVersionName = "1.2.24",
            currentVersionCode = 2709,
            latestVersionName = "1.2.25",
        )

        assertTrue(app.hasUpdate)
    }

    @Test
    fun hasUpdate_differentVersionCodeSuffix_returnsTrue() {
        val app = trackedApp(
            currentVersionName = "1.2.24",
            currentVersionCode = 2708,
            latestVersionName = "1.2.24.2709",
        )

        assertTrue(app.hasUpdate)
    }

    @Test
    fun hasUpdate_prereleaseToStable_returnsTrue() {
        val app = trackedApp(
            currentVersionName = "4.2.0-rc10",
            currentVersionCode = 100,
            latestVersionName = "4.2.0",
        )

        assertTrue(app.hasUpdate)
    }

    @Test
    fun hasUpdate_noDownloadUrl_returnsFalse() {
        val app = trackedApp(
            currentVersionName = "5.0.1.5",
            currentVersionCode = 5015,
            latestVersionName = "5.0.2.1",
            latestDownloadUrl = null,
        )

        assertFalse(app.hasUpdate)
    }

    @Test
    fun hasUpdate_notInstalledApp_returnsFalse() {
        val app = trackedApp(
            currentVersionName = "Not Installed",
            currentVersionCode = 0L,
            latestVersionName = "1.0.0",
        )

        assertFalse(app.hasUpdate)
    }

    @Test
    fun isInstalled_notInstalled_returnsFalse() {
        val app = trackedApp(
            currentVersionName = "Not Installed",
            currentVersionCode = 0L,
        )

        assertFalse(app.isInstalled)
    }

    @Test
    fun isInstalled_blankVersion_returnsFalse() {
        val app = trackedApp(
            currentVersionName = "",
            currentVersionCode = 0L,
        )

        assertFalse(app.isInstalled)
    }

    @Test
    fun isInstalled_installedVersion_returnsTrue() {
        val app = trackedApp(
            currentVersionName = "1.0.0",
            currentVersionCode = 100L,
        )

        assertTrue(app.isInstalled)
    }

    @Test
    fun hasUpdate_shizukuPlus_withInstalledVersionRegex_sameVersion_returnsFalse() {
        val app = trackedApp(
            currentVersionName = "Shizuku+ 13.6.0.r2499",
            currentVersionCode = 2499L,
            latestVersionName = "13.6.0.r2499",
            installedVersionRegex = """[0-9]+\.[0-9]+\.[0-9]+\.r[0-9]+""",
        )

        assertFalse(app.hasUpdate)
    }

    @Test
    fun hasUpdate_shizukuPlus_withInstalledVersionRegex_newerVersion_returnsTrue() {
        val app = trackedApp(
            currentVersionName = "Shizuku+ 13.6.0.r2499",
            currentVersionCode = 2499L,
            latestVersionName = "13.6.0.r2500",
            installedVersionRegex = """[0-9]+\.[0-9]+\.[0-9]+\.r[0-9]+""",
        )

        assertTrue(app.hasUpdate)
    }

    @Test
    fun hasUpdate_shizukuPlus_withCaptureGroup_sameVersion_returnsFalse() {
        val app = trackedApp(
            currentVersionName = "Shizuku+ 13.6.0.r2499",
            currentVersionCode = 2499L,
            latestVersionName = "13.6.0.r2499",
            installedVersionRegex = """Shizuku\+\s*(.+)""",
            installedVersionMatchGroup = "1",
        )

        assertFalse(app.hasUpdate)
    }

    @Test
    fun hasUpdate_hiddifyPrereleaseNewerThanInstalledTime_returnsTrue() {
        val app = trackedApp(
            currentVersionName = "6.2.2",
            currentVersionCode = 60202L,
            currentInstalledAt = 1_700_000_000_000L,
            latestVersionName = "v6.2.2.b6",
            publishedAt = 1_700_100_000_000L,
            includePrereleases = true,
        )

        assertTrue(app.hasUpdate)
    }

    @Test
    fun hasUpdate_hiddifyPrereleaseAlreadyInstalled_returnsFalse() {
        val app = trackedApp(
            currentVersionName = "6.2.2",
            currentVersionCode = 60202L,
            currentInstalledAt = 1_700_200_000_000L,
            latestVersionName = "v6.2.2.b6",
            publishedAt = 1_700_100_000_000L,
            includePrereleases = true,
        )

        assertFalse(app.hasUpdate)
    }

    @Test
    fun hasUpdate_hiddifyPrereleaseDisabled_returnsFalse() {
        val app = trackedApp(
            currentVersionName = "6.2.2",
            currentVersionCode = 60202L,
            currentInstalledAt = 1_700_000_000_000L,
            latestVersionName = "v6.2.2.b6",
            publishedAt = 1_700_100_000_000L,
            includePrereleases = false,
        )

        assertFalse(app.hasUpdate)
    }

    @Test
    fun hasUpdate_olderBasePrerelease_returnsFalse() {
        val app = trackedApp(
            currentVersionName = "6.2.2",
            currentVersionCode = 60202L,
            currentInstalledAt = 1_700_000_000_000L,
            latestVersionName = "v6.1.0.b9",
            publishedAt = 1_700_100_000_000L,
            includePrereleases = true,
        )

        assertFalse(app.hasUpdate)
    }

    @Test
    fun hasUpdate_ignoredPrerelease_returnsFalse() {
        val app = trackedApp(
            currentVersionName = "6.2.2",
            currentVersionCode = 60202L,
            currentInstalledAt = 1_700_000_000_000L,
            latestVersionName = "v6.2.2.b6",
            publishedAt = 1_700_100_000_000L,
            includePrereleases = true,
            ignoredVersion = "v6.2.2.b6",
        )

        assertFalse(app.hasUpdate)
    }

    @Test
    fun semVerComparator_normalizesPrereleaseChannels() {
        assertTrue(SemVerComparator.isNewer("6.2.2-beta.3", "v6.2.2.b6"))
        assertTrue(SemVerComparator.isNewer("6.2.2-alpha.9", "v6.2.2.b1"))
        assertTrue(SemVerComparator.isNewer("6.2.2.b6", "6.2.2-rc1"))
        assertFalse(SemVerComparator.isNewer("6.2.2-rc1", "6.2.2.b6"))
    }

    private fun trackedApp(
        currentVersionName: String,
        currentVersionCode: Long,
        currentInstalledAt: Long = 0L,
        latestVersionName: String? = "1.0.0",
        latestDownloadUrl: String? = "https://example.com/app.apk",
        publishedAt: Long? = null,
        includePrereleases: Boolean = false,
        ignoredVersion: String? = null,
        installedVersionRegex: String? = null,
        installedVersionMatchGroup: String? = null,
    ) = TrackedApp(
        packageName = "com.nebula.karing",
        appName = "Karing",
        sourceType = UpdateSourceType.GITHUB,
        sourceUrl = "https://github.com/KaringX/karing",
        currentVersionName = currentVersionName,
        currentVersionCode = currentVersionCode,
        currentInstalledAt = currentInstalledAt,
        latestVersionName = latestVersionName,
        latestDownloadUrl = latestDownloadUrl,
        publishedAt = publishedAt,
        includePrereleases = includePrereleases,
        ignoredVersion = ignoredVersion,
        installedVersionRegex = installedVersionRegex,
        installedVersionMatchGroup = installedVersionMatchGroup,
    )
}
