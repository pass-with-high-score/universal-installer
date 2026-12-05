package app.pwhs.core.network

import app.pwhs.core.domain.model.SignatureStatus
import app.pwhs.core.domain.model.Verdict
import app.pwhs.core.domain.model.toVtResult
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VirusDetecJsonParserTest {

    @Test
    fun parseLookupResponse_fullPhase1Payload_parsesAllFieldsAndPropagatesToReportAndVtResult() {
        val json = JSONObject(
            """
            {
              "cached": true,
              "need_upload": false,
              "share_url": "https://virusdetect.pwhs.app/r/abc123",
              "signature_intel": {
                "status": "VERIFIED_OFFICIAL",
                "developer_label": "WhatsApp LLC",
                "is_critical_protected": true,
                "official_cert_prefixes": ["38a0f7d5", "99bb11cc"]
              },
              "community_trust": {
                "trust_score": 94,
                "verdict_badge": "TRUSTED",
                "install_success_count": 1420,
                "total_flags_count": 3,
                "pro_details": {
                  "install_fail_count": 12,
                  "safe_votes": 88,
                  "flags": {
                    "hidden_ads": 1,
                    "fake_mod": 1,
                    "crash": 1,
                    "malware": 0
                  }
                }
              },
              "report": {
                "sha256": "abc123",
                "package_name": "com.whatsapp",
                "verdict": "SAFE",
                "risk_score": 0
              }
            }
            """.trimIndent()
        )

        val response = VirusDetecJsonParser.parseLookupResponse(json)
        assertTrue(response.cached)
        assertFalse(response.needUpload)
        assertEquals("https://virusdetect.pwhs.app/r/abc123", response.shareUrl)

        val sig = response.signatureIntel
        assertNotNull(sig)
        assertEquals(SignatureStatus.VERIFIED_OFFICIAL, sig?.status)
        assertEquals("WhatsApp LLC", sig?.developerLabel)
        assertTrue(sig?.isCriticalProtected == true)
        assertEquals(listOf("38a0f7d5", "99bb11cc"), sig?.officialCertPrefixes)

        val trust = response.communityTrust
        assertNotNull(trust)
        assertEquals(94, trust?.trustScore)
        assertEquals("TRUSTED", trust?.verdictBadge)
        assertEquals(1420, trust?.installSuccessCount)
        assertEquals(3, trust?.totalFlagsCount)
        assertEquals(12, trust?.proDetails?.installFailCount)
        assertEquals(88, trust?.proDetails?.safeVotes)
        assertEquals(1, trust?.proDetails?.flags?.hiddenAds)
        assertEquals(1, trust?.proDetails?.flags?.fakeMod)
        assertEquals(1, trust?.proDetails?.flags?.crash)
        assertEquals(0, trust?.proDetails?.flags?.malware)

        // Propagated to ScanReport & VtResult
        assertNotNull(response.report)
        assertEquals(response.shareUrl, response.report?.shareUrl)
        assertEquals(sig, response.report?.signatureIntel)
        assertEquals(trust, response.report?.communityTrust)

        val vtResult = response.report!!.toVtResult()
        assertEquals("https://virusdetect.pwhs.app/r/abc123", vtResult.shareUrl)
        assertEquals(SignatureStatus.VERIFIED_OFFICIAL, vtResult.signatureIntel?.status)
        assertEquals(94, vtResult.communityTrust?.trustScore)
    }

    @Test
    fun parseLookupResponse_legacyPayloadWithoutNewFields_backwardCompatible() {
        val json = JSONObject(
            """
            {
              "cached": true,
              "need_upload": false,
              "report": {
                "sha256": "legacy_sha",
                "verdict": "SAFE",
                "risk_score": 0
              }
            }
            """.trimIndent()
        )

        val response = VirusDetecJsonParser.parseLookupResponse(json)
        assertTrue(response.cached)
        assertNull(response.shareUrl)
        assertNull(response.signatureIntel)
        assertNull(response.communityTrust)
        assertEquals("legacy_sha", response.report?.sha256)
    }

    @Test
    fun parseLookupResponse_explicitNullsAndUnknownEnum_safeDefaults() {
        val json = JSONObject(
            """
            {
              "share_url": null,
              "signature_intel": {
                "status": "FUTURE_STATUS_VALUE",
                "developer_label": null
              },
              "community_trust": {
                "trust_score": 50,
                "pro_details": null
              }
            }
            """.trimIndent()
        )

        val response = VirusDetecJsonParser.parseLookupResponse(json)
        assertNull(response.shareUrl)
        assertEquals(SignatureStatus.UNKNOWN, response.signatureIntel?.status)
        assertEquals("", response.signatureIntel?.developerLabel)
        assertEquals(50, response.communityTrust?.trustScore)
        assertNull(response.communityTrust?.proDetails)
    }

    @Test
    fun parseScanHistoryPage_validAndPartialItems_parsesCleanly() {
        val json = JSONObject(
            """
            {
              "items": [
                {
                  "sha256": "h1",
                  "package_name": "com.bank.app",
                  "app_name": "Bank App",
                  "version_name": "3.1.0",
                  "version_code": 30100,
                  "verdict": "MALICIOUS",
                  "risk_score": 92,
                  "signature_status": "CRITICAL_IMPERSONATION",
                  "device_label": "Pixel 9",
                  "scanned_at": "2026-12-05T10:00:00Z"
                },
                "malformed_primitive_ignored",
                {
                  "sha256": "h2"
                }
              ],
              "next_cursor": "cursor_page_2"
            }
            """.trimIndent()
        )

        val page = VirusDetecJsonParser.parseScanHistoryPage(json)
        assertEquals("cursor_page_2", page.nextCursor)
        assertEquals(2, page.items.size)

        val first = page.items[0]
        assertEquals("h1", first.sha256)
        assertEquals("com.bank.app", first.packageName)
        assertEquals(30100L, first.versionCode)
        assertEquals(Verdict.MALICIOUS, first.verdict)
        assertEquals(92, first.riskScore)
        assertEquals(SignatureStatus.CRITICAL_IMPERSONATION, first.signatureStatus)
        assertEquals("Pixel 9", first.deviceLabel)

        val second = page.items[1]
        assertEquals("h2", second.sha256)
        assertEquals(Verdict.SAFE, second.verdict)
        assertEquals(SignatureStatus.UNKNOWN, second.signatureStatus)
    }

    @Test
    fun parseScanHistoryPage_emptyJson_returnsEmptyListAndNullCursor() {
        val page = VirusDetecJsonParser.parseScanHistoryPage(JSONObject())
        assertTrue(page.items.isEmpty())
        assertNull(page.nextCursor)
    }
}
