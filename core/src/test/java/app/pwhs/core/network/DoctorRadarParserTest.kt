package app.pwhs.core.network

import app.pwhs.core.network.intel.DoctorAction
import app.pwhs.core.network.intel.DoctorRadarJsonParser
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DoctorRadarParserTest {

    @Test
    fun parseDiagnoseResponse_proAndFreeAndUnknownAction_parsesDefensively() {
        val proJson = JSONObject(
            """
            {
              "error_code": "INSTALL_FAILED_DEPRECATED_SDK_VERSION",
              "title": "App targets an older Android version",
              "plain_explanation": "Android 14+ blocks apps targeting below SDK 23.",
              "community_occurrence_pct": 67.6,
              "pro_remediation": {
                "recommended_action": "ENABLE_SHIZUKU_BYPASS_LOW_TARGET_SDK",
                "steps": [
                  "Enable Shizuku bypass flag",
                  "Retry installation"
                ]
              }
            }
            """.trimIndent()
        )
        val pro = DoctorRadarJsonParser.parseDiagnoseResponse(proJson)
        assertEquals("INSTALL_FAILED_DEPRECATED_SDK_VERSION", pro.errorCode)
        assertEquals(68, pro.communityOccurrencePct)
        assertNotNull(pro.proRemediation)
        assertEquals(DoctorAction.ENABLE_SHIZUKU_BYPASS_LOW_TARGET_SDK, pro.proRemediation?.recommendedAction)
        assertEquals(2, pro.proRemediation?.steps?.size)

        val freeJson = JSONObject(
            """
            {
              "error_code": "INSTALL_FAILED_UPDATE_INCOMPATIBLE",
              "title": "Signature mismatch",
              "plain_explanation": "Existing app signed with a different certificate.",
              "community_occurrence_pct": 42,
              "pro_remediation": null
            }
            """.trimIndent()
        )
        val free = DoctorRadarJsonParser.parseDiagnoseResponse(freeJson)
        assertEquals(42, free.communityOccurrencePct)
        assertNull(free.proRemediation)

        val unknownAction = DoctorAction.fromString("SOME_FUTURE_ACTION")
        assertEquals(DoctorAction.NONE, unknownAction)
        assertEquals(DoctorAction.STRIP_INCOMPATIBLE_ABI_SPLITS, DoctorAction.fromString("strip_incompatible_abi_splits"))
    }

    @Test
    fun parseRadarCheckBody_wrappedObjectArrayAndEmpty_parsesSafely() {
        val wrapped = DoctorRadarJsonParser.parseRadarCheckBody(
            """
            {
              "updates": [
                {
                  "package_name": "org.videolan.vlc",
                  "current_version_code": 130500,
                  "latest_version_code": 130600,
                  "latest_version_name": "3.6.0",
                  "cert_matches_installed": true,
                  "verified_official": true,
                  "has_unofficial_newer_mod": false,
                  "seen_devices_count": 312,
                  "updated_at": "2026-12-04T09:00:00Z"
                },
                {
                  "package_name": ""
                }
              ]
            }
            """.trimIndent()
        )
        assertEquals(1, wrapped.size)
        val item = wrapped[0]
        assertEquals("org.videolan.vlc", item.packageName)
        assertEquals(130500L, item.currentVersionCode)
        assertEquals(130600L, item.latestVersionCode)
        assertEquals("3.6.0", item.latestVersionName)
        assertTrue(item.certMatchesInstalled)
        assertTrue(item.verifiedOfficial)
        assertFalse(item.hasUnofficialNewerMod)
        assertEquals(312, item.seenDevicesCount)

        val topLevelArray = DoctorRadarJsonParser.parseRadarCheckBody(
            """[{"package_name":"com.mod.app","latest_version_code":20,"has_unofficial_newer_mod":true}]"""
        )
        assertEquals(1, topLevelArray.size)
        assertTrue(topLevelArray[0].hasUnofficialNewerMod)

        assertTrue(DoctorRadarJsonParser.parseRadarCheckBody("").isEmpty())
        assertTrue(DoctorRadarJsonParser.parseRadarCheckBody("{}").isEmpty())
    }
}
