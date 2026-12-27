package app.pwhs.universalinstaller.presentation.install.controller

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallStallWatchdogTest {

    @Test
    fun isPrivilegedMethod_matchesShizukuAndRootOnly() {
        assertTrue(InstallStallWatchdog.isPrivilegedMethod("shizuku"))
        assertTrue(InstallStallWatchdog.isPrivilegedMethod("Shizuku"))
        assertTrue(InstallStallWatchdog.isPrivilegedMethod("root"))
        assertTrue(InstallStallWatchdog.isPrivilegedMethod("ROOT"))
        assertFalse(InstallStallWatchdog.isPrivilegedMethod("default"))
        assertFalse(InstallStallWatchdog.isPrivilegedMethod("dhizuku"))
        assertFalse(InstallStallWatchdog.isPrivilegedMethod("microg"))
    }

    @Test
    fun shouldSuggestDisableVerification_onlyWhenPrivilegedAndDisabled() {
        assertTrue(InstallStallWatchdog.shouldSuggestDisableVerification("shizuku", false))
        assertTrue(InstallStallWatchdog.shouldSuggestDisableVerification("root", false))
        assertFalse(InstallStallWatchdog.shouldSuggestDisableVerification("shizuku", true))
        assertFalse(InstallStallWatchdog.shouldSuggestDisableVerification("root", true))
        assertFalse(InstallStallWatchdog.shouldSuggestDisableVerification("default", false))
        assertFalse(InstallStallWatchdog.shouldSuggestDisableVerification("dhizuku", false))
        assertFalse(InstallStallWatchdog.shouldSuggestDisableVerification("microg", false))
    }

    @Test
    fun launchWatchdog_firesAfterTimeout() = runBlocking {
        var fired = 0
        val job = InstallStallWatchdog.launchWatchdog(this, timeoutMs = 30L) {
            fired++
        }

        job.join()
        assertEquals(1, fired)
        assertTrue(job.isCompleted)
    }

    @Test
    fun launchWatchdog_cancelledBeforeTimeout_neverFires() = runBlocking {
        var fired = 0
        val job = InstallStallWatchdog.launchWatchdog(this, timeoutMs = 150L) {
            fired++
        }

        delay(20L)
        job.cancelAndJoin()
        delay(180L)
        assertEquals(0, fired)
    }

    @Test
    fun isPackageInstalledSince_handlesFreshUpdateUnchangedAndMissing() {
        val missing = InstallStallWatchdog.PackageSnapshot(installed = false, lastUpdateTime = 0L, versionCode = 0L)
        val installedOld = InstallStallWatchdog.PackageSnapshot(installed = true, lastUpdateTime = 1_000L, versionCode = 1L)
        val installedNew = InstallStallWatchdog.PackageSnapshot(installed = true, lastUpdateTime = 5_000L, versionCode = 2L)

        assertTrue(InstallStallWatchdog.isPackageInstalledSince(missing, installedOld, 2_000L))
        assertTrue(InstallStallWatchdog.isPackageInstalledSince(installedOld, installedNew, 2_000L))
        assertFalse(InstallStallWatchdog.isPackageInstalledSince(installedOld, installedOld, 2_000L))
        assertFalse(InstallStallWatchdog.isPackageInstalledSince(installedOld, missing, 2_000L))
        assertFalse(InstallStallWatchdog.isPackageInstalledSince(null, installedNew, 2_000L))
    }

    @Test
    fun launchWatchdogWithPackageVerify_alreadyInstalledSkipsStalled() = runBlocking {
        var stalled = 0
        var verified = 0
        val job = InstallStallWatchdog.launchWatchdogWithPackageVerify(
            scope = this,
            timeoutMs = 20L,
            pollIntervalMs = 15L,
            maxPollCount = 5,
            isInstalledNow = { true },
            onAlreadyInstalled = { verified++ },
            onStalled = { stalled++ },
        )
        job.join()
        assertEquals(0, stalled)
        assertEquals(1, verified)
    }

    @Test
    fun launchWatchdogWithPackageVerify_installedOnSecondPollFiresStalledThenVerified() = runBlocking {
        var checks = 0
        var stalled = 0
        var verified = 0
        val job = InstallStallWatchdog.launchWatchdogWithPackageVerify(
            scope = this,
            timeoutMs = 20L,
            pollIntervalMs = 15L,
            maxPollCount = 5,
            isInstalledNow = {
                checks++
                checks >= 3 // 1st check after timeout = false, poll 1 = false, poll 2 = true
            },
            onAlreadyInstalled = { verified++ },
            onStalled = { stalled++ },
        )
        job.join()
        assertEquals(1, stalled)
        assertEquals(1, verified)
    }
}
