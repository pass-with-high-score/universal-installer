package app.pwhs.core.domain.scanner

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.net.createTestUri
import app.pwhs.core.domain.model.Finding
import app.pwhs.core.domain.model.LookupRequest
import app.pwhs.core.domain.model.LookupResponse
import app.pwhs.core.domain.model.ScanReport
import app.pwhs.core.domain.model.ScanStepUpdate
import app.pwhs.core.domain.model.SeverityLevel
import app.pwhs.core.domain.model.UploadTicketResponse
import app.pwhs.core.domain.model.Verdict
import app.pwhs.core.domain.scanner.impl.VirusDetecScanner
import app.pwhs.core.domain.scanner.impl.VirusDetecSseWatcher
import app.pwhs.core.network.VirusDetecService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VirusDetecScannerTest {

    private val context = FakeContext()
    private val fakeUri = createTestUri("content://app.pwhs/test.apk")

    @Test
    fun capabilities_areConfiguredCorrectly() {
        val scanner = VirusDetecScanner()

        assertEquals(ScannerProviderId.VIRUSDETEC, scanner.providerId)
        assertTrue(scanner.capabilities.supportsHashLookup)
        assertTrue(scanner.capabilities.supportsBinaryUpload)
        assertTrue(scanner.capabilities.requiresNetwork)
        assertEquals(650L * 1024 * 1024, scanner.capabilities.maxFileSizeBytes)
    }

    @Test
    fun isConfigured_alwaysReturnsTrue() = runBlocking {
        val scanner = VirusDetecScanner()
        assertTrue(scanner.isConfigured(context))
    }

    @Test
    fun scanApk_fileTooLarge_emitsFailedImmediately() = runBlocking {
        val scanner = VirusDetecScanner()
        val metadata = ScanApkMetadata(
            sha256 = "test_large_sha256",
            fileSizeBytes = 700L * 1024 * 1024, // 700MB > 650MB
        )

        val steps = scanner.scanApk(context, fakeUri, "large.apk", metadata).toList()

        assertEquals(1, steps.size)
        assertTrue(steps[0] is ScanStep.Failed)
        val failed = steps[0] as ScanStep.Failed
        assertTrue(failed.error is ScanError.FileTooLarge)
        val fileTooLarge = failed.error as ScanError.FileTooLarge
        assertEquals(ScannerProviderId.VIRUSDETEC, fileTooLarge.provider)
        assertEquals(700L * 1024 * 1024, fileTooLarge.fileSizeBytes)
        assertEquals(650L * 1024 * 1024, fileTooLarge.maxSizeBytes)
        assertTrue(fileTooLarge.isEligibleForFallback())
    }

    @Test
    fun scanApk_blankHashWithEmptyUri_emitsHashingAndFails() = runBlocking {
        val scanner = VirusDetecScanner()
        val metadata = ScanApkMetadata(
            sha256 = "", // triggers hash computation attempt
            fileSizeBytes = 10L * 1024 * 1024,
        )

        val steps = scanner.scanApk(context, fakeUri, "test.apk", metadata).toList()

        assertTrue(steps.first() is ScanStep.Hashing)
        assertTrue(steps.last() is ScanStep.Failed)
        val failed = steps.last() as ScanStep.Failed
        assertTrue(failed.error is ScanError.Generic)
    }

    @Test
    fun toSecurityScanResult_mapsReportCorrectly() {
        val report = ScanReport(
            sha256 = "report_hash_1",
            verdict = Verdict.RISKWARE,
            riskScore = 45,
            findings = listOf(
                Finding(
                    scanner = "vd",
                    ruleId = "rule_sms",
                    severity = SeverityLevel.MEDIUM,
                    scoreImpact = 20,
                    title = "SMS Permission",
                    description = "Can send SMS messages",
                )
            ),
        )

        val result = report.toSecurityScanResult(providerId = ScannerProviderId.VIRUSDETEC)

        assertEquals(ScannerProviderId.VIRUSDETEC, result.providerId)
        assertEquals("report_hash_1", result.sha256)
        assertEquals(ScannerVerdict.RISKWARE, result.verdict)
        assertEquals(45, result.riskScore)
        assertEquals(1, result.findings.size)
        assertEquals(ScannerSeverity.MEDIUM, result.findings[0].severity)
        assertEquals("SMS Permission", result.findings[0].title)
    }

    private class FakeVirusDetecService : VirusDetecService() {
        var lastLookupRequest: LookupRequest? = null
        var lookupResult: Result<LookupResponse> = Result.success(LookupResponse(cached = false, needUpload = true))
        var uploadTicketResult: Result<UploadTicketResponse> = Result.success(UploadTicketResponse("job1", "https://upload.url"))
        var startScanResult: Result<String> = Result.success("STARTED")
        var streamResponses: MutableList<Flow<ScanStepUpdate>> = mutableListOf()

        override suspend fun lookup(request: LookupRequest, language: String): Result<LookupResponse> {
            lastLookupRequest = request
            return lookupResult
        }
        override suspend fun createUploadTicket(sha256: String, fileSize: Long, language: String): Result<UploadTicketResponse> = uploadTicketResult
        override suspend fun uploadBinary(uploadUrl: String, file: File, onProgress: (Int) -> Unit): Result<Unit> = Result.success(Unit)
        override suspend fun startScan(jobId: String, language: String, appName: String): Result<String> = startScanResult
        override fun watchScanStream(jobId: String, language: String): Flow<ScanStepUpdate> {
            return if (streamResponses.isNotEmpty()) streamResponses.removeAt(0) else flowOf()
        }
    }

    @Test
    fun testLookupHash_forwardsMd5ToLookupRequest() = runBlocking {
        val fakeService = FakeVirusDetecService()
        val scanner = VirusDetecScanner(service = fakeService)
        val md5 = "5d41402abc4b2a76b9719d911017c592"

        scanner.lookupHash(context, "hash123", ScanApkMetadata(sha256 = "hash123", md5 = md5))

        assertEquals(md5, fakeService.lastLookupRequest?.md5)
    }

    @Test
    fun testBuildLookupPayload_normalizesValidMd5AndOmitsInvalid() {
        val service = VirusDetecService()

        val validPayload = service.buildLookupPayload(
            LookupRequest(sha256 = "abc", md5 = "  5D41402ABC4B2A76B9719D911017C592 \n"),
        )
        assertEquals("5d41402abc4b2a76b9719d911017c592", validPayload.getString("md5"))

        val blankPayload = service.buildLookupPayload(LookupRequest(sha256 = "abc", md5 = "   "))
        assertTrue(!blankPayload.has("md5"))

        val shortPayload = service.buildLookupPayload(LookupRequest(sha256 = "abc", md5 = "1234abcd"))
        assertTrue(!shortPayload.has("md5"))

        val badCharsPayload = service.buildLookupPayload(
            LookupRequest(sha256 = "abc", md5 = "5d41402abc4b2a76b9719d911017c59z"),
        )
        assertTrue(!badCharsPayload.has("md5"))
    }

    @Test
    fun testComputeHashes_returnsExpectedSha256AndMd5() = runBlocking {
        val service = VirusDetecService()
        val hashes = service.computeHashes("hello".toByteArray().inputStream())

        assertEquals("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824", hashes.sha256)
        assertEquals("5d41402abc4b2a76b9719d911017c592", hashes.md5)
    }

    @Test
    fun testLookupHash_malformedJsonResponse_mapsToGenericError() = runBlocking {
        val fakeService = FakeVirusDetecService()
        fakeService.lookupResult = Result.failure(org.json.JSONException("Value <truncated> at 0 of "))
        val scanner = VirusDetecScanner(service = fakeService)

        val result = scanner.lookupHash(context, "hash123", ScanApkMetadata(sha256 = "hash123"))

        assertTrue(result.isFailure)
        val ex = result.exceptionOrNull()
        assertTrue(ex is VirusDetecScanner.ScanErrorException)
        val scanError = (ex as VirusDetecScanner.ScanErrorException).error
        assertTrue(scanError is ScanError.Generic)
        assertEquals(ScannerProviderId.VIRUSDETEC, scanError.provider)
    }

    @Test
    fun testScanApk_lookupHashFailsWithMalformedJson_emitsFailed() = runBlocking {
        val fakeService = FakeVirusDetecService()
        fakeService.lookupResult = Result.failure(org.json.JSONException("Corrupted JSON payload"))
        val scanner = VirusDetecScanner(service = fakeService)
        val metadata = ScanApkMetadata(sha256 = "hash123", fileSizeBytes = 1000L)

        val steps = scanner.scanApk(context, fakeUri, "test.apk", metadata).toList()

        assertTrue(steps.any { it is ScanStep.LookupCache })
        assertTrue(steps.last() is ScanStep.Failed)
        val failed = steps.last() as ScanStep.Failed
        assertTrue(failed.error is ScanError.Generic)
        assertEquals(ScannerProviderId.VIRUSDETEC, failed.error.provider)
    }

    @Test
    fun testParseScanReport_truncatedAndMalformedJson_handlesMissingFieldsGracefully() {
        val service = VirusDetecService()

        // Empty JSON object
        val emptyReport = service.parseScanReport(org.json.JSONObject("{}"))
        assertEquals("", emptyReport.sha256)
        assertEquals(Verdict.SAFE, emptyReport.verdict)
        assertEquals(0, emptyReport.riskScore)
        assertTrue(emptyReport.findings.isEmpty())
        assertTrue(emptyReport.dexHashes.isEmpty())

        // JSON with missing fields in findings
        val jsonWithIncompleteFinding = org.json.JSONObject("""
            {
                "sha256": "partial_sha",
                "findings": [
                    { "title": "Missing severity finding", "score_impact": 15 }
                ]
            }
        """.trimIndent())
        val partialReport = service.parseScanReport(jsonWithIncompleteFinding)
        assertEquals("partial_sha", partialReport.sha256)
        assertEquals(1, partialReport.findings.size)
        assertEquals(SeverityLevel.INFO, partialReport.findings[0].severity)
        assertEquals("Missing severity finding", partialReport.findings[0].title)
    }

    @Test
    fun testParseScanStepUpdate_corruptedFields_handlesSafely() {
        val service = VirusDetecService()

        val emptyUpdate = service.parseScanStepUpdate(org.json.JSONObject("{}"))
        assertEquals("", emptyUpdate.jobId)
        assertEquals("", emptyUpdate.status)
        assertEquals(0, emptyUpdate.progressPercent)
        assertNull(emptyUpdate.errorCode)
        assertNull(emptyUpdate.report)

        val validUpdateJson = org.json.JSONObject("""
            {
                "job_id": "job_123",
                "status": "ANALYZING",
                "progress_percent": 60,
                "message": "Analyzing DEX bytecode"
            }
        """.trimIndent())
        val update = service.parseScanStepUpdate(validUpdateJson)
        assertEquals("job_123", update.jobId)
        assertEquals("ANALYZING", update.status)
        assertEquals(60, update.progressPercent)
        assertEquals("Analyzing DEX bytecode", update.message)
    }

    @Test
    fun testParseSseLine_corruptedAndMalformedLines_skippedWithoutCrashing() {
        val service = VirusDetecService()

        // 1. Non-data lines (ping, comments) should be skipped
        assertNull(service.parseSseLine(": ping heartbeat"))
        assertNull(service.parseSseLine("event: keepalive"))

        // 2. Empty data lines
        assertNull(service.parseSseLine("data:"))
        assertNull(service.parseSseLine("data: {}"))

        // 3. Corrupted / truncated JSON lines should be safely skipped without throwing
        assertNull(service.parseSseLine("data: {corrupted json [[[ missing brackets"))
        assertNull(service.parseSseLine("data: null"))
        assertNull(service.parseSseLine("data: \"just a raw string\""))

        // 4. Valid progress SSE event
        val progressUpdate = service.parseSseLine("""data: {"status":"ANALYZING","progress_percent":75,"message":"Engine checks"}""")
        assertNotNull(progressUpdate)
        assertEquals("ANALYZING", progressUpdate?.status)
        assertEquals(75, progressUpdate?.progressPercent)

        // 5. Valid terminal SSE event
        val completedUpdate = service.parseSseLine("""data: {"status":"COMPLETED","report":{"sha256":"done_sha","verdict":"SAFE","risk_score":0}}""")
        assertNotNull(completedUpdate)
        assertEquals("COMPLETED", completedUpdate?.status)
        assertEquals(Verdict.SAFE, completedUpdate?.report?.verdict)
    }

    @Test
    fun testSseWatcher_sseClosesEarlyWithoutTerminal_recoversViaLookupFallback() = runBlocking {
        val fakeService = FakeVirusDetecService()
        fakeService.streamResponses.add(
            flowOf(ScanStepUpdate(jobId = "job1", status = "ANALYZING", progressPercent = 80, message = "Running DEX scan")),
        )
        fakeService.lookupResult = Result.success(
            LookupResponse(
                cached = true,
                needUpload = false,
                report = ScanReport(sha256 = "done_sha", verdict = Verdict.SAFE, riskScore = 0),
            ),
        )
        val emitted = mutableListOf<ScanStep>()

        VirusDetecSseWatcher.awaitTerminalResult(
            service = fakeService,
            providerId = ScannerProviderId.VIRUSDETEC,
            jobId = "job1",
            sha256 = "done_sha",
            md5 = "",
            metadata = ScanApkMetadata(sha256 = "done_sha"),
            language = "en",
            timeoutMillis = 5_000L,
            mapFailure = { _, msg -> ScanError.Generic(ScannerProviderId.VIRUSDETEC, msg) },
            onRateLimited = {},
            emitStep = { emitted.add(it) },
            maxAttempts = 3,
            reconnectDelayMs = 0L,
            minTimeoutMs = 1_000L,
        )

        assertTrue(emitted.any { it is ScanStep.Analyzing })
        assertTrue(emitted.last() is ScanStep.Completed)
        assertEquals("done_sha", (emitted.last() as ScanStep.Completed).result.sha256)
    }

    @Test
    fun testSseWatcher_sseClosesEarlyRepeatedly_emitsTimeoutInsteadOfSilentHang() = runBlocking {
        val fakeService = FakeVirusDetecService()
        fakeService.streamResponses.add(flowOf(ScanStepUpdate(jobId = "job2", status = "ANALYZING", progressPercent = 40, message = "Still scanning")))
        fakeService.streamResponses.add(flowOf(ScanStepUpdate(jobId = "job2", status = "ANALYZING", progressPercent = 60, message = "Still scanning")))
        fakeService.lookupResult = Result.success(LookupResponse(cached = false, needUpload = true, report = null))
        val emitted = mutableListOf<ScanStep>()

        VirusDetecSseWatcher.awaitTerminalResult(
            service = fakeService,
            providerId = ScannerProviderId.VIRUSDETEC,
            jobId = "job2",
            sha256 = "pending_sha",
            md5 = "",
            metadata = ScanApkMetadata(sha256 = "pending_sha"),
            language = "en",
            timeoutMillis = 500L,
            mapFailure = { _, msg -> ScanError.Generic(ScannerProviderId.VIRUSDETEC, msg) },
            onRateLimited = {},
            emitStep = { emitted.add(it) },
            maxAttempts = 2,
            reconnectDelayMs = 0L,
            minTimeoutMs = 500L,
        )

        assertTrue(emitted.last() is ScanStep.Failed)
        assertTrue((emitted.last() as ScanStep.Failed).error is ScanError.Timeout)
    }
}
