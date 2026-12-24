package app.pwhs.core.domain.scanner.impl

import app.pwhs.core.domain.model.LookupRequest
import app.pwhs.core.domain.scanner.toSecurityScanResult
import app.pwhs.core.domain.scanner.ScanApkMetadata
import app.pwhs.core.domain.scanner.ScanError
import app.pwhs.core.domain.scanner.ScanStep
import app.pwhs.core.domain.scanner.ScannerProviderId
import app.pwhs.core.domain.scanner.ScannerVerdict
import app.pwhs.core.domain.scanner.SecurityScanResult
import app.pwhs.core.network.VirusDetecService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import timber.log.Timber

internal object VirusDetecSseWatcher {

    private const val MAX_SSE_ATTEMPTS = 6
    private const val RECONNECT_DELAY_MS = 2_000L

    suspend fun awaitTerminalResult(
        service: VirusDetecService,
        providerId: ScannerProviderId,
        jobId: String,
        sha256: String,
        md5: String,
        metadata: ScanApkMetadata,
        language: String,
        timeoutMillis: Long,
        mapFailure: (errorCode: String?, message: String) -> ScanError,
        onRateLimited: suspend (ScanError) -> Unit,
        emitStep: suspend (ScanStep) -> Unit,
        maxAttempts: Int = MAX_SSE_ATTEMPTS,
        reconnectDelayMs: Long = RECONNECT_DELAY_MS,
        minTimeoutMs: Long = 180_000L,
    ) {
        val effectiveTimeoutMs = timeoutMillis.coerceAtLeast(minTimeoutMs)
        val deadlineMs = System.currentTimeMillis() + effectiveTimeoutMs
        var receivedTerminal = false
        var attempt = 0

        while (!receivedTerminal && System.currentTimeMillis() < deadlineMs && attempt < maxAttempts) {
            attempt++
            try {
                service.watchScanStream(jobId, language).collect { update ->
                    when (update.status) {
                        "COMPLETED" -> {
                            receivedTerminal = true
                            val finalResult = update.report?.toSecurityScanResult(providerId) ?: SecurityScanResult(
                                providerId = providerId,
                                sha256 = sha256,
                                verdict = ScannerVerdict.SAFE,
                            )
                            emitStep(ScanStep.Completed(finalResult))
                        }
                        "FAILED" -> {
                            receivedTerminal = true
                            val err = mapFailure(update.errorCode, update.message)
                            onRateLimited(err)
                            emitStep(ScanStep.Failed(err))
                        }
                        else -> {
                            emitStep(
                                ScanStep.Analyzing(
                                    progressPercent = update.progressPercent,
                                    stageDescription = update.message,
                                ),
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "VirusDetecScanner: SSE stream interrupted (attempt=$attempt)")
            }

            if (!receivedTerminal) {
                val lookupReq = LookupRequest(
                    sha256 = sha256,
                    md5 = md5,
                    packageName = metadata.packageName,
                    certSha256 = metadata.certSha256,
                )
                val report = runCatching {
                    service.lookup(lookupReq, language).getOrNull()?.report
                }.getOrNull()
                if (report != null) {
                    receivedTerminal = true
                    emitStep(ScanStep.Completed(report.toSecurityScanResult(providerId)))
                    break
                }
                if (System.currentTimeMillis() < deadlineMs && attempt < maxAttempts && reconnectDelayMs > 0L) {
                    delay(reconnectDelayMs)
                }
            }
        }

        if (!receivedTerminal) {
            emitStep(
                ScanStep.Failed(
                    ScanError.Timeout(
                        provider = providerId,
                        timeoutMillis = timeoutMillis,
                        message = "Scan timed out waiting for server result",
                    ),
                ),
            )
        }
    }
}
