package app.pwhs.universalinstaller.presentation.install.dialog

import app.pwhs.core.domain.model.VtScanPhase
import app.pwhs.universalinstaller.domain.model.VtResult
import app.pwhs.universalinstaller.domain.model.VtStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanEtaEstimatorTest {

    @Test
    fun uploading_usesMeasuredThroughputPlusAnalysis() {
        val vt = VtResult(
            status = VtStatus.UPLOADING,
            scanPhase = VtScanPhase.UPLOADING,
            uploadProgress = 50,
        )
        val eta = ScanEtaEstimator.estimateRemaining(
            vt = vt,
            hasSha256 = true,
            phaseElapsedMs = 30_000L,
            fileSizeBytes = 100L * 1024L * 1024L,
        )
        // Upload remaining = 30s, estimated analysis for 100MB = 15 + 25 = 40s -> 70s
        assertEquals(ScanEta.RemainingSeconds(70L), eta)
    }

    @Test
    fun uploading_beforeTwoPercent_fallsBackToSizeOrEstimating() {
        val vt = VtResult(
            status = VtStatus.UPLOADING,
            scanPhase = VtScanPhase.UPLOADING,
            uploadProgress = 0,
        )
        val withSize = ScanEtaEstimator.estimateRemaining(
            vt = vt,
            hasSha256 = true,
            phaseElapsedMs = 500L,
            fileSizeBytes = 60L * 1024L * 1024L,
        )
        assertTrue(withSize is ScanEta.RemainingSeconds)

        val unknownSize = ScanEtaEstimator.estimateRemaining(
            vt = vt,
            hasSha256 = true,
            phaseElapsedMs = 500L,
            fileSizeBytes = 0L,
        )
        assertEquals(ScanEta.Estimating, unknownSize)
    }

    @Test
    fun analyzing_usesProgressAndClampsToAlmostDone() {
        val vtMid = VtResult(
            status = VtStatus.ANALYZING,
            scanPhase = VtScanPhase.ANALYZING,
            uploadProgress = 50,
        )
        val etaMid = ScanEtaEstimator.estimateRemaining(
            vt = vtMid,
            hasSha256 = true,
            phaseElapsedMs = 20_000L,
            fileSizeBytes = 40L * 1024L * 1024L,
        )
        assertEquals(ScanEta.RemainingSeconds(20L), etaMid)

        val vtDone = vtMid.copy(uploadProgress = 99)
        val etaDone = ScanEtaEstimator.estimateRemaining(
            vt = vtDone,
            hasSha256 = true,
            phaseElapsedMs = 20_000L,
            fileSizeBytes = 40L * 1024L * 1024L,
        )
        assertEquals(ScanEta.AlmostDone, etaDone)
    }

    @Test
    fun hashingAndLookup_clampToAlmostDoneWhenElapsed() {
        val hashing = ScanEtaEstimator.estimateRemaining(
            vt = VtResult(status = VtStatus.SCANNING, scanPhase = VtScanPhase.HASHING),
            hasSha256 = false,
            phaseElapsedMs = 15_000L,
            fileSizeBytes = 20L * 1024L * 1024L,
        )
        assertEquals(ScanEta.AlmostDone, hashing)

        val lookup = ScanEtaEstimator.estimateRemaining(
            vt = VtResult(status = VtStatus.SCANNING, scanPhase = VtScanPhase.LOOKUP_CACHE),
            hasSha256 = true,
            phaseElapsedMs = 3_000L,
            fileSizeBytes = 20L * 1024L * 1024L,
        )
        assertEquals(ScanEta.AlmostDone, lookup)
    }
}
