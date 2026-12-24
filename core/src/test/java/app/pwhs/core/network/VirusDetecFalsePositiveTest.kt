package app.pwhs.core.network

import app.pwhs.core.domain.model.FalsePositiveRequest
import app.pwhs.core.domain.model.FalsePositiveSampleUpload
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

class VirusDetecFalsePositiveTest {

    private val sha256 = "a".repeat(64)
    private val md5Upper = "0123456789ABCDEF0123456789ABCDEF"
    private val certSha256Colon = List(32) { "AB" }.joinToString(":")
    private val certSha1Colon = List(20) { "CD" }.joinToString(":")

    @Test
    fun buildFalsePositivePayload_serializesAllFieldsAndNormalizesHex() {
        val req = FalsePositiveRequest(
            sha256 = sha256,
            md5 = md5Upper,
            packageName = "com.example.app",
            appName = "Example",
            reason = "Official open-source build",
            contactEmail = "dev@example.com",
            category = "open_source",
            sourceUrl = "https://github.com/example/app",
            installSource = "com.android.vending",
            certSha256 = certSha256Colon,
            certSha1 = certSha1Colon,
            certSubject = "CN=Example, O=Example Org",
            versionName = "1.2.3",
            versionCode = 123L,
            fileSize = 12345678L,
            verdict = "malicious",
            riskScore = 0,
            triggeredRules = listOf("RULE_A", " RULE_A ", "RULE_B", ""),
        )

        val json = buildFalsePositivePayload(req)

        assertEquals(sha256, json.getString("sha256"))
        assertEquals(md5Upper.lowercase(), json.getString("md5"))
        assertEquals("com.example.app", json.getString("package_name"))
        assertEquals("Example", json.getString("app_name"))
        assertEquals("Official open-source build", json.getString("reason"))
        assertEquals("dev@example.com", json.getString("contact_email"))
        assertEquals("open_source", json.getString("category"))
        assertEquals("https://github.com/example/app", json.getString("source_url"))
        assertEquals("com.android.vending", json.getString("install_source"))
        assertEquals("ab".repeat(32), json.getString("cert_sha256"))
        assertEquals("cd".repeat(20), json.getString("cert_sha1"))
        assertEquals("CN=Example, O=Example Org", json.getString("cert_subject"))
        assertEquals("1.2.3", json.getString("version_name"))
        assertEquals(123L, json.getLong("version_code"))
        assertEquals(12345678L, json.getLong("file_size"))
        assertEquals("MALICIOUS", json.getString("verdict"))
        assertTrue(json.has("risk_score"))
        assertEquals(0, json.getInt("risk_score"))

        val rules = json.getJSONArray("triggered_rules")
        assertEquals(2, rules.length())
        assertEquals("RULE_A", rules.getString(0))
        assertEquals("RULE_B", rules.getString(1))
    }

    @Test
    fun buildFalsePositivePayload_omitsInvalidHexAndNullRiskScore() {
        val req = FalsePositiveRequest(
            sha256 = sha256,
            md5 = "not-a-valid-md5",
            certSha256 = "short",
            certSha1 = "zz".repeat(20),
            reason = "Valid reason",
            riskScore = null,
            versionCode = 0L,
            fileSize = 0L,
        )

        val json = buildFalsePositivePayload(req)

        assertFalse(json.has("md5"))
        assertFalse(json.has("cert_sha256"))
        assertFalse(json.has("cert_sha1"))
        assertFalse(json.has("risk_score"))
        assertFalse(json.has("version_code"))
        assertFalse(json.has("file_size"))
        assertFalse(json.has("triggered_rules"))
    }

    @Test
    fun parseFalsePositiveResponse_parsesSampleUploadOffer() {
        val noUpload = parseFalsePositiveResponse(
            JSONObject(
                """
                {
                  "status": "success",
                  "message": "Recorded",
                  "report_id": "rep-1",
                  "sha256": "$sha256",
                  "need_sample_upload": false
                }
                """.trimIndent(),
            ),
        )
        assertFalse(noUpload.needSampleUpload)
        assertNull(noUpload.sampleUpload)
        assertEquals("rep-1", noUpload.reportId)

        val withUpload = parseFalsePositiveResponse(
            JSONObject(
                """
                {
                  "status": "success",
                  "report_id": "rep-2",
                  "sha256": "$sha256",
                  "need_sample_upload": true,
                  "sample_upload": {
                    "url": "https://abc.r2.cloudflarestorage.com/fp-samples/$sha256.apk?X-Amz-Signature=sig",
                    "method": "PUT",
                    "content_type": "application/vnd.android.package-archive",
                    "expires_in_seconds": 600,
                    "max_bytes": 157286400,
                    "confirm_url": "https://virusdetect.pwhs.app/api/v1/reports/false-positive/rep-2/sample-uploaded"
                  }
                }
                """.trimIndent(),
            ),
        )
        assertTrue(withUpload.needSampleUpload)
        val offer = withUpload.sampleUpload
        assertNotNull(offer)
        assertEquals("PUT", offer?.method)
        assertEquals("application/vnd.android.package-archive", offer?.contentType)
        assertEquals(600, offer?.expiresInSeconds)
        assertEquals(157286400L, offer?.maxBytes)
        assertEquals(
            "https://virusdetect.pwhs.app/api/v1/reports/false-positive/rep-2/sample-uploaded",
            offer?.confirmUrl,
        )
    }

    @Test
    fun isBackendDirectUrl_distinguishesBackendHostsFromPresignedR2() {
        val primary = VirusDetecService.PRIMARY_BASE_URL
        val fallback = VirusDetecService.FALLBACK_BASE_URL

        assertTrue(isBackendDirectUrl("$primary/api/v1/reports/false-positive/r1/sample", primary, fallback))
        assertTrue(isBackendDirectUrl("$fallback/api/v1/reports/false-positive/r1/sample", primary, fallback))
        assertFalse(
            isBackendDirectUrl(
                "https://abc.r2.cloudflarestorage.com/fp-samples/$sha256.apk?X-Amz-Signature=123",
                primary,
                fallback,
            ),
        )
    }

    @Test
    fun uploadFalsePositiveSample_presignedOmitsApiKeyAndConfirmIncludesApiKey() = runBlocking {
        val payloadBytes = "PK\u0003\u0004fake-apk-bytes".toByteArray()
        val tempApk = File.createTempFile("fp_presigned_", ".apk").apply {
            writeBytes(payloadBytes)
            deleteOnExit()
        }

        var putApiKey: String? = "UNSET"
        var putContentType: String? = null
        var receivedBytes: ByteArray? = null
        var confirmApiKey: String? = null
        var confirmMethod: String? = null

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/r2/sample.apk") { exchange ->
            putApiKey = exchange.requestHeaders.getFirst("X-API-Key")
            putContentType = exchange.requestHeaders.getFirst("Content-Type")
            receivedBytes = exchange.requestBody.readBytes()
            exchange.sendResponseHeaders(200, -1)
            exchange.close()
        }
        server.createContext("/api/v1/reports/false-positive/r1/sample-uploaded") { exchange ->
            confirmMethod = exchange.requestMethod
            confirmApiKey = exchange.requestHeaders.getFirst("X-API-Key")
            val body = """{"status":"ok"}""".toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val port = server.address.port
            val helper = VirusDetecHttpHelper(
                baseUrl = VirusDetecService.PRIMARY_BASE_URL,
                fallbackBaseUrl = VirusDetecService.FALLBACK_BASE_URL,
                apiKey = "test_key_123",
            )
            var confirmingCalled = false
            val res = uploadFalsePositiveSampleWithHelper(
                httpHelper = helper,
                sampleUpload = FalsePositiveSampleUpload(
                    url = "http://127.0.0.1:$port/r2/sample.apk?X-Amz-Signature=sig",
                    contentType = "application/vnd.android.package-archive",
                    maxBytes = 1024L,
                    confirmUrl = "http://127.0.0.1:$port/api/v1/reports/false-positive/r1/sample-uploaded",
                ),
                reportId = "r1",
                file = tempApk,
                language = "en",
                onConfirming = { confirmingCalled = true },
            )
            assertTrue(res.isSuccess)
            assertNull("Presigned PUT must NOT include X-API-Key", putApiKey)
            assertEquals("application/vnd.android.package-archive", putContentType)
            assertArrayEquals(payloadBytes, receivedBytes)
            assertTrue(confirmingCalled)
            assertEquals("POST", confirmMethod)
            assertEquals("test_key_123", confirmApiKey)
        } finally {
            server.stop(0)
            tempApk.delete()
        }
    }

    @Test
    fun uploadFalsePositiveSample_directBackendIncludesApiKeyOnPutAndConfirm() = runBlocking {
        val tempApk = File.createTempFile("fp_direct_", ".apk").apply {
            writeBytes("PK\u0003\u0004direct".toByteArray())
            deleteOnExit()
        }

        var putApiKey: String? = null
        var putContentType: String? = null
        var confirmApiKey: String? = null

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/v1/reports/false-positive/r2/sample") { exchange ->
            putApiKey = exchange.requestHeaders.getFirst("X-API-Key")
            putContentType = exchange.requestHeaders.getFirst("Content-Type")
            exchange.requestBody.readBytes()
            exchange.sendResponseHeaders(200, -1)
            exchange.close()
        }
        server.createContext("/api/v1/reports/false-positive/r2/sample-uploaded") { exchange ->
            confirmApiKey = exchange.requestHeaders.getFirst("X-API-Key")
            val body = """{"status":"ok"}""".toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val port = server.address.port
            val base = "http://127.0.0.1:$port"
            val helper = VirusDetecHttpHelper(
                baseUrl = base,
                fallbackBaseUrl = base,
                apiKey = "direct_key_456",
            )
            val res = uploadFalsePositiveSampleWithHelper(
                httpHelper = helper,
                sampleUpload = FalsePositiveSampleUpload(
                    url = "$base/api/v1/reports/false-positive/r2/sample",
                    contentType = "application/vnd.android.package-archive",
                    maxBytes = 1024L,
                    confirmUrl = "$base/api/v1/reports/false-positive/r2/sample-uploaded",
                ),
                reportId = "r2",
                file = tempApk,
                language = "en",
            )
            assertTrue(res.isSuccess)
            assertEquals("direct_key_456", putApiKey)
            assertEquals("application/vnd.android.package-archive", putContentType)
            assertEquals("direct_key_456", confirmApiKey)
        } finally {
            server.stop(0)
            tempApk.delete()
        }
    }

    @Test
    fun uploadFalsePositiveSample_oversizeFailsWithoutHttpCall() = runBlocking {
        val tempApk = File.createTempFile("fp_big_", ".apk").apply {
            writeBytes("0123456789".toByteArray())
            deleteOnExit()
        }
        val hits = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            hits.incrementAndGet()
            exchange.sendResponseHeaders(200, -1)
            exchange.close()
        }
        server.start()
        try {
            val port = server.address.port
            val helper = VirusDetecHttpHelper(
                baseUrl = VirusDetecService.PRIMARY_BASE_URL,
                fallbackBaseUrl = VirusDetecService.FALLBACK_BASE_URL,
                apiKey = "key",
            )
            val res = uploadFalsePositiveSampleWithHelper(
                httpHelper = helper,
                sampleUpload = FalsePositiveSampleUpload(
                    url = "http://127.0.0.1:$port/r2/big.apk",
                    maxBytes = 4L,
                ),
                reportId = "r3",
                file = tempApk,
                language = "en",
            )
            assertTrue(res.isFailure)
            assertEquals(0, hits.get())
        } finally {
            server.stop(0)
            tempApk.delete()
        }
    }
}
