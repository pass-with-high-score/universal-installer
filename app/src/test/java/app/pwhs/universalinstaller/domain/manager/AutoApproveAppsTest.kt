package app.pwhs.universalinstaller.domain.manager

import app.pwhs.universalinstaller.domain.model.ExternalOpenMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoApproveAppsTest {

    @Test
    fun parseAndSerializeDisplayModes_skipsMalformedAndDefaultEntries() {
        val parsed = AutoApproveApps.parseDisplayModes(
            setOf(
                "org.fdroid.fdroid=notification",
                "dev.imranr.obtainium=dialog",
                "com.example.default=default",
                "malformed_entry",
                "=notification",
                "com.unknown=bogus",
            )
        )
        assertEquals(
            mapOf(
                "org.fdroid.fdroid" to AutoApproveDisplayMode.Notification,
                "dev.imranr.obtainium" to AutoApproveDisplayMode.Dialog,
            ),
            parsed,
        )

        val serialized = AutoApproveApps.serializeDisplayModes(
            parsed + ("com.another.app" to AutoApproveDisplayMode.FollowDefault)
        )
        assertEquals(
            setOf("org.fdroid.fdroid=notification", "dev.imranr.obtainium=dialog"),
            serialized,
        )
    }

    @Test
    fun setAndRemoveDisplayMode_updatesMapCleanly() {
        var map = emptyMap<String, AutoApproveDisplayMode>()
        map = AutoApproveApps.setDisplayMode(map, "org.fdroid.fdroid", AutoApproveDisplayMode.Notification)
        assertEquals(AutoApproveDisplayMode.Notification, map["org.fdroid.fdroid"])

        map = AutoApproveApps.setDisplayMode(map, "org.fdroid.fdroid", AutoApproveDisplayMode.FollowDefault)
        assertTrue(map.isEmpty())

        map = AutoApproveApps.setDisplayMode(map, "com.aurora.store", AutoApproveDisplayMode.Dialog)
        map = AutoApproveApps.removeDisplayMode(map, "com.aurora.store")
        assertTrue(map.isEmpty())
    }

    @Test
    fun resolveEffectiveOpenMode_honorsPriorityOrder() {
        // Unapproved callers always keep global mode
        assertEquals(
            ExternalOpenMode.Dialog,
            AutoApproveApps.resolveEffectiveOpenMode(
                isAutoApproved = false,
                perAppMode = AutoApproveDisplayMode.Notification,
                defaultDisplayMode = AutoApproveDisplayMode.Notification,
                globalMode = ExternalOpenMode.Dialog,
            ),
        )

        // Approved caller with FollowDefault falls back to approved default mode (Notification)
        assertEquals(
            ExternalOpenMode.AutoNotification,
            AutoApproveApps.resolveEffectiveOpenMode(
                isAutoApproved = true,
                perAppMode = AutoApproveDisplayMode.FollowDefault,
                defaultDisplayMode = AutoApproveDisplayMode.Notification,
                globalMode = ExternalOpenMode.Dialog,
            ),
        )

        // Per-app Dialog overrides approved default Notification
        assertEquals(
            ExternalOpenMode.Dialog,
            AutoApproveApps.resolveEffectiveOpenMode(
                isAutoApproved = true,
                perAppMode = AutoApproveDisplayMode.Dialog,
                defaultDisplayMode = AutoApproveDisplayMode.Notification,
                globalMode = ExternalOpenMode.Notification,
            ),
        )

        // Per-app Notification overrides global Dialog
        assertEquals(
            ExternalOpenMode.AutoNotification,
            AutoApproveApps.resolveEffectiveOpenMode(
                isAutoApproved = true,
                perAppMode = AutoApproveDisplayMode.Notification,
                defaultDisplayMode = AutoApproveDisplayMode.FollowDefault,
                globalMode = ExternalOpenMode.Dialog,
            ),
        )

        // Both FollowDefault fall back to global mode
        assertEquals(
            ExternalOpenMode.Notification,
            AutoApproveApps.resolveEffectiveOpenMode(
                isAutoApproved = true,
                perAppMode = null,
                defaultDisplayMode = AutoApproveDisplayMode.FollowDefault,
                globalMode = ExternalOpenMode.Notification,
            ),
        )
    }
}
