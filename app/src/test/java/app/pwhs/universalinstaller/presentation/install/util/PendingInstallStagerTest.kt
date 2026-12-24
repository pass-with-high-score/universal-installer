package app.pwhs.universalinstaller.presentation.install.util

import app.pwhs.universalinstaller.domain.model.ApkInfo
import app.pwhs.universalinstaller.domain.model.VtResult
import app.pwhs.universalinstaller.domain.model.VtStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PendingInstallStagerTest {

    private fun sampleApkInfo(
        vtStatus: VtStatus?,
        sha256: String = "abc123",
        isScanningTrackers: Boolean = true,
    ) = ApkInfo(
        packageName = "app.morphe.manager",
        appName = "Morphe",
        versionName = "2.12.0",
        versionCode = 2120L,
        icon = null,
        minSdkVersion = 24,
        targetSdkVersion = 34,
        fileSizeBytes = 1024L,
        permissions = emptyList(),
        sha256 = sha256,
        isScanningTrackers = isScanningTrackers,
        vtResult = vtStatus?.let { VtResult(status = it) },
    )

    @Test
    fun sanitizeApkInfoForStash_clearsAllInProgressVtStatusesAndTrackerFlag() {
        val inProgress = listOf(
            VtStatus.SCANNING,
            VtStatus.UPLOADING,
            VtStatus.QUEUED,
            VtStatus.ANALYZING,
        )
        for (status in inProgress) {
            val cleaned = PendingInstallStager.sanitizeApkInfoForStash(sampleApkInfo(status))
            assertNull("Expected vtResult cleared for $status", cleaned.vtResult)
            assertFalse("Expected isScanningTrackers=false for $status", cleaned.isScanningTrackers)
            assertEquals("abc123", cleaned.sha256)
        }
    }

    @Test
    fun sanitizeApkInfoForStash_preservesTerminalVtStatuses() {
        val terminal = listOf(
            VtStatus.CLEAN,
            VtStatus.MALICIOUS,
            VtStatus.SUSPICIOUS,
            VtStatus.NOT_FOUND,
        )
        for (status in terminal) {
            val cleaned = PendingInstallStager.sanitizeApkInfoForStash(sampleApkInfo(status))
            assertEquals(status, cleaned.vtResult?.status)
            assertFalse(cleaned.isScanningTrackers)
            assertEquals("abc123", cleaned.sha256)
        }
    }
}
