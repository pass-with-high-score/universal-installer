package app.pwhs.universalinstaller.presentation.install.dialog

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.pwhs.core.domain.model.VtScanPhase
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.model.VtResult
import app.pwhs.universalinstaller.domain.model.VtStatus
import kotlinx.coroutines.delay

internal sealed interface ScanEta {
    data object Estimating : ScanEta
    data object AlmostDone : ScanEta
    data class RemainingSeconds(val seconds: Long) : ScanEta
}

internal object ScanEtaEstimator {

    fun estimateRemaining(
        vt: VtResult?,
        hasSha256: Boolean,
        phaseElapsedMs: Long,
        fileSizeBytes: Long,
    ): ScanEta {
        val elapsedSec = (phaseElapsedMs.coerceAtLeast(0L)) / 1000L
        val fileSizeMb = (fileSizeBytes.coerceAtLeast(0L) / (1024.0 * 1024.0))
        val estimatedAnalysisSec = (15L + (fileSizeMb / 4.0).toLong()).coerceIn(15L, 75L)

        val status = vt?.status
        val phase = vt?.scanPhase ?: VtScanPhase.NONE

        return when {
            status == VtStatus.UPLOADING || phase == VtScanPhase.UPLOADING -> {
                val pct = (vt?.uploadProgress ?: 0).coerceIn(0, 100)
                when {
                    pct in 2..99 && phaseElapsedMs >= 1_500L -> {
                        val uploadRemainingSec = (phaseElapsedMs * (100 - pct) / pct) / 1000L
                        val totalRemaining = (uploadRemainingSec + estimatedAnalysisSec).coerceIn(3L, 600L)
                        ScanEta.RemainingSeconds(totalRemaining)
                    }
                    pct >= 100 -> ScanEta.RemainingSeconds(estimatedAnalysisSec)
                    fileSizeMb > 0.0 -> {
                        val initialUploadSec = (fileSizeMb / 2.0).toLong()
                        ScanEta.RemainingSeconds((initialUploadSec + estimatedAnalysisSec).coerceIn(10L, 300L))
                    }
                    else -> ScanEta.Estimating
                }
            }

            status == VtStatus.QUEUED || phase == VtScanPhase.QUEUED -> {
                val remaining = estimatedAnalysisSec + 10L - elapsedSec
                if (remaining <= 3L) ScanEta.AlmostDone else ScanEta.RemainingSeconds(remaining)
            }

            status == VtStatus.ANALYZING || phase == VtScanPhase.ANALYZING -> {
                val pct = (vt?.uploadProgress ?: 0).coerceIn(0, 100)
                val remaining = if (pct in 5..99 && phaseElapsedMs >= 2_000L) {
                    ((phaseElapsedMs * (100 - pct) / pct) / 1000L).coerceIn(2L, 180L)
                } else {
                    estimatedAnalysisSec - elapsedSec
                }
                if (remaining <= 3L) ScanEta.AlmostDone else ScanEta.RemainingSeconds(remaining)
            }

            phase == VtScanPhase.LOOKUP_CACHE ||
                phase == VtScanPhase.FALLBACK ||
                (status == VtStatus.SCANNING && hasSha256) -> {
                val remaining = 3L - elapsedSec
                if (remaining <= 1L) ScanEta.AlmostDone else ScanEta.RemainingSeconds(remaining)
            }

            else -> {
                val estTotal = (2L + (fileSizeMb / 60.0).toLong()).coerceIn(2L, 10L)
                val remaining = estTotal - elapsedSec
                if (remaining <= 2L) ScanEta.AlmostDone else ScanEta.RemainingSeconds(remaining)
            }
        }
    }
}

@Composable
internal fun rememberLiveScanEta(
    vt: VtResult?,
    hasSha256: Boolean,
    fileSizeBytes: Long,
): ScanEta {
    val inProgress = vt.isScanInProgress()
    val phaseKey = "${vt?.status}:${vt?.scanPhase}"
    val phaseStartMs = remember(phaseKey) { SystemClock.elapsedRealtime() }
    var nowMs by remember(phaseKey) { mutableLongStateOf(phaseStartMs) }

    LaunchedEffect(phaseKey, inProgress) {
        if (!inProgress) return@LaunchedEffect
        while (true) {
            delay(1_000L)
            nowMs = SystemClock.elapsedRealtime()
        }
    }

    return ScanEtaEstimator.estimateRemaining(
        vt = vt,
        hasSha256 = hasSha256,
        phaseElapsedMs = (nowMs - phaseStartMs).coerceAtLeast(0L),
        fileSizeBytes = fileSizeBytes,
    )
}

@Composable
internal fun formatScanEtaLabel(eta: ScanEta): String = when (eta) {
    ScanEta.Estimating -> stringResource(R.string.vt_scan_eta_estimating)
    ScanEta.AlmostDone -> stringResource(R.string.vt_scan_eta_almost_done)
    is ScanEta.RemainingSeconds -> {
        val total = eta.seconds.coerceAtLeast(1L)
        val minutes = total / 60L
        val seconds = total % 60L
        when {
            minutes <= 0L -> stringResource(R.string.vt_scan_eta_seconds, seconds.toInt())
            seconds == 0L -> stringResource(R.string.vt_scan_eta_minutes_only, minutes.toInt())
            else -> stringResource(R.string.vt_scan_eta_minutes_seconds, minutes.toInt(), seconds.toInt())
        }
    }
}
