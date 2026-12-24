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

    @Test
    fun smoother_analyzingStationaryProgress_countsDownAndNeverIncreases() {
        val smoother = ScanEtaSmoother(phaseStartMs = 0L)
        val vt = VtResult(
            status = VtStatus.ANALYZING,
            scanPhase = VtScanPhase.ANALYZING,
            uploadProgress = 40,
        )
        val fileSize = 12L * 1024L * 1024L
        var prevSec = Long.MAX_VALUE
        var sawAlmostDone = false

        for (sec in 0L..60L) {
            val eta = smoother.update(
                vt = vt,
                hasSha256 = true,
                fileSizeBytes = fileSize,
                nowMs = sec * 1_000L,
            )
            when (eta) {
                is ScanEta.RemainingSeconds -> {
                    assertTrue("Expected non-increasing ETA at t=${sec}s (prev=$prevSec, cur=${eta.seconds})", eta.seconds <= prevSec)
                    assertTrue("ETA must not creep upward to ~2m: ${eta.seconds}", eta.seconds <= 18L)
                    prevSec = eta.seconds
                }
                ScanEta.AlmostDone -> {
                    sawAlmostDone = true
                }
                ScanEta.Estimating -> error("Unexpected Estimating state")
            }
        }
        assertTrue("Expected AlmostDone to be reached within 60s", sawAlmostDone)
        assertEquals(
            ScanEta.AlmostDone,
            smoother.update(vt = vt, hasSha256 = true, fileSizeBytes = fileSize, nowMs = 61_000L),
        )
    }

    @Test
    fun smoother_analyzingSlowProgressStep_neverJumpsUpward() {
        val smoother = ScanEtaSmoother(phaseStartMs = 0L)
        val fileSize = 12L * 1024L * 1024L
        val vtStart = VtResult(
            status = VtStatus.ANALYZING,
            scanPhase = VtScanPhase.ANALYZING,
            uploadProgress = 0,
        )
        val initial = smoother.update(vtStart, hasSha256 = true, fileSizeBytes = fileSize, nowMs = 0L)
        assertEquals(ScanEta.RemainingSeconds(18L), initial)

        // At t=3s, live countdown is 15s; receiving pct=5 produces raw = 3s * 95 / 5 = 57s
        val vtSlow = vtStart.copy(uploadProgress = 5)
        val updated = smoother.update(vtSlow, hasSha256 = true, fileSizeBytes = fileSize, nowMs = 3_000L)
        assertEquals(ScanEta.RemainingSeconds(15L), updated)
    }

    @Test
    fun smoother_analyzingFastProgressJump_acceleratesCountdown() {
        val smoother = ScanEtaSmoother(phaseStartMs = 0L)
        val fileSize = 40L * 1024L * 1024L
        val vtStart = VtResult(
            status = VtStatus.ANALYZING,
            scanPhase = VtScanPhase.ANALYZING,
            uploadProgress = 0,
        )
        val initial = smoother.update(vtStart, hasSha256 = true, fileSizeBytes = fileSize, nowMs = 0L)
        assertEquals(ScanEta.RemainingSeconds(25L), initial)

        // At t=5s, live countdown is 20s; jumping to pct=50 produces raw = (5s * 50 / 50) = 5s
        val vtFast = vtStart.copy(uploadProgress = 50)
        val jumped = smoother.update(vtFast, hasSha256 = true, fileSizeBytes = fileSize, nowMs = 5_000L)
        assertEquals(ScanEta.RemainingSeconds(5L), jumped)

        val tick = smoother.update(vtFast, hasSha256 = true, fileSizeBytes = fileSize, nowMs = 6_000L)
        assertEquals(ScanEta.RemainingSeconds(4L), tick)

        val end = smoother.update(vtFast, hasSha256 = true, fileSizeBytes = fileSize, nowMs = 9_000L)
        assertEquals(ScanEta.AlmostDone, end)
    }

    @Test
    fun smoother_uploadingStalledProgress_countsDownInsteadOfUp() {
        val smoother = ScanEtaSmoother(phaseStartMs = 0L)
        val fileSize = 20L * 1024L * 1024L
        val vt = VtResult(
            status = VtStatus.UPLOADING,
            scanPhase = VtScanPhase.UPLOADING,
            uploadProgress = 30,
        )
        val first = smoother.update(vt, hasSha256 = true, fileSizeBytes = fileSize, nowMs = 2_000L)
        assertTrue(first is ScanEta.RemainingSeconds)
        var prev = (first as ScanEta.RemainingSeconds).seconds

        for (sec in 3L..17L) {
            val cur = smoother.update(vt, hasSha256 = true, fileSizeBytes = fileSize, nowMs = sec * 1_000L)
            assertTrue("Expected RemainingSeconds at t=${sec}s, got $cur", cur is ScanEta.RemainingSeconds)
            val curSec = (cur as ScanEta.RemainingSeconds).seconds
            assertEquals("Expected smooth -1s tick at t=${sec}s", prev - 1L, curSec)
            prev = curSec
        }
    }

    @Test
    fun smoother_idempotentWithinSameSecond() {
        val smoother = ScanEtaSmoother(phaseStartMs = 0L)
        val fileSize = 12L * 1024L * 1024L
        val vt = VtResult(
            status = VtStatus.ANALYZING,
            scanPhase = VtScanPhase.ANALYZING,
            uploadProgress = 40,
        )
        val a = smoother.update(vt, hasSha256 = true, fileSizeBytes = fileSize, nowMs = 5_000L)
        val b = smoother.update(vt, hasSha256 = true, fileSizeBytes = fileSize, nowMs = 5_000L)
        val c = smoother.update(vt, hasSha256 = true, fileSizeBytes = fileSize, nowMs = 5_500L)
        assertEquals(a, b)
        assertEquals(a, c)
    }
}
