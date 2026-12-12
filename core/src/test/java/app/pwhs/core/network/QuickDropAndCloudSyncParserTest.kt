package app.pwhs.core.network

import app.pwhs.core.domain.model.SignatureStatus
import app.pwhs.core.domain.model.Verdict
import app.pwhs.core.network.drop.DropInitResponse
import app.pwhs.core.network.drop.QuickDropJsonParser
import app.pwhs.core.network.sync.CloudSyncJsonParser
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickDropAndCloudSyncParserTest {

    @Test
    fun parseDropInitResponse_singlePutAndMultipart_parsesCorrectly() {
        val singleJson = JSONObject(
            """
            {
              "drop_id": "drop_single_1",
              "pin_code": "482915",
              "upload_mode": "SINGLE_PUT",
              "upload_url": "https://r2.example.com/put/1",
              "expires_in_seconds": 900
            }
            """.trimIndent()
        )
        val single = QuickDropJsonParser.parseInitResponse(singleJson)
        assertEquals("drop_single_1", single.dropId)
        assertEquals("482915", single.pinCode)
        assertFalse(single.isMultipart)
        assertEquals("https://r2.example.com/put/1", single.uploadUrl)
        assertNull(single.multipart)

        val multiJson = JSONObject(
            """
            {
              "drop_id": "drop_multi_2",
              "pin_code": "771029",
              "upload_mode": "MULTIPART",
              "part_size_bytes": 52428800,
              "multipart": {
                "upload_id": "mp_123",
                "part_urls": [
                  { "part_number": 1, "url": "https://r2.example.com/part/1" },
                  { "part_number": 2, "url": "https://r2.example.com/part/2" }
                ]
              },
              "expires_in_seconds": 1200
            }
            """.trimIndent()
        )
        val multi = QuickDropJsonParser.parseInitResponse(multiJson)
        assertTrue(multi.isMultipart)
        assertEquals(DropInitResponse.UPLOAD_MODE_MULTIPART, multi.uploadMode)
        assertEquals(52_428_800L, multi.partSizeBytes)
        assertEquals("mp_123", multi.multipart?.uploadId)
        assertEquals(2, multi.multipart?.partUrls?.size)
        assertEquals(2, multi.multipart?.partUrls?.get(1)?.partNumber)
        assertNull(multi.quota)
    }

    @Test
    fun parseDropQuota_standaloneAndInitEmbedded_parsesCorrectly() {
        val proQuotaJson = JSONObject(
            """
            {
              "success": true,
              "tier": "PURCHASED_PRO",
              "scope": "account",
              "max_drops": 30,
              "used_drops": 4,
              "remaining_drops": 26,
              "window_seconds": 86400,
              "max_active_drops": 2,
              "active_drops": 1,
              "max_file_bytes": 2147483648,
              "max_daily_bytes": 16106127360,
              "used_bytes": 104857600,
              "remaining_bytes": 16001269760
            }
            """.trimIndent()
        )
        val proQuota = QuickDropJsonParser.parseQuota(proQuotaJson)
        assertEquals("PURCHASED_PRO", proQuota.tier)
        assertEquals("account", proQuota.scope)
        assertEquals(30, proQuota.maxDrops)
        assertEquals(4, proQuota.usedDrops)
        assertEquals(26, proQuota.remainingDrops)
        assertEquals(86_400L, proQuota.windowSeconds)
        assertFalse(proQuota.isWeeklyWindow)
        assertTrue(proQuota.hasDailyByteCap)
        assertEquals(2, proQuota.maxActiveDrops)
        assertEquals(1, proQuota.activeDrops)
        assertEquals(2_147_483_648L, proQuota.maxFileBytes)
        assertEquals(16_106_127_360L, proQuota.maxDailyBytes)
        assertEquals(104_857_600L, proQuota.usedBytes)
        assertEquals(16_001_269_760L, proQuota.remainingBytes)

        val initWithFreeQuotaJson = JSONObject(
            """
            {
              "drop_id": "drop_free_1",
              "pin_code": "482915",
              "upload_mode": "SINGLE_PUT",
              "upload_url": "https://r2.example.com/put/free",
              "expires_in_seconds": 900,
              "quota": {
                "tier": "FREE",
                "scope": "device",
                "max_drops": 2,
                "used_drops": 1,
                "remaining_drops": 1,
                "window_seconds": 604800,
                "max_active_drops": 1,
                "active_drops": 1,
                "max_file_bytes": 52428800,
                "max_daily_bytes": 0,
                "used_bytes": 12582912,
                "remaining_bytes": 0
              }
            }
            """.trimIndent()
        )
        val initResp = QuickDropJsonParser.parseInitResponse(initWithFreeQuotaJson)
        val freeQuota = initResp.quota
        assertNotNull(freeQuota)
        assertEquals("FREE", freeQuota!!.tier)
        assertEquals("device", freeQuota.scope)
        assertEquals(2, freeQuota.maxDrops)
        assertEquals(1, freeQuota.remainingDrops)
        assertTrue(freeQuota.isWeeklyWindow)
        assertFalse(freeQuota.hasDailyByteCap)
        assertEquals(52_428_800L, freeQuota.maxFileBytes)
    }

    @Test
    fun parseDropResolveResponse_withAndWithoutIntel_parsesSafely() {
        val fullJson = JSONObject(
            """
            {
              "drop_id": "drop_1",
              "file_name": "game.xapk",
              "file_size": 1500000000,
              "sha256": "deadbeef",
              "package_name": "com.example.game",
              "app_name": "Example Game",
              "version_name": "2.0",
              "download_url": "https://r2.example.com/get/1",
              "expires_in_seconds": 600,
              "verdict": "SAFE",
              "signature_intel": {
                "status": "MODIFIED_UNOFFICIAL",
                "developer_label": "Example Studio"
              }
            }
            """.trimIndent()
        )
        val resolved = QuickDropJsonParser.parseResolveResponse(fullJson)
        assertEquals("drop_1", resolved.dropId)
        assertEquals(1_500_000_000L, resolved.fileSize)
        assertEquals(Verdict.SAFE, resolved.verdict)
        assertEquals(SignatureStatus.MODIFIED_UNOFFICIAL, resolved.signatureIntel?.status)

        val minimal = QuickDropJsonParser.parseResolveResponse(JSONObject())
        assertEquals("", minimal.dropId)
        assertNull(minimal.verdict)
        assertNull(minimal.signatureIntel)
    }

    @Test
    fun computePartSlice_exactMultiplesRemainderAnd2GbOverflowSafety() {
        val partSize = 50L * 1024 * 1024 // 50 MiB

        // 120 MiB -> 3 parts: 50 MiB, 50 MiB, 20 MiB
        val total120 = 120L * 1024 * 1024
        val p1 = QuickDropJsonParser.computePartSlice(total120, partSize, 1)
        val p2 = QuickDropJsonParser.computePartSlice(total120, partSize, 2)
        val p3 = QuickDropJsonParser.computePartSlice(total120, partSize, 3)
        val p4PastEof = QuickDropJsonParser.computePartSlice(total120, partSize, 4)

        assertEquals(0L, p1.offset)
        assertEquals(partSize, p1.length)
        assertEquals(partSize, p2.offset)
        assertEquals(partSize, p2.length)
        assertEquals(2 * partSize, p3.offset)
        assertEquals(20L * 1024 * 1024, p3.length)
        assertEquals(0L, p4PastEof.length)

        // Large 2.5 GiB file (exceeds Int.MAX_VALUE) — verify Long offset arithmetic does not overflow
        val total25Gb = 2_684_354_560L // 2.5 GiB
        val part50 = QuickDropJsonParser.computePartSlice(total25Gb, partSize, 50)
        assertEquals(49L * partSize, part50.offset)
        assertTrue(part50.offset > Int.MAX_VALUE)
        assertEquals(partSize, part50.length)
    }

    @Test
    fun parseCloudSyncResponses_allVariantsAndTimestampFormats() {
        val meta = CloudSyncJsonParser.parseVaultMeta(
            JSONObject(
                """
                {
                  "exists": true,
                  "revision": 7,
                  "payload_sha256": "sha_vault",
                  "payload_size_bytes": 42100,
                  "updated_at": "2026-12-05T11:00:00Z",
                  "updated_by_device_name": "Pixel 9 Pro",
                  "app_version": "2.2.0",
                  "tracked_apps_count": 14,
                  "profiles_count": 3
                }
                """.trimIndent()
            )
        )
        assertTrue(meta.exists)
        assertEquals("7", meta.revision)
        assertEquals(42100L, meta.payloadSizeBytes)
        assertEquals(14, meta.trackedAppsCount)
        assertEquals(3, meta.profilesCount)

        // VaultDownloadResponse with JSON object encrypted_envelope
        val dlObj = CloudSyncJsonParser.parseVaultDownload(
            JSONObject(
                """
                {
                  "revision": "8",
                  "encrypted_envelope": { "isEncrypted": true, "ciphertext": "YWJj" },
                  "payload_sha256": "sha_8"
                }
                """.trimIndent()
            )
        )
        assertEquals("8", dlObj.revision)
        assertTrue(dlObj.encryptedEnvelopeJson.contains("\"ciphertext\":\"YWJj\""))

        // PairingClaimResponse with ISO-8601 and epoch seconds
        val claimIso = CloudSyncJsonParser.parsePairingClaim(
            JSONObject(
                """
                {
                  "sync_token": "jwt_sync_1",
                  "expires_at": "2027-01-01T00:00:00Z",
                  "vault_id": "vault_99"
                }
                """.trimIndent()
            )
        )
        assertEquals("jwt_sync_1", claimIso.syncToken)
        assertTrue(claimIso.expiresAt > 1_700_000_000_000L)
        assertEquals("vault_99", claimIso.vaultId)

        val claimSec = CloudSyncJsonParser.parsePairingClaim(
            JSONObject("""{"sync_token":"jwt_2","expires_at":1800000000}""")
        )
        assertEquals(1_800_000_000_000L, claimSec.expiresAt)

        // Linked devices wrapped & unwrapped
        val wrappedDevices = CloudSyncJsonParser.parseLinkedDevicesBody(
            """{"devices":[{"link_id":"l1","device_name":"Shield TV","form_factor":"TV","last_sync_at":"2026-12-05T10:00:00Z"}]}"""
        )
        assertEquals(1, wrappedDevices.size)
        assertEquals("l1", wrappedDevices[0].linkId)
        assertEquals("TV", wrappedDevices[0].formFactor)

        val arrayDevices = CloudSyncJsonParser.parseLinkedDevicesBody(
            """[{"link_id":"l2","device_name":"FOSS Phone","form_factor":"PHONE"}]"""
        )
        assertEquals(1, arrayDevices.size)
        assertEquals("l2", arrayDevices[0].linkId)
        assertNotNull(CloudSyncJsonParser.parseVaultSave(JSONObject()))
    }

    @Test
    fun parseCloudSyncAccountSwitchConflictAndTransferPro() {
        val verifyResp = CloudSyncJsonParser.parseEmailOtpVerify(
            JSONObject(
                """
                {
                  "sync_token": "tok_b",
                  "link_id": "link_b",
                  "expires_at": 1799999999000,
                  "email": "bob.free@gmail.com",
                  "is_pro": false,
                  "account_has_pro": false,
                  "has_backup": true,
                  "pro_bound_to_other_account": true,
                  "pro_owner_masked_email": "a***e@gmail.com",
                  "can_transfer_pro": true
                }
                """.trimIndent()
            )
        )
        assertTrue(verifyResp.proBoundToOtherAccount)
        assertEquals("a***e@gmail.com", verifyResp.proOwnerMaskedEmail)
        assertTrue(verifyResp.canTransferPro)
        assertTrue(verifyResp.hasBackup)

        val metaResp = CloudSyncJsonParser.parseVaultMeta(
            JSONObject(
                """
                {
                  "exists": false,
                  "bound_email": "bob.free@gmail.com",
                  "pro_bound_to_other_account": true,
                  "pro_owner_masked_email": "a***e@gmail.com",
                  "can_transfer_pro": false
                }
                """.trimIndent()
            )
        )
        assertTrue(metaResp.proBoundToOtherAccount)
        assertEquals("a***e@gmail.com", metaResp.proOwnerMaskedEmail)
        assertFalse(metaResp.canTransferPro)

        val transferResp = CloudSyncJsonParser.parseTransferPro(
            JSONObject(
                """
                {
                  "success": true,
                  "transferred": true,
                  "email": "bob.free@gmail.com",
                  "is_pro": true,
                  "account_has_pro": true,
                  "pro_tier": "subscription",
                  "max_pro_devices": 3,
                  "active_pro_devices": 1,
                  "extra_device_slots": 0
                }
                """.trimIndent()
            )
        )
        assertTrue(transferResp.transferred)
        assertTrue(transferResp.isPro)
        assertTrue(transferResp.accountHasPro)
        assertEquals("subscription", transferResp.proTier)
        assertEquals(3, transferResp.maxProDevices)
        assertEquals(1, transferResp.activeProDevices)
    }
}
