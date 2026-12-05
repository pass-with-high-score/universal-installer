package app.pwhs.updater.domain.radar

import androidx.datastore.preferences.core.preferencesOf
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.network.intel.RadarUpdateItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityUpdateRadarUseCaseTest {

    @Test
    fun `tier access grants Pro limit for purchased Pro, active trial, or valid sync token`() {
        val now = 1_700_000_000_000L

        val freePrefs = preferencesOf()
        assertFalse(CommunityUpdateRadarUseCase.hasProOrTrialAccess(freePrefs, now))
        assertEquals(5, CommunityUpdateRadarUseCase.resolveTierMaxApps(false))

        val purchasedPrefs = preferencesOf(SharedPrefsKeys.IS_PRO_USER to true)
        assertTrue(CommunityUpdateRadarUseCase.hasProOrTrialAccess(purchasedPrefs, now))
        assertEquals(200, CommunityUpdateRadarUseCase.resolveTierMaxApps(true))

        val activeTrialPrefs = preferencesOf(
            SharedPrefsKeys.PRO_TRIAL_EXPIRATION_TIMESTAMP to (now + 60_000L),
        )
        assertTrue(CommunityUpdateRadarUseCase.hasProOrTrialAccess(activeTrialPrefs, now))

        val expiredTrialPrefs = preferencesOf(
            SharedPrefsKeys.PRO_TRIAL_EXPIRATION_TIMESTAMP to (now - 1L),
        )
        assertFalse(CommunityUpdateRadarUseCase.hasProOrTrialAccess(expiredTrialPrefs, now))

        val validSyncPrefs = preferencesOf(
            SharedPrefsKeys.SYNC_TOKEN to "jwt_sync_token",
            SharedPrefsKeys.SYNC_TOKEN_EXPIRES_AT to (now + 3_600_000L),
        )
        assertTrue(CommunityUpdateRadarUseCase.hasProOrTrialAccess(validSyncPrefs, now))

        val expiredSyncPrefs = preferencesOf(
            SharedPrefsKeys.SYNC_TOKEN to "jwt_sync_token",
            SharedPrefsKeys.SYNC_TOKEN_EXPIRES_AT to (now - 1_000L),
        )
        assertFalse(CommunityUpdateRadarUseCase.hasProOrTrialAccess(expiredSyncPrefs, now))
    }

    @Test
    fun `mergeRadarResults filters up-to-date clean items and sorts verified updates first`() {
        val localApps = listOf(
            SideloadedAppInfo("app.alpha", "Alpha", "1.0.0", 10L, "aa"),
            SideloadedAppInfo("app.beta", "Beta", "2.0.0", 20L, "bb"),
            SideloadedAppInfo("app.gamma", "Gamma", "3.0.0", 30L, "cc"),
            SideloadedAppInfo("app.delta", "Delta", "4.0.0", 40L, "dd"),
        )

        val remoteItems = listOf(
            // Up to date & no unofficial mod -> excluded
            RadarUpdateItem(
                packageName = "app.alpha",
                currentVersionCode = 10L,
                latestVersionCode = 10L,
                latestVersionName = "1.0.0",
                certMatchesInstalled = true,
                verifiedOfficial = true,
                hasUnofficialNewerMod = false,
                seenDevicesCount = 50,
            ),
            // Newer unverified matching cert
            RadarUpdateItem(
                packageName = "app.beta",
                currentVersionCode = 20L,
                latestVersionCode = 22L,
                latestVersionName = "2.2.0",
                certMatchesInstalled = true,
                verifiedOfficial = false,
                hasUnofficialNewerMod = false,
                seenDevicesCount = 12,
            ),
            // Newer verified official cert -> should rank first
            RadarUpdateItem(
                packageName = "app.gamma",
                currentVersionCode = 30L,
                latestVersionCode = 35L,
                latestVersionName = "3.5.0",
                certMatchesInstalled = true,
                verifiedOfficial = true,
                hasUnofficialNewerMod = false,
                seenDevicesCount = 140,
            ),
            // Same official version, but unofficial newer mod circulating -> included for warning
            RadarUpdateItem(
                packageName = "app.delta",
                currentVersionCode = 40L,
                latestVersionCode = 40L,
                latestVersionName = "4.0.0",
                certMatchesInstalled = true,
                verifiedOfficial = true,
                hasUnofficialNewerMod = true,
                seenDevicesCount = 8,
            ),
        )

        val merged = CommunityUpdateRadarUseCase.mergeRadarResults(localApps, remoteItems)
        assertEquals(3, merged.size)
        assertEquals("app.gamma", merged[0].packageName)
        assertTrue(merged[0].isVerifiedCommunityUpdate)
        assertEquals("app.beta", merged[1].packageName)
        assertFalse(merged[1].isVerifiedCommunityUpdate)
        assertTrue(merged[1].hasNewerRelease)
        assertEquals("app.delta", merged[2].packageName)
        assertFalse(merged[2].hasNewerRelease)
        assertTrue(merged[2].hasUnofficialNewerMod)
    }

    @Test
    fun `sha256Hex returns lowercase 64-char digest and empty for empty input`() {
        assertEquals("", CommunityUpdateRadarUseCase.sha256Hex(byteArrayOf()))
        val digest = CommunityUpdateRadarUseCase.sha256Hex("abc".toByteArray())
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            digest,
        )
    }
}
